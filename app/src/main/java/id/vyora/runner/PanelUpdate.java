package id.vyora.runner;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Offline-only source update; no whole-project overwrite or remote shell commands. */
final class PanelUpdate {
    static final long LIMIT=256L*1024*1024;
    static final int MAX=15000;
    interface Progress {void show(String message);}
    static final class Source {
        final File zip; final SortedMap<String,String> hashes; final int protectedCount;
        Source(File f,SortedMap<String,String> h,int p){zip=f;hashes=h;protectedCount=p;}
    }
    static String safe(String s)throws IOException {
        if(s.startsWith("/")||s.contains("\\")||s.length()>4095)throw new IOException("Path ZIP tidak aman.");
        for(String part:s.split("/",-1))if(part.isEmpty()||part.equals(".")||part.equals("..")||part.chars().anyMatch(Character::isISOControl))throw new IOException("Path ZIP tidak aman.");
        return s;
    }
    static MessageDigest digest(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    static String hex(byte[] b){StringBuilder out=new StringBuilder();for(byte x:b)out.append(String.format(Locale.ROOT,"%02x",x&255));return out.toString();}
    static String hash(InputStream in,long[] total,long limit)throws IOException{
        MessageDigest d=digest();byte[] b=new byte[65536];int n;
        while((n=in.read(b))!=-1){total[0]+=n;if(total[0]>limit||Thread.currentThread().isInterrupted())throw new IOException("Batas update terlampaui.");d.update(b,0,n);}
        return hex(d.digest());
    }
    static Source inspect(File file)throws IOException{
        SortedMap<String,String> hashes=new TreeMap<>();Set<String> seen=new HashSet<>();long[] total={0};int protectedCount=0;
        try(ZipFile zip=new ZipFile(file)){Enumeration<? extends ZipEntry> es=zip.entries();
            while(es.hasMoreElements()){
                ZipEntry e=es.nextElement();String n=e.getName();if(e.isDirectory()){safe(n.substring(0,n.length()-1));continue;}
                safe(n);if(!seen.add(n)||seen.size()>MAX)throw new IOException("ZIP duplikat atau terlalu banyak file.");
                try(InputStream in=zip.getInputStream(e)){
                    String h=hash(in,total,LIMIT);
                    if(SmartUpdate.allowed(n))hashes.put(n,h);else protectedCount++;
                }
            }
        }
        if(!hashes.containsKey("index.js")||!hashes.containsKey("package.json"))throw new IOException("ZIP harus SC Node.js lengkap di root.");
        return new Source(file,hashes,protectedCount);
    }
    static void zipChanges(Source s,Collection<String> changed,File output)throws IOException{
        try(ZipFile input=new ZipFile(s.zip);ZipOutputStream out=new ZipOutputStream(new FileOutputStream(output))){
            for(String name:changed){if(!s.hashes.containsKey(name)||!SmartUpdate.allowed(name))throw new IOException("Path tidak diizinkan.");
                out.putNextEntry(new ZipEntry(name));MessageDigest d=digest();
                try(InputStream in=input.getInputStream(input.getEntry(name))){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){d.update(b,0,n);out.write(b,0,n);}}
                if(!s.hashes.get(name).equals(hex(d.digest())))throw new IOException("ZIP berubah sesudah preview.");
                out.closeEntry();
            }
        }
    }
    // Read regular files only; verify the archive actually contains precisely the selected paths.
    static Map<String,String> archiveHashes(File file,Set<String> expected)throws IOException{
        Map<String,String> result=new TreeMap<>();long[] total={0};
        try(InputStream raw=new BufferedInputStream(new FileInputStream(file))){
            raw.mark(4);int a=raw.read(),b=raw.read();raw.reset();
            if(a==0x50&&b==0x4b){
                try(ZipInputStream zip=new ZipInputStream(raw)){ZipEntry e;while((e=zip.getNextEntry())!=null){
                    if(e.isDirectory())continue;String n=archivePath(e.getName());record(result,expected,n,hash(zip,total,LIMIT));
                }}
            }else if(a==31&&b==139){
                try(InputStream tar=new GZIPInputStream(raw)){
                    byte[] hdr=new byte[512];String longPath=null;
                    while(true){readFully(tar,hdr);boolean end=true;for(byte x:hdr)if(x!=0){end=false;break;}if(end)break;
                        String name=field(hdr,0,100),prefix=field(hdr,345,155);if(!prefix.isEmpty())name=prefix+"/"+name;
                        long size=octal(hdr,124,12);if(size<0||size>LIMIT||total[0]+size>LIMIT)throw new IOException("Backup terlalu besar.");
                        int type=hdr[156]&255;
                        if(type=='x'||type=='L'){
                            if(size>65536)throw new IOException("Metadata arsip terlalu besar.");
                            byte[] data=new byte[(int)size];readFully(tar,data);total[0]+=size;
                            if(type=='L')longPath=field(data,0,data.length);
                            else{String p=new String(data,StandardCharsets.UTF_8);for(String line:p.split("\n")){int space=line.indexOf(' ');if(space>=0&&line.substring(space+1).startsWith("path="))longPath=line.substring(space+6);}}
                        }else if(type==0||type=='0'){
                            String n=archivePath(longPath==null?name:longPath);longPath=null;MessageDigest d=digest();byte[] bytes=new byte[65536];long left=size;
                            while(left>0){int count=tar.read(bytes,0,(int)Math.min(left,bytes.length));if(count<0)throw new EOFException();d.update(bytes,0,count);left-=count;}
                            total[0]+=size;record(result,expected,n,hex(d.digest()));
                        }else if(type=='5'&&size==0){longPath=null;}
                        else throw new IOException("Format arsip backup tidak didukung atau mengandung link.");
                        long pad=(512-size%512)%512;while(pad>0){if(tar.read()<0)throw new EOFException();pad--;}
                    }
                    // Drain gzip trailer so corruption/CRC failures are detected.
                    byte[] tail=new byte[4096];long rest=0;int n;while((n=tar.read(tail))!=-1){rest+=n;if(rest>1024*1024)throw new IOException("Trailer arsip tidak valid.");for(int i=0;i<n;i++)if(tail[i]!=0)throw new IOException("Trailer arsip tidak valid.");}
                }
            }else throw new IOException("Format arsip backup tidak dikenal.");
        }
        if(!result.keySet().equals(expected))throw new IOException("Backup tidak memuat semua source yang dipilih.");
        return result;
    }
    static String archivePath(String name)throws IOException{while(name.startsWith("./"))name=name.substring(2);return safe(name);}
    static void record(Map<String,String> out,Set<String> expected,String name,String hash)throws IOException{if(!expected.contains(name)||out.put(name,hash)!=null)throw new IOException("Backup berisi path tidak diharapkan.");}
    static String field(byte[] b,int off,int len){int end=off;while(end<off+len&&b[end]!=0)end++;return new String(b,off,end-off,StandardCharsets.UTF_8);}
    static long octal(byte[] b,int off,int len)throws IOException{try{String s=field(b,off,len).trim();return s.isEmpty()?0:Long.parseLong(s,8);}catch(NumberFormatException e){throw new IOException("Header arsip tidak valid.");}}
    static void readFully(InputStream in,byte[] b)throws IOException{int i=0;while(i<b.length){int n=in.read(b,i,b.length-i);if(n<0)throw new EOFException();i+=n;}}
}
