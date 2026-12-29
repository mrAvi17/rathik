package in.rathik.nativeapp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A native Canvas map, no browser dependencies. Consent is controlled by the enclosing
 * Activity: setMapEnabled(true) is explicit consent for visible OSM tiles only;
 * requestRoute() is a separate, deliberate user action for a public OSRM test route.
 * Never rely on public OSRM routes for truck clearances or emergency navigation. */
public final class NativeMap extends View {
    public interface StatusListener { void onMapStatus(String text); }

    private static final int TILE = 256;
    private static final int MAX_VISIBLE = 12;
    private static final int MAX_MEMORY = 24;
    private static final long MIN_TILE_TTL = 7L * 24 * 60 * 60 * 1000;
    private static final long MAX_DISK_BYTES = 20L * 1024 * 1024;
    private static final int MAX_ROUTE_BYTES = 1_500_000;
    private static final String DEFAULT_UA = "RathikNativeAndroid/0.1 (roadside-assistance beta; https://github.com/MrAvi17)";
    private final int NAVY = Color.rgb(19, 44, 55), INK = Color.rgb(27, 52, 62),
            YELLOW = Color.rgb(255, 202, 75), GREEN = Color.rgb(53, 145, 106),
            BLUE = Color.rgb(31, 95, 168), PALE = Color.rgb(227, 236, 222),
            WHITE = Color.rgb(255, 255, 249);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final ExecutorService tileExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService routeExecutor = Executors.newSingleThreadExecutor();
    private final File cacheDir;
    private final Map<String, TileRecord> memory =
        new LinkedHashMap<String, TileRecord>(MAX_MEMORY, .75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, TileRecord> e) {
                return size() > MAX_MEMORY;
            }
        };
    private final Set<String> pending = new HashSet<>();
    private final Map<String, Long> retryAfter = new HashMap<>();
    /** Volatile to prevent queued requests running after map consent is revoked or view hides. */
    private volatile Set<String> visibleKeys = Collections.emptySet();
    private volatile boolean enabled = false, foreground = false, disposed = false;
    private volatile long tileGeneration = 0, routeGeneration = 0;
    private volatile String userAgent = DEFAULT_UA;
    private Geo driver, mechanic;
    private Route route;
    private boolean routeLoading = false;
    private String routeMessage = "No route requested";
    private String lastStatus = "";
    private StatusListener listener;
    private long lastRouteRequest = 0;
    private int zoom = 13;
    private double centerX = .5, centerY = .5;
    private boolean userMoved = false;
    private float lastX, lastY, downX, downY;
    private boolean dragging = false;
    private final RectF mapRect = new RectF(), routePanel = new RectF();
    private final RectF plusRect = new RectF(), minusRect = new RectF(), recenterRect = new RectF(), attributionRect = new RectF();

    private static final class Geo {
        final double lat, lon;
        final long at;
        Geo(double lat, double lon, long at) { this.lat = lat; this.lon = lon; this.at = at; }
    }

    private static final class TileRecord {
        final Bitmap bitmap;
        final long until;
        TileRecord(Bitmap bitmap, long until) { this.bitmap = bitmap; this.until = until; }
    }

    private static final class DiskMeta {
        long until;
        String etag = "", modified = "";
        boolean noStore;
    }

    private static final class Route {
        final ArrayList<Geo> points = new ArrayList<>();
        final ArrayList<String> steps = new ArrayList<>();
        double meters, seconds;
        Geo from, to;
        long made;
        boolean fromMechanic;
    }

    public NativeMap(Context context) {
        super(context);
        cacheDir = new File(context.getApplicationContext().getCacheDir(), "rathik-osm-tiles");
        setBackgroundColor(WHITE);
        setFocusable(true);
        setClickable(true);
        setContentDescription("Roadside map. Enable only to view map tiles. No route requested.");
        setMinimumHeight(Math.round(dp(310)));
    }

    public void setStatusListener(StatusListener value) {
        listener = value;
        lastStatus = "";
        updateStatus();
    }

    /** May be set by the release Activity to its actual product support URL/contact. */
    public void setUserAgent(String value) {
        if (value != null && value.length() >= 10 && value.length() <= 240 &&
                !value.contains("\n") && !value.contains("\r")) userAgent = value;
    }

    /** Input can contain lat/lon, latitude/longitude (lng also accepted) and an ISO/unix timestamp.
     * A zero coordinate is not silently substituted for missing or malformed input. */
    public void setLocations(JSONObject driverValue, JSONObject mechanicValue) {
        driver = parseGeo(driverValue);
        mechanic = parseGeo(mechanicValue);
        if (!userMoved) fitPositions();
        updateStatus();
        invalidate();
    }

    private static Geo parseGeo(JSONObject j) {
        if (j == null) return null;
        JSONObject coords = j.optJSONObject("coords");
        if (coords != null) {
            double lat = readCoordinate(coords, "lat", "latitude"), lon = readCoordinate(coords, "lon", "longitude", "lng");
            if (valid(lat,lon)) return new Geo(lat,lon,readTime(j));
        }
        double lat = readCoordinate(j, "lat", "latitude"), lon = readCoordinate(j, "lon", "longitude", "lng");
        return valid(lat,lon) ? new Geo(lat,lon,readTime(j)) : null;
    }

    private static double readCoordinate(JSONObject j, String... keys) {
        for (String k : keys) {
            if (j.has(k) && !j.isNull(k)) {
                double n = j.optDouble(k, Double.NaN);
                if (Double.isFinite(n)) return n;
            }
        }
        return Double.NaN;
    }

    private static boolean valid(double lat,double lon) {
        return Double.isFinite(lat) && Double.isFinite(lon) && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180;
    }

    private static long readTime(JSONObject j) {
        for(String key : new String[]{"updatedAt","timestamp","at","time","ts","updated_at","lastSeen","capturedAt","lastUpdated","recordedAt","last_seen"}) {
            Object value = j.opt(key);
            if (value == null || value == JSONObject.NULL) continue;
            String s = String.valueOf(value).trim();
            try {
                double v = Double.parseDouble(s);
                if (Double.isFinite(v) && v > 0) return (long)(v < 100000000000L ? v*1000 : v);
            } catch(Exception ignored) {}
            for (String f : new String[]{"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd HH:mm:ss"}) {
                try {
                    SimpleDateFormat sdf = new SimpleDateFormat(f,Locale.US);
                    sdf.setLenient(false);
                    sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                    Date date = sdf.parse(s);
                    if(date!=null) return date.getTime();
                } catch(Exception ignored){}
            }
        }
        return 0; // unknown timestamp is visibly different from live.
    }

    public void setMapEnabled(boolean value) {
        if(disposed)return;
        if (enabled != value) {
            enabled = value;
            tileGeneration++;
            visibleKeys = Collections.emptySet();
            pending.clear();
            retryAfter.clear();
            if (!value) clearRoute();
            if (value && !userMoved) fitPositions();
        }
        updateStatus();
        invalidate();
    }

    /** Call when the owning Activity permanently drops this View, not on temporary detach/reparent. */
    public void release() {
        if(disposed)return;disposed=true;enabled=false;foreground=false;tileGeneration++;routeGeneration++;
        pending.clear();visibleKeys=Collections.emptySet();route=null;routeLoading=false;listener=null;
        tileExecutor.shutdownNow();routeExecutor.shutdownNow();memory.clear();
    }
    public boolean isMapEnabled() { return enabled; }
    public String getMapStatus() { return status(); }
    public String getRouteInstructions() {
        if (route == null) return routeMessage;
        StringBuilder out = new StringBuilder("OSRM TEST CAR ROUTE — not truck-safe or guaranteed.\n");
        out.append(formatDist(route.meters)).append(" road distance; ~").append(Math.max(1,Math.round(route.seconds/60.0))).append(" min estimate.\n");
        if (routeStale()) out.append("Positions changed; request a new preview.\n");
        for (int i=0;i<route.steps.size();i++) out.append(i+1).append(". ").append(route.steps.get(i)).append('\n');
        return out.toString().trim();
    }

    /** Clear retained route and invalidate an in-flight response. */
    public void clearRoute() {
        routeGeneration++;
        routeLoading = false;
        route = null;
        routeMessage = "No route requested";
        updateStatus();
        invalidate();
    }

    /** Must be called only from an explicit route-preview button after separate OSRM consent.
     * No background refresh/polling. Rate limited against repeated taps; stale route remains labeled. */
    public void requestRoute(final boolean fromMechanic) {
        Geo from = fromMechanic ? mechanic : driver;
        Geo to = fromMechanic ? driver : mechanic;
        if (disposed || !enabled || !isShown() || from == null || to == null) {
            routeMessage = "Enable map and wait for both positions to request a route.";
            updateStatus(); invalidate(); return;
        }
        long now = System.currentTimeMillis();
        if (routeLoading || now-lastRouteRequest < 10_000) {
            routeMessage = "Route preview: wait a few seconds before retrying.";
            updateStatus(); invalidate(); return;
        }
        if (distance(from,to) < 10) {
            routeMessage = "Both points are very close; a road route is not needed.";
            route = null; updateStatus(); invalidate(); return;
        }
        route = null;
        lastRouteRequest=now;
        routeLoading=true;
        routeMessage="Loading opt-in car route preview…";
        final long generation = ++routeGeneration;
        updateStatus(); invalidate();
        routeExecutor.execute(() -> {
            if (routeGeneration != generation || !enabled || !foreground) {
                main.post(() -> {if (routeGeneration == generation) {
                    routeLoading=false; routeMessage="Route preview paused; request it again.";updateStatus(); invalidate();
                }});
                return;
            }
            Route result = null;
            HttpURLConnection conn = null;
            try {
                // Coordinates are transmitted only for the explicit preview; never written to disk or logs.
                String path = String.format(Locale.US,
                    "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=simplified&geometries=geojson&steps=true&alternatives=false",
                    from.lon,from.lat,to.lon,to.lat);
                conn = open(path, "application/json");
                if (conn.getResponseCode() != 200) throw new IllegalStateException("Request unavailable");
                JSONObject data = new JSONObject(new String(readBody(conn,MAX_ROUTE_BYTES),java.nio.charset.StandardCharsets.UTF_8));
                if(!"Ok".equals(data.optString("code"))) throw new IllegalStateException("No route");
                JSONObject r = data.getJSONArray("routes").getJSONObject(0);
                Route candidate = new Route();
                candidate.from=from; candidate.to=to; candidate.fromMechanic=fromMechanic;
                candidate.made=System.currentTimeMillis(); candidate.meters=r.getDouble("distance");candidate.seconds=r.getDouble("duration");
                if(!Double.isFinite(candidate.meters)||candidate.meters<0||!Double.isFinite(candidate.seconds)||candidate.seconds<0) throw new IllegalStateException("Invalid route");
                JSONArray coordinates=r.getJSONObject("geometry").getJSONArray("coordinates");
                if (coordinates.length()>15_000 || coordinates.length()<2) throw new IllegalStateException("Invalid route");
                for(int i=0;i<coordinates.length();i++){
                    JSONArray a=coordinates.getJSONArray(i);
                    double lon=a.getDouble(0),lat=a.getDouble(1);
                    if(valid(lat,lon))candidate.points.add(new Geo(lat,lon,0));
                }
                if(candidate.points.size()<2)throw new IllegalStateException("Invalid route");
                JSONArray legs=r.optJSONArray("legs");
                if (legs!=null) for(int i=0;i<legs.length() && candidate.steps.size()<80;i++){
                    JSONArray steps=legs.getJSONObject(i).optJSONArray("steps");
                    if(steps==null)continue;
                    for(int k=0;k<steps.length()&&candidate.steps.size()<80;k++) {
                        JSONObject step=steps.getJSONObject(k),m=step.optJSONObject("maneuver");
                        double d=step.optDouble("distance",0);
                        String turn=m==null?"Continue":instruction(m);
                        String road=step.optString("name","").replaceAll("\\p{Cntrl}"," ").trim();
                        if(road.length()>90)road=road.substring(0,90);
                        candidate.steps.add(turn+(road.isEmpty()?"":" on "+road)+(d>0&&Double.isFinite(d)?" · "+formatDist(d):""));
                    }
                }
                result=candidate;
            }catch(Exception ignored){}finally{if(conn!=null)conn.disconnect();}
            final Route completed=result;
            main.post(() -> {
                if(routeGeneration!=generation || !enabled || !foreground) return;
                routeLoading=false; route=completed;
                routeMessage=route==null?"Car route unavailable. Try again later; use a trusted road navigator.":"Test car route ready";
                userMoved=false; fitPositions(); updateStatus(); invalidate();
            });
        });
    }

    private static String instruction(JSONObject m) {
        String t=m.optString("type"),mod=m.optString("modifier");
        switch(t) {
            case "depart": return "Start";
            case "arrive": return "Arrive at destination";
            case "roundabout": case "rotary": return "At roundabout, take exit "+Math.max(1,m.optInt("exit",1));
            case "merge": return "Merge";
            case "on ramp": return "Take ramp";
            case "off ramp": return "Take exit ramp";
            case "turn": case "fork": case "end of road": return mod.isEmpty()?"Turn": "Turn "+mod;
            default: return "Continue"+(mod.isEmpty()||"straight".equals(mod)?"":" "+mod);
        }
    }

    private boolean routeStale() {
        if(route==null)return false;
        Geo from=route.fromMechanic?mechanic:driver, to=route.fromMechanic?driver:mechanic;
        return from==null || to==null || distance(from,route.from)>100 ||
                distance(to,route.to)>100 || System.currentTimeMillis()-route.made>5*60*1000;
    }

    /** Keep the effective foreground flag synchronized with visibility to block queued requests. */
    private void syncForeground() {
        boolean visible=!disposed && isAttachedToWindow() && isShown() && getWindowVisibility()==VISIBLE;
        if(visible!=foreground) {
            foreground=visible;
            tileGeneration++; visibleKeys=Collections.emptySet(); pending.clear();
            if(!visible) {
                routeGeneration++; routeLoading=false;
                route=null; routeMessage="Route preview paused; request it again.";
            }
            invalidate();
        }
    }

    @Override protected void onAttachedToWindow(){ super.onAttachedToWindow();syncForeground(); }
    @Override protected void onDetachedFromWindow(){foreground=false;tileGeneration++;routeGeneration++;visibleKeys=Collections.emptySet();pending.clear();routeLoading=false;super.onDetachedFromWindow();}
    @Override protected void onWindowVisibilityChanged(int visibility){ super.onWindowVisibilityChanged(visibility);syncForeground(); }
    @Override protected void onVisibilityChanged(View changedView,int visibility){ super.onVisibilityChanged(changedView,visibility);syncForeground(); }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);if(!userMoved)fitPositions();}

    private void fitPositions() {
        if(driver==null && mechanic==null) return;
        Geo a=driver!=null?driver:mechanic,b=mechanic!=null?mechanic:driver;
        double ax=worldX(a.lon),bx=worldX(b.lon),ay=worldY(a.lat),by=worldY(b.lat);
        double dx=wrapDifference(bx-ax),dy=by-ay;
        centerX=wrap(ax+dx/2);centerY=clamp(ay+dy/2,0,1);
        double minx=Math.min(0,dx),maxx=Math.max(0,dx),miny=Math.min(0,dy),maxy=Math.max(0,dy);
        if(route!=null && !routeStale()) for(Geo g:route.points){
            double x=wrapDifference(worldX(g.lon)-ax),y=worldY(g.lat)-ay;
            minx=Math.min(minx,x);maxx=Math.max(maxx,x);miny=Math.min(miny,y);maxy=Math.max(maxy,y);
        }
        centerX=wrap(ax+(minx+maxx)/2);centerY=clamp(ay+(miny+maxy)/2,0,1);
        int w=Math.max(200,getWidth())-Math.round(dp(90));
        int h=Math.max(160,getHeight())-Math.round(dp(route==null?160:230));
        double spanX=Math.max(0.0000007,maxx-minx),spanY=Math.max(0.000001,maxy-miny);
        double ratio=Math.min(Math.max(90,w)/(renderedTile()*spanX),Math.max(90,h)/(renderedTile()*spanY));
        zoom=(int)clamp(Math.floor(Math.log(ratio)/Math.log(2)),3,16);
        if(driver==null||mechanic==null) zoom=14;
    }

    private static double worldX(double longitude){return (longitude+180.0)/360.0;}
    private static double worldY(double latitude){
        double lat = Math.toRadians(clamp(latitude,-85.05112878,85.05112878));
        return (1.0 - Math.log(Math.tan(lat)+1.0/Math.cos(lat))/Math.PI)/2.0;
    }
    private static double wrap(double v){return v-Math.floor(v);}
    private static double wrapDifference(double v){return v-Math.round(v);}
    private static double clamp(double v,double lo,double hi){return Math.min(hi,Math.max(lo,v));}
    private double renderedTile(){return TILE * Math.max(1,Math.min(3,getResources().getDisplayMetrics().density));}
    private double worldSize(){return (1<<zoom)*renderedTile();}
    private float px(Geo g){return (float)(mapRect.centerX()+wrapDifference(worldX(g.lon)-centerX)*worldSize());}
    private float py(Geo g){return (float)(mapRect.centerY()+(worldY(g.lat)-centerY)*worldSize());}

    private static double distance(Geo a,Geo b){
        double dlat=Math.toRadians(b.lat-a.lat),dlon=Math.toRadians(b.lon-a.lon);
        double s=Math.sin(dlat/2)*Math.sin(dlat/2)+Math.cos(Math.toRadians(a.lat))*Math.cos(Math.toRadians(b.lat))*Math.sin(dlon/2)*Math.sin(dlon/2);
        return 6371000*2*Math.atan2(Math.sqrt(Math.min(1,s)),Math.sqrt(Math.max(0,1-s)));
    }
    private static String formatDist(double meters){return meters<1000?String.format(Locale.US,"%.0f m",meters):String.format(Locale.US,"%.1f km",meters/1000);}
    private static String freshness(Geo point) {
        if(point==null)return "no location";
        if(point.at<=0)return "time unknown";
        long seconds=(System.currentTimeMillis()-point.at)/1000;
        if(seconds < -30)return "time unknown";
        if(seconds < 15)return "just updated";
        if(seconds < 60)return seconds+"s ago";
        long mins=seconds/60;
        if(mins<60)return mins+"m ago • stale";
        if(mins<1440)return mins/60+"h ago • stale";
        return mins/1440+"d ago • stale";
    }

    private String status(){
        StringBuilder text=new StringBuilder("Driver: ").append(freshness(driver)).append(" | Mechanic: ").append(freshness(mechanic));
        if(driver!=null && mechanic!=null)text.append(" | Straight-line: ").append(formatDist(distance(driver,mechanic)));
        if(!enabled)text.append(" | Map disabled — enable to load OpenStreetMap tiles");
        else if(driver==null&&mechanic==null)text.append(" | Waiting for location");
        if(route!=null){
            text.append(" | Test car route: ").append(formatDist(route.meters)).append(", ~").append(Math.max(1,Math.round(route.seconds/60.0))).append(" min (not truck-safe");
            if(routeStale())text.append("; stale");
            text.append(")");
        }else if(!"No route requested".equals(routeMessage))text.append(" | ").append(routeMessage);
        return text.toString();
    }
    private void updateStatus(){
        String s=status();
        setContentDescription(s);
        if(!s.equals(lastStatus)){
            lastStatus=s;
            if(listener!=null)listener.onMapStatus(s);
        }
    }

    private float dp(float n){return n*getResources().getDisplayMetrics().density;}
    private void color(int c){paint.setColor(c);paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);}
    private void round(Canvas c,RectF box,int fill,float radius){color(fill);c.drawRoundRect(box,dp(radius),dp(radius),paint);}
    private void text(Canvas c,String s,float x,float y,float size,int fill,boolean bold){
        color(fill);paint.setTextSize(dp(size));paint.setTypeface(bold?android.graphics.Typeface.DEFAULT_BOLD:android.graphics.Typeface.DEFAULT);
        c.drawText(s,x,y,paint);
    }
    private String clipped(String s,float width,float size,boolean bold){
        paint.setTextSize(dp(size));paint.setTypeface(bold?android.graphics.Typeface.DEFAULT_BOLD:android.graphics.Typeface.DEFAULT);
        if(paint.measureText(s)<=width)return s;
        int count=paint.breakText(s,true,Math.max(0,width-paint.measureText("…")),null);
        return count<=0?"":s.substring(0,count)+"…";
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w=getWidth(),h=getHeight();
        if(w<12||h<12)return;
        color(WHITE);canvas.drawRect(0,0,w,h,paint);
        float header=Math.min(dp(72),h*.30f);
        float footer=route==null?dp(31):Math.min(dp(126),h*.37f);
        mapRect.set(dp(7),header,w-dp(7),Math.max(header+1,h-footer-dp(4)));
        text(canvas,"ROAD MAP",dp(11),dp(19),13,NAVY,true);
        String dist=driver!=null&&mechanic!=null?formatDist(distance(driver,mechanic))+" straight-line":"Waiting for both positions";
        text(canvas,clipped(dist,w-dp(22),14,true),dp(11),dp(38),14,INK,true);
        float split=dp(13);
        text(canvas,clipped("● Driver · "+freshness(driver),w/2-dp(15),11,true),split,dp(56),11,Color.rgb(144,96,4),true);
        text(canvas,clipped("● Mechanic · "+freshness(mechanic),w/2-dp(10),11,true),w/2+dp(3),dp(56),11,GREEN,true);
        canvas.save();
        canvas.clipRect(mapRect);
        color(PALE);canvas.drawRect(mapRect,paint);
        drawBackdrop(canvas);
        if(enabled&&foreground&&(driver!=null||mechanic!=null))drawTiles(canvas);else visibleKeys=Collections.emptySet();
        if(enabled && (driver!=null||mechanic!=null)) {
            if(route!=null)drawRoute(canvas);
            if(driver!=null)drawMarker(canvas,driver,"D",YELLOW,NAVY);
            if(mechanic!=null)drawMarker(canvas,mechanic,"M",GREEN,WHITE);
            drawControls(canvas);
        } else {
            String title=enabled?"Waiting for location":"Map is off";
            String note=enabled?"Share GPS or receive a job location.":"Enable only if you agree to map tiles.";
            float cy=mapRect.centerY();
            text(canvas,title,mapRect.left+dp(17),cy-dp(4),17,NAVY,true);
            text(canvas,clipped(note,mapRect.width()-dp(30),12,false),mapRect.left+dp(17),cy+dp(16),12,INK,false);
        }
        canvas.restore();
        if(enabled){
            float y=mapRect.bottom-dp(3);
            String a="© OpenStreetMap contributors";
            paint.setTextSize(dp(10));paint.setTypeface(android.graphics.Typeface.DEFAULT);
            float tw=paint.measureText(a)+dp(10);
            attributionRect.set(mapRect.right-tw,y-dp(14),mapRect.right,y+dp(2));
            round(canvas,attributionRect,WHITE,3);
            text(canvas,a,mapRect.right-tw+dp(5),y-dp(2),10,INK,false);
        }
        float bottom=mapRect.bottom+dp(15);
        if(route==null){
            String message=routeMessage;
            text(canvas,clipped(message,w-dp(20),11,true),dp(10),Math.min(h-dp(6),bottom),11,INK,true);
        }else{
            routePanel.set(dp(7),mapRect.bottom+dp(4),w-dp(7),h-dp(4));round(canvas,routePanel,NAVY,12);
            String title=routeStale()?"STALE TEST CAR ROUTE":"TEST CAR ROUTE · NOT TRUCK-SAFE";
            text(canvas,clipped(title,w-dp(34),11,true),dp(17),bottom+dp(1),11,YELLOW,true);
            float line=bottom+dp(18);
            text(canvas,clipped(formatDist(route.meters)+" · ~"+Math.max(1,Math.round(route.seconds/60.0))+" min estimate, not guaranteed",w-dp(34),12,true),dp(17),line,12,WHITE,true);
            for(int i=0;i<Math.min(3,route.steps.size())&&line+dp(17)<h-dp(5);i++){
                line+=dp(17);
                text(canvas,clipped((i+1)+". "+route.steps.get(i),w-dp(34),11,false),dp(17),line,11,WHITE,false);
            }
        }
        updateStatus();
    }

    private void drawBackdrop(Canvas c) {
        color(Color.rgb(216,227,205));
        c.drawRect(mapRect.left,mapRect.top,mapRect.right,mapRect.bottom,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1));paint.setColor(Color.rgb(194,210,190));
        float step=dp(30);
        for(float x=mapRect.left;x<mapRect.right;x+=step)c.drawLine(x,mapRect.top,x,mapRect.bottom,paint);
        for(float y=mapRect.top;y<mapRect.bottom;y+=step)c.drawLine(mapRect.left,y,mapRect.right,y,paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawRoute(Canvas c){
        Path line=new Path();
        boolean first=true;
        float last=0;
        for(Geo g:route.points){
            float x=px(g),y=py(g);
            if(first || Math.abs(x-last)>worldSize()*.5){line.moveTo(x,y);first=false;}else line.lineTo(x,y);
            last=x;
        }
        paint.setColor(WHITE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(dp(7));c.drawPath(line,paint);
        paint.setColor(routeStale()?Color.GRAY:BLUE);paint.setStrokeWidth(dp(4));c.drawPath(line,paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawMarker(Canvas c,Geo g,String role,int fill,int txt){
        float x=px(g),y=py(g),r=dp(16);
        if(!mapRect.contains(x,y))return;
        color(WHITE);c.drawCircle(x,y,r+dp(2),paint);color(fill);c.drawCircle(x,y,r,paint);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);paint.setTextSize(dp(15));
        float tw=paint.measureText(role);
        text(c,role,x-tw/2,y+dp(5),15,txt,true);
    }

    private void drawControls(Canvas c){
        float size=dp(40),pad=dp(8),left=mapRect.right-size-pad, top=mapRect.top+pad;
        plusRect.set(left,top,left+size,top+size);
        minusRect.set(left,top+size+dp(5),left+size,top+size*2+dp(5));
        recenterRect.set(left,top+(size+dp(5))*2,left+size,top+(size+dp(5))*2+size);
        for(RectF r:new RectF[]{plusRect,minusRect,recenterRect})round(c,r,WHITE,9);
        text(c,"+",plusRect.centerX()-dp(8),plusRect.centerY()+dp(8),24,NAVY,true);
        text(c,"−",minusRect.centerX()-dp(8),minusRect.centerY()+dp(8),24,NAVY,true);
        color(NAVY);c.drawCircle(recenterRect.centerX(),recenterRect.centerY(),dp(9),paint);
        color(WHITE);c.drawCircle(recenterRect.centerX(),recenterRect.centerY(),dp(6),paint);
        color(NAVY);c.drawCircle(recenterRect.centerX(),recenterRect.centerY(),dp(3),paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if(!enabled||!mapRect.contains(event.getX(),event.getY())&&event.getAction()==MotionEvent.ACTION_DOWN)return false;
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                downX=lastX=event.getX();downY=lastY=event.getY();dragging=false;
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                float x=event.getX(),y=event.getY();
                if(Math.hypot(x-downX,y-downY)>dp(10))dragging=true;
                if(dragging){centerX=wrap(centerX-(x-lastX)/worldSize());centerY=clamp(centerY-(y-lastY)/worldSize(),0,1);userMoved=true;invalidate();}
                lastX=x;lastY=y;
                return true;
            case MotionEvent.ACTION_UP:
                if(!dragging){
                    float xx=event.getX(),yy=event.getY();
                    if(attributionRect.contains(xx,yy)){
                        try { getContext().startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://www.openstreetmap.org/copyright")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); }catch(Exception ignored){}
                    }else if(plusRect.contains(xx,yy)){zoom=Math.min(18,zoom+1);userMoved=true;}
                    else if(minusRect.contains(xx,yy)){zoom=Math.max(3,zoom-1);userMoved=true;}
                    else if(recenterRect.contains(xx,yy)){userMoved=false;fitPositions();}
                    performClick();
                }
                dragging=false;
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();return true;
            case MotionEvent.ACTION_CANCEL:
                dragging=false;invalidate();
                if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:return true;
        }
    }
    @Override public boolean performClick(){super.performClick();return true;}

    private void drawTiles(Canvas canvas) {
        // Tile size is density-scaled to keep labels legible, and zoom math uses native world pixels.
        int n=1<<zoom;
        double world=worldSize(), renderTile=renderedTile();
        double cx=centerX*world,cy=centerY*world, left=cx-mapRect.width()/2.0,top=cy-mapRect.height()/2.0;
        int sx=(int)Math.floor(left/renderTile),sy=(int)Math.floor(top/renderTile);
        int ex=(int)Math.floor((left+mapRect.width()-1)/renderTile),ey=(int)Math.floor((top+mapRect.height()-1)/renderTile);
        ArrayList<int[]> tiles=new ArrayList<>();
        for(int yy=sy;yy<=ey;yy++)for(int xx=sx;xx<=ex;xx++){
            if(yy>=0&&yy<n)tiles.add(new int[]{xx,yy});
        }
        // Center-most visible tiles first; no speculative tile requests beyond the viewport.
        tiles.sort((a,b)->Double.compare(Math.hypot((a[0]+.5)*renderTile-cx,(a[1]+.5)*renderTile-cy),Math.hypot((b[0]+.5)*renderTile-cx,(b[1]+.5)*renderTile-cy)));
        Set<String> keys=new HashSet<>();
        for(int i=0;i<Math.min(MAX_VISIBLE,tiles.size());i++){
            int[] t=tiles.get(i);int x=(t[0]%n+n)%n;keys.add(tileKey(zoom,x,t[1]));
        }
        visibleKeys=Collections.unmodifiableSet(keys);
        long now=System.currentTimeMillis();
        for(int i=0;i<Math.min(MAX_VISIBLE,tiles.size());i++){
            int[] t=tiles.get(i);int x=(t[0]%n+n)%n,y=t[1];String key=tileKey(zoom,x,y);
            float dx=(float)(mapRect.left+t[0]*renderTile-left),dy=(float)(mapRect.top+y*renderTile-top);
            TileRecord rec=memory.get(key);
            if(rec!=null && rec.bitmap!=null){color(WHITE);canvas.drawBitmap(rec.bitmap,null,new RectF(dx,dy,dx+(float)renderTile,dy+(float)renderTile),paint);}
            if((rec==null || rec.until<=now) && !dragging && !pending.contains(key) &&
                    retryAfter.getOrDefault(key,0L)<=now) queueTile(zoom,x,y,key);
        }
        if(tiles.size()>MAX_VISIBLE){
            text(canvas,"Zoom in for more detail",mapRect.left+dp(9),mapRect.top+dp(18),11,INK,true);
        }
    }

    private static String tileKey(int z,int x,int y){return z+"_"+x+"_"+y;}

    private void queueTile(final int z,final int x,final int y,final String key){
        if(disposed || !enabled || !foreground)return;
        pending.add(key);
        final long generation=tileGeneration;
        tileExecutor.execute(() -> {
            TileRecord rec=null;boolean failed=false;
            if(enabled && foreground && tileGeneration==generation && visibleKeys.contains(key)){
                try{rec=loadTile(z,x,y,key,generation);}catch(Exception ignored){failed=true;}
            }
            final TileRecord result=rec;final boolean error=failed;
            main.post(() -> {
                if(generation!=tileGeneration)return;
                pending.remove(key);
                if(result!=null){memory.put(key,result);
                    // A stale/no-cache response may still be shown to the current viewer, but avoid a redraw-request loop.
                    if(result.until<=System.currentTimeMillis())retryAfter.put(key,System.currentTimeMillis()+60_000);
                }
                else if(error){if(retryAfter.size()>200)retryAfter.clear();retryAfter.put(key,System.currentTimeMillis()+60_000);}
                if(enabled&&foreground&&visibleKeys.contains(key))invalidate();
            });
        });
    }

    private TileRecord loadTile(int z,int x,int y,String key,long generation) throws Exception {
        cacheDir.mkdirs();
        File file=new File(cacheDir,key+".png"),metaFile=new File(cacheDir,key+".json");
        DiskMeta old=readMeta(metaFile);
        Bitmap disk=file.isFile()?BitmapFactory.decodeFile(file.getAbsolutePath()):null;
        long now=System.currentTimeMillis();
        if(disk!=null&&old.until>now){
            file.setLastModified(now); metaFile.setLastModified(now);
            return new TileRecord(disk,old.until);
        }
        if(!enabled||!foreground||generation!=tileGeneration||!visibleKeys.contains(key))return null;
        HttpURLConnection conn=null;
        try{
            conn=open("https://tile.openstreetmap.org/"+z+"/"+x+"/"+y+".png","image/png");
            if(old.etag.length()>0&&disk!=null)conn.setRequestProperty("If-None-Match",old.etag);
            if(old.modified.length()>0&&disk!=null)conn.setRequestProperty("If-Modified-Since",old.modified);
            int code=conn.getResponseCode();
            DiskMeta fresh=metadata(conn,now);
            if(code==304&&disk!=null){
                if(fresh.etag.isEmpty())fresh.etag=old.etag;
                if(fresh.modified.isEmpty())fresh.modified=old.modified;
                if(fresh.noStore){file.delete();metaFile.delete();}else writeMeta(metaFile,fresh);
                file.setLastModified(now);
                return new TileRecord(disk,fresh.until);
            }
            if(code!=200)throw new IllegalStateException("Tile unavailable");
            byte[] bytes=readBody(conn,1_000_000);
            Bitmap img=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
            if(img==null||img.getWidth()!=TILE||img.getHeight()!=TILE)throw new IllegalStateException("Tile unsupported");
            if(!fresh.noStore){atomicWrite(file,bytes);writeMeta(metaFile,fresh);trimCache();}
            else{file.delete();metaFile.delete();}
            return new TileRecord(img,fresh.until);
        }catch(Exception e){
            // Offline use of an already cached tile is OK; retry only after a minute.
            if(disk!=null)return new TileRecord(disk,now+60_000);
            throw e;
        }finally{if(conn!=null)conn.disconnect();}
    }

    private HttpURLConnection open(String url,String accept) throws Exception{
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(10000);conn.setReadTimeout(12000);
        conn.setRequestProperty("User-Agent",userAgent);
        conn.setRequestProperty("Accept",accept);
        return conn;
    }

    private static byte[] readBody(HttpURLConnection conn,int limit)throws Exception{
        if(conn.getContentLength()>limit)throw new IllegalStateException("Response too large");
        try(InputStream s=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] chunk=new byte[8192];int n,total=0;
            while((n=s.read(chunk))!=-1){total+=n;if(total>limit)throw new IllegalStateException("Response too large");out.write(chunk,0,n);}
            return out.toByteArray();
        }
    }

    private static DiskMeta metadata(HttpURLConnection c,long now) {
        DiskMeta m=new DiskMeta();
        m.until=now+MIN_TILE_TTL;
        String cc=c.getHeaderField("Cache-Control");
        String etag=c.getHeaderField("ETag"),mod=c.getHeaderField("Last-Modified");
        m.etag=etag==null?"":etag;m.modified=mod==null?"":mod;
        long expiration=c.getExpiration();
        if(expiration>0)m.until=expiration;
        boolean noCache=false;
        if(cc!=null){
            for(String directive:cc.toLowerCase(Locale.US).split(",")){
                String d=directive.trim();
                if("no-store".equals(d)){m.noStore=true;m.until=now;}
                else if("no-cache".equals(d)){noCache=true;}
                else if(d.startsWith("max-age=")){
                    try{long max=Math.max(0,Long.parseLong(d.substring(8).replace("\"","")));
                        long age=0;try{age=Math.max(0,Long.parseLong(c.getHeaderField("Age")));}catch(Exception ignored){}
                        m.until=now+Math.min(365L*24*60*60,Math.max(0,max-age))*1000;
                    }catch(Exception ignored){}
                }
            }
        }
        if(noCache||m.noStore)m.until=now;
        return m;
    }
    private static DiskMeta readMeta(File file) {
        DiskMeta result=new DiskMeta();
        try(InputStream in=new java.io.FileInputStream(file); ByteArrayOutputStream o=new ByteArrayOutputStream()){
            byte[] buf=new byte[256];int n;
            while((n=in.read(buf))!=-1){if(o.size()+n>4096) return result;o.write(buf,0,n);}
            JSONObject j=new JSONObject(new String(o.toByteArray(),java.nio.charset.StandardCharsets.UTF_8));
            result.until=j.optLong("until",0);result.etag=j.optString("etag");result.modified=j.optString("modified");
        }catch(Exception ignored){}
        return result;
    }
    private static void writeMeta(File file,DiskMeta m) throws Exception {
        JSONObject j=new JSONObject();j.put("until",m.until);j.put("etag",m.etag);j.put("modified",m.modified);
        atomicWrite(file,j.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private static void atomicWrite(File f,byte[] bytes)throws Exception{
        File tmp=new File(f.getParentFile(),f.getName()+".tmp."+Thread.currentThread().getId());
        try(FileOutputStream out=new FileOutputStream(tmp)){out.write(bytes);}
        if(!tmp.renameTo(f)){tmp.delete();throw new IllegalStateException("Cache unavailable");}
    }
    private synchronized void trimCache(){
        File[] files=cacheDir.listFiles((dir,name)->name.endsWith(".png"));
        if(files==null)return;
        ArrayList<File> images=new ArrayList<>();
        long total=0;
        for(File f:files){total+=f.length();images.add(f);}
        if(total<=MAX_DISK_BYTES)return;
        images.sort((a,b)->Long.compare(a.lastModified(),b.lastModified()));
        for(File f:images){
            if(total<=MAX_DISK_BYTES)break;
            long n=f.length();if(f.delete()){total-=n;new File(cacheDir,f.getName().replace(".png",".json")).delete();}
        }
    }
}
