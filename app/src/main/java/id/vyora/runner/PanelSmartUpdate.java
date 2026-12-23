package id.vyora.runner;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Uses only existing authenticated Client API file operations. Requires exclusive offline server. */
final class PanelSmartUpdate {
    final PanelRemote remote;final PanelClient client;final File cache;
    PanelSmartUpdate(PanelRemote remote,File cache){this.remote=remote;this.client=remote.client;this.cache=cache;}
    static boolean permitted(PanelClient.Details d){return d.has("file.read")&&d.has("file.read-content")&&d.has("file.create")&&d.has("file.update")&&d.has("file.delete")&&d.has("file.archive");}
    static boolean hasPendingRecovery(PanelRemote r)throws Exception{
        for(PanelRemote.Entry e:r.list("/"))if(e.name.matches("vyora-recovery-[0-9a-f-]+\\.txt"))return true;
        return false;
    }
    private void noPending()throws Exception{if(hasPendingRecovery(remote))throw new PanelClient.SafeError("Recovery update sebelumnya belum selesai. Periksa file vyora-recovery di root server.");}
    private void offline()throws Exception{
        PanelClient.Details d=client.details();
        if(!permitted(d))throw new PanelClient.SafeError("Izin file/archive tidak lengkap.");
        PanelClient.Stats s=client.stats();
        if(!PanelPowerPolicy.offlineForUpdate(s.state,s.suspended))throw new PanelClient.SafeError("Stop server dan tunggu status offline sebelum update.");
    }
    private final class Inventory{
        final Map<String,Map<String,PanelRemote.Entry>> folders=new HashMap<>();
        Map<String,PanelRemote.Entry> list(String path)throws Exception{
            Map<String,PanelRemote.Entry> old=folders.get(path);if(old!=null)return old;
            Map<String,PanelRemote.Entry> map=new HashMap<>();for(PanelRemote.Entry e:remote.list(path))map.put(e.name,e);
            folders.put(path,map);return map;
        }
        PanelRemote.Entry find(String path)throws Exception{
            String[] parts=PanelUpdate.safe(path).split("/");String root="/";
            for(int i=0;i<parts.length;i++){
                PanelRemote.Entry e=list(root).get(parts[i]);if(e==null)return null;
                if(e.symlink||(i<parts.length-1&&e.file)||(i==parts.length-1&&!e.file))throw new PanelClient.SafeError("Bentrok path atau symlink: "+path);
                if(i==parts.length-1)return e;root=RemotePath.child(root,e.name);
            }
            return null;
        }
    }
    static final class Plan{
        final PanelUpdate.Source source;final String backup;
        final Map<String,String> original;final List<String> changed,added;
        Plan(PanelUpdate.Source s,String b,Map<String,String> o,List<String> c,List<String> a){source=s;backup=b;original=o;changed=c;added=a;}
        String preview(){
            StringBuilder b=new StringBuilder("File berubah: "+changed.size()+" · baru: "+added.size()+" · tetap: "+(source.hashes.size()-changed.size()-added.size())+"\nDilindungi/di luar daftar: "+source.protectedCount+"\nBackup: "+(backup==null?"Tidak ada":backup)+"\nTidak menghapus file lama. Server tetap offline hingga kamu Start.\n");
            if(changed.contains("package.json")||added.contains("package.json")||changed.contains("package-lock.json")||added.contains("package-lock.json"))b.append("Manifest berubah: periksa dependency sebelum Start.\n");
            List<String> all=new ArrayList<>();all.addAll(changed);all.addAll(added);
            for(int i=0;i<Math.min(20,all.size());i++)b.append("\n").append(added.contains(all.get(i))?"+ ":"~ ").append(all.get(i));
            if(all.size()>20)b.append("\n… dan ").append(all.size()-20).append(" file lain");
            return b.toString();
        }
    }
    private Map<String,String> snapshot(String archive,Set<String> paths)throws Exception{
        File tmp=File.createTempFile("vyora-panel-backup-",".tmp",cache);
        try{PanelRemote.Entry e=new Inventory().find(archive);if(e==null)throw new IOException("Backup tidak ditemukan.");remote.download("/"+archive,tmp,e.size);return PanelUpdate.archiveHashes(tmp,paths);}
        finally{tmp.delete();}
    }
    Plan prepare(PanelUpdate.Source source,PanelUpdate.Progress p)throws Exception{
        offline();noPending();Inventory inventory=new Inventory();
        if(inventory.find("package.json")==null||inventory.find("index.js")==null)throw new PanelClient.SafeError("Root server bukan proyek Node.js lengkap.");
        Set<String> existing=new TreeSet<>();List<String> added=new ArrayList<>();
        int i=0;for(String name:source.hashes.keySet()){if(inventory.find(name)==null)added.add(name);else existing.add(name);if(++i%100==0)p.show("Memeriksa "+i+" / "+source.hashes.size()+" path");}
        offline();String backup=null;Map<String,String> old=new TreeMap<>();
        if(!existing.isEmpty()){p.show("Membuat dan memverifikasi backup source…");backup=remote.compress(new ArrayList<>(existing));old=snapshot(backup,existing);}
        List<String> changed=new ArrayList<>();for(String name:existing)if(!source.hashes.get(name).equals(old.get(name)))changed.add(name);
        return new Plan(source,backup,old,changed,added);
    }
    String apply(Plan plan,PanelUpdate.Progress p)throws Exception{
        if(plan.changed.isEmpty()&&plan.added.isEmpty())return "Semua source sama; tidak ada yang diubah.";
        offline();noPending();List<String> all=new ArrayList<>(plan.changed);all.addAll(plan.added);
        // Revalidate source and previous snapshot in case another operator edited during preview.
        Inventory inv=new Inventory();for(String name:plan.added)if(inv.find(name)!=null)throw new PanelClient.SafeError("File baru sudah ada sejak preview: "+name);
        for(String name:plan.original.keySet())if(inv.find(name)==null)throw new PanelClient.SafeError("Source berubah sejak preview.");
        p.show("Memastikan file lama belum berubah…");
        String check=remote.compress(new ArrayList<>(plan.original.keySet()));
        try{if(!snapshot(check,plan.original.keySet()).equals(plan.original))throw new PanelClient.SafeError("Source server berubah sejak preview. Ulangi.");}
        finally{try{remote.delete("/",check);}catch(Exception ignored){}}
        String token=UUID.randomUUID().toString();
        String update="vyora-update-"+token+".zip",journal="vyora-recovery-"+token+".txt";
        File stage=File.createTempFile("vyora-update-",".zip",cache),memo=File.createTempFile("vyora-recovery-",".txt",cache);
        boolean started=false,extractConfirmed=false;
        try{
            p.show("Menyiapkan ZIP hanya file yang berubah…");PanelUpdate.zipChanges(plan.source,all,stage);
            String info="VYORA SMART UPDATE\nBackup: "+plan.backup+"\nJika terputus, server harus offline. Pulihkan backup melalui File Manager. Hapus hanya file baru yang tercantum jika memang berasal dari update ini. Jangan timpa perubahan operator lain.\nFile baru:\n"+String.join("\n",plan.added);
            Files.write(memo.toPath(),info.getBytes(StandardCharsets.UTF_8));
            offline();remote.upload("/",journal,memo);p.show("Mengunggah ZIP source…");remote.upload("/",update,stage);
            offline();started=true;p.show("Menerapkan source…");remote.unzip("/",update);extractConfirmed=true;
            p.show("Memeriksa SHA-256 source hasil update…");String verify=remote.compress(all);
            try{Map<String,String> got=snapshot(verify,new TreeSet<>(all));for(String name:all)if(!plan.source.hashes.get(name).equals(got.get(name)))throw new IOException("Verifikasi file gagal.");}
            finally{try{remote.delete("/",verify);}catch(Exception ignored){}}
            try{remote.delete("/",update);}catch(Exception ignored){}
            try{remote.delete("/",journal);}catch(Exception ignored){}
            return "Update terverifikasi: "+plan.changed.size()+" berubah, "+plan.added.size()+" baru. Backup: "+plan.backup+". Server offline; cek dependency lalu Start.";
        }catch(Exception e){
            if(!started){
                try{remote.delete("/",update);}catch(Exception ignored){}
                try{remote.delete("/",journal);}catch(Exception ignored){}
                throw new PanelClient.SafeError("Update belum diterapkan. Backup: "+plan.backup+". "+PanelClient.friendly(e));
            }
            if(!extractConfirmed)throw new PanelClient.SafeError("Hasil ekstraksi belum pasti. JANGAN START atau jalankan rollback sebelum panel selesai. Backup: "+plan.backup+"; panduan recovery: "+journal);
            try{
                offline();p.show("Update gagal — mengembalikan backup…");
                Inventory after=new Inventory();List<String> created=new ArrayList<>();for(String name:plan.added)if(after.find(name)!=null)created.add(name);
                if(plan.backup!=null)remote.unzip("/",plan.backup);
                remote.deletePaths(created);
                String validation=remote.compress(new ArrayList<>(plan.original.keySet()));
                try{if(!snapshot(validation,plan.original.keySet()).equals(plan.original))throw new IOException("Verifikasi rollback gagal.");}
                finally{try{remote.delete("/",validation);}catch(Exception ignored){}}
                Inventory rolled=new Inventory();for(String name:plan.added)if(rolled.find(name)!=null)throw new IOException("File baru belum terhapus.");
                try{remote.delete("/",update);}catch(Exception ignored){}try{remote.delete("/",journal);}catch(Exception ignored){}
            }catch(Exception rollback){throw new PanelClient.SafeError("Update terhenti, rollback belum terverifikasi. JANGAN START. Backup: "+plan.backup+"; panduan recovery: "+journal);}
            throw new PanelClient.SafeError("Update gagal; rollback terverifikasi. Backup: "+plan.backup+". Server tetap offline.");
        }finally{stage.delete();memo.delete();}
    }
}
