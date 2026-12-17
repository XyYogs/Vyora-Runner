package id.vyora.runner;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

final class RemotePath {
    static String name(String name) {
        if(name==null||name.isEmpty()||name.length()>255||name.equals(".")||name.equals("..")||
           name.indexOf('/')>=0||name.indexOf('\\')>=0||name.codePoints().anyMatch(c->Character.isISOControl(c)))
            throw new IllegalArgumentException("Nama file tidak valid.");
        return name;
    }
    static String path(String path) {
        if(path==null||!path.startsWith("/")||path.length()>4096)throw new IllegalArgumentException("Path remote tidak valid.");
        if(!path.equals("/"))for(String part:path.substring(1).split("/",-1))name(part);
        return path;
    }
    static String child(String root,String name){return path((path(root).equals("/")?"":root)+"/"+name(name));}
    static String parent(String root){path(root);int i=root.lastIndexOf('/');return i<=0?"/":root.substring(0,i);}
    static String encode(String path){try{return URLEncoder.encode(path(path),"UTF-8");}catch(java.io.UnsupportedEncodingException impossible){throw new AssertionError(impossible);}}
    static String secureUrl(String raw,String scheme){
        URI u=URI.create(raw);
        if(!scheme.equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||
           u.getRawFragment()!=null||u.getPort()==0||u.getPort()>65535)throw new IllegalArgumentException("URL transfer tidak aman.");
        return raw;
    }
}
