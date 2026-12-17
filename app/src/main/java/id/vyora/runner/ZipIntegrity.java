package id.vyora.runner;

import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** Bounded ZIP validation and prefix recovery; no Android/UI dependency. */
final class ZipIntegrity {
    static final int MAX_ENTRIES=50000;
    static final long MAX_BYTES=2L*1024*1024*1024;
    static final long MAX_ARCHIVE=MAX_BYTES+128L*1024*1024;
    interface Progress {void update(int entries,long bytes);}
    static final class Stats{
        final int entries;final long bytes;
        Stats(int entries,long bytes){this.entries=entries;this.bytes=bytes;}
    }
    static final class Recovery{
        int verified=0,recovered=0;long bytes=0;
        boolean damaged=false;String stoppedAt="";
    }
    static String cleanName(String name)throws IOException{
        if(name==null||name.isEmpty()||name.startsWith("/")||name.contains("\\")||name.indexOf(0)>=0||name.split("/").length>64)
            throw new IOException("Path ZIP tidak valid");
        ArrayList<String> parts=new ArrayList<>();
        for(String part:name.split("/")){
            if("..".equals(part))throw new IOException("Path ZIP di luar proyek");
            if(!part.isEmpty()&&!".".equals(part))parts.add(part);
        }
        if(parts.isEmpty()||parts.get(0).contains(":"))throw new IOException("Path ZIP tidak valid");
        return String.join("/",parts);
    }
    static Stats verify(File file,Progress progress)throws IOException{
        long bytes=0;int count=0;long last=0;Set<String> names=new HashSet<>();
        try(ZipFile zip=new ZipFile(file)){
            Enumeration<? extends ZipEntry> all=zip.entries();byte[] buffer=new byte[65536];
            while(all.hasMoreElements()){
                ZipEntry e=all.nextElement();if(++count>MAX_ENTRIES)throw new IOException("ZIP terlalu banyak entri");
                if(!names.add(cleanName(e.getName())))throw new IOException("Entri ZIP duplikat");
                CRC32 crc=new CRC32();long size=0;
                try(InputStream in=zip.getInputStream(e)){
                    int n;while((n=in.read(buffer))!=-1){
                        size+=n;bytes+=n;if(bytes>MAX_BYTES)throw new IOException("ZIP melebihi 2 GiB");
                        crc.update(buffer,0,n);
                        long now=System.nanoTime();if(progress!=null&&now-last>=250000000L){progress.update(count,bytes);last=now;}
                    }
                }
                if(e.getSize()!=size||e.getCrc()!=crc.getValue())throw new ZipException("Ukuran atau CRC ZIP berbeda: "+e.getName());
            }
        }
        if(count==0)throw new IOException("ZIP kosong");
        if(progress!=null)progress.update(count,bytes);
        return new Stats(count,bytes);
    }
    static byte[] copyDigest(InputStream in,OutputStream out,Progress progress)throws IOException{
        MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new IOException(e);}
        long size=0,last=0;byte[] b=new byte[65536];int n;
        while((n=in.read(b))!=-1){
            size+=n;if(size>MAX_ARCHIVE)throw new IOException("Arsip melebihi batas ukuran");
            digest.update(b,0,n);if(out!=null)out.write(b,0,n);
            long now=System.nanoTime();if(progress!=null&&now-last>=250000000L){progress.update(0,size);last=now;}
        }
        if(progress!=null)progress.update(0,size);
        return digest.digest();
    }
    static boolean dataPath(String name){
        return name.startsWith("session/")||name.startsWith("database/")||
            name.startsWith("legacy/library/database/")||name.startsWith("legacy/database/");
    }
    static File safe(File dir,String name)throws IOException{
        File f=new File(dir,name).getCanonicalFile();
        if(!f.getPath().startsWith(dir.getCanonicalPath()+File.separator))throw new IOException("Path di luar folder");
        return f;
    }
    /** Recover only fully read local entries of known data paths. On broken compressed
     * data, stop instead of guessing later ZIP headers. Never keep a partial file. */
    static Recovery recoverData(InputStream input,File stage,Progress progress)throws IOException{
        Recovery r=new Recovery();Set<String> names=new HashSet<>();long last=0;int count=0;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(input))){
            byte[] b=new byte[65536];
            for(;;){
                ZipEntry entry;
                try{entry=zip.getNextEntry();}
                catch(EOFException|ZipException e){r.damaged=true;r.stoppedAt="header ZIP";break;}
                if(entry==null)break;
                if(++count>MAX_ENTRIES)throw new IOException("ZIP terlalu banyak entri");
                String name=cleanName(entry.getName());
                if(!names.add(name))throw new IOException("Entri ZIP duplikat");
                File dest=null;
                if(!entry.isDirectory()&&dataPath(name)){
                    dest=safe(stage,name);
                    if(!dest.getParentFile().isDirectory()&&!dest.getParentFile().mkdirs())throw new IOException("Gagal menyiapkan data pulih");
                    if(dest.exists())throw new IOException("Entri data bentrok");
                }
                boolean complete=false;
                long size=0;CRC32 crc=new CRC32();
                try(OutputStream out=dest==null?null:new BufferedOutputStream(new FileOutputStream(dest))){
                    int n;while((n=zip.read(b))!=-1){
                        r.bytes+=n;size+=n;crc.update(b,0,n);
                        if(r.bytes>MAX_BYTES)throw new IOException("ZIP melebihi 2 GiB");
                        if(out!=null)out.write(b,0,n);
                        long now=System.nanoTime();if(progress!=null&&now-last>=250000000L){progress.update(count,r.bytes);last=now;}
                    }
                    zip.closeEntry();
                    if(entry.getSize()!=size||entry.getCrc()!=crc.getValue())throw new ZipException("CRC atau ukuran entri tidak lengkap");
                    complete=true;
                }catch(EOFException|ZipException e){r.damaged=true;r.stoppedAt=name;}
                finally{if(!complete&&dest!=null)Files.deleteIfExists(dest.toPath());}
                if(!complete)break;
                r.verified++;if(dest!=null)r.recovered++;
            }
        }
        if(progress!=null)progress.update(count,r.bytes);
        return r;
    }
}
