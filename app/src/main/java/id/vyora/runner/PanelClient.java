package id.vyora.runner;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Direct HTTPS client; no redirect, no key in URL/log/storage, no trust bypass. */
final class PanelClient {
    static final class Details {
        final String name,id,uuid;
        final Set<String> permissions;
        final boolean owner,suspended,installing;
        Details(JSONObject root,PanelEndpoint endpoint)throws JSONException,IOException{
            if(!"server".equals(root.optString("object")))throw new IOException("Respons panel bukan objek server.");
            JSONObject a=root.getJSONObject("attributes");
            id=a.optString("identifier","");uuid=a.optString("uuid","");
            if(!endpoint.server.equalsIgnoreCase(id)&&!endpoint.server.equalsIgnoreCase(uuid))
                throw new IOException("Identifier pada respons tidak cocok.");
            name=a.optString("name","Server");
            JSONObject m=root.optJSONObject("meta");
            owner=a.optBoolean("server_owner",false)||(m!=null&&m.optBoolean("is_server_owner",false));
            suspended=a.optBoolean("is_suspended",false);
            installing=a.optBoolean("is_installing",false);
            Set<String> p=new HashSet<>();
            JSONArray all=m==null?null:m.optJSONArray("user_permissions");
            if(all!=null)for(int i=0;i<all.length();i++)p.add(all.optString(i));
            permissions=Collections.unmodifiableSet(p);
        }
        boolean has(String permission){return !suspended&&!installing&&(owner||permissions.contains("*")||permissions.contains(permission));}
        boolean allows(String signal){return has(PanelPowerPolicy.permission(signal));}
    }
    static final class Stats {
        final String state;final boolean suspended;final double cpu;final long memory,disk,uptime;
        Stats(JSONObject root)throws JSONException,IOException{
            if(!"stats".equals(root.optString("object")))throw new IOException("Respons resource panel tidak valid.");
            JSONObject a=root.getJSONObject("attributes"),r=a.getJSONObject("resources");
            String cur=a.optString("current_state","");
            state=Arrays.asList("running","starting","stopping","offline").contains(cur)?cur:"unknown";
            suspended=a.optBoolean("is_suspended",false);
            cpu=r.optDouble("cpu_absolute",Double.NaN);
            memory=r.optLong("memory_bytes",-1);disk=r.optLong("disk_bytes",-1);uptime=r.optLong("uptime",-1);
        }
    }
    final PanelEndpoint endpoint;
    // Session lifetime only. Closing/disconnecting drops this reference; no persistence.
    private volatile String key;
    PanelClient(PanelEndpoint endpoint,String key){this.endpoint=endpoint;this.key=PanelEndpoint.token(key);}
    void close(){key=null;}
    boolean active(){return key!=null;}
    // Only explicitly implemented client API actions may use the bearer token.
    byte[] remote(String action,String method,String query,byte[] body,String type,int limit)throws Exception{
        if(!Arrays.asList("/websocket","/files/list","/files/contents","/files/write","/files/rename","/files/delete","/files/decompress","/files/compress","/files/download","/files/upload","/command").contains(action))
            throw new IllegalArgumentException("Endpoint tidak dikenal.");
        String auth=key;if(auth==null)throw new IOException("Koneksi sudah diputus.");
        HttpsURLConnection c=(HttpsURLConnection)new URL(endpoint.origin+"/api/client/servers/"+endpoint.server+action+(query==null?"":"?"+query)).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(30000);c.setUseCaches(false);
        c.setRequestMethod(method);c.setRequestProperty("Authorization","Bearer "+auth);c.setRequestProperty("Accept","application/json");
        try{
            if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type",type);c.setFixedLengthStreamingMode(body.length);try(OutputStream out=c.getOutputStream()){out.write(body);}}
            int code=c.getResponseCode();
            if(code==204)return new byte[0];
            if(code!=200)throw new HttpError(code);
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new SafeError("Respons melebihi batas.");out.write(buf,0,n);}}
            return out.toByteArray();
        }finally{c.disconnect();}
    }
    Details details()throws Exception{return new Details(request("",null),endpoint);}
    Stats stats()throws Exception{return new Stats(request("/resources",null));}
    void power(String signal)throws Exception{request("/power","{\"signal\":\""+PanelEndpoint.signal(signal)+"\"}");}
    private JSONObject request(String path,String payload)throws Exception{
        String auth=key;if(auth==null)throw new IOException("Koneksi sudah diputus.");
        HttpsURLConnection c=(HttpsURLConnection)new URL(endpoint.url(path)).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(10000);c.setUseCaches(false);
        c.setRequestProperty("Authorization","Bearer "+auth);c.setRequestProperty("Accept","application/json");
        try{
            if(payload!=null){
                byte[] body=payload.getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
                c.setFixedLengthStreamingMode(body.length);
                try(OutputStream out=c.getOutputStream()){out.write(body);}
            }else c.setRequestMethod("GET");
            int code=c.getResponseCode();
            if(payload!=null){
                if(PanelPowerPolicy.accepted(code))return null;
                throw new HttpError(code);
            }
            if(code!=200)throw new HttpError(code);
            String type=c.getContentType();
            if(type==null||!type.toLowerCase(Locale.ROOT).contains("json"))throw new IOException("Panel tidak mengembalikan JSON API.");
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){
                if(data.size()+n>1024*1024)throw new IOException("Respons API terlalu besar.");data.write(buf,0,n);
            }}
            return new JSONObject(data.toString("UTF-8"));
        }finally{c.disconnect();}
    }
    static final class SafeError extends IOException{SafeError(String note){super(note);}}
    static final class HttpError extends IOException{
        final int status;HttpError(int status){super(PanelEndpoint.explain(status));this.status=status;}
    }
    static String friendly(Exception e){
        if(e instanceof HttpError||e instanceof SafeError)return e.getMessage();
        if(e instanceof javax.net.ssl.SSLException)return "Sertifikat HTTPS tidak valid atau koneksi TLS gagal.";
        if(e instanceof java.net.SocketTimeoutException)return "Panel tidak merespons tepat waktu.";
        if(e instanceof java.net.UnknownHostException)return "Domain panel tidak ditemukan.";
        if(e instanceof JSONException)return "Format respons API tidak sesuai Pterodactyl.";
        return "Koneksi panel gagal. Periksa internet, domain, dan akses server.";
    }
}
