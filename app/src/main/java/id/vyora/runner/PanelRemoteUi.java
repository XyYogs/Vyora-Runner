package id.vyora.runner;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.graphics.Typeface;
import android.widget.*;
import android.view.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Dialogs belong to one verified panel session. No automatic mutation or retry. */
final class PanelRemoteUi implements AutoCloseable {
    static final int UPLOAD=103,DOWNLOAD=104,SMART=108;
    private static final int FG=0xfff6f1ff,MUTED=0xffbdb4d0,MINT=0xffc5a7ff,GREEN=0xff86e2ca;
    final MainActivity a;final PanelClient client;final PanelClient.Details details;final PanelRemote remote;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler handler=new Handler(Looper.getMainLooper());
    private boolean closed,busy;private AlertDialog dialog;
    private PanelConsole console;
    private boolean smartPicking;
    private File smartStage;
    private String pickRoot;private PanelRemote.Entry pickedEntry;
    PanelRemoteUi(MainActivity a,PanelClient c,PanelClient.Details d){this.a=a;client=c;details=d;remote=new PanelRemote(c);}
    boolean active(){return !closed&&!a.isDestroyed()&&client.active();}
    boolean occupied(){return busy||smartPicking||pickRoot!=null||(dialog!=null&&dialog.isShowing());}
    boolean permits(String p){return active()&&details.has(p);}
    String target(){return details.name+" · "+details.id;}
    private void show(AlertDialog d){if(!active())return;dialog=d;d.show();}
    private void confirm(String title,String msg,Runnable accept,Runnable cancel){
        if(!active())return;
        AlertDialog d=new AlertDialog.Builder(a).setTitle(title).setMessage(target()+"\n"+msg)
            .setNegativeButton("Batal",(x,w)->{if(cancel!=null)cancel.run();})
            .setPositiveButton("Lanjut",(x,w)->{if(active())accept.run();}).create();
        d.setOnCancelListener(x->{if(cancel!=null)cancel.run();});show(d);
    }
    interface Work<T>{T run()throws Exception;}
    interface Done<T>{void run(T value);}
    private <T> void task(String label,Work<T> work,Done<T> done,Runnable failure){
        if(!active()||busy)return;busy=true;
        ProgressDialog progress=new ProgressDialog(a);progress.setTitle(label);progress.setMessage(target());progress.setCancelable(false);
        show(progress);
        worker.submit(()->{
            try{T value=work.run();handler.post(()->{busy=false;progress.dismiss();if(active())done.run(value);});}
            catch(Exception e){String err=PanelClient.friendly(e);handler.post(()->{busy=false;progress.dismiss();if(active()){a.toast(label+" gagal. "+err);if(failure!=null)failure.run();}});}
        });
    }
    void openConsole(){
        if(!permits("websocket.connect")||occupied())return;
        PanelConsole session=new PanelConsole(remote);console=session;
        LinearLayout layout=a.column();layout.setPadding(a.dp(16),a.dp(8),a.dp(16),a.dp(12));
        TextView status=a.text("Menghubungkan…",12,MINT);a.add(layout,status,-2);
        final boolean[] reveal={false};
        CheckBox show=new CheckBox(a);show.setText("Tampilkan data asli (privat)");show.setTextColor(GREEN);a.add(layout,show,-2);
        show.setOnClickListener(v->{
            if(!show.isChecked()){reveal[0]=false;return;}
            show.setChecked(false);
            new AlertDialog.Builder(a).setTitle("Tampilkan log asli?").setMessage("Dapat berisi nomor, email, token dan kode pairing. Jangan bagikan layar.")
                .setNegativeButton("Batal",null).setPositiveButton("Tampilkan",(d,w)->{if(active()&&console==session){reveal[0]=true;show.setChecked(true);}}).show();
        });
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setBackground(a.shape(0xff0b0c17,0xff38334f,14));
        TextView log=a.text("",12,GREEN);log.setTypeface(Typeface.MONOSPACE);log.setTextIsSelectable(true);log.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));scroll.addView(log);
        a.add(layout,scroll,Math.max(180,Math.min(400,(int)(a.getResources().getDisplayMetrics().heightPixels/a.getResources().getDisplayMetrics().density)-280)));
        EditText cmd=a.input("Command server");cmd.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);cmd.setSaveEnabled(false);cmd.setFreezesText(false);cmd.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);a.add(layout,cmd,48);
        LinearLayout buttons=a.row();Button send=a.button(buttons,"Kirim",()->{
            String value=cmd.getText().toString();
            if(value.trim().isEmpty()||!session.ready()||!permits("control.console"))return;
            // Command dialog is separate: dismissing it leaves the console alive.
            new AlertDialog.Builder(a).setTitle("Kirim command?").setMessage(target()+"\n"+value)
                .setNegativeButton("Batal",null).setPositiveButton("Kirim",(d,w)->{
                    if(!session.ready()||!permits("control.console")||busy)return;
                    busy=true;cmd.setText("");
                    worker.submit(()->{String note;try{remote.command(value);note="Command diterima API.";}catch(Exception e){note="Command gagal atau hasil belum pasti: "+PanelClient.friendly(e);}
                        String result=note;handler.post(()->{busy=false;if(active()&&console==session)a.toast(result);});});
                }).show();
        },true);
        a.button(buttons,"Clear tampilan",()->{session.clear();log.setText("");});a.add(layout,buttons,-2);
        AlertDialog d=new AlertDialog.Builder(a).setTitle("Console · "+target()).setView(layout).setNegativeButton("Tutup",null).create();
        d.setOnDismissListener(v->{session.close();if(console==session)console=null;});
        show(d);session.open();
        handler.post(new Runnable(){String previous=null;boolean previousReveal=false;public void run(){
            if(!active()||console!=session||!d.isShowing())return;
            status.setText(session.state());send.setEnabled(!busy&&session.ready()&&permits("control.console"));cmd.setEnabled(permits("control.console"));
            String current=session.snapshot();if(!current.equals(previous)||previousReveal!=reveal[0]){previous=current;previousReveal=reveal[0];boolean end=scroll.getChildAt(0).getBottom()-scroll.getHeight()-scroll.getScrollY()<a.dp(40);log.setText(TerminalStyle.render(current,false,"",null,reveal[0],false));if(end)scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));}
            handler.postDelayed(this,500);
        }});
    }
    void openFiles(){if(permits("file.read")&&!occupied())browse("/");}
    private void browse(String root){
        if(!permits("file.read"))return;
        task("Memuat folder",()->remote.list(root),entries->{
            List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
            if(!root.equals("/")){labels.add("↑  Folder induk");actions.add(()->browse(RemotePath.parent(root)));}
            if(permits("file.create")){labels.add("＋  Upload file");actions.add(()->chooseUpload(root));}
            labels.add("↻  Muat ulang");actions.add(()->browse(root));
            for(PanelRemote.Entry e:entries){
                labels.add((e.symlink?"↗ ":e.file?"▤ ":"▸ ")+e.name+(e.file&&e.size>=0?"  ·  "+e.size+" B":""));
                actions.add(()->{if(e.symlink){a.toast("Symlink tidak didukung.");browse(root);}else if(e.file)fileActions(root,e);else folderActions(root,e);});
            }
            show(new AlertDialog.Builder(a).setTitle(target()+"\n"+root).setItems(labels.toArray(new String[0]),(d,w)->actions.get(w).run()).setNegativeButton("Tutup",null).create());
        },null);
    }
    private void folderActions(String root,PanelRemote.Entry e){
        List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
        labels.add("Buka folder");actions.add(()->browse(RemotePath.child(root,e.name)));
        addMutations(root,e,labels,actions);
        show(new AlertDialog.Builder(a).setTitle(e.name).setItems(labels.toArray(new String[0]),(d,w)->actions.get(w).run()).setNegativeButton("Kembali",(d,w)->browse(root)).create());
    }
    private void fileActions(String root,PanelRemote.Entry e){
        List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
        if(permits("file.read-content")&&e.editable&&e.size<=PanelRemote.TEXT_LIMIT){labels.add("Baca / edit teks");actions.add(()->edit(root,e));}
        if(permits("file.read-content")&&e.size<=PanelRemote.TRANSFER_LIMIT){labels.add("Download");actions.add(()->chooseDownload(root,e));}
        if(permits("file.archive")&&e.archive()){labels.add("Extract / Unzip");actions.add(()->confirm("Ekstrak arsip?",RemotePath.child(root,e.name)+"\nFile yang sudah ada dapat tertimpa.",()->mutate(root,"Ekstrak arsip",()->remote.unzip(root,e.name)),()->browse(root)));}
        addMutations(root,e,labels,actions);
        if(labels.isEmpty()){labels.add("Tidak ada aksi yang diizinkan");actions.add(()->browse(root));}
        show(new AlertDialog.Builder(a).setTitle(e.name).setItems(labels.toArray(new String[0]),(d,w)->actions.get(w).run()).setNegativeButton("Kembali",(d,w)->browse(root)).create());
    }
    private void addMutations(String root,PanelRemote.Entry e,List<String> labels,List<Runnable> actions){
        if(permits("file.update")){labels.add("Ganti nama");actions.add(()->rename(root,e));}
        if(permits("file.delete")){labels.add("Hapus");actions.add(()->confirm("Hapus "+(e.file?"file":"folder")+"?",RemotePath.child(root,e.name)+"\nPenghapusan bersifat permanen.",()->mutate(root,"Hapus",()->remote.delete(root,e.name)),()->browse(root)));}
    }
    interface Action{void run()throws Exception;}
    private void mutate(String root,String label,Action action){task(label,()->{action.run();return true;},v->{a.toast(label+" diterima panel");browse(root);},()->browse(root));}
    private void rename(String root,PanelRemote.Entry e){
        EditText input=a.input("Nama baru");input.setText(e.name);
        show(new AlertDialog.Builder(a).setTitle("Ganti nama").setView(input).setNegativeButton("Batal",(d,w)->browse(root)).setPositiveButton("Lanjut",(d,w)->{
            String name=input.getText().toString();try{RemotePath.name(name);}catch(IllegalArgumentException ex){a.toast(ex.getMessage());browse(root);return;}
            if(name.equals(e.name)){browse(root);return;}
            confirm("Konfirmasi rename",RemotePath.child(root,e.name)+" → "+name,()->mutate(root,"Ganti nama",()->remote.rename(root,e.name,name)),()->browse(root));
        }).create());
    }
    private void edit(String root,PanelRemote.Entry e){
        String path=RemotePath.child(root,e.name);
        task("Membaca teks",()->remote.read(path),content->{
            EditText editor=a.input("Isi file");editor.setSingleLine(false);editor.setGravity(Gravity.TOP|Gravity.LEFT);
            editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            editor.setTypeface(Typeface.MONOSPACE);editor.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);editor.setSaveEnabled(false);editor.setFreezesText(false);editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            editor.setText(content);editor.setEnabled(permits("file.update"));editor.setMinHeight(a.dp(240));
            AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle(path).setView(editor).setNegativeButton("Kembali",(d,w)->browse(root));
            if(permits("file.update"))b.setPositiveButton("Simpan",(d,w)->{
                String updated=editor.getText().toString();
                if(updated.equals(content)){browse(root);return;}
                confirm("Timpa file?",path+"\nPerubahan dari perangkat lain akan ditolak jika terdeteksi.",()->mutate(root,"Simpan",()->{
                    if(!remote.read(path).equals(content))throw new PanelClient.SafeError("File berubah sejak dibaca.");remote.write(path,updated);
                }),()->browse(root));
            });show(b.create());
        },()->browse(root));
    }
    private void chooseUpload(String root){pickRoot=root;pickedEntry=null;try{
        a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),UPLOAD);
    }catch(Exception ex){pickRoot=null;a.toast("Pemilih file tidak tersedia.");browse(root);}}
    private void chooseDownload(String root,PanelRemote.Entry e){pickRoot=root;pickedEntry=e;try{
        a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,e.name),DOWNLOAD);
    }catch(Exception ex){pickRoot=null;pickedEntry=null;a.toast("Pemilih file tidak tersedia.");browse(root);}}
    void activityResult(int request,int result,Intent data){
        if(request==SMART){
            if(!active()||!smartPicking)return;smartPicking=false;
            if(result==Activity.RESULT_OK&&data!=null&&data.getData()!=null)prepareSmart(data.getData());
            return;
        }
        if(!active()||pickRoot==null)return;
        String root=pickRoot;PanelRemote.Entry entry=pickedEntry;pickRoot=null;pickedEntry=null;
        if(result!=Activity.RESULT_OK||data==null||data.getData()==null){browse(root);return;}
        Uri uri=data.getData();
        if(request==UPLOAD&&entry==null&&permits("file.create")){
            String name;
            try(android.database.Cursor c=a.getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(c==null||!c.moveToFirst())throw new IOException();name=RemotePath.name(c.getString(0));
            }catch(Exception ex){a.toast("Nama file tidak valid.");browse(root);return;}
            confirm("Upload file?",RemotePath.child(root,name)+"\nFile dengan nama sama mungkin ditimpa. Maksimum 128 MB.",()->mutate(root,"Upload",()->{
                // Require update permission for known collisions, reject symlink target.
                for(PanelRemote.Entry existing:remote.list(root))if(existing.name.equals(name)&&(!details.has("file.update")||existing.symlink||!existing.file))throw new PanelClient.SafeError("Tujuan tidak dapat ditimpa.");
                File stage=File.createTempFile("panel-upload-",".tmp",a.getCacheDir());
                try{try(InputStream in=a.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(stage)){
                    if(in==null)throw new IOException();PanelRemote.copy(in,out,PanelRemote.TRANSFER_LIMIT);}
                    remote.upload(root,name,stage);
                }finally{stage.delete();}
            }),()->browse(root));
        }else if(request==DOWNLOAD&&entry!=null&&permits("file.read-content")){
            task("Download file",()->{
                File stage=File.createTempFile("panel-download-",".tmp",a.getCacheDir());
                try{remote.download(RemotePath.child(root,entry.name),stage,entry.size);
                    if(!client.active())throw new IOException();
                    try(InputStream in=new FileInputStream(stage);OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
                        if(out==null)throw new IOException();PanelRemote.copy(in,out,PanelRemote.TRANSFER_LIMIT);}
                    return true;
                }finally{stage.delete();}
            },v->{a.toast("Download tersimpan");browse(root);},()->browse(root));
        }else browse(root);
    }
    void openSmartUpdate(){
        if(!active()||occupied()||!PanelSmartUpdate.permitted(details))return;
        confirm("Smart Update panel","Server harus offline. Runner akan membaca ZIP, mencadangkan source yang akan dibandingkan, dan menampilkan preview SHA-256. Jangan jalankan bot atau edit file dari panel lain selama proses ini.",()->{
            smartPicking=true;try{a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),SMART);}
            catch(Exception e){smartPicking=false;a.toast("Pemilih ZIP tidak tersedia.");}
        },null);
    }
    private void clearSmart(){if(smartStage!=null){smartStage.delete();smartStage=null;}}
    private void prepareSmart(Uri uri){
        clearSmart();PanelSmartUpdate engine=new PanelSmartUpdate(remote,a.getCacheDir());
        smartWork("Menganalisis Smart Update",p->{
            File file=File.createTempFile("vyora-panel-source-",".zip",a.getCacheDir());smartStage=file;
            try(InputStream in=a.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(file)){
                if(in==null)throw new IOException();PanelRemote.copy(in,out,PanelRemote.TRANSFER_LIMIT);
            }
            p.show("Memvalidasi ZIP dan menghitung SHA-256…");
            return engine.prepare(PanelUpdate.inspect(file),p);
        },plan->{
            if(plan.changed.isEmpty()&&plan.added.isEmpty()){clearSmart();a.toast("Semua source sama. Tidak ada perubahan.");return;}
            confirm("Preview Smart Update",plan.preview(),()->smartWork("Menerapkan Smart Update",p->engine.apply(plan,p),note->{clearSmart();show(new AlertDialog.Builder(a).setTitle("Update selesai").setMessage(note).setPositiveButton("Tutup",null).create());},this::clearSmart),this::clearSmart);
        },this::clearSmart);
    }
    interface SmartWork<T>{T run(PanelUpdate.Progress p)throws Exception;}
    private <T> void smartWork(String title,SmartWork<T> work,Done<T> done,Runnable cleanup){
        if(!active()||busy)return;busy=true;
        ProgressDialog progress=new ProgressDialog(a);progress.setTitle(title);progress.setMessage(target()+"\nMemulai…");progress.setCancelable(false);show(progress);
        worker.submit(()->{
            try{
                T val=work.run(note->handler.post(()->{if(active()&&progress.isShowing())progress.setMessage(target()+"\n"+note);}));
                handler.post(()->{busy=false;progress.dismiss();if(active())done.run(val);else cleanup.run();});
            }catch(Exception e){
                String reason=e instanceof PanelClient.HttpError||e instanceof PanelClient.SafeError?PanelClient.friendly(e):e instanceof IOException?"ZIP, backup atau transfer tidak dapat diverifikasi. Data tidak boleh dianggap berhasil diperbarui.":PanelClient.friendly(e);
                handler.post(()->{busy=false;progress.dismiss();cleanup.run();if(active())show(new AlertDialog.Builder(a).setTitle("Smart Update belum selesai").setMessage(reason).setPositiveButton("Tutup",null).create());});
            }
        });
    }
    void background(){if(console!=null){console.close();console=null;if(dialog!=null)dialog.dismiss();}}
    @Override public void close(){closed=true;handler.removeCallbacksAndMessages(null);if(console!=null)console.close();console=null;if(dialog!=null)dialog.dismiss();worker.shutdownNow();if(!busy)clearSmart();smartPicking=false;pickRoot=null;pickedEntry=null;}
}
