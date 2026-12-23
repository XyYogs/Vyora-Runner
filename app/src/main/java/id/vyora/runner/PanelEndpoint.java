package id.vyora.runner;

import java.net.URI;
import java.util.Locale;

/** Input validation, isolated from Android for host tests. */
final class PanelEndpoint {
    final String origin, server;
    PanelEndpoint(String domain,String identifier){
        String raw=domain==null?"":domain.trim();
        if(raw.isEmpty()||raw.length()>253)throw new IllegalArgumentException("Masukkan domain panel HTTPS.");
        if(!raw.contains("://"))raw="https://"+raw;
        URI u;
        try{u=URI.create(raw);}catch(IllegalArgumentException e){throw new IllegalArgumentException("Domain panel tidak valid.");}
        if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||
            u.getRawQuery()!=null||u.getRawFragment()!=null||u.getPort()>65535||u.getPort()==0||
            !(u.getRawPath().isEmpty()||"/".equals(u.getRawPath())))
            throw new IllegalArgumentException("Gunakan domain HTTPS saja, tanpa /server, query, atau kredensial.");
        origin="https://"+u.getRawAuthority().toLowerCase(Locale.ROOT);
        server=identifier==null?"":identifier.trim().toLowerCase(Locale.ROOT);
        if(!server.matches("(?:[0-9a-f]{8}|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})"))
            throw new IllegalArgumentException("Server ID harus berupa identifier 8 karakter atau UUID.");
    }
    String url(String action){
        if(!action.equals("")&&!action.equals("/resources")&&!action.equals("/power"))throw new IllegalArgumentException("Endpoint tidak dikenal.");
        return origin+"/api/client/servers/"+server+action;
    }
    static String token(String raw){
        String token=raw==null?"":raw.trim();
        if(token.startsWith("ptla_"))throw new IllegalArgumentException("Gunakan Client API Key, bukan Application API Key.");
        if(token.length()<20||token.length()>256||!token.matches("[A-Za-z0-9_-]+"))
            throw new IllegalArgumentException("Client API Key tidak valid.");
        return token;
    }
    static String signal(String signal){
        if(!"start".equals(signal)&&!"stop".equals(signal)&&!"restart".equals(signal)&&!"kill".equals(signal))
            throw new IllegalArgumentException("Aksi panel tidak dikenal.");
        return signal;
    }
    static String explain(int status){
        if(status>=300&&status<400)return "Panel mengalihkan URL. Masukkan domain HTTPS langsung.";
        switch(status){
            case 401:return "Client API Key ditolak (401). Periksa key atau buat ulang.";
            case 403:return "Akses ditolak (403). Periksa izin server atau whitelist IP API.";
            case 404:return "Server atau endpoint tidak ditemukan (404). Periksa domain dan Server ID.";
            case 409:return "Server belum dapat menerima aksi (409).";
            case 422:return "Panel menolak data atau aksi (422).";
            case 429:return "Rate limit panel (429). Tunggu sebelum mencoba lagi.";
            case 502:case 503:case 504:return "Panel atau Wings sementara tidak tersedia ("+status+").";
            default:return "Panel mengembalikan HTTP "+status+".";
        }
    }
}
