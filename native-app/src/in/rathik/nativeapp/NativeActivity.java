package in.rathik.nativeapp;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

public final class NativeActivity extends Activity {
    private static final int NAVY=0xff142b46, YELLOW=0xffffc629, GREEN=0xff137c64, INK=0xff142b46, MUTED=0xff607283, PAPER=0xfff3f6f8, WHITE=Color.WHITE, LINE=0xffe0e7ec, RED=0xffb32939;
    private static final String[] VEH={"truck","bus","van","car","bike","auto","ev","tractor"};
    private static final String[] VEH_EN={"Truck / trailer","Bus / coach","Van / pickup","Car / SUV","Bike / scooter","Auto","Electric vehicle","Tractor / other"};
    private static final String[] VEH_HI={"ट्रक / ट्रेलर","बस","पिकअप","कार / SUV","बाइक","ऑटो","इलेक्ट्रिक गाड़ी","ट्रैक्टर / अन्य"};
    private static final String[] SVC={"tyre","engine","battery","brake","tow","other"};
    private static final String[] SVC_EN={"Tyre / puncture","Engine / starting","Battery / electrical","Brake / air leak","Towing / recovery","Other repair"};
    private static final String[] SVC_HI={"टायर / पंचर","इंजन / स्टार्टिंग","बैटरी / इलेक्ट्रिकल","ब्रेक / एयर लीक","टोइंग / रिकवरी","अन्य मरम्मत"};
    private static final String[] ART={"🚛","🚌","🚐","🚗","🏍","🛺","⚡","🚜"};
    private static final int PERM_LOCATION=81,PERM_NOTIF=82;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private SessionStore store;
    private android.content.SharedPreferences prefs;
    private String role,token=null,tab="home",screen="home",lang="hi",error="",pendingMode="",pendingId="";
    private JSONObject user=null,job=null;
    private JSONArray nearby=new JSONArray(),history=new JSONArray(),garage=new JSONArray();
    private boolean authRegister=false,visible=false,polling=false,working=false,gotInitial=false,garageLoaded=false;
    private boolean mapEnabled=false,routeConsent=false;
    private long lastServerSync=0, lastRouteRequest=0;
    private double[] lastRoutePoints=null;
    private String mapJob="";
    private NativeMap nativeMap;
    private TextView trackingLabel,mapStatus,serverStatus;
    private LinearLayout root,body,nav;
    private EditText jobLandmark,jobDirection,jobDetails;
    private Spinner vehicleSpin,serviceSpin;
    private CheckBox safetyCheck;
    private Location requestLocation;
    private LocationManager locations;
    private CancellationSignal currentLocationRequest;
    private LocationListener legacyLocation;
    private boolean gettingLocation=false;
    private Runnable afterPermission;
    private final Runnable poller=new Runnable(){public void run(){if(visible&&token!=null){sync(false);main.postDelayed(this,5000);}}};

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        store=new SessionStore(this);prefs=getSharedPreferences("rathik_preferences",MODE_PRIVATE);
        role=getPackageName().endsWith(".mechanic")?"mechanic":"driver";
        lang=prefs.getString("language","hi");
        token=store.token();locations=(LocationManager)getSystemService(LOCATION_SERVICE);
        getWindow().setStatusBarColor(NAVY);getWindow().setNavigationBarColor(WHITE);
        render();
        if(token!=null)loadMe();
    }
    @Override protected void onResume(){super.onResume();visible=true;main.removeCallbacks(poller);main.post(poller);}
    @Override protected void onPause(){visible=false;main.removeCallbacks(poller);routeConsent=false;lastRoutePoints=null;if(nativeMap!=null)nativeMap.clearRoute();super.onPause();}
    @Override protected void onDestroy(){
        visible=false;main.removeCallbacksAndMessages(null);if(currentLocationRequest!=null)currentLocationRequest.cancel();if(legacyLocation!=null)try{locations.removeUpdates(legacyLocation);}catch(Exception ignored){}if(nativeMap!=null)nativeMap.release();io.shutdown();super.onDestroy();
    }
    private String t(String en,String hi){return "hi".equals(lang)?hi:en;}
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private int accent(){return role.equals("mechanic")?GREEN:YELLOW;}
    private int accentText(){return role.equals("mechanic")?WHITE:NAVY;}
    private GradientDrawable bg(int c,int radius){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));return d;}
    private GradientDrawable border(int c,int radius,int stroke){GradientDrawable d=bg(c,radius);d.setStroke(dp(1),stroke);return d;}
    private LinearLayout column(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.VERTICAL);return x;}
    private LinearLayout row(){LinearLayout x=new LinearLayout(this);x.setOrientation(LinearLayout.HORIZONTAL);x.setGravity(Gravity.CENTER_VERTICAL);return x;}
    private TextView txt(String s,int sp,int color,boolean bold){TextView x=new TextView(this);x.setText(s);x.setTextSize(sp);x.setTextColor(color);x.setIncludeFontPadding(true);if(bold)x.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return x;}
    private void add(LinearLayout p,View v,int h){p.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));}
    private void gap(LinearLayout p,int d){add(p,new View(this),d);}
    private void text(LinearLayout p,String s,int size,int color,boolean bold){add(p,txt(s,size,color,bold),-2);}
    private void label(LinearLayout p,String s){gap(p,10);text(p,s,14,INK,true);gap(p,4);}
    private LinearLayout card(LinearLayout p){LinearLayout c=column();c.setPadding(dp(16),dp(14),dp(16),dp(14));c.setBackground(border(WHITE,20,LINE));c.setElevation(dp(1));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);p.addView(c,lp);return c;}
    private Button button(String s,int color,int fg,Runnable run){
        Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextSize(15);b.setTextColor(fg);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setMinHeight(dp(52));b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setBackground(bg(color,14));b.setOnClickListener(v->run.run());return b;
    }
    private void action(LinearLayout p,String s,int color,int fg,Runnable run){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(9);p.addView(button(s,color,fg,run),lp);}
    private void primary(LinearLayout p,String s,Runnable run){action(p,s,accent(),accentText(),run);}
    private void secondary(LinearLayout p,String s,Runnable run){action(p,s,0xffe9eff3,INK,run);}
    private EditText edit(LinearLayout p,String hint,String value,int type,int max){
        EditText x=new EditText(this);x.setTextSize(16);x.setTextColor(INK);x.setHintTextColor(MUTED);x.setHint(hint);x.setText(value);x.setSingleLine(true);
        x.setInputType(type);x.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});x.setPadding(dp(12),dp(12),dp(12),dp(12));x.setBackground(border(0xfff7f9fb,13,LINE));add(p,x,-2);return x;
    }
    private CheckBox check(LinearLayout p,String s,boolean checked){CheckBox x=new CheckBox(this);x.setText(s);x.setTextSize(14);x.setTextColor(INK);x.setChecked(checked);x.setButtonTintList(android.content.res.ColorStateList.valueOf(GREEN));add(p,x,-2);return x;}
    private Spinner spinner(LinearLayout p,String[] data,int i){
        Spinner s=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,data);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);s.setSelection(Math.max(0,i));s.setPadding(dp(10),dp(10),dp(10),dp(10));s.setBackground(border(0xfff7f9fb,13,LINE));add(p,s,-2);return s;
    }
    private String value(EditText e){return e.getText().toString().trim();}
    private String vehicle(String id){for(int i=0;i<VEH.length;i++)if(VEH[i].equals(id))return t(VEH_EN[i],VEH_HI[i]);return id;}
    private String service(String id){for(int i=0;i<SVC.length;i++)if(SVC[i].equals(id))return t(SVC_EN[i],SVC_HI[i]);return id;}
    private String rupees(int v){return "₹"+String.format(java.util.Locale.forLanguageTag("en-IN"),"%,d",v);}
    private String status(String s){switch(s){case"requested":return t("Looking for mechanics","मैकेनिक ढूँढ रहे हैं");case"accepted":return t("Mechanic accepted","मैकेनिक ने स्वीकार किया");case"quote":return t("Estimate received","खर्च आया");case"approved":return t("Estimate approved","खर्च मंजूर");case"enroute":return t("On the way","रास्ते में");case"arrived":return t("Arrived","पहुँच गया");case"completed":return t("Completed","काम पूरा");case"cancelled":return t("Cancelled","रद्द");case"expired":return t("Expired","समय समाप्त");default:return s;}}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void inform(String s){error=s;toast(s);}
    private void title(LinearLayout p,String title,String sub){text(p,"RATHIK • "+t("NATIVE PILOT","नेटिव पायलट"),10,MUTED,true);gap(p,5);text(p,title,28,INK,true);if(!sub.isEmpty()){gap(p,4);text(p,sub,14,MUTED,false);}gap(p,16);}
    private void confirm(String title,String message,Runnable yes){new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton(t("Continue","जारी रखें"),(d,w)->yes.run()).setNegativeButton(t("Cancel","रद्द करें"),null).show();}
    private void render(){
        root=column();root.setBackgroundColor(PAPER);
        if(Build.VERSION.SDK_INT>=35){root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets inset=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(inset.left,inset.top,inset.right,inset.bottom);return i;});}
        LinearLayout header=row();header.setBackgroundColor(NAVY);header.setPadding(dp(16),dp(11),dp(12),dp(11));
        TextView badge=txt("R",22,NAVY,true);badge.setGravity(Gravity.CENTER);badge.setBackground(bg(YELLOW,13));header.addView(badge,new LinearLayout.LayoutParams(dp(43),dp(43)));
        LinearLayout brand=column();brand.setPadding(dp(10),0,0,0);text(brand,"Rathik",23,WHITE,true);text(brand,role.equals("driver")?t("DRIVER","ड्राइवर"):t("MECHANIC","मैकेनिक"),10,0xffbacce0,true);
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));Button language=button(lang.equals("hi")?"English":"हिंदी",0xff294561,WHITE,()->{lang=lang.equals("hi")?"en":"hi";prefs.edit().putString("language",lang).apply();render();});
        // Current language selector displays the other language.
        language.setText(lang.equals("hi")?"English":"हिंदी");language.setTextSize(12);language.setMinHeight(dp(38));header.addView(language,new LinearLayout.LayoutParams(dp(86),dp(42)));add(root,header,-2);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setClipToPadding(false);
        body=column();body.setPadding(dp(16),dp(18),dp(16),dp(24));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        if(token==null){authPage();return;}
        if(!error.isEmpty()){LinearLayout c=card(body);c.setBackground(border(0xfffff0df,15,0xffe9bc92));text(c,error,13,0xff873b17,false);}
        if(screen.equals("request"))requestPage();
        else if(screen.equals("garage"))garagePage();
        else if(screen.equals("garage_add"))garageAdd();
        else if(screen.equals("profile_edit"))profileEdit();
        else if(screen.equals("services"))servicesPage();
        else if(screen.equals("settings"))settingsPage();
        else if(screen.equals("help"))helpPage();
        else if(tab.equals("history"))historyPage();
        else if(tab.equals("profile"))profilePage();
        else if(tab.equals("earnings"))earningsPage();
        else if(job!=null&&!Api.terminal(job))jobPage();
        else homePage();
        nav=row();nav.setPadding(dp(4),dp(6),dp(4),dp(8));nav.setBackground(border(WHITE,0,LINE));nav.setElevation(dp(7));
        navItem("home",role.equals("driver")?t("Home","होम"):t("Work","काम"),"⌂");
        if(role.equals("driver"))navItem("garage",t("Vehicles","गाड़ियाँ"),"▣");else navItem("earnings",t("Earnings","कमाई"),"₹");
        navItem("history",t("History","रिकॉर्ड"),"◷");navItem("profile",t("Profile","प्रोफाइल"),"●");add(root,nav,-2);
    }
    private void navItem(String id,String label,String icon){
        LinearLayout v=column();v.setGravity(Gravity.CENTER);TextView symbol=txt(icon,23,tab.equals(id)?NAVY:MUTED,true);symbol.setGravity(Gravity.CENTER);
        TextView l=txt(label,11,tab.equals(id)?NAVY:MUTED,true);l.setGravity(Gravity.CENTER);v.addView(symbol);v.addView(l);
        v.setBackground(bg(tab.equals(id)?0xfffff2bd:WHITE,13));v.setContentDescription(label);v.setClickable(true);v.setOnClickListener(x->{if(!id.equals("home")&&nativeMap!=null){routeConsent=false;lastRoutePoints=null;nativeMap.clearRoute();}tab=id;screen=id.equals("garage")?"garage":"home";error="";render();if(id.equals("history")||id.equals("earnings"))loadHistory();if(id.equals("home"))sync(true);});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(56),1);lp.setMargins(dp(3),0,dp(3),0);nav.addView(v,lp);
    }
    private void authPage(){
        LinearLayout hero=card(body);hero.setBackground(bg(NAVY,24));text(hero,t("ROAD HELP, REIMAGINED","सड़क पर भरोसे का साथी"),11,YELLOW,true);gap(hero,6);
        text(hero,role.equals("driver")?t("Every road. Every vehicle.","हर रास्ता। हर गाड़ी।"):t("Get work. Help drivers.","काम पाएँ। ड्राइवर की मदद करें।"),28,WHITE,true);
        gap(hero,8);text(hero,t("True native Android • authenticated pilot","असली Android ऐप • लॉगिन वाला पायलट"),14,0xffdce8f1,false);
        title(body,authRegister?t("Create account","खाता बनाएं"):t("Welcome back","फिर से स्वागत"),t("Your login is saved securely on this device.","लॉगिन इस फोन में सुरक्षित रहेगा।"));
        LinearLayout c=card(body);EditText name=authRegister?edit(c,t("Your name","आपका नाम"),"",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS,60):null;
        label(c,t("Username","यूज़रनेम"));EditText username=edit(c,t("3–32 letters / numbers","3–32 अक्षर या नंबर"),"",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,32);
        label(c,t("Password","पासवर्ड"));EditText password=edit(c,t("At least 10 characters","कम से कम 10 अक्षर"),"",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,128);
        text(c,t("This pilot uses a username and password, not verified mobile OTP. Do not reuse an important password.","पायलट में यूज़रनेम और पासवर्ड हैं, मोबाइल OTP सत्यापन नहीं। कोई महत्वपूर्ण पासवर्ड दोबारा इस्तेमाल न करें।"),12,MUTED,false);
        primary(c,authRegister?t("Create account","खाता बनाएं"):t("Sign in","लॉगिन करें"),()->{
          String u=value(username).toLowerCase(Locale.ROOT),n=name==null?"":value(name);
          if(!u.matches("[a-zA-Z0-9._-]{3,32}")||password.length()<10||authRegister&&n.isEmpty()){toast(t("Enter a valid username, name and password (10+).","सही यूज़रनेम, नाम और 10+ अक्षर का पासवर्ड डालें।"));return;}
          if(working){toast(t("Please wait.","इंतजार करें।"));return;}
          final char[] pass=new char[password.length()];password.getText().getChars(0,password.length(),pass,0);
          password.setText("");final boolean register=authRegister;
          request(()->{String proof=AuthProof.derive(u,pass);JSONObject b=register?Api.json("username",u,"passwordProof",proof,"role",role,"name",n):Api.json("username",u,"passwordProof",proof,"role",role);return Api.post("/api/v1/auth/"+(register?"register":"login"),b,null);},r->{
            try{String k=r.getString("token");JSONObject account=r.getJSONObject("user");if(!role.equals(account.optString("role")))throw new Exception("Wrong app role");
              store.save(k);token=k;user=account;screen="home";tab="home";authRegister=false;error="";gotInitial=true;loadGarage();render();sync(true);}
            catch(Exception e){inform(t("Login could not be saved securely. Try again.","लॉगिन सुरक्षित नहीं हो पाया। फिर कोशिश करें।"));}
          });
        });
        secondary(c,authRegister?t("Already have an account? Sign in","पहले से खाता है? लॉगिन करें"):t("New here? Create account","नए हैं? खाता बनाएं"),()->{authRegister=!authRegister;error="";render();});
        text(body,t("Pilot only. Do not rely on Rathik during a real roadside emergency.","पायलट ऐप है। असली इमरजेंसी में इस पर निर्भर न रहें।"),12,MUTED,false);
    }
    @FunctionalInterface private interface Call { JSONObject execute()throws Exception; }
    @FunctionalInterface private interface Result { void result(JSONObject r); }
    private void request(Call call,Result callback){
        if(working){toast(t("Please wait for the current action.","मौजूदा काम पूरा होने दें।"));return;}working=true;
        io.submit(()->{try{JSONObject r=call.execute();main.post(()->{working=false;if(!isFinishing()){error="";callback.result(r);}});}catch(Exception e){main.post(()->{working=false;if(!isFinishing())handleFailure(e);});}});
    }
    private void handleFailure(Exception e){
        if(e instanceof Api.Failure&&((Api.Failure)e).status==401&&token!=null){stopTracking();store.clear();token=null;user=null;job=null;error="";screen="home";tab="home";render();toast(t("Session expired or revoked. Sign in again.","सेशन समाप्त। फिर लॉगिन करें।"));return;}
        inform(Api.safeError(e));if(e instanceof Api.Failure&&((Api.Failure)e).status==409)sync(true);
    }
    private void loadMe(){
        final String k=token;if(k==null)return;io.submit(()->{try{JSONObject r=Api.get("/api/v1/me",k);main.post(()->{if(!k.equals(token)||isFinishing())return;user=Api.obj(r,"user");if(user==null){error="Account response invalid.";return;}gotInitial=true;error="";loadGarage();render();sync(true);});}catch(Exception e){main.post(()->{if(k.equals(token)&&!isFinishing()){if(e instanceof Api.Failure&&((Api.Failure)e).status==401)handleFailure(e);else{error=t("Offline. Your saved session stays logged in. Retry when connected.","ऑफलाइन। लॉगिन सुरक्षित है। कनेक्शन आने पर फिर कोशिश करें।");render();}}});}});
    }
    private void sync(boolean force){
        if(token==null||polling||working||!visible)return;
        final String k=token;polling=true;final boolean online=role.equals("mechanic")&&TrackingService.running&&"online".equals(TrackingService.mode);
        io.submit(()->{try{
            JSONObject me=gotInitial?null:Api.get("/api/v1/me",k);JSONObject j=Api.obj(Api.get("/api/v1/jobs/current",k),"job");
            JSONArray ns=online&&j==null?Api.get("/api/v1/jobs/nearby",k).optJSONArray("jobs"):new JSONArray();
            main.post(()->{polling=false;if(!k.equals(token)||isFinishing())return;boolean changed=!jobKey(job).equals(jobKey(j))||!nearby.toString().equals(ns==null?"[]":ns.toString())||!gotInitial;
                if(me!=null){user=Api.obj(me,"user");gotInitial=user!=null;loadGarage();}
                job=j;nearby=ns==null?new JSONArray():ns;lastServerSync=System.currentTimeMillis();error="";
                if(job==null&&"job".equals(TrackingService.mode))stopTracking();
                if(!screen.equals("home")||!tab.equals("home"))return;
                if(changed||force){if(!working)render();}else if(job!=null)updateLiveMap();else updateStatusLabel();
            });
          }catch(Exception e){main.post(()->{polling=false;if(!k.equals(token)||isFinishing())return;if(e instanceof Api.Failure&&((Api.Failure)e).status==401){handleFailure(e);return;}error=t("Connection interrupted. Checking again…","कनेक्शन में दिक्कत। फिर कोशिश…");if(serverStatus!=null)serverStatus.setText(error);if(force&&screen.equals("home"))render();});}
        });
    }
    private String jobKey(JSONObject j){return j==null?"":j.optString("id")+"|"+j.optString("status")+"|"+j.optString("mechanicName")+"|"+j.optString("quote");}
    private void loadHistory(){
        final String k=token;io.submit(()->{try{JSONArray rows=Api.get("/api/v1/jobs/history",k).optJSONArray("jobs");main.post(()->{if(k.equals(token)&&!isFinishing()){history=rows==null?new JSONArray():rows;if(tab.equals("history")||tab.equals("earnings"))render();}});}catch(Exception e){main.post(()->{if(k.equals(token))inform(Api.safeError(e));});}});
    }
    private void homePage(){
        String name=user==null?"":user.optString("name");
        LinearLayout hero=card(body);hero.setBackground(bg(role.equals("driver")?NAVY:0xff164c40,24));
        text(hero,t("NAMASTE","नमस्ते")+(name.isEmpty()?"":", "+name),13,YELLOW,true);gap(hero,6);
        text(hero,role.equals("driver")?t("Vehicle broken down?","गाड़ी खराब है?"):t("Ready for roadside work?","काम के लिए तैयार?"),27,WHITE,true);
        text(hero,role.equals("driver")?t("Connect with eligible online mechanics nearby.","पास के ऑनलाइन मैकेनिक से जुड़ें।"):t("See requests from eligible vehicles within 60 km.","60 किमी तक सही गाड़ियों की रिक्वेस्ट देखें।"),14,0xffe6edf2,false);
        if(role.equals("driver")){
            primary(hero,t("Request a mechanic","मैकेनिक बुलाएँ"),()->{screen="request";requestLocation=null;render();});
            title(body,t("Your vehicles","आपकी गाड़ियाँ"),t("Truck-first, built for all vehicles.","ट्रक प्राथमिकता पर, सभी गाड़ियों के लिए।"));if(garage.length()>0){JSONObject g=garage.optJSONObject(0);if(g!=null)secondary(body,g.optString("model",vehicle(g.optString("type")))+"  •  "+t("Request help","मदद लें"),()->{screen="request";requestLocation=null;render();vehicleSpin.setSelection(Math.max(0,Arrays.asList(VEH).indexOf(g.optString("type"))));});}
            LinearLayout grid=card(body);for(int i=0;i<VEH.length;i+=2){LinearLayout r=row();for(int j=i;j<Math.min(i+2,VEH.length);j++){final int n=j;LinearLayout tile=column();tile.setGravity(Gravity.CENTER);tile.setPadding(dp(6),dp(9),dp(6),dp(9));tile.setBackground(bg(j==0?0xfffff0b6:0xffeaf0f5,14));TextView a=txt(ART[j],28,INK,false);a.setGravity(Gravity.CENTER);tile.addView(a);TextView l=txt(vehicle(VEH[j]),13,INK,true);l.setGravity(Gravity.CENTER);tile.addView(l);tile.setContentDescription(vehicle(VEH[j]));tile.setOnClickListener(v->{screen="request";requestLocation=null;render();vehicleSpin.setSelection(n);});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(91),1);lp.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(tile,lp);}add(grid,r,-2);}
        }else{
            boolean isOnline=TrackingService.running&&"online".equals(TrackingService.mode);
            primary(hero,isOnline?t("Go offline","ऑफलाइन हों"):t("Go online • 60 km","ऑनलाइन हों • 60 किमी"),()->{if(isOnline){stopTracking();render();}else{if(user==null||user.optJSONArray("vehicles")==null||user.optJSONArray("vehicles").length()==0||user.optJSONArray("services")==null||user.optJSONArray("services").length()==0){screen="services";tab="profile";render();toast(t("Set your service skills first.","पहले अपनी सेवाएँ चुनें।"));return;}confirm(t("Go online","ऑनलाइन हों"),t("Share your location with the matching server while online. Drivers do not see your exact position before acceptance. A persistent notification lets you stop anytime.","ऑनलाइन रहते हुए लोकेशन मैचिंग सर्वर को भेजें। स्वीकार करने से पहले ड्राइवर को सटीक लोकेशन नहीं दिखती। नोटिफिकेशन से रोक सकते हैं।"),()->beginTracking("online",""));}});
            trackingLabel=txt(TrackingService.state,13,0xffe7f4ee,false);add(hero,trackingLabel,-2);
            title(body,t("Nearby requests","पास की रिक्वेस्ट"),t("Only matching vehicles and services within 60 km.","सिर्फ 60 किमी के अंदर की सही गाड़ी और सेवा।"));
            if(!isOnline)text(body,t("Go online to receive nearby requests.","रिक्वेस्ट पाने के लिए ऑनलाइन हों।"),15,MUTED,false);
            else if(nearby.length()==0){LinearLayout c=card(body);text(c,t("No matching requests yet","अभी कोई रिक्वेस्ट नहीं"),19,INK,true);text(c,t("Availability and GPS must be current. Keep the pilot on.","उपलब्धता और GPS नए होने चाहिए। पायलट चालू रखें।"),13,MUTED,false);}
            else for(int i=0;i<nearby.length();i++){JSONObject j=nearby.optJSONObject(i);if(j==null)continue;final String id=j.optString("id");LinearLayout c=card(body);text(c,vehicle(j.optString("vehicle"))+" • "+service(j.optString("issue")),18,INK,true);text(c,"≈ "+j.optDouble("distanceKm",0)+" km  •  "+t("approximate range","अनुमानित दूरी"),14,GREEN,true);primary(c,t("Accept request","काम स्वीकार करें"),()->confirm(t("Accept test request","टेस्ट काम स्वीकार करें"),t("Accept this test job and start sharing live GPS with the paired driver? You can stop from the notification. This is a pilot, not a guaranteed service.","टेस्ट काम स्वीकार करके जुड़े ड्राइवर से लाइव GPS शेयर करें? नोटिफिकेशन से कभी भी रोक सकते हैं। यह पायलट है।"),()->request(()->Api.post("/api/v1/jobs/"+id+"/accept",new JSONObject(),token),r->{job=Api.obj(r,"job");if(job!=null){render();beginTracking("job",id);}})));}
        }
        serverStatus=txt(lastServerSync>0?t("Last server update: ","आखिरी अपडेट: ")+new java.text.SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(new Date(lastServerSync)):t("Connecting to pilot…","पायलट से जुड़ रहे हैं…"),12,MUTED,false);add(body,serverStatus,-2);
        secondary(body,t("Refresh","अपडेट करें"),()->{if(user==null)loadMe();else sync(true);});
    }
    private void updateStatusLabel(){if(trackingLabel!=null)trackingLabel.setText(TrackingService.state);if(serverStatus!=null&&lastServerSync>0)serverStatus.setText(t("Last server update: ","आखिरी अपडेट: ")+new java.text.SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(new Date(lastServerSync)));}
    private void requestPage(){
        title(body,t("Request roadside help","सड़क पर मदद लें"),t("Find qualified online mechanics within 60 km.","60 किमी के अंदर योग्य ऑनलाइन मैकेनिक खोजें।"));
        LinearLayout c=card(body);label(c,t("Vehicle type","गाड़ी का प्रकार"));vehicleSpin=spinner(c,lang.equals("hi")?VEH_HI:VEH_EN,0);label(c,t("Problem","खराबी"));serviceSpin=spinner(c,lang.equals("hi")?SVC_HI:SVC_EN,0);
        label(c,t("Nearby place / landmark","पास की जगह"));jobLandmark=edit(c,t("Highway, village or petrol pump","हाईवे, गांव या पेट्रोल पंप"),"",InputType.TYPE_CLASS_TEXT,120);
        label(c,t("Road direction (optional)","सड़क की दिशा (वैकल्पिक)"));jobDirection=edit(c,t("Heading toward which city?","किस शहर की ओर?"),"",InputType.TYPE_CLASS_TEXT,80);
        label(c,t("Additional details (optional)","अतिरिक्त जानकारी (वैकल्पिक)"));jobDetails=edit(c,t("What happened?","क्या हुआ?"),"",InputType.TYPE_CLASS_TEXT,160);
        trackingLabel=txt(t("Location not captured","लोकेशन नहीं ली गई"),14,MUTED,true);add(c,trackingLabel,-2);
        primary(c,t("Use my current location","मेरी लोकेशन लें"),()->ensureLocation(()->captureLocation()));
        safetyCheck=check(c,t("I am in a safe place. I consent to sending my GPS for matching and sharing it with the accepted mechanic during this pilot request.","मैं सुरक्षित जगह पर हूँ। मैचिंग और स्वीकार करने वाले मैकेनिक से GPS शेयर की सहमति देता हूँ।"),false);
        primary(c,t("Send request to nearby mechanics","पास के मैकेनिक को रिक्वेस्ट भेजें"),()->{
          if(!TrackingService.good(requestLocation)){toast(t("Use your current GPS location again.","अपनी वर्तमान GPS लोकेशन फिर लें।"));return;}
          if(!safetyCheck.isChecked()){toast(t("Confirm safety and location consent.","सुरक्षा और लोकेशन की सहमति दें।"));return;}
          Location l=new Location(requestLocation);JSONObject b=Api.json("vehicle",VEH[vehicleSpin.getSelectedItemPosition()],"issue",SVC[serviceSpin.getSelectedItemPosition()],"landmark",value(jobLandmark),"direction",value(jobDirection),"details",value(jobDetails),"lat",l.getLatitude(),"lon",l.getLongitude(),"accuracy",Math.max(0,l.getAccuracy()),"consent",true,"safe",true);
          request(()->Api.post("/api/v1/jobs",b,token),r->{job=Api.obj(r,"job");if(job==null){inform(t("Request was not returned by the server.","सर्वर से रिक्वेस्ट नहीं मिली।"));return;}screen="home";tab="home";render();beginTracking("job",job.optString("id"));});
        });
        secondary(c,t("Back","वापस"),()->{screen="home";render();});text(body,t("Pilot only. No guaranteed response, verified mechanic or actual payment.","सिर्फ पायलट। मैकेनिक मिलने की गारंटी या वास्तविक भुगतान नहीं।"),12,MUTED,false);
    }
    private void ensureLocation(Runnable r){
        if(TrackingService.allowed(this)){r.run();return;}afterPermission=r;requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},PERM_LOCATION);
    }
    private void captureLocation(){
        if(gettingLocation)return;gettingLocation=true;
        if(trackingLabel!=null)trackingLabel.setText(t("Getting current GPS…","GPS ले रहे हैं…"));
        Location best=null;for(String p:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER})try{Location x=locations.getLastKnownLocation(p);if(TrackingService.good(x)&&(best==null||x.getAccuracy()<best.getAccuracy()))best=x;}catch(Exception ignored){}
        if(best!=null){finishLocation(best);return;}
        final Handler timeout=main;main.postDelayed(()->{if(gettingLocation)finishLocation(null);},15000);
        boolean attempted=false;
        for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER})try{
            if(!locations.isProviderEnabled(provider))continue;
            if(Build.VERSION.SDK_INT>=30){CancellationSignal signal=new CancellationSignal();locations.getCurrentLocation(provider,signal,getMainExecutor(),p->{if(gettingLocation&&TrackingService.good(p))finishLocation(p);});currentLocationRequest=signal;attempted=true;}
            else{legacyLocation=new LocationListener(){public void onLocationChanged(Location p){if(gettingLocation&&TrackingService.good(p))finishLocation(p);}public void onProviderEnabled(String p){}public void onProviderDisabled(String p){}public void onStatusChanged(String p,int st,Bundle b){}};locations.requestSingleUpdate(provider,legacyLocation,Looper.getMainLooper());attempted=true;break;}
        }catch(Exception ignored){}
        if(!attempted)finishLocation(null);
    }
    private void finishLocation(Location p){
        gettingLocation=false;if(currentLocationRequest!=null){currentLocationRequest.cancel();currentLocationRequest=null;}if(legacyLocation!=null)try{locations.removeUpdates(legacyLocation);}catch(Exception ignored){}
        requestLocation=p==null?null:new Location(p);
        if(trackingLabel!=null)trackingLabel.setText(p==null?t("GPS unavailable. Enable location and retry.","GPS नहीं मिला। लोकेशन चालू करके फिर कोशिश करें।"):t("GPS captured • accuracy ","GPS मिला • सटीकता ")+Math.round(p.getAccuracy())+" m");
    }
    private void beginTracking(String mode,String id){
        ensureLocation(()->{
            pendingMode=mode;pendingId=id;
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},PERM_NOTIF);return;}
            launchTracking();
        });
    }
    private void launchTracking(){
        if(!visible){toast(t("Open Rathik to start location sharing.","लोकेशन शेयर करने के लिए रथिक खोलें।"));return;}
        Intent i=new Intent(this,TrackingService.class).setAction(TrackingService.ACTION_START).putExtra("mode",pendingMode).putExtra("job",pendingId);
        try{startForegroundService(i);main.postDelayed(()->{if(!isFinishing()){render();sync(true);}},600);}
        catch(Exception e){toast(t("Could not start tracking. Check permissions.","ट्रैकिंग नहीं चालू हुई। अनुमति देखें।"));}
    }
    private void stopTracking(){if(TrackingService.running)try{startService(new Intent(this,TrackingService.class).setAction(TrackingService.ACTION_STOP));}catch(Exception ignored){}}
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] res){super.onRequestPermissionsResult(req,p,res);
      if(req==PERM_LOCATION){Runnable r=afterPermission;afterPermission=null;if(TrackingService.allowed(this)&&r!=null)r.run();else toast(t("Location permission is required for live matching.","लाइव मैचिंग के लिए लोकेशन की अनुमति चाहिए।"));}
      if(req==PERM_NOTIF){if(Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)launchTracking();else toast(t("Allow notifications to keep location sharing visible and stoppable. Tracking was not started.","लोकेशन शेयर दिखाने और रोकने के लिए नोटिफिकेशन की अनुमति दें। ट्रैकिंग शुरू नहीं हुई।"));}
    }
    private void jobPage(){
        if(job==null){homePage();return;}
        final String id=job.optString("id"),st=job.optString("status");title(body,t("Your active job","आपका चालू काम"),status(st));
        LinearLayout info=card(body);text(info,vehicle(job.optString("vehicle"))+"  •  "+service(job.optString("issue")),21,INK,true);gap(info,4);
        text(info,job.optString("landmark")+" "+job.optString("direction"),14,MUTED,false);
        String d=job.optString("details");if(!d.isEmpty()&&!d.equals("null"))text(info,d,13,MUTED,false);
        String other=job.optString(role.equals("driver")?"mechanicName":"driverName");
        if(!other.isEmpty()&&!other.equals("null")){gap(info,8);text(info,t(role.equals("driver")?"Mechanic: ":"Driver: ",role.equals("driver")?"मैकेनिक: ":"ड्राइवर: ")+other,16,INK,true);}
        gap(info,8);text(info,t("Job #","काम #")+id.substring(Math.max(0,id.length()-8)),11,MUTED,true);
        String[] statusList={"requested","accepted","quote","approved","enroute","arrived","completed"};int step=Arrays.asList(statusList).indexOf(st);
        LinearLayout trackCard=card(body);for(int i=0;i<statusList.length;i++){LinearLayout r=row();TextView n=txt(i<=step?"✓":"○",18,i<=step?GREEN:MUTED,true);n.setGravity(Gravity.CENTER);r.addView(n,new LinearLayout.LayoutParams(dp(36),dp(30)));TextView x=txt(status(statusList[i]),14,i==step?INK:MUTED,i==step);r.addView(x,new LinearLayout.LayoutParams(0,-2,1));add(trackCard,r,-2);}
        JSONObject q=job.optJSONObject("quote");if(q!=null){LinearLayout c=card(body);text(c,t("Expense estimate","खर्च अनुमान"),15,MUTED,true);text(c,rupees(q.optInt("total",q.optInt("visit")+q.optInt("labour")+q.optInt("parts"))),31,INK,true);text(c,t("Visit ","आना ")+rupees(q.optInt("visit"))+"   "+t("Labour ","मजदूरी ")+rupees(q.optInt("labour"))+"   "+t("Parts ","पार्ट्स ")+rupees(q.optInt("parts")),13,MUTED,false);if(role.equals("driver")&&st.equals("quote"))primary(c,t("Approve estimate","खर्च मंजूर करें"),()->confirm(t("Approve test estimate","टेस्ट खर्च मंजूर करें"),t("This records your approval only. No payment is collected.","यह मंजूरी रिकॉर्ड करता है। पैसा नहीं कटेगा।"),()->jobAction("approve",null)));}
        if(role.equals("mechanic")&&Arrays.asList("accepted","quote","approved").contains(st)){
            LinearLayout c=card(body);text(c,t("Send / update estimate","खर्च भेजें / बदलें"),19,INK,true);
            label(c,t("Visit charge","आने का शुल्क"));EditText visit=edit(c,"₹",Integer.toString(q==null?prefs.getInt("visit_default",500):q.optInt("visit")),InputType.TYPE_CLASS_NUMBER,6);
            label(c,t("Labour charge","मजदूरी"));EditText labour=edit(c,"₹",Integer.toString(q==null?prefs.getInt("labour_default",400):q.optInt("labour")),InputType.TYPE_CLASS_NUMBER,6);
            label(c,t("Parts charge","पार्ट्स का खर्च"));EditText parts=edit(c,"₹",Integer.toString(q==null?0:q.optInt("parts")),InputType.TYPE_CLASS_NUMBER,6);
            primary(c,t("Send estimate","खर्च भेजें"),()->{try{int v=Integer.parseInt(value(visit)),l=Integer.parseInt(value(labour)),p=Integer.parseInt(value(parts));if(v<0||l<0||p<0||v>100000||l>100000||p>100000)throw new Exception();prefs.edit().putInt("visit_default",v).putInt("labour_default",l).apply();jobAction("quote",Api.json("visit",v,"labour",l,"parts",p));}catch(Exception e){toast(t("Enter valid charges from ₹0 to ₹100,000.","₹0 से ₹100,000 तक सही शुल्क डालें।"));}});
        }
        if(role.equals("mechanic")&&st.equals("approved"))primary(body,t("Start journey","सफर शुरू करें"),()->jobAction("enroute",null));
        if(role.equals("mechanic")&&st.equals("enroute"))primary(body,t("I have arrived","मैं पहुँच गया"),()->jobAction("arrive",null));
        if(st.equals("arrived")){LinearLayout c=card(body);if(role.equals("driver")){
            text(c,t("Completion PIN","काम पूरा करने का PIN"),15,MUTED,true);TextView pin=txt(job.optString("completionPin","—"),37,INK,true);pin.setGravity(Gravity.CENTER);add(c,pin,-2);text(c,t("Give the PIN only after the repair is complete.","काम पूरा होने पर ही PIN दें।"),13,MUTED,false);
        }else{label(c,t("Driver completion PIN","ड्राइवर का PIN"));EditText pin=edit(c,"0000","",InputType.TYPE_CLASS_NUMBER,4);
            primary(c,t("Complete repair","काम पूरा करें"),()->{if(!value(pin).matches("[0-9]{4}")){toast(t("Enter four digits.","चार अंक डालें।"));return;}jobAction("complete",Api.json("pin",value(pin)));});
        }}
        LinearLayout mapCard=card(body);text(mapCard,t("Live navigation","लाइव ट्रैकिंग"),20,INK,true);
        trackingLabel=txt(TrackingService.running&&"job".equals(TrackingService.mode)?TrackingService.state:t("Location sharing is off","लोकेशन शेयर बंद है"),13,GREEN,true);add(mapCard,trackingLabel,-2);
        boolean sharing=TrackingService.running&&"job".equals(TrackingService.mode)&&id.equals(TrackingService.jobId);
        if(sharing)secondary(mapCard,t("Stop GPS sharing","GPS शेयर बंद करें"),()->{stopTracking();main.postDelayed(this::render,500);});
        else primary(mapCard,t("Share live GPS","लाइव GPS शेयर करें"),()->confirm(t("Share live location","लाइव लोकेशन शेयर"),t("Your exact location is visible only to the accepted participant, and sharing continues while the notification is active. You can stop at any time.","सटीक लोकेशन सिर्फ स्वीकार किए गए दूसरे व्यक्ति को दिखेगी। नोटिफिकेशन चालू रहने तक शेयर होगा। कभी भी रोक सकते हैं।"),()->beginTracking("job",id)));
        if(!id.equals(mapJob)){if(nativeMap!=null){nativeMap.clearRoute();nativeMap.setMapEnabled(false);}mapJob=id;mapEnabled=false;routeConsent=false;lastRoutePoints=null;lastRouteRequest=0;}
        if(nativeMap==null)nativeMap=new NativeMap(this);
        if(nativeMap.getParent() instanceof android.view.ViewGroup)((android.view.ViewGroup)nativeMap.getParent()).removeView(nativeMap);
        nativeMap.setMapEnabled(mapEnabled);nativeMap.setLocations(job.optJSONObject("driverLocation"),job.optJSONObject("mechanicLocation"));add(mapCard,nativeMap,300);
        mapStatus=txt("",12,MUTED,false);add(mapCard,mapStatus,-2);
        nativeMap.setStatusListener(text->main.post(()->{if(mapStatus!=null)mapStatus.setText(text);}));
        mapStatus.setText(nativeMap.getMapStatus());
        secondary(mapCard,t("Read route instructions","रूट निर्देश पढ़ें"),()->{String directions=nativeMap.getRouteInstructions();if(directions==null||directions.trim().isEmpty())toast(t("Choose a route preview first.","पहले रूट प्रीव्यू चुनें।"));else new AlertDialog.Builder(this).setTitle(t("Test route directions","टेस्ट रूट निर्देश")).setMessage(directions).setPositiveButton(t("Close","बंद"),null).show();});
        secondary(mapCard,mapEnabled?t("Hide map tiles","नक्शा छुपाएँ"):t("Show live map","लाइव नक्शा दिखाएँ"),()->{
            if(mapEnabled){mapEnabled=false;routeConsent=false;nativeMap.clearRoute();nativeMap.setMapEnabled(false);render();}
            else confirm(t("Show map tiles","नक्शा दिखाएँ"),t("Map tiles are fetched from OpenStreetMap, which may receive the approximate map area. Exact job pins are drawn in this app.","OpenStreetMap से नक्शे की टाइल आएगी, जिससे अनुमानित क्षेत्र पता चल सकता है। सटीक पिन ऐप में बनेगा।"),()->{mapEnabled=true;render();});
        });
        if(mapEnabled&&job.optJSONObject("driverLocation")!=null&&job.optJSONObject("mechanicLocation")!=null)
          secondary(mapCard,routeConsent?t("Stop test route updates","टेस्ट रूट अपडेट रोकें"):t("Enable test navigation","टेस्ट नेविगेशन चालू"),()->{
            if(routeConsent){routeConsent=false;lastRoutePoints=null;nativeMap.clearRoute();render();return;}
            confirm(t("Continuous test route preview","टेस्ट रूट प्रीव्यू"),t("While this screen is open, both current coordinates are sent to the public OSRM demo router when the route needs refreshing, no more than once per 30 seconds. The service may log requests. This car-route preview is not truck-safe navigation or guaranteed availability. Do not use for an actual breakdown.","यह स्क्रीन खुली रहने पर रूट बदलने के लिए दोनों लोकेशन OSRM डेमो सर्वर को जाएंगी, 30 सेकंड से जल्दी नहीं। सेवा अनुरोध लॉग कर सकती है। यह कार रूट प्रीव्यू है, ट्रक-सुरक्षित नेविगेशन या सेवा की गारंटी नहीं। असली ब्रेकडाउन में उपयोग न करें।"),()->{routeConsent=true;lastRouteRequest=0;lastRoutePoints=null;render();maybeRefreshRoute();});
          });
        text(mapCard,t("Location updates expire after 45 seconds without a fresh report. Test routes are not truck-restriction aware.","45 सेकंड में नया अपडेट नहीं तो पुरानी लोकेशन हटती है। टेस्ट रूट में ट्रक प्रतिबंधों की जाँच नहीं होती।"),12,MUTED,false);
        serverStatus=txt(lastServerSync>0?t("Last server update: ","आखिरी अपडेट: ")+new java.text.SimpleDateFormat("HH:mm:ss",Locale.getDefault()).format(new Date(lastServerSync)):"",12,MUTED,false);add(mapCard,serverStatus,-2);
        secondary(body,t("Refresh job","काम अपडेट करें"),()->sync(true));
        if(role.equals("driver"))action(body,t("Cancel test request","टेस्ट रिक्वेस्ट रद्द करें"),0xffffe4e6,RED,()->confirm(t("Cancel test job?","टेस्ट काम रद्द करें?"),t("Cancelling ends location sharing for this job.","रद्द करने से इस काम की लोकेशन शेयर बंद हो जाएगी।"),()->jobAction("cancel",null)));
        text(body,t("Native test pilot • no guaranteed dispatch or payment.","नेटिव टेस्ट पायलट • असली सेवा या भुगतान की गारंटी नहीं।"),12,MUTED,false);
    }
    private boolean freshPoint(JSONObject p){return p!=null&&Double.isFinite(p.optDouble("lat",Double.NaN))&&Double.isFinite(p.optDouble("lon",Double.NaN))&&p.optLong("at",0)>0&&System.currentTimeMillis()-p.optLong("at")<Config.LOCATION_TTL_MS;}
    private void maybeRefreshRoute(){
        if(!visible||!routeConsent||!mapEnabled||nativeMap==null||job==null||Api.terminal(job)||!tab.equals("home")||!screen.equals("home"))return;
        JSONObject a=job.optJSONObject("driverLocation"),b=job.optJSONObject("mechanicLocation");if(!freshPoint(a)||!freshPoint(b))return;
        long now=SystemClock.elapsedRealtime();if(lastRouteRequest>0&&now-lastRouteRequest<30000)return;
        double[] p={a.optDouble("lat"),a.optDouble("lon"),b.optDouble("lat"),b.optDouble("lon")};
        boolean moved=lastRoutePoints==null;
        if(!moved){float[] dist=new float[1];Location.distanceBetween(lastRoutePoints[0],lastRoutePoints[1],p[0],p[1],dist);moved=dist[0]>=100;Location.distanceBetween(lastRoutePoints[2],lastRoutePoints[3],p[2],p[3],dist);moved|=dist[0]>=100;}
        if(!moved&&now-lastRouteRequest<120000)return;
        lastRouteRequest=now;lastRoutePoints=p;nativeMap.requestRoute(role.equals("mechanic"));
    }
    private void updateLiveMap(){if(nativeMap!=null&&job!=null&&job.optString("id").equals(mapJob)){nativeMap.setLocations(job.optJSONObject("driverLocation"),job.optJSONObject("mechanicLocation"));if(mapStatus!=null)mapStatus.setText(nativeMap.getMapStatus());maybeRefreshRoute();}updateStatusLabel();}
    private void jobAction(String action,JSONObject extra){
        if(job==null)return;final String id=job.optString("id");final JSONObject b=Api.json("action",action,"revision",job.optInt("revision"));
        if(extra!=null){Iterator<String> keys=extra.keys();while(keys.hasNext()){String k=keys.next();try{b.put(k,extra.get(k));}catch(Exception ignored){}}}
        request(()->Api.post("/api/v1/jobs/"+id+"/action",b,token),r->{job=Api.obj(r,"job");if(job==null||Api.terminal(job)){stopTracking();if(nativeMap!=null)nativeMap.release();nativeMap=null;mapEnabled=false;routeConsent=false;tab="history";screen="home";render();loadHistory();}else render();});
    }
    private void loadGarage(){
        if(user==null||garageLoaded)return;garageLoaded=true;
        try{garage=new JSONArray(prefs.getString("garage_"+user.optString("id",""),"[]"));}catch(Exception e){garage=new JSONArray();}
    }
    private void saveGarage(){if(user!=null)prefs.edit().putString("garage_"+user.optString("id",""),garage.toString()).apply();}
    private void garagePage(){
        title(body,t("My vehicles","मेरी गाड़ियाँ"),t("Keep your vehicle details ready.","अपनी गाड़ी की जानकारी तैयार रखें।"));
        primary(body,t("Add vehicle","गाड़ी जोड़ें"),()->{screen="garage_add";render();});
        if(garage.length()==0){LinearLayout c=card(body);text(c,t("No vehicles saved","गाड़ी नहीं सहेजी"),20,INK,true);text(c,t("You can request help without saving a vehicle.","बिना गाड़ी सहेजे भी मदद माँग सकते हैं।"),14,MUTED,false);}
        for(int i=0;i<garage.length();i++){final int idx=i;JSONObject g=garage.optJSONObject(i);if(g==null)continue;LinearLayout c=card(body);text(c,g.optString("model",vehicle(g.optString("type"))),20,INK,true);text(c,vehicle(g.optString("type")),13,MUTED,false);
          primary(c,t("Request help","मदद लें"),()->{tab="home";screen="request";requestLocation=null;render();vehicleSpin.setSelection(Math.max(0,Arrays.asList(VEH).indexOf(g.optString("type"))));});
          secondary(c,t("Remove from garage","गाड़ी हटाएँ"),()->confirm(t("Remove vehicle?","गाड़ी हटाएँ?"),t("Only your saved local vehicle record will be removed.","सिर्फ सहेजी हुई गाड़ी का रिकॉर्ड हटेगा।"),()->{garage.remove(idx);saveGarage();render();}));}
    }
    private void garageAdd(){title(body,t("Add vehicle","गाड़ी जोड़ें"),"");LinearLayout c=card(body);label(c,t("Vehicle type","गाड़ी का प्रकार"));Spinner v=spinner(c,lang.equals("hi")?VEH_HI:VEH_EN,0);label(c,t("Model / nickname (optional)","मॉडल / नाम (वैकल्पिक)"));EditText name=edit(c,t("Example: Tata truck","जैसे: टाटा ट्रक"),"",InputType.TYPE_CLASS_TEXT,60);
        primary(c,t("Save vehicle","गाड़ी सहेजें"),()->{String type=VEH[v.getSelectedItemPosition()],n=value(name);garage.put(Api.json("type",type,"model",n.isEmpty()?vehicle(type):n));saveGarage();screen="garage";render();});secondary(c,t("Back","वापस"),()->{screen="garage";render();});}
    private void historyPage(){
        title(body,role.equals("driver")?t("Service history","मदद का रिकॉर्ड"):t("Job history","काम का रिकॉर्ड"),t("Your account's previous and current test jobs.","आपके खाते के पुराने और चालू टेस्ट काम।"));
        if(history.length()==0){LinearLayout c=card(body);text(c,t("No job history yet","अभी कोई रिकॉर्ड नहीं"),20,INK,true);text(c,t("Completed and cancelled test jobs appear here.","पूरे और रद्द किए हुए टेस्ट काम यहाँ दिखेंगे।"),13,MUTED,false);}
        for(int i=0;i<history.length();i++){JSONObject j=history.optJSONObject(i);if(j==null)continue;LinearLayout c=card(body);text(c,vehicle(j.optString("vehicle"))+" • "+service(j.optString("issue")),18,INK,true);
          text(c,status(j.optString("status")),14,GREEN,true);JSONObject q=j.optJSONObject("quote");if(q!=null)text(c,t("Demo estimate ","टेस्ट खर्च ")+rupees(q.optInt("total",q.optInt("visit")+q.optInt("labour")+q.optInt("parts"))),15,INK,true);
          long when=j.optLong("createdAt",0);if(when>0)text(c,new java.text.SimpleDateFormat("dd MMM yyyy",Locale.getDefault()).format(new Date(when)),12,MUTED,false);
          if(!Api.terminal(j))secondary(c,t("View active job","चालू काम देखें"),()->{tab="home";screen="home";render();sync(true);});}
        secondary(body,t("Refresh history","रिकॉर्ड अपडेट"),this::loadHistory);
    }
    private void earningsPage(){
        title(body,t("Earnings overview","कमाई का ब्यौरा"),t("Test estimates only, no payouts or bank transfers.","सिर्फ टेस्ट खर्च, वास्तविक भुगतान नहीं।"));int total=0,count=0;for(int i=0;i<history.length();i++){JSONObject j=history.optJSONObject(i);if(j==null||!j.optString("status").equals("completed"))continue;count++;JSONObject q=j.optJSONObject("quote");if(q!=null)total+=q.optInt("total",q.optInt("visit")+q.optInt("labour")+q.optInt("parts"));}
        LinearLayout h=card(body);h.setBackground(bg(GREEN,22));text(h,t("Completed test estimates","पूरे टेस्ट कामों का अनुमान"),14,WHITE,true);text(h,rupees(total),39,WHITE,true);text(h,t("Actual payout ₹0 • ","असली भुगतान ₹0 • ")+count+" "+t("completed jobs","काम पूरे"),13,0xffd7f6e8,false);secondary(body,t("Job history","काम का रिकॉर्ड"),()->{tab="history";screen="home";loadHistory();render();});secondary(body,t("Default service charges","सेवा शुल्क"),()->{screen="services";tab="profile";render();});
    }
    private void profilePage(){
        title(body,t("My profile","मेरी प्रोफाइल"),t("Manage your account and preferences.","अपना खाता और पसंद संभालें।"));
        LinearLayout c=card(body);c.setBackground(bg(role.equals("driver")?NAVY:0xff164c40,22));String n=user==null?t("Signed in","लॉगिन है"):user.optString("name");
        TextView avatar=txt(n.isEmpty()?"R":n.substring(0,1).toUpperCase(Locale.ROOT),28,NAVY,true);avatar.setGravity(Gravity.CENTER);avatar.setBackground(bg(YELLOW,18));c.addView(avatar,new LinearLayout.LayoutParams(dp(62),dp(62)));gap(c,9);
        text(c,n,25,WHITE,true);text(c,user==null?t("Your saved session is active","लॉगिन सुरक्षित है"):"@"+user.optString("username"),14,0xffdce8f1,false);text(c,t("Account • native pilot","खाता • नेटिव पायलट"),11,0xffdce8f1,false);
        LinearLayout menu=card(body);menuItem(menu,t("Personal details","व्यक्तिगत जानकारी"),t("Edit your display name","अपना नाम बदलें"),()->{if(user==null){loadMe();return;}screen="profile_edit";render();});
        if(role.equals("driver"))menuItem(menu,t("My vehicles","मेरी गाड़ियाँ"),t("Garage and vehicle types","गाड़ी का रिकॉर्ड"),()->{tab="garage";screen="garage";render();});
        else menuItem(menu,t("Services & skills","सेवाएँ और कौशल"),t("Vehicle categories, repair services and charges","गाड़ी के प्रकार, सेवाएँ, शुल्क"),()->{if(user==null){loadMe();return;}screen="services";render();});
        menuItem(menu,t("Settings","सेटिंग्स"),t("Language and preferences","भाषा और पसंद"),()->{screen="settings";render();});
        menuItem(menu,t("Help & safety","मदद और सुरक्षा"),t("Location, privacy and test status","लोकेशन, गोपनीयता और टेस्ट"),()->{screen="help";render();});
        action(menu,t("Sign out","लॉग आउट"),0xffffe4e6,RED,this::logout);
    }
    private void menuItem(LinearLayout p,String name,String sub,Runnable action){LinearLayout r=row();r.setPadding(dp(0),dp(10),0,dp(10));LinearLayout col=column();text(col,name,16,INK,true);text(col,sub,12,MUTED,false);r.addView(col,new LinearLayout.LayoutParams(0,-2,1));r.addView(txt("›",25,MUTED,true));r.setClickable(true);r.setContentDescription(name);r.setOnClickListener(v->action.run());add(p,r,-2);View div=new View(this);div.setBackgroundColor(LINE);add(p,div,1);}
    private void profileEdit(){title(body,t("Edit profile","प्रोफाइल बदलें"),"");LinearLayout c=card(body);label(c,t("Name","नाम"));EditText n=edit(c,t("Your name","आपका नाम"),user==null?"":user.optString("name"),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS,60);
      primary(c,t("Save","सहेजें"),()->{String name=value(n);if(name.isEmpty()){toast(t("Enter your name.","अपना नाम डालें।"));return;}JSONObject b=Api.json("name",name,"vehicles",user.optJSONArray("vehicles")==null?new JSONArray():user.optJSONArray("vehicles"),"services",user.optJSONArray("services")==null?new JSONArray():user.optJSONArray("services"));request(()->Api.post("/api/v1/profile",b,token),r->{user=Api.obj(r,"user");screen="home";tab="profile";render();});});secondary(c,t("Back","वापस"),()->{screen="home";render();});}
    private Set<String> vals(JSONArray a){Set<String> s=new HashSet<>();if(a!=null)for(int i=0;i<a.length();i++)s.add(a.optString(i));return s;}
    private void servicesPage(){
        title(body,t("My services","मेरी सेवाएँ"),t("These declared capabilities determine which nearby requests you see.","आपकी चुनी हुई सेवाओं से सही रिक्वेस्ट दिखेंगी।"));
        LinearLayout c=card(body);Set<String> vehicles=vals(user==null?null:user.optJSONArray("vehicles")),skills=vals(user==null?null:user.optJSONArray("services"));CheckBox[] v=new CheckBox[VEH.length],s=new CheckBox[SVC.length];text(c,t("Vehicle types","गाड़ी के प्रकार"),17,INK,true);
        for(int i=0;i<v.length;i++)v[i]=check(c,vehicle(VEH[i]),vehicles.contains(VEH[i]));gap(c,10);text(c,t("Repair skills","मरम्मत के कौशल"),17,INK,true);
        for(int i=0;i<s.length;i++)s[i]=check(c,service(SVC[i]),skills.contains(SVC[i]));
        label(c,t("Default visit fee (₹)","आने का शुल्क (₹)"));EditText visit=edit(c,"500",Integer.toString(prefs.getInt("visit_default",500)),InputType.TYPE_CLASS_NUMBER,6);label(c,t("Default labour (₹)","मजदूरी (₹)"));EditText labour=edit(c,"400",Integer.toString(prefs.getInt("labour_default",400)),InputType.TYPE_CLASS_NUMBER,6);
        text(c,t("Skills are self-declared. Not a verified mechanic profile. These fees are starting estimates only.","कौशल खुद चुने गए हैं। सत्यापित प्रोफाइल नहीं। शुल्क सिर्फ शुरुआती अनुमान है।"),12,MUTED,false);
        primary(c,t("Save services","सेवाएँ सहेजें"),()->{JSONArray vs=new JSONArray(),ss=new JSONArray();for(int i=0;i<v.length;i++)if(v[i].isChecked())vs.put(VEH[i]);for(int i=0;i<s.length;i++)if(s[i].isChecked())ss.put(SVC[i]);if(vs.length()==0||ss.length()==0){toast(t("Choose at least one vehicle and one repair service.","एक गाड़ी और एक सेवा जरूर चुनें।"));return;}int x,y;try{x=Integer.parseInt(value(visit));y=Integer.parseInt(value(labour));if(x<0||y<0||x>100000||y>100000)throw new Exception();}catch(Exception e){toast(t("Check charges.","शुल्क सही करें।"));return;}final int vx=x,vy=y;JSONObject b=Api.json("name",user.optString("name"),"vehicles",vs,"services",ss);request(()->Api.post("/api/v1/profile",b,token),r->{user=Api.obj(r,"user");prefs.edit().putInt("visit_default",vx).putInt("labour_default",vy).apply();screen="home";tab="profile";render();});});secondary(c,t("Back","वापस"),()->{screen="home";tab="profile";render();});
    }
    private void settingsPage(){title(body,t("Settings","सेटिंग्स"),"");LinearLayout c=card(body);text(c,t("App language","ऐप की भाषा"),18,INK,true);primary(c,"हिंदी",()->{lang="hi";prefs.edit().putString("language",lang).apply();render();});secondary(c,"English",()->{lang="en";prefs.edit().putString("language",lang).apply();render();});secondary(c,t("Back","वापस"),()->{screen="home";tab="profile";render();});}
    private void helpPage(){title(body,t("Help & safety","मदद और सुरक्षा"),"");
      LinearLayout c=card(body);text(c,t("A pilot, not emergency dispatch","पायलट ऐप, असली आपातकालीन सेवा नहीं"),19,INK,true);
      text(c,t("Roadside emergency? Stop safely and contact local emergency services. No verified mechanic marketplace or guaranteed response is available.","असली इमरजेंसी में सुरक्षित जगह पर रुकें और आपातकालीन सेवा से संपर्क करें। सत्यापित मैकेनिक नेटवर्क या जवाब की गारंटी नहीं।"),14,MUTED,false);gap(c,12);
      text(c,t("Location and matching","लोकेशन और मैचिंग"),18,INK,true);text(c,t("Online eligible mechanics within 60 km see approximate distance. Only the accepted participant receives fresh exact GPS if you consent. You can stop anytime from the notification. GPS may stop if permissions or network fail.","60 किमी के अंदर ऑनलाइन सही मैकेनिक को अनुमानित दूरी दिखती है। सहमति पर केवल स्वीकार करने वाले को ताजा सटीक GPS दिखता है। नोटिफिकेशन से रोकें। अनुमति या नेटवर्क न होने पर GPS बंद हो सकता है।"),13,MUTED,false);gap(c,12);
      text(c,t("Route and privacy","रूट और गोपनीयता"),18,INK,true);text(c,t("Map tiles use OpenStreetMap. Optional car-route previews send the two coordinates to OSRM's public demo service and are not suitable for trucks. Account sessions are encrypted locally; sign-out revokes your session when online.","नक्शा OpenStreetMap से आता है। कार रूट प्रीव्यू में दोनों लोकेशन OSRM डेमो सेवा को जाती हैं और यह ट्रक के लिए सुरक्षित रूट नहीं। लॉगिन टोकन फोन में एन्क्रिप्टेड है; ऑनलाइन लॉगआउट से सेशन रद्द होगा।"),13,MUTED,false);secondary(c,t("Back","वापस"),()->{screen="home";tab="profile";render();});}
    private void logout(){confirm(t("Sign out?","लॉग आउट करें?"),t("This stops location sharing and revokes your login session.","यह लोकेशन शेयरिंग रोकेगा और सेशन रद्द करेगा।"),()->{stopTracking();final String k=token;request(()->Api.post("/api/v1/auth/logout",new JSONObject(),k),r->{store.clear();token=null;user=null;job=null;nearby=new JSONArray();history=new JSONArray();garage=new JSONArray();garageLoaded=false;gotInitial=false;screen="home";tab="home";render();});});}
    @Override public void onBackPressed(){if(token!=null&&(!tab.equals("home")||!screen.equals("home"))){tab="home";screen="home";render();}else super.onBackPressed();}
}
