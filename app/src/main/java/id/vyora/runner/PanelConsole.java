package id.vyora.runner;

import java.util.concurrent.*;
import okhttp3.*;
import org.json.*;

/** WSS session uses an ephemeral Wings token, not a panel bearer. No disk logging. */
final class PanelConsole implements AutoCloseable {
    private final PanelRemote remote;
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private volatile WebSocket socket;
    private volatile boolean closed,authenticated,refreshing,historyRequested;
    private volatile String state="Menghubungkan…";
    private String url;
    private final StringBuilder logs=new StringBuilder();
    PanelConsole(PanelRemote remote){this.remote=remote;}
    synchronized String snapshot(){return logs.toString();}
    synchronized void clear(){logs.setLength(0);}
    synchronized void append(String value){
        if(closed)return;
        // Remove ANSI escape/control sequences; preserve line breaks for mobile display.
        String clean=value.substring(0,Math.min(value.length(),16000)).replaceAll("\\u001b\\[[0-?]*[ -/]*[@-~]","").replaceAll("[\\p{Cntrl}&&[^\\n\\t]]","");
        logs.append(clean).append('\n');if(logs.length()>80000)logs.delete(0,logs.length()-80000);
    }
    boolean ready(){return !closed&&authenticated&&remote.client.active();}
    String state(){return state;}
    void open(){
        executor.execute(()->{
            try{
                JSONObject d=remote.socket();String token=d.getString("token");
                url=RemotePath.secureUrl(d.getString("socket"),"wss");
                if(token.isEmpty()||token.length()>16384)throw new IllegalArgumentException();
                Request request=new Request.Builder().url(url).header("Origin",remote.client.endpoint.origin).build();
                synchronized(this){if(closed)return;socket=PanelRemote.HTTP.newWebSocket(request,new WebSocketListener(){
                    @Override public void onOpen(WebSocket ws,Response response){if(closed){ws.cancel();return;}state="Autentikasi…";send(ws,"auth",token);}
                    @Override public void onMessage(WebSocket ws,String text){
                        if(closed)return;
                        try{
                            JSONObject event=new JSONObject(text);String kind=event.optString("event");JSONArray args=event.optJSONArray("args");
                            switch(kind){
                                case "auth success":
                                    authenticated=true;state="Terhubung · Live";
                                    if(!historyRequested){historyRequested=true;send(ws,"send logs",JSONObject.NULL);}
                                    break;
                                case "console output":case "install output":
                                    if(authenticated&&args!=null)for(int i=0;i<Math.min(args.length(),100);i++)append(args.optString(i));break;
                                case "status":if(authenticated&&args!=null)append("[Server] "+args.optString(0));break;
                                case "token expiring":case "token expired":
                                    authenticated=false;state="Memperbarui token…";refresh(ws);break;
                                case "jwt error":case "daemon error":case "daemon message":
                                    append("[Wings] Server melaporkan peringatan; periksa status panel.");break;
                            }
                        }catch(Exception ignored){append("[Runner] Format event tidak dikenali.");}
                    }
                    @Override public void onClosed(WebSocket ws,int code,String reason){authenticated=false;if(!closed)state="Console terputus ("+code+"). Buka ulang.";}
                    @Override public void onClosing(WebSocket ws,int code,String reason){authenticated=false;ws.close(code,null);}
                    @Override public void onFailure(WebSocket ws,Throwable t,Response response){authenticated=false;if(!closed)state="Koneksi console gagal. Periksa WSS/TLS dan izin API.";}
                });}
            }catch(Exception e){if(!closed)state="Console gagal. "+PanelClient.friendly(e);}
        });
    }
    private void send(WebSocket ws,String event,Object value){
        try{if(!closed&&!ws.send(new JSONObject().put("event",event).put("args",new JSONArray().put(value)).toString())){authenticated=false;state="Sambungan console ditutup.";}}
        catch(Exception ignored){authenticated=false;state="Event console gagal dikirim.";}
    }
    private synchronized void refresh(WebSocket ws){
        if(closed||refreshing)return;refreshing=true;
        executor.execute(()->{
            try{JSONObject d=remote.socket();String next=RemotePath.secureUrl(d.getString("socket"),"wss");
                String token=d.getString("token");if(!next.equals(url)||token.isEmpty()||token.length()>16384)throw new IllegalArgumentException();
                if(!closed)send(ws,"auth",token);
            }catch(Exception e){authenticated=false;state="Refresh token gagal. Buka ulang console.";ws.cancel();}
            finally{refreshing=false;}
        });
    }
    @Override public synchronized void close(){closed=true;authenticated=false;state="Ditutup";if(socket!=null)socket.cancel();executor.shutdownNow();logs.setLength(0);}
}
