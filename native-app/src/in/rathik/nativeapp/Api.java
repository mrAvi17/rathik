package in.rathik.nativeapp;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

/** Native HTTPS JSON API, with no web session/cookies or token forwarding. */
final class Api {
    static final class Failure extends Exception {
        final int status;
        Failure(int s,String m){super(m);status=s;}
    }
    static JSONObject json(Object... pairs){
        JSONObject o=new JSONObject();
        try{for(int i=0;i<pairs.length;i+=2)o.put((String)pairs[i],pairs[i+1]);}catch(Exception e){throw new IllegalArgumentException(e);}
        return o;
    }
    static JSONObject get(String path,String token)throws Exception{return call("GET",path,null,token);}
    static JSONObject post(String path,JSONObject body,String token)throws Exception{return call("POST",path,body,token);}
    static JSONObject call(String method,String path,JSONObject body,String token)throws Exception {
        if(!path.startsWith("/api/v1/")||path.contains("..")||path.contains("?")||path.contains("#"))throw new IllegalArgumentException("Invalid API path");
        if(Config.API_ORIGIN.endsWith(".invalid"))throw new Failure(0,"Backend is not configured");
        HttpsURLConnection cn=(HttpsURLConnection)new URL(Config.API_ORIGIN+path).openConnection();
        try{
            cn.setRequestMethod(method);cn.setConnectTimeout(10000);cn.setReadTimeout(10000);cn.setInstanceFollowRedirects(false);
            cn.setRequestProperty("Accept","application/json");cn.setRequestProperty("User-Agent",Config.UA);cn.setUseCaches(false);
            if(token!=null)cn.setRequestProperty("Authorization","Bearer "+token);
            if(body!=null){cn.setDoOutput(true);cn.setRequestProperty("Content-Type","application/json; charset=utf-8");
              byte[] b=body.toString().getBytes(StandardCharsets.UTF_8);cn.setFixedLengthStreamingMode(b.length);
              try(java.io.OutputStream out=cn.getOutputStream()){out.write(b);}}
            int status=cn.getResponseCode();
            InputStream in=status>=200&&status<300?cn.getInputStream():cn.getErrorStream();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(in!=null)try(InputStream src=in){byte[] b=new byte[4096];int n,total=0;while((n=src.read(b))!=-1){total+=n;if(total>500000)throw new Failure(0,"Response too large");out.write(b,0,n);}}
            JSONObject data;try{data=new JSONObject(out.toString("UTF-8"));}catch(Exception e){throw new Failure(status,"Server temporarily unavailable");}
            if(status<200||status>=300){String err=data.optString("error","Request failed");
              if(err.length()>160)err=err.substring(0,160);throw new Failure(status,err);}
            return data;
        }finally{cn.disconnect();}
    }
    static JSONObject obj(JSONObject value,String key){return value==null?null:value.optJSONObject(key);}
    static boolean terminal(JSONObject job){String s=job==null?"":job.optString("status");return "completed".equals(s)||"cancelled".equals(s)||"expired".equals(s);}
    static String safeError(Exception e){return e instanceof Failure?e.getMessage():"Network unavailable. Check connection and retry.";}
}
