package id.vyora.runner;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

final class PanelRemote {
    static final int TEXT_LIMIT=1024*1024;
    static final long TRANSFER_LIMIT=128L*1024*1024;
    static final OkHttpClient HTTP=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(15,TimeUnit.SECONDS).readTimeout(60,TimeUnit.SECONDS)
        .writeTimeout(60,TimeUnit.SECONDS).pingInterval(30,TimeUnit.SECONDS).build();
    final PanelClient client;
    PanelRemote(PanelClient c){client=c;}
    static final class Entry {
        final String name;final boolean file,symlink,editable;final long size;
        Entry(JSONObject a)throws Exception{
            name=RemotePath.name(a.getString("name"));file=a.getBoolean("is_file");symlink=a.optBoolean("is_symlink");
            String mime=a.optString("mimetype","");
            editable=a.optBoolean("is_editable",false)||mime.startsWith("text/")||mime.contains("json")||mime.contains("javascript")||mime.contains("xml")||mime.contains("yaml")||name.matches("(?i).+\\.(js|cjs|mjs|ts|json|txt|md|env|ini|cfg|conf|yaml|yml|sh|py|log|properties)")||name.equals(".env");size=a.optLong("size",-1);
        }
        boolean archive(){String n=name.toLowerCase(Locale.ROOT);return file&&(n.endsWith(".zip")||n.endsWith(".tar")||n.endsWith(".tar.gz")||n.endsWith(".tgz")||n.endsWith(".tar.xz")||n.endsWith(".tar.bz2"));}
    }
    JSONObject json(String action,String query)throws Exception{
        return new JSONObject(new String(client.remote(action,"GET",query,null,null,4*TEXT_LIMIT),StandardCharsets.UTF_8));
    }
    private void body(String action,String method,JSONObject data)throws Exception{
        client.remote(action,method,null,data.toString().getBytes(StandardCharsets.UTF_8),"application/json",TEXT_LIMIT);
    }
    List<Entry> list(String root)throws Exception{
        JSONArray entries=json("/files/list","directory="+RemotePath.encode(root)).getJSONArray("data");
        if(entries.length()>2000)throw new PanelClient.SafeError("Folder terlalu besar.");
        ArrayList<Entry> out=new ArrayList<>();
        for(int i=0;i<entries.length();i++)out.add(new Entry(entries.getJSONObject(i).getJSONObject("attributes")));
        out.sort(Comparator.comparing((Entry e)->e.file).thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER));return out;
    }
    String read(String file)throws Exception{
        byte[] bytes=client.remote("/files/contents","GET","file="+RemotePath.encode(file),null,null,TEXT_LIMIT);
        String result=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        if(result.indexOf(0)>=0)throw new PanelClient.SafeError("File biner tidak bisa diedit.");
        return result;
    }
    void write(String file,String text)throws Exception{
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
        if(bytes.length>TEXT_LIMIT||text.indexOf(0)>=0)throw new PanelClient.SafeError("File teks melebihi batas.");
        client.remote("/files/write","POST","file="+RemotePath.encode(file),bytes,"text/plain; charset=utf-8",TEXT_LIMIT);
    }
    void rename(String root,String from,String to)throws Exception{
        RemotePath.name(from);RemotePath.name(to);RemotePath.path(root);
        for(Entry e:list(root))if(e.name.equals(to))throw new PanelClient.SafeError("Nama tujuan sudah ada.");
        body("/files/rename","PUT",new JSONObject().put("root",root).put("files",new JSONArray().put(new JSONObject().put("from",from).put("to",to))));
    }
    void delete(String root,String name)throws Exception{
        body("/files/delete","POST",new JSONObject().put("root",RemotePath.path(root)).put("files",new JSONArray().put(RemotePath.name(name))));
    }
    String compress(List<String> files)throws Exception{
        JSONArray paths=new JSONArray();
        for(String f:files){RemotePath.path("/"+f);paths.put(f);}
        byte[] result=client.remote("/files/compress","POST",null,new JSONObject().put("root","/").put("files",paths).toString().getBytes(StandardCharsets.UTF_8),"application/json",TEXT_LIMIT);
        Entry e=new Entry(new JSONObject(new String(result,StandardCharsets.UTF_8)).getJSONObject("attributes"));
        if(!e.file||e.symlink||!e.archive()||e.size<=0)throw new PanelClient.SafeError("Backup panel tidak valid.");
        return e.name;
    }
    void deletePaths(List<String> files)throws Exception{
        for(int start=0;start<files.size();start+=100){
            JSONArray paths=new JSONArray();
            for(String f:files.subList(start,Math.min(start+100,files.size()))){RemotePath.path("/"+f);paths.put(f);}
            body("/files/delete","POST",new JSONObject().put("root","/").put("files",paths));
        }
    }
    void unzip(String root,String name)throws Exception{
        body("/files/decompress","POST",new JSONObject().put("root",RemotePath.path(root)).put("file",RemotePath.name(name)));
    }
    JSONObject socket()throws Exception{return json("/websocket",null).getJSONObject("data");}
    void command(String command)throws Exception{
        if(command.isEmpty()||command.length()>4096||command.indexOf('\n')>=0||command.indexOf('\r')>=0||command.indexOf(0)>=0)throw new IllegalArgumentException("Command tidak valid.");
        body("/command","POST",new JSONObject().put("command",command));
    }
    String signed(String action,String query)throws Exception{
        return RemotePath.secureUrl(json(action,query).getJSONObject("attributes").getString("url"),"https");
    }
    static long copy(InputStream in,OutputStream out,long limit)throws IOException{
        byte[] buf=new byte[65536];long total=0;int n;
        while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted()||total+n>limit)throw new PanelClient.SafeError("Transfer dibatalkan atau terlalu besar.");out.write(buf,0,n);total+=n;}
        return total;
    }
    // The signed URL is short lived; never send the Client API bearer to Wings.
    void download(String path,File stage,long expected)throws Exception{
        if(expected>TRANSFER_LIMIT)throw new PanelClient.SafeError("File terlalu besar.");
        Request req=new Request.Builder().url(signed("/files/download","file="+RemotePath.encode(path))).build();
        try(Response res=HTTP.newCall(req).execute()){
            if(!res.isSuccessful()||res.body()==null)throw new PanelClient.HttpError(res.code());
            long total;try(InputStream in=res.body().byteStream();OutputStream out=new FileOutputStream(stage)){total=copy(in,out,TRANSFER_LIMIT);}
            if((expected>=0&&total!=expected)||(res.body().contentLength()>=0&&total!=res.body().contentLength()))throw new PanelClient.SafeError("Ukuran transfer tidak cocok.");
        }
    }
    void upload(String root,String name,File stage)throws Exception{
        RemotePath.name(name);RemotePath.path(root);
        if(stage.length()>TRANSFER_LIMIT)throw new PanelClient.SafeError("File terlalu besar.");
        HttpUrl url=HttpUrl.get(signed("/files/upload",null)).newBuilder().setQueryParameter("directory",root).build();
        RequestBody data=RequestBody.create(MediaType.parse("application/octet-stream"),stage);
        RequestBody multipart=new MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("files",name,data).build();
        try(Response res=HTTP.newCall(new Request.Builder().url(url).post(multipart).build()).execute()){
            if(!res.isSuccessful())throw new PanelClient.HttpError(res.code());
        }
    }
}
