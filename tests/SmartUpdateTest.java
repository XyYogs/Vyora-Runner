package id.vyora.runner;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class SmartUpdateTest {
    static void check(boolean condition,String msg){if(!condition)throw new AssertionError(msg);}
    static void put(Path root,String rel,String content)throws IOException{Path p=root.resolve(rel);Files.createDirectories(p.getParent());Files.writeString(p,content);}
    static String get(Path root,String rel)throws IOException{return Files.readString(root.resolve(rel));}
    static void rejected(RunnableEx fn)throws Exception{try{fn.run();throw new AssertionError("Expected rejection");}catch(IOException expected){}}
    interface RunnableEx{void run() throws Exception;}
    public static void main(String[] args)throws Exception{
        Path temp=Files.createTempDirectory("vyora-update-test"),old=temp.resolve("old"),next=temp.resolve("new");
        for(Path p:List.of(old,next)){put(p,"package.json","{}");put(p,"index.js","old");}
        put(old,"plugins/a.js","a-old");put(next,"plugins/a.js","a-new");
        put(next,"plugins/b.js","b-new");
        put(old,"plugins/custom.js","custom");
        for(String name:List.of("session/creds.json","node_modules/example/index.js","database/db.json","legacy/database/VYORA MD/sewa.json","config.js","legacy/settings.js","legacy/lib/data/custom.js","plugins/session/keys.js")){
            put(old,name,"PRIVATE");put(next,name,"OVERWRITE");
        }
        SmartUpdate.Plan plan=SmartUpdate.plan(old.toFile(),next.toFile());
        check(plan.changes.size()==2,"only changed source");check(!plan.dependencies,"unchanged manifest");
        SmartUpdate.apply(plan);
        check(get(old,"plugins/a.js").equals("a-new"),"replace");
        check(get(old,"plugins/b.js").equals("b-new"),"add");
        check(get(old,"plugins/custom.js").equals("custom"),"no delete");
        for(String name:List.of("session/creds.json","node_modules/example/index.js","database/db.json","legacy/database/VYORA MD/sewa.json","config.js","legacy/settings.js","legacy/lib/data/custom.js","plugins/session/keys.js"))check(get(old,name).equals("PRIVATE"),name);
        check(!SmartUpdate.needsRecovery(old.toFile()),"complete");
        check(SmartUpdate.rollback(old.toFile()),"rollback");
        check(get(old,"plugins/a.js").equals("a-old"),"restore");
        check(!Files.exists(old.resolve("plugins/b.js")),"remove only newly created source");
        check(!SmartUpdate.rollback(old.toFile()),"no duplicate rollback");
        put(next,"package.json","{\"dependencies\":{\"a\":\"1\"}}");
        plan=SmartUpdate.plan(old.toFile(),next.toFile());check(plan.dependencies,"dependency change");
        SmartUpdate.Plan stale=plan;put(old,"plugins/a.js","locally changed");
        rejected(()->SmartUpdate.apply(stale));check(get(old,"plugins/a.js").equals("locally changed"),"stale preview rejected");
        put(old,"plugins/a.js","a-old");
        Files.createSymbolicLink(old.resolve("plugins/b.js"),temp.resolve("outside"));
        rejected(()->SmartUpdate.plan(old.toFile(),next.toFile()));
        Files.delete(old.resolve("plugins/b.js"));
        SmartUpdate.apply(SmartUpdate.plan(old.toFile(),next.toFile()));
        Path history=old.resolve(SmartUpdate.HISTORY),latest;
        try(var files=Files.list(history)){latest=files.filter(p->Files.exists(p.resolve("complete"))).max(Comparator.comparing(Path::getFileName)).orElseThrow();}
        Files.delete(latest.resolve("complete"));check(SmartUpdate.needsRecovery(old.toFile()),"interrupted marker");
        rejected(()->SmartUpdate.apply(SmartUpdate.plan(old.toFile(),next.toFile())));
        check(SmartUpdate.rollback(old.toFile()),"recover interrupted update");
        check(!SmartUpdate.needsRecovery(old.toFile()),"recovered");
        System.out.println("SmartUpdateTest passed");
    }
}
