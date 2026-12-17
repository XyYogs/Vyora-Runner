package id.vyora.runner;

import android.content.Context;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

public class ZipIntegrityTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static void reject(File f)throws Exception{
        try{ZipIntegrity.verify(f,null);throw new AssertionError("Accepted damaged archive");}
        catch(IOException expected){}
    }
    static void entry(ZipOutputStream zip,String path,byte[] bytes)throws IOException{
        zip.putNextEntry(new ZipEntry(path));zip.write(bytes);zip.closeEntry();
    }
    static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static void write(File dir,String name,String content)throws IOException{
        File f=new File(dir,name);f.getParentFile().mkdirs();Files.write(f.toPath(),bytes(content));
    }
    static String read(File dir,String name)throws IOException{return Files.readString(new File(dir,name).toPath());}
    public static void main(String[] args)throws Exception{
        File temp=Files.createTempDirectory("vyora-test-").toFile();
        try{
            File files=new File(temp,"files"),cache=new File(temp,"cache");files.mkdirs();cache.mkdirs();
            Context context=new Context(){public File getFilesDir(){return files;}public File getCacheDir(){return cache;}};
            File source=new File(ProjectFiles.root(context),"source");source.mkdirs();
            write(source,"package.json","{}");write(source,"index.js","console.log(1)");
            write(source,"database/db.json","fresh");
            write(source,"node_modules/x/file","not backed up");
            File complete=new File(temp,"complete.zip");
            ProjectFiles.backup(source,new FileOutputStream(complete));
            check(ZipIntegrity.verify(complete,null).entries==3,"backup file count");
            File imported=ProjectFiles.importZip(context,new FileInputStream(complete),"imported.zip");
            check(read(imported,"database/db.json").equals("fresh"),"backup round trip");
            check(!new File(imported,"node_modules").exists(),"excluded dependencies");
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();
            int prefix,localEnd;
            try(ZipOutputStream zip=new ZipOutputStream(buffer)){
                entry(zip,"database/db.json",bytes("recovered"));
                entry(zip,"session/creds.json",bytes("{\"registered\":true}"));
                prefix=buffer.size();
                byte[] payload=new byte[128*1024];new Random(22).nextBytes(payload);
                entry(zip,"session/bad.bin",payload);
                entry(zip,"index.js",bytes("do not overlay code"));
                localEnd=buffer.size();
            }
            byte[] full=buffer.toByteArray();
            File broken=new File(temp,"truncated.zip");Files.write(broken.toPath(),Arrays.copyOf(full,prefix+1000));reject(broken);
            File stage=new File(temp,"stage");stage.mkdirs();
            ZipIntegrity.Recovery result=ZipIntegrity.recoverData(new FileInputStream(broken),stage,null);
            check(result.damaged&&result.recovered==2,"partial recovery");
            check(!new File(stage,"session/bad.bin").exists(),"partial file removed");
            File recovered=ProjectFiles.recoveredProject(context,source,stage,true,null);
            check(read(recovered,"database/db.json").equals("recovered"),"restored db");
            check(read(recovered,"index.js").equals("console.log(1)"),"source retained");
            check(read(source,"database/db.json").equals("fresh"),"original unchanged");
            check(new File(recovered,"session/creds.json").exists(),"session restored");
            File noSession=ProjectFiles.recoveredProject(context,source,stage,false,null);
            check(!new File(noSession,"session").exists(),"session skipped");
            File tail=new File(temp,"missing-directory.zip");Files.write(tail.toPath(),Arrays.copyOf(full,localEnd));reject(tail);
            File stage2=new File(temp,"stage2");stage2.mkdirs();
            check(ZipIntegrity.recoverData(new FileInputStream(tail),stage2,null).recovered==3,"central-directory-only damage");
            check(!new File(stage2,"index.js").exists(),"never overlay source");
            File badPath=new File(temp,"bad-path.zip");
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(badPath))){entry(zip,"../escape",bytes("bad"));}
            reject(badPath);
            try{ZipIntegrity.recoverData(new FileInputStream(badPath),stage2,null);throw new AssertionError("path traversal");}
            catch(IOException expected){}
            byte[] a=ZipIntegrity.copyDigest(new ByteArrayInputStream(full),null,null);
            byte[] b=ZipIntegrity.copyDigest(new ByteArrayInputStream(Arrays.copyOf(full,prefix+1000)),null,null);
            check(!Arrays.equals(a,b),"truncated export hash");
            System.out.println("ZIP integrity, round trip, truncated recovery, safe overlay and hash tests passed");
        }finally{ProjectFiles.deleteTree(temp);}
    }
}
