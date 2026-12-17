package id.vyora.runner;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Install the signed APK's bundled npm without Android asset-name filtering. */
final class NpmRuntime {
    private static final String MARKER=".vyora-npm.sha256";
    private static final String GENERATED="node_modules/@sigstore/protobuf-specs/dist/__generated__/envelope.js";
    private static boolean complete(File dir) {
        return new File(dir,"bin/npm-cli.js").isFile()
            && new File(dir,"package.json").isFile()
            && new File(dir,GENERATED).isFile()
            && new File(dir,"node_modules/@npmcli/run-script/lib/vyora-android-cli.cjs").isFile();
    }
    static boolean ready(File dir,String digest) {
        try {
            return complete(dir) && digest.equals(new String(
                Files.readAllBytes(new File(dir,MARKER).toPath()),StandardCharsets.US_ASCII).trim());
        } catch(IOException e) { return false; }
    }
    static void install(File runtime,InputStream archive,String digest)throws IOException {
        if(!digest.matches("[a-f0-9]{64}")) throw new IOException("Identitas paket npm tidak valid");
        if(!runtime.isDirectory()&&!runtime.mkdirs()) throw new IOException("Gagal menyiapkan runtime");
        File dest=new File(runtime,"npm");
        File stage=Files.createTempDirectory(runtime.toPath(),".npm-install-").toFile();
        File backup=new File(runtime,".npm-previous");
        try {
            HashSet<String> entries=new HashSet<>();
            long total=0;int count=0;
            try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(archive))) {
                ZipEntry entry;byte[] buf=new byte[65536];
                while((entry=in.getNextEntry())!=null) {
                    if(++count>50000)throw new IOException("Terlalu banyak entri paket npm");
                    String name=entry.getName();
                    if(name.startsWith("/")||name.contains("\\")||name.split("/").length>64||java.util.Arrays.asList(name.split("/")).contains(".."))
                        throw new IOException("Path paket npm tidak valid");
                    File target=ProjectFiles.safe(stage,name);
                    if(!entries.add(target.getCanonicalPath()))throw new IOException("Entri npm duplikat");
                    if(entry.isDirectory()) {
                        if(!target.isDirectory()&&!target.mkdirs())throw new IOException("Gagal membuat folder npm");
                    }else{
                        if(!target.getParentFile().isDirectory()&&!target.getParentFile().mkdirs())
                            throw new IOException("Gagal membuat folder npm");
                        if(target.exists())throw new IOException("Entri npm bentrok");
                        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
                            int n;while((n=in.read(buf))!=-1){
                                total+=n;if(total>512L*1024*1024)throw new IOException("Paket npm terlalu besar");
                                out.write(buf,0,n);
                            }
                        }
                    }
                    in.closeEntry();
                }
            }
            if(!complete(stage))throw new IOException("Paket npm tidak lengkap (modul Sigstore atau adapter Android hilang)");
            Files.write(new File(stage,MARKER).toPath(),digest.getBytes(StandardCharsets.US_ASCII));
            if(backup.exists())ProjectFiles.deleteTree(backup);
            if(dest.exists()&&!dest.renameTo(backup))throw new IOException("Gagal mengganti runtime npm lama");
            if(!stage.renameTo(dest)){
                if(backup.exists())backup.renameTo(dest);
                throw new IOException("Gagal menyimpan runtime npm");
            }
            if(backup.exists())ProjectFiles.deleteTree(backup);
        }finally{if(stage.exists())ProjectFiles.deleteTree(stage);}
    }
}
