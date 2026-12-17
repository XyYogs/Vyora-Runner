package id.vyora.runner;

import android.content.Context;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;

final class ProjectFiles {
    static final int MAX_FILES = 50000;
    static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;
    static File root(Context c) {
        File f = new File(c.getFilesDir(), "projects"); f.mkdirs(); return f;
    }
    static File safe(File root, String relative) throws IOException {
        File f = new File(root, relative).getCanonicalFile();
        String base = root.getCanonicalPath();
        if (!f.getPath().startsWith(base + File.separator)) throw new IOException("Path di luar proyek");
        return f;
    }
    interface Progress { void update(int entries, long bytes); }
    static final class Stage {
        final File root, temp;
        final String name;
        final List<File> candidates;
        Stage(File root, File temp, String name, List<File> candidates) {
            this.root=root; this.temp=temp; this.name=name; this.candidates=candidates;
        }
        void discard() { deleteTree(temp); }
        String label(File file) {
            return file.equals(temp) ? "(root ZIP)" : temp.toPath().relativize(file.toPath()).toString();
        }
        File finish(File source) throws IOException {
            if (!candidates.contains(source) || !new File(source,"package.json").isFile())
                throw new IOException("Folder proyek tidak valid");
            File dest=new File(root,name);
            for(int i=2;dest.exists();i++) dest=new File(root,name+"-"+i);
            if (!source.renameTo(dest)) throw new IOException("Gagal menyimpan proyek");
            discard();
            return dest;
        }
    }
    static Stage stageZip(Context c, InputStream input, String proposed, Progress progress) throws IOException {
        File root=root(c);
        String name=proposed.replaceFirst("(?i)\\.zip$","").replaceAll("[^a-zA-Z0-9._-]","_");
        if(name.isEmpty()||name.startsWith(".")) name="bot"+name.replace('.','_');
        if(name.length()>100) name=name.substring(0,100);
        File temp=Files.createTempDirectory(root.toPath(),".import-").toFile();
        long total=0; int entries=0; boolean ok=false;
        HashSet<String> seen=new HashSet<>();
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(input))) {
            byte[] b=new byte[65536]; ZipEntry e;
            long lastUpdate=0;
            while((e=zip.getNextEntry())!=null) {
                if(++entries>MAX_FILES) throw new IOException("ZIP melebihi "+MAX_FILES+" entri");
                String path=e.getName();
                if(path.startsWith("/")||path.contains("\\")||path.split("/").length>64||Arrays.asList(path.split("/")).contains(".."))
                    throw new IOException("Path ZIP tidak valid");
                File out=safe(temp,path);
                if(!seen.add(out.getCanonicalPath())) throw new IOException("Entri ZIP duplikat: "+path);
                if(e.isDirectory()) {
                    if(!out.isDirectory()&&!out.mkdirs()) throw new IOException("Gagal membuat folder");
                } else {
                    if(!out.getParentFile().isDirectory()&&!out.getParentFile().mkdirs()) throw new IOException("Gagal membuat folder");
                    if(out.exists()) throw new IOException("File ZIP bentrok: "+path);
                    try(OutputStream os=new BufferedOutputStream(new FileOutputStream(out))) {
                        int n;
                        while((n=zip.read(b))!=-1) {
                            total+=n;
                            if(total>MAX_BYTES) throw new IOException("ZIP melebihi batas ekstraksi 2 GiB");
                            os.write(b,0,n);
                            long now=System.nanoTime();
                            if(progress!=null&&now-lastUpdate>250000000L) {
                                progress.update(entries,total); lastUpdate=now;
                            }
                        }
                    }
                }
                zip.closeEntry();
            }
            if(entries==0) throw new IOException("File ZIP kosong atau bukan ZIP yang valid");
            if(progress!=null) progress.update(entries,total);
            List<File> candidates=findProjects(temp);
            if(candidates.isEmpty()) throw new IOException("package.json tidak ditemukan. Pilih ZIP source bot Node.js.");
            ok=true;
            return new Stage(root,temp,name,candidates);
        } finally { if(!ok) deleteTree(temp); }
    }
    private static List<File> findProjects(File root) {
        List<File> result=new ArrayList<>();
        ArrayDeque<File> dirs=new ArrayDeque<>();
        dirs.add(root);
        while(!dirs.isEmpty()) {
            File dir=dirs.removeFirst();
            if(new File(dir,"package.json").isFile()) { result.add(dir); continue; }
            File[] children=dir.listFiles(f->f.isDirectory()&&!Files.isSymbolicLink(f.toPath())
                &&!f.getName().equals("node_modules")&&!f.getName().equals("__MACOSX")&&!f.getName().startsWith("."));
            if(children!=null) { Arrays.sort(children,Comparator.comparing(File::getName)); Collections.addAll(dirs,children); }
        }
        return result;
    }
    static File importZip(Context c,InputStream in,String name) throws IOException {
        Stage s=stageZip(c,in,name,null);
        try {
            if(s.candidates.size()!=1) throw new IOException("ZIP berisi beberapa proyek");
            return s.finish(s.candidates.get(0));
        } finally { s.discard(); }
    }
    static void deleteTree(File f) {
        if (Files.isSymbolicLink(f.toPath())) {f.delete(); return;}
        File[] children=f.listFiles(); if(children!=null) for(File child:children) deleteTree(child); f.delete();
    }
    static void backup(File root, OutputStream output) throws IOException {
        try (ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(output))) { backupWalk(root,root,out); }
    }
    private static void backupWalk(File root, File f, ZipOutputStream out) throws IOException {
        if (Files.isSymbolicLink(f.toPath())) return;
        if (f.isDirectory()) {
            if (f.getName().equals("node_modules") || f.getName().equals(".git")) return;
            File[] children=f.listFiles(); if(children!=null) for(File child:children) backupWalk(root,child,out);
        } else {
            String rel=root.toPath().relativize(f.toPath()).toString();
            out.putNextEntry(new ZipEntry(rel));
            try(InputStream in=new FileInputStream(f)){ byte[] b=new byte[65536]; int n; while((n=in.read(b))!=-1)out.write(b,0,n); }
            out.closeEntry();
        }
    }
}
