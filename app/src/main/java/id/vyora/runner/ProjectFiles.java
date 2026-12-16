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
    static File importZip(Context c, InputStream input, String proposed) throws IOException {
        File root = root(c);
        String name = proposed.replaceFirst("(?i)\\.zip$", "").replaceAll("[^a-zA-Z0-9._-]", "_");
        if (name.isEmpty() || name.equals(".") || name.equals("..")) name = "bot";
        File dest = new File(root, name);
        for (int i=2;dest.exists();i++) dest = new File(root,name+"-"+i);
        File temp = Files.createTempDirectory(root.toPath(), ".import-").toFile();
        long total = 0; int entries=0; boolean success=false;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(input))) {
            byte[] b=new byte[65536]; ZipEntry e;
            while ((e=zip.getNextEntry())!=null) {
                if (++entries>MAX_FILES) throw new IOException("Terlalu banyak file");
                if (e.getName().startsWith("/") || e.getName().contains("\\")) throw new IOException("Path ZIP tidak valid");
                File out=safe(temp,e.getName());
                if (e.isDirectory()) { if (!out.isDirectory() && !out.mkdirs()) throw new IOException("Gagal membuat folder"); continue; }
                if (!out.getParentFile().isDirectory() && !out.getParentFile().mkdirs()) throw new IOException("Gagal membuat folder");
                try (OutputStream os=new FileOutputStream(out)) {
                    int n; while ((n=zip.read(b))!=-1) { total+=n; if (total>MAX_BYTES) throw new IOException("ZIP melebihi 2 GiB"); os.write(b,0,n); }
                }
                zip.closeEntry();
            }
            File source=temp;
            File[] items=temp.listFiles(f -> !f.getName().equals("__MACOSX"));
            if (items!=null && items.length==1 && items[0].isDirectory()) source=items[0];
            if (!new File(source,"package.json").isFile()) throw new IOException("package.json tidak ditemukan pada root ZIP");
            if (!source.renameTo(dest)) throw new IOException("Gagal menyimpan proyek");
            success=true; return dest;
        } finally { if (!success || temp.exists()) deleteTree(temp); }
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
