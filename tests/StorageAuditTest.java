package id.vyora.runner;
import java.nio.file.*;
import java.io.*;
public class StorageAuditTest {
    static void check(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    static void put(Path root,String rel,int size)throws IOException{
        Path p=root.resolve(rel);Files.createDirectories(p.getParent());Files.write(p,new byte[size]);
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("storage-audit"),files=Files.createDirectories(root.resolve("files")),cache=Files.createDirectories(root.resolve("cache"));
        put(files,"projects/bot/index.js",100);
        put(files,"projects/bot/node_modules/lib/a.js",200);
        put(files,"projects/bot/database/db.json",300);
        put(files,"projects/bot/session/creds.json",400);
        put(files,"projects/bot/.vyora-smart-update/old.js",500);
        put(files,"projects/bot/tmp/media",600);
        put(files,"runtime/npm/bin/npm-cli.js",700);
        put(files,"other.json",800);
        put(cache,"npm/_cacache/content/a",900);
        put(cache,"npm/_logs/old.log",1000);
        put(cache,"vyora-import-protected.zip",1100);
        Files.createSymbolicLink(cache.resolve("npm/_cacache/protected"),files.resolve("projects/bot/database/db.json"));
        StorageAudit.Report report=StorageAudit.scan(files.toFile(),cache.toFile());
        long[] expected={100,200,300,400,500,600,700,800,3000};
        for(int i=0;i<expected.length;i++)check(report.bytes[i]==expected[i],"bucket "+i);
        check(report.npmBytes==1900&&!report.partial,"npm estimate");
        StorageAudit.CleanResult clean=StorageAudit.cleanNpm(cache.toFile());
        check(clean.bytes==1900&&clean.files==2&&clean.failed>0,"clean only known files");
        check(Files.exists(cache.resolve("vyora-import-protected.zip")),"archive untouched");
        check(Files.size(files.resolve("projects/bot/database/db.json"))==300,"db untouched");
        check(Files.size(files.resolve("projects/bot/session/creds.json"))==400,"session untouched");
        check(Files.size(files.resolve("projects/bot/node_modules/lib/a.js"))==200,"dependency untouched");
        Path other=Files.createDirectories(root.resolve("other-cache"));
        Files.createSymbolicLink(other.resolve("npm"),files);
        try{StorageAudit.cleanNpm(other.toFile());throw new AssertionError("symlink accepted");}catch(IOException expectedError){}
        check(StorageAudit.scan(files.toFile(),cache.toFile()).npmBytes==0,"reclaimed cache");
        System.out.println("Storage audit and safe cleanup checks passed");
    }
}
