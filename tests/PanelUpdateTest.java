package id.vyora.runner;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
public final class PanelUpdateTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void zip(File f,Map<String,String> contents)throws IOException{
        try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){for(var e:contents.entrySet()){z.putNextEntry(new ZipEntry(e.getKey()));z.write(e.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();}}
    }
    static void reject(Checked action)throws Exception{try{action.run();throw new AssertionError("Expected error");}catch(IOException ok){}}
    interface Checked{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("panel-update-test").toFile(),a=new File(dir,"source.zip"),b=new File(dir,"delta.zip"),backup=new File(dir,"backup.zip");
        zip(a,Map.of("index.js","index","package.json","{}","plugins/x.js","x","session/creds.json","secret","config.js","private","node_modules/a.js","old","legacy/database/a.js","private"));
        PanelUpdate.Source source=PanelUpdate.inspect(a);
        check(source.protectedCount==4);check(source.hashes.size()==3);
        PanelUpdate.zipChanges(source,List.of("plugins/x.js"),b);
        check(PanelUpdate.archiveHashes(b,Set.of("plugins/x.js")).get("plugins/x.js").equals(source.hashes.get("plugins/x.js")));
        zip(backup,Map.of("plugins/x.js","x","database/private.json","private"));
        reject(()->PanelUpdate.archiveHashes(backup,Set.of("plugins/x.js")));
        reject(()->PanelUpdate.archiveHashes(b,Set.of("plugins/x.js","index.js")));
        reject(()->PanelUpdate.zipChanges(source,List.of("config.js"),b));
        zip(a,Map.of("index.js","index","package.json","{}","plugins/../bad.js","x"));
        reject(()->PanelUpdate.inspect(a));
        zip(a,Map.of("index.js","index"));reject(()->PanelUpdate.inspect(a));
        System.out.println("PanelUpdateTest passed");
    }
}
