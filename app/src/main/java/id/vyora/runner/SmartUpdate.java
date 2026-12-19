package id.vyora.runner;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Conservative in-place update. Only known source paths can be changed.
 * No deletion of old files. A durable undo journal precedes every write. */
final class SmartUpdate {
    static final String HISTORY=".vyora-smart-update";
    private static final long LIMIT=512L*1024*1024;
    private static final int MAX=15000;
    private SmartUpdate(){}
    static boolean allowed(String rel) {
        if(!rel.matches("[A-Za-z0-9_@. /+()-]+")||rel.startsWith("/")||rel.contains("//"))return false;
        String[] parts=rel.split("/");
        for(String segment:parts){
            String s=segment.toLowerCase(Locale.ROOT);
            if(s.startsWith(".")||s.equals("node_modules")||s.equals("database")||s.equals("data")||
                s.equals("sessions")||s.equals("session")||s.equals("auth")||s.equals("credentials")||
                s.equals("creds.json")||s.startsWith("config.")||s.startsWith("settings.")||s.equals("sewa.json")||
                s.equals("cache")||s.equals("tmp")||s.equals("storage"))return false;
        }
        if(Arrays.asList("index.js","handler.js","package.json","package-lock.json","legacy/manifest.json","legacy/package.json").contains(rel))return true;
        return (rel.startsWith("plugins/")||rel.startsWith("lib/")||rel.startsWith("legacy/plugins/")||
                rel.startsWith("legacy/lib/")||rel.startsWith("scripts/"))&&rel.matches(".*\\.(js|cjs|mjs)$");
    }
    static Path secure(Path root,String rel)throws IOException{
        Path p=root.toAbsolutePath().normalize();
        if(Files.isSymbolicLink(p))throw new IOException("Root symlink ditolak");
        for(String s:rel.split("/")){
            if(s.isEmpty()||s.equals(".")||s.equals("..")||s.contains("\\"))throw new IOException("Path tidak valid");
            p=p.resolve(s);
            if(Files.isSymbolicLink(p))throw new IOException("Symlink ditolak: "+rel);
        }
        return p;
    }
    private static String hash(Path p)throws IOException{
        if(!Files.exists(p,LinkOption.NOFOLLOW_LINKS))return "-";
        if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))throw new IOException("Bentrok file: "+p.getFileName());
        try(InputStream in=Files.newInputStream(p)){
            MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];int n;
            while((n=in.read(b))!=-1)digest.update(b,0,n);
            return Base64.getEncoder().encodeToString(digest.digest());
        }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
    static final class Change {
        final String rel,before,after;
        Change(String r,String b,String a){rel=r;before=b;after=a;}
    }
    static final class Plan {
        final Path project,source;
        final List<Change> changes;
        final int unchanged,protectedCount;
        final boolean dependencies;
        Plan(Path p,Path s,List<Change> c,int u,int k){
            project=p;source=s;changes=Collections.unmodifiableList(c);unchanged=u;protectedCount=k;
            dependencies=c.stream().anyMatch(x->x.rel.endsWith("package.json")||x.rel.equals("package-lock.json"));
        }
        String preview(){
            StringBuilder out=new StringBuilder(changes.size()+" file berubah • "+unchanged+" sama • "+protectedCount+" dilindungi/di luar daftar\n");
            out.append("Tidak menghapus file lama. Config, session, database dan node_modules tidak ditimpa.\n");
            if(dependencies)out.append("Manifest paket berubah. Cek dependency dan jalankan NPM Install sebelum Start.\n");
            for(int i=0;i<Math.min(30,changes.size());i++)out.append("\n").append(changes.get(i).before.equals("-")?"+ ":"~ ").append(changes.get(i).rel);
            if(changes.size()>30)out.append("\n… dan ").append(changes.size()-30).append(" file lain");
            return out.toString();
        }
    }
    static Plan plan(File project,File source)throws IOException{
        Path p=project.toPath().toAbsolutePath(),s=source.toPath().toAbsolutePath();
        if(!Files.isRegularFile(secure(p,"package.json"))||!Files.isRegularFile(secure(s,"package.json"))||
            !Files.isRegularFile(secure(s,"index.js")))throw new IOException("ZIP harus SC Node.js lengkap (package.json dan index.js)");
        List<Change> changes=new ArrayList<>();int[] counts={0,0};long[] bytes={0};
        try(java.util.stream.Stream<Path> stream=Files.walk(s)){
            Iterator<Path> it=stream.iterator();
            while(it.hasNext()){
                Path f=it.next();if(Files.isSymbolicLink(f))throw new IOException("Symlink dalam source");
                if(!Files.isRegularFile(f))continue;
                String rel=s.relativize(f).toString().replace(File.separatorChar,'/');
                if(!allowed(rel)){counts[1]++;continue;}
                String next=hash(f),old=hash(secure(p,rel));
                if(next.equals(old)){counts[0]++;continue;}
                bytes[0]+=Files.size(f);
                if(!old.equals("-"))bytes[0]+=Files.size(secure(p,rel));
                if(changes.size()>=MAX||bytes[0]>LIMIT)throw new IOException("Update terlalu besar");
                changes.add(new Change(rel,old,next));
            }
        }
        changes.sort(Comparator.comparing(x->x.rel));
        return new Plan(p,s,changes,counts[0],counts[1]);
    }
    private static void atomicCopy(Path source,Path dest)throws IOException{
        Files.createDirectories(dest.getParent());
        Path temp=Files.createTempFile(dest.getParent(),".vyora-write-",".tmp");
        try{
            Files.copy(source,temp,StandardCopyOption.REPLACE_EXISTING);
            try(FileOutputStream out=new FileOutputStream(temp.toFile(),true)){out.getFD().sync();}
            Files.move(temp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
    }
    private static void write(Path p,List<String> lines)throws IOException{
        try(FileOutputStream f=new FileOutputStream(p.toFile());Writer w=new OutputStreamWriter(f,StandardCharsets.UTF_8)){
            for(String line:lines){w.write(line);w.write("\n");}
            w.flush();f.getFD().sync();
        }
    }
    private static Path history(Path project)throws IOException{return secure(project,HISTORY);}
    private static List<Path> journals(Path project)throws IOException{
        Path home=history(project);List<Path> result=new ArrayList<>();
        if(!Files.exists(home))return result;
        try(DirectoryStream<Path> ds=Files.newDirectoryStream(home)){
            for(Path d:ds)if(!Files.isSymbolicLink(d)&&Files.isDirectory(d)&&Files.isRegularFile(d.resolve("pending"),LinkOption.NOFOLLOW_LINKS))result.add(d);
        }
        result.sort(Comparator.comparing(Path::getFileName).reversed());return result;
    }
    static boolean needsRecovery(File project)throws IOException{
        for(Path d:journals(project.toPath()))if(!Files.exists(d.resolve("complete"))&&!Files.exists(d.resolve("rolled-back")))return true;
        return false;
    }
    static synchronized void apply(Plan plan)throws IOException{
        if(needsRecovery(plan.project.toFile()))throw new IOException("Update sebelumnya belum selesai. Rollback dahulu.");
        if(plan.changes.isEmpty())return;
        long required=0;
        for(Change c:plan.changes){
            Path next=secure(plan.source,c.rel),old=secure(plan.project,c.rel);
            required+=Files.size(next);
            if(!c.before.equals("-"))required+=Files.size(old);
        }
        long free=plan.project.toFile().getUsableSpace();
        if(free>0&&free<required+16L*1024*1024)throw new IOException("Ruang tidak cukup untuk update dan cadangan rollback.");
        Path home=history(plan.project);Files.createDirectories(home);
        Path journal=Files.createDirectory(home.resolve(String.format(Locale.ROOT,"%019d-%s",System.currentTimeMillis(),UUID.randomUUID())));
        Path originals=Files.createDirectory(journal.resolve("original"));
        List<String> manifest=new ArrayList<>();
        for(Change change:plan.changes){
            Path old=secure(plan.project,change.rel),next=secure(plan.source,change.rel);
            if(!hash(old).equals(change.before)||!hash(next).equals(change.after))throw new IOException("File berubah sejak preview: "+change.rel);
            if(!change.before.equals("-")){
                Path backup=secure(originals,change.rel);atomicCopy(old,backup);
                if(!hash(backup).equals(change.before))throw new IOException("Backup tidak cocok");
            }
            manifest.add(change.before+"\t"+change.after+"\t"+change.rel);
        }
        write(journal.resolve("manifest"),manifest);
        write(journal.resolve("pending"),Collections.singletonList("1"));
        try{
            for(Change c:plan.changes){
                Path dest=secure(plan.project,c.rel);
                if(!hash(dest).equals(c.before))throw new IOException("File berubah saat update");
                atomicCopy(secure(plan.source,c.rel),dest);
                if(!hash(dest).equals(c.after))throw new IOException("Verifikasi update gagal");
            }
            write(journal.resolve("complete"),Collections.singletonList("1"));
        }catch(IOException e){
            try{rollbackJournal(plan.project,journal);}catch(IOException rollback){e.addSuppressed(rollback);throw new IOException("Update terhenti; gunakan Rollback sebelum Start",e);}
            throw new IOException("Update gagal; perubahan dikembalikan",e);
        }
    }
    static synchronized boolean rollback(File project)throws IOException{
        Path p=project.toPath();
        for(Path d:journals(p))if(!Files.exists(d.resolve("rolled-back"))){rollbackJournal(p,d);return true;}
        return false;
    }
    private static void rollbackJournal(Path project,Path journal)throws IOException{
        List<String> lines=Files.readAllLines(secure(journal,"manifest"),StandardCharsets.UTF_8);
        if(lines.size()>MAX)throw new IOException("Jurnal tidak valid");
        List<Change> changes=new ArrayList<>();
        for(String line:lines){
            String[] f=line.split("\\t",3);
            if(f.length!=3||!allowed(f[2]))throw new IOException("Jurnal tidak valid");
            Path dest=secure(project,f[2]);String now=hash(dest);
            if(!now.equals(f[0])&&!now.equals(f[1]))throw new IOException("File diubah setelah update: "+f[2]+". Tidak ditimpa.");
            if(!f[0].equals("-")&&!hash(secure(journal,"original/"+f[2])).equals(f[0]))throw new IOException("Backup tidak cocok");
            changes.add(new Change(f[2],f[0],f[1]));
        }
        // Pending marker must survive an interrupted rollback.
        Files.deleteIfExists(journal.resolve("complete"));
        for(Change c:changes){
            Path dest=secure(project,c.rel);
            if(c.before.equals("-"))Files.deleteIfExists(dest);
            else if(!hash(dest).equals(c.before))atomicCopy(secure(journal,"original/"+c.rel),dest);
        }
        write(journal.resolve("rolled-back"),Collections.singletonList("1"));
    }
}
