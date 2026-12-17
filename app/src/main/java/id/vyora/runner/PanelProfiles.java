package id.vyora.runner;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** Only endpoint metadata is persisted; deliberately never accepts or stores an API key. */
final class PanelProfiles {
    static final int MAX=30;
    private final SharedPreferences prefs;
    PanelProfiles(Context c){prefs=c.getSharedPreferences("panel_profiles_v1",Context.MODE_PRIVATE);}
    List<PanelProfile> list(){
        List<PanelProfile> profiles=new ArrayList<>();
        try{
            JSONArray stored=new JSONArray(prefs.getString("endpoints","[]"));
            for(int i=0;i<Math.min(stored.length(),MAX);i++){
                try{JSONObject p=stored.getJSONObject(i);profiles.add(new PanelProfile(p.getString("label"),new PanelEndpoint(p.getString("domain"),p.getString("server"))));}
                catch(Exception ignored){}
            }
        }catch(Exception ignored){}
        return profiles;
    }
    boolean write(List<PanelProfile> profiles){
        try{
            JSONArray all=new JSONArray();
            for(PanelProfile p:profiles)all.put(new JSONObject().put("label",p.label).put("domain",p.endpoint.origin).put("server",p.endpoint.server));
            return prefs.edit().putString("endpoints",all.toString()).commit();
        }catch(Exception e){return false;}
    }
    boolean save(PanelProfile next){
        List<PanelProfile> profiles=list();for(int i=0;i<profiles.size();i++)if(profiles.get(i).same(next)){profiles.set(i,next);return write(profiles);}
        if(profiles.size()>=MAX)throw new IllegalArgumentException("Maksimum "+MAX+" profil. Hapus profil lama terlebih dahulu.");
        profiles.add(next);return write(profiles);
    }
    boolean remove(PanelProfile selected){List<PanelProfile> profiles=list();profiles.removeIf(p->p.same(selected));return write(profiles);}
}
