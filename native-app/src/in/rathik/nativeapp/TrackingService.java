package in.rathik.nativeapp;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import org.json.JSONObject;
import java.util.concurrent.*;

/** Visible user-initiated foreground location service. Stops when the job ends or the user stops it. */
public final class TrackingService extends Service implements LocationListener {
    public static final String ACTION_START="in.rathik.nativeapp.START_TRACKING",ACTION_STOP="in.rathik.nativeapp.STOP_TRACKING";
    private static final String CHANNEL="rathik_tracking";
    public static volatile String mode="",jobId="",state="Not sharing";
    public static volatile boolean running=false;
    private static volatile Location latest;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private volatile int generation;
    private LocationManager lm;
    private volatile boolean busy=false;
    private int successfulCycles=0;
    private final Runnable tick=new Runnable(){public void run(){if(!running)return;sendLatest();main.postDelayed(this,8000);}};
    static Location fresh(){Location p=latest;return good(p)?new Location(p):null;}
    static boolean good(Location p){return p!=null&&p.hasAccuracy()&&p.getAccuracy()<=5000&&
        SystemClock.elapsedRealtimeNanos()-p.getElapsedRealtimeNanos()<30000000000L&&SystemClock.elapsedRealtimeNanos()>=p.getElapsedRealtimeNanos();}
    static boolean allowed(Context c){return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||
       c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    @Override public void onCreate(){super.onCreate();lm=(LocationManager)getSystemService(LOCATION_SERVICE);
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Rathik location sharing",NotificationManager.IMPORTANCE_LOW));}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        if(ACTION_STOP.equals(i.getAction())){stopSharing(true);return START_NOT_STICKY;}
        if(!ACTION_START.equals(i.getAction())||!allowed(this)||new SessionStore(this).token()==null){stopSelf();return START_NOT_STICKY;}
        String newMode=i.getStringExtra("mode"),newJob=i.getStringExtra("job");
        if(!"online".equals(newMode)&&!"job".equals(newMode)){stopSelf();return START_NOT_STICKY;}
        if("job".equals(newMode)&&(newJob==null||!newJob.matches("[a-zA-Z0-9_-]{6,80}"))){stopSelf();return START_NOT_STICKY;}
        try{
            mode=newMode;jobId=newJob==null?"":newJob;running=true;generation++;successfulCycles=0;state="Finding GPS…";
            Notification note=notification();
            if(Build.VERSION.SDK_INT>=29)startForeground(71,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);else startForeground(71,note);
            subscribe();main.removeCallbacks(tick);main.post(tick);
        }catch(Exception e){running=false;mode="";state="Location sharing could not start";stopSelf();}
        return START_NOT_STICKY;
    }
    private Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,NativeActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,TrackingService.class).setAction(ACTION_STOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Rathik location sharing").setContentText("Location is being shared for your active pilot session.")
            .setOngoing(true).setCategory(Notification.CATEGORY_SERVICE).setContentIntent(open)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Stop sharing",stop).build()).build();
    }
    private void subscribe(){
        try{lm.removeUpdates(this);}catch(Exception ignored){}
        for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER})try{
          if(lm.isProviderEnabled(provider)){Location l=lm.getLastKnownLocation(provider);if(good(l))onLocationChanged(l);lm.requestLocationUpdates(provider,3000L,0f,this,Looper.getMainLooper());}
        }catch(Exception ignored){}
    }
    @Override public void onLocationChanged(Location p){if(good(p)){Location old=latest;if(!good(old)||p.getElapsedRealtimeNanos()>old.getElapsedRealtimeNanos()+5000000000L||p.getAccuracy()<=old.getAccuracy()+50)latest=new Location(p);}}
    @Override public void onProviderEnabled(String p){}
    @Override public void onProviderDisabled(String p){}
    @Override public void onStatusChanged(String p,int s,Bundle e){}
    private void askFresh(){
        if(Build.VERSION.SDK_INT>=30){for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER})try{
            if(lm.isProviderEnabled(provider))lm.getCurrentLocation(provider,null,getMainExecutor(),p->{if(p!=null)onLocationChanged(p);});
        }catch(Exception ignored){}}
    }
    private void sendLatest(){
        if(!running||busy)return;
        final String token=new SessionStore(this).token(),currentMode=mode,currentJob=jobId;final int epoch=generation;
        if(token==null){stopSharing(false);return;}
        final Location p=fresh();if(p==null){state="Waiting for recent GPS";askFresh();}
        busy=true;
        network.submit(()->{
          try{
            if(epoch!=generation||!running)return;
            if("job".equals(currentMode)&&successfulCycles%2==0){JSONObject j=Api.obj(Api.get("/api/v1/jobs/current",token),"job");if(j==null||Api.terminal(j)||!currentJob.equals(j.optString("id"))){main.post(()->{if(epoch==generation)stopSharing(false);});return;}}
            if(p!=null&&epoch==generation&&running){
              JSONObject b=Api.json("consent",true,"lat",p.getLatitude(),"lon",p.getLongitude(),"accuracy",Math.max(0,p.getAccuracy()));
              if("online".equals(currentMode)){b.put("online",true);Api.post("/api/v1/mechanic/heartbeat",b,token);}
              else Api.post("/api/v1/jobs/"+currentJob+"/location",b,token);
              state="Location updated";successfulCycles++;
            }
          }catch(Exception e){state="Connection or GPS update pending";if(e instanceof Api.Failure&&(((Api.Failure)e).status==401||((Api.Failure)e).status==403||((Api.Failure)e).status==404||((Api.Failure)e).status==410))main.post(()->{if(epoch==generation)stopSharing(false);});}
          finally{busy=false;}
        });
    }
    private void stopSharing(boolean revoke){
      if(!running){stopSelf();return;}
      final String oldMode=mode,oldJob=jobId,token=new SessionStore(this).token();
      generation++;running=false;mode="";jobId="";latest=null;state="Sharing stopped";main.removeCallbacks(tick);
      try{lm.removeUpdates(this);}catch(Exception ignored){}
      if(revoke&&token!=null)network.submit(()->{try{if("online".equals(oldMode))Api.post("/api/v1/mechanic/heartbeat",Api.json("online",false),token);
        else if(!oldJob.isEmpty())Api.post("/api/v1/jobs/"+oldJob+"/location",Api.json("consent",false),token);}catch(Exception ignored){}});
      stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){generation++;running=false;mode="";jobId="";latest=null;main.removeCallbacks(tick);try{lm.removeUpdates(this);}catch(Exception ignored){}network.shutdown();super.onDestroy();}
}
