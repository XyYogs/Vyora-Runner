package id.vyora.runner;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Read-only estimates of private files; explicit cleanup is limited to disposable npm cache. */
final class StorageAudit {
    static final String[] LABELS={"Source / aset proyek","Node modules","Database / data","Session / auth","Backup / rollback","Temp / log proyek","Runtime","File privat lainnya","Cache aplikasi"};
    static final int SOURCE=0, MODULES=1, DATA=2, SESSION=3, BACKUP=4, TEMP=5, RUNTIME=6, OTHER=7, CACHE=8;
    static final class Report {
        final long[] bytes=new long[LABELS.length];
        long npmBytes,files;
        boolean partial;
        long total(){long sum=0;for(long n:bytes)sum+=n;return sum;}
    }
    static int category(Path relative){
        int n=relative.getNameCount();
        if(n==0)return OTHER;
        String top=relative.getName(0).toString().toLowerCase(Locale.ROOT);
        if(top.equals("runtime"))return RUNTIME;
        if(!top.equals("projects")||n<3)return OTHER;
        // Paths under a project: protected groups take priority over source.
        String group=relative.getName(2).toString().toLowerCase(Locale.ROOT);
        if(group.startsWith(".vyora-smart-update")||group.equals("backup")||group.equals("backups"))return BACKUP;
        if(group.equals("session")||group.equals("sessions")||group.equals("auth")||group.equals("auth_info_baileys"))return SESSION;
        if(group.equals("database")||group.equals("data")||group.equals("db")||group.equals("db.json")||group.equals("database.json"))return DATA;
        if(group.equals("tmp")||group.equals("temp")||group.equals("cache")||group.equals("logs")||group.equals("log"))return TEMP;
        for(int i=2;i<n;i++){
            String part=relative.getName(i).toString().toLowerCase(Locale.ROOT);
            if(part.equals("node_modules"))return MODULES;
        }
        if(n>3&&group.equals("legacy")){
            String nested=relative.getName(3).toString().toLowerCase(Locale.ROOT);
            if(nested.equals("database")||nested.equals("data"))return DATA;
        }
        return SOURCE;
    }
    static boolean npmReclaimable(Path relative){
        return relative.getNameCount()>=3&&relative.getName(0).toString().equals("npm")
          &&(relative.getName(1).toString().equals("_cacache")||relative.getName(1).toString().equals("_logs"));
    }
    static Report scan(File files,File cache)throws IOException{
        Report out=new Report();long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
        walk(files.toPath(),false,out,deadline);walk(cache.toPath(),true,out,deadline);return out;
    }
    private static void walk(Path root,boolean cache,Report out,long deadline)throws IOException{
        if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS)){out.partial=true;return;}
        Files.walkFileTree(root,new SimpleFileVisitor<Path>(){
            boolean limit(){boolean hit=Thread.currentThread().isInterrupted()||System.nanoTime()>deadline||out.files>=250000;if(hit)out.partial=true;return hit;}
            @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes a){return limit()?FileVisitResult.TERMINATE:FileVisitResult.CONTINUE;}
            @Override public FileVisitResult visitFile(Path f,BasicFileAttributes a){
                if(limit())return FileVisitResult.TERMINATE;
                if(a.isRegularFile()){
                    Path rel=root.relativize(f);out.bytes[cache?CACHE:category(rel)]+=a.size();out.files++;
                    if(cache&&npmReclaimable(rel))out.npmBytes+=a.size();
                }
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path f,IOException e){out.partial=true;return limit()?FileVisitResult.TERMINATE:FileVisitResult.CONTINUE;}
        });
    }
    static final class CleanResult {long bytes,files,failed;}
    static CleanResult cleanNpm(File cache)throws IOException{
        Path root=cache.toPath();
        if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS))throw new IOException("Cache tidak valid");
        Path npm=root.resolve("npm");
        CleanResult out=new CleanResult();
        if(!Files.exists(npm,LinkOption.NOFOLLOW_LINKS))return out;
        if(!Files.isDirectory(npm,LinkOption.NOFOLLOW_LINKS))throw new IOException("Folder npm bukan direktori biasa");
        for(String name:new String[]{"_cacache","_logs"}){
            Path target=npm.resolve(name);
            if(!Files.exists(target,LinkOption.NOFOLLOW_LINKS))continue;
            if(!Files.isDirectory(target,LinkOption.NOFOLLOW_LINKS)){out.failed++;continue;}
            Files.walkFileTree(target,new SimpleFileVisitor<Path>(){
                @Override public FileVisitResult visitFile(Path f,BasicFileAttributes a){
                    if(a.isRegularFile()){
                        try{Files.delete(f);out.files++;out.bytes+=a.size();}catch(IOException e){out.failed++;}
                    }else out.failed++; // never touch links or special files
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path dir,IOException e){
                    if(e!=null)out.failed++;
                    try{Files.delete(dir);}catch(IOException ex){out.failed++;}
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path f,IOException e){out.failed++;return FileVisitResult.CONTINUE;}
            });
        }
        return out;
    }
}
