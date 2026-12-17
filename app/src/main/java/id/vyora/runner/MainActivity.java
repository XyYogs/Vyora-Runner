package id.vyora.runner;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

public final class MainActivity extends Activity {
    private static final int IMPORT=100, BACKUP=101;
    private final int BG=0xff0d0b16, PANEL=0xff191527, FG=0xfff3efff, MINT=0xffae92ff, MUTED=0xffaaa3bc, BORDER=0xff352c48, GREEN=0xff77e4b2;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView status, runtime, logs, zipLabel, importStatus;
    private Button uploadButton, extractButton;
    private ProgressBar importProgress;
    private Uri pendingZip;
    private String pendingName;
    private ProjectFiles.Stage pendingStage;
    private EditText entry, stdin;
    private Spinner projects;
    private ScrollView consoleScroll;
    private String[] names=new String[0];
    private String previousLog="", backupName;
    private boolean loading=false;
    private final Runnable refresh=new Runnable(){public void run(){
        if(!loading) status.setText(RunnerService.status());
        boolean ready=RunnerService.runtimeReady(MainActivity.this);
        runtime.setText(ready?"● Node.js tersedia  •  ARM64":"● Runtime Node belum tersedia");
        runtime.setTextColor(ready?GREEN:MUTED);
        uploadButton.setEnabled(!loading&&!RunnerService.busy());
        extractButton.setEnabled(pendingZip!=null&&!loading&&!RunnerService.busy());
        String current=RunnerService.console();
        if(!current.equals(previousLog)){boolean atBottom=consoleScroll.getChildAt(0).getBottom()-consoleScroll.getHeight()-consoleScroll.getScrollY()<dp(50);logs.setText(current.isEmpty()?"Pilih ZIP > Extract > NPM Install > Start.":current);previousLog=current;if(atBottom)consoleScroll.post(()->consoleScroll.fullScroll(View.FOCUS_DOWN));}
        handler.postDelayed(this,500);
    }};
    int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    LinearLayout column(){LinearLayout a=new LinearLayout(this);a.setOrientation(LinearLayout.VERTICAL);return a;}
    LinearLayout row(){LinearLayout a=new LinearLayout(this);a.setOrientation(LinearLayout.HORIZONTAL);return a;}
    void add(LinearLayout a,View v,int h){a.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));}
    void space(LinearLayout a,int n){add(a,new View(this),n);}
    GradientDrawable shape(int fill,int stroke,int radius){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    LinearLayout card(){LinearLayout v=column();v.setPadding(dp(14),dp(12),dp(14),dp(12));v.setBackground(shape(PANEL,BORDER,16));return v;}
    void section(LinearLayout parent,String label){TextView t=text(label,15,FG);t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);add(parent,t,-2);space(parent,8);}
    Button button(LinearLayout r,String label,Runnable action){return button(r,label,action,false);}
    Button button(LinearLayout r,String label,Runnable action,boolean primary){Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setAllCaps(false);b.setTextColor(primary?0xff100b22:FG);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setBackground(shape(primary?MINT:0xff292139,primary?0:BORDER,10));b.setPadding(dp(4),0,dp(4),0);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(b,p);b.setOnClickListener(v->action.run());return b;}
    EditText input(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextColor(FG);e.setHintTextColor(MUTED);e.setTextSize(13);e.setPadding(dp(12),0,dp(12),0);e.setBackground(shape(0xff100d1b,BORDER,10));return e;}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        ScrollView page=new ScrollView(this);page.setFillViewport(true);page.setBackgroundColor(BG);
        page.setOnApplyWindowInsetsListener((v,insets)->{
            int top=insets.getSystemWindowInsetTop(), bottom=insets.getSystemWindowInsetBottom();
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());
                android.graphics.Insets ime=insets.getInsets(android.view.WindowInsets.Type.ime());
                top=bars.top;bottom=Math.max(bars.bottom,ime.bottom);
            }
            v.setPadding(dp(16),dp(12)+top,dp(16),dp(16)+bottom);return insets;
        });
        LinearLayout outer=column();page.addView(outer,new ScrollView.LayoutParams(-1,-2));setContentView(page);
        LinearLayout head=row();head.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark=text("V",24,0xff110b22);mark.setTypeface(Typeface.DEFAULT,Typeface.BOLD);mark.setGravity(Gravity.CENTER);mark.setBackground(shape(MINT,0,12));head.addView(mark,new LinearLayout.LayoutParams(dp(46),dp(46)));
        LinearLayout heading=column();heading.setPadding(dp(12),0,0,0);TextView title=text("VYORA Runner",23,FG);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);add(heading,title,-2);
        runtime=text("Memeriksa runtime…",12,MUTED);add(heading,runtime,-2);head.addView(heading,new LinearLayout.LayoutParams(0,-2,1));add(outer,head,-2);space(outer,14);
        LinearLayout importCard=card();section(importCard,"Import proyek");
        zipLabel=text("Belum ada ZIP dipilih",13,MUTED);zipLabel.setMaxLines(2);add(importCard,zipLabel,-2);
        LinearLayout zipActions=row();uploadButton=button(zipActions,"Pilih ZIP",this::pickZip);extractButton=button(zipActions,"Extract / Unzip",this::extractZip,true);extractButton.setEnabled(false);add(importCard,zipActions,-2);
        importProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);importProgress.setIndeterminate(true);importProgress.setIndeterminateTintList(ColorStateList.valueOf(MINT));importProgress.setVisibility(View.GONE);add(importCard,importProgress,8);
        importStatus=text("ZIP akan diekstrak ke penyimpanan privat aplikasi.",12,MUTED);add(importCard,importStatus,-2);
        add(outer,importCard,-2);space(outer,12);
        LinearLayout projectCard=card();section(projectCard,"Proyek aktif");
        projects=new Spinner(this);projects.setBackgroundTintList(ColorStateList.valueOf(MINT));add(projectCard,projects,48);space(projectCard,8);
        entry=input("Entrypoint, mis. index.js");entry.setText("index.js");add(projectCard,entry,48);
        LinearLayout projectTools=row();button(projectTools,"File manager",this::files);button(projectTools,"Backup ZIP",this::pickBackup);add(projectCard,projectTools,-2);
        add(outer,projectCard,-2);space(outer,12);
        LinearLayout controlCard=card();section(controlCard,"Kontrol bot");
        LinearLayout actions=row();button(actions,"NPM Install",()->run("install"));button(actions,"Start",()->run("start"),true);button(actions,"Stop",this::stop);add(controlCard,actions,-2);
        LinearLayout actions2=row();button(actions2,"NPM Start",()->run("npmstart"));button(actions2,"Node -v",()->run("version"));add(controlCard,actions2,-2);
        add(outer,controlCard,-2);space(outer,12);
        LinearLayout terminalCard=card();LinearLayout statusRow=row();statusRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView terminalTitle=text("Terminal",16,FG);terminalTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);statusRow.addView(terminalTitle,new LinearLayout.LayoutParams(0,dp(36),1));
        status=text("Idle",13,GREEN);statusRow.addView(status,new LinearLayout.LayoutParams(-2,dp(36)));TextView clear=text("Clear",13,MINT);clear.setPadding(dp(14),0,dp(4),0);clear.setOnClickListener(v->RunnerService.clear());statusRow.addView(clear);add(terminalCard,statusRow,-2);
        consoleScroll=new ScrollView(this);consoleScroll.setBackground(shape(0xff080610,0,10));consoleScroll.setFillViewport(true);logs=text("Pilih ZIP > Extract > NPM Install > Start.",12,GREEN);logs.setTypeface(Typeface.MONOSPACE);logs.setTextIsSelectable(true);logs.setPadding(dp(12),dp(12),dp(12),dp(12));consoleScroll.addView(logs);add(terminalCard,consoleScroll,300);
        consoleScroll.setOnTouchListener((v,event)->{int a=event.getActionMasked();v.getParent().requestDisallowInterceptTouchEvent(a!=MotionEvent.ACTION_UP&&a!=MotionEvent.ACTION_CANCEL);return false;});
        space(terminalCard,8);LinearLayout io=row();stdin=input("Input console / pairing");io.addView(stdin,new LinearLayout.LayoutParams(0,dp(48),3));button(io,"Kirim",()->{RunnerService.input(stdin.getText().toString());stdin.setText("");},true);add(terminalCard,io,-2);
        add(outer,terminalCard,-2);
        if(state!=null&&state.getString("zipUri")!=null){pendingZip=Uri.parse(state.getString("zipUri"));pendingName=state.getString("zipName","bot.zip");zipLabel.setText(pendingName);}
        projects.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){if(pos>=0&&pos<names.length)guessEntry(names[pos]);}});
        loadProjects(null);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},10);
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);if(pendingZip!=null){out.putString("zipUri",pendingZip.toString());out.putString("zipName",pendingName);}}
    @Override protected void onDestroy(){if(pendingStage!=null){ProjectFiles.Stage stage=pendingStage;pendingStage=null;new Thread(stage::discard,"vyora-cleanup").start();}super.onDestroy();}
    @Override protected void onStart(){super.onStart();handler.post(refresh);}
    @Override protected void onStop(){handler.removeCallbacks(refresh);super.onStop();}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void loadProjects(String select){
        File[] folders=ProjectFiles.root(this).listFiles(f->f.isDirectory()&&!f.getName().startsWith(".")&&new File(f,"package.json").isFile());
        if(folders==null)folders=new File[0];Arrays.sort(folders,Comparator.comparing(File::getName));
        names=new String[folders.length];for(int x=0;x<folders.length;x++)names[x]=folders[x].getName();
        ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names);projects.setAdapter(a);
        if(select!=null)for(int x=0;x<names.length;x++)if(names[x].equals(select)){projects.setSelection(x);break;}
    }
    String selected(){int i=projects.getSelectedItemPosition();return i>=0&&i<names.length?names[i]:null;}
    File selectedRoot()throws IOException{String n=selected();if(n==null)throw new IOException("Import proyek terlebih dahulu");return ProjectFiles.safe(ProjectFiles.root(this),n);}
    void guessEntry(String n){try{
        File root=ProjectFiles.safe(ProjectFiles.root(this),n);
        org.json.JSONObject pkg=new org.json.JSONObject(new String(Files.readAllBytes(new File(root,"package.json").toPath()),StandardCharsets.UTF_8));
        String main=pkg.optString("main","index.js");entry.setText(main.isEmpty()?"index.js":main);
    }catch(Exception e){entry.setText("index.js");}}
    void pickZip(){if(loading||RunnerService.busy()){toast("Hentikan proses terlebih dahulu");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,IMPORT);}
    void pickBackup(){if(loading||RunnerService.busy()){toast("Stop bot sebelum backup");return;}backupName=selected();if(backupName==null){toast("Pilih proyek");return;}new AlertDialog.Builder(this).setTitle("Backup privat").setMessage("Backup mencakup source, database dan session jika ada. Session bersifat rahasia; jangan bagikan ZIP.").setNegativeButton("Batal",null).setPositiveButton("Lanjut",(d,w)->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,backupName+"-backup.zip");startActivityForResult(i,BACKUP);}).show();}
    String displayName(Uri uri){try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return "bot.zip";}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(request==IMPORT){
            if(loading||RunnerService.busy()){toast("Hentikan proses terlebih dahulu");return;}
            if(pendingZip!=null&&!pendingZip.equals(uri)){
                try{getContentResolver().releasePersistableUriPermission(pendingZip,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            }
            try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            pendingZip=uri;pendingName=displayName(uri);zipLabel.setText(pendingName);
            importStatus.setText("ZIP dipilih. Tekan Extract / Unzip.");extractButton.setEnabled(true);
        }
        else if(request==BACKUP){
            if(loading||RunnerService.busy()){toast("Hentikan proses dahulu");return;}
            loading=true;String n=backupName;
            new Thread(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("Tujuan tidak bisa ditulis");ProjectFiles.backup(ProjectFiles.safe(ProjectFiles.root(this),n),out);runOnUiThread(()->toast("Backup selesai"));}catch(Exception e){runOnUiThread(()->toast(e.getMessage()));}finally{runOnUiThread(()->loading=false);}}).start();
        }
    }
    void extractZip(){
        if(pendingZip==null){toast("Pilih ZIP dahulu");return;}
        if(loading||RunnerService.busy()){toast("Hentikan proses terlebih dahulu");return;}
        loading=true;uploadButton.setEnabled(false);extractButton.setEnabled(false);
        importProgress.setVisibility(View.VISIBLE);importStatus.setText("Mengekstrak ZIP…");
        Uri uri=pendingZip;String name=pendingName;
        new Thread(()->{
            try(InputStream in=getContentResolver().openInputStream(uri)){
                if(in==null)throw new IOException("File tidak bisa dibaca");
                ProjectFiles.Stage stage=ProjectFiles.stageZip(this,in,name,(entries,bytes)->runOnUiThread(()->{
                    if(!isDestroyed())importStatus.setText(String.format(Locale.US,"Mengekstrak: %,d entri • %.1f MB",entries,bytes/1048576.0));
                }));
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()){new Thread(stage::discard,"vyora-cleanup").start();return;}
                    pendingStage=stage;importProgress.setVisibility(View.GONE);
                    if(stage.candidates.size()==1){finishExtract(stage.candidates.get(0));return;}
                    importStatus.setText("Pilih folder yang berisi bot.");
                    String[] choices=new String[stage.candidates.size()];
                    for(int i=0;i<choices.length;i++)choices[i]=stage.label(stage.candidates.get(i));
                    new AlertDialog.Builder(this).setTitle("Pilih folder proyek").setItems(choices,(d,w)->finishExtract(stage.candidates.get(w)))
                        .setNegativeButton("Batal",(d,w)->cancelExtract()).setOnCancelListener(d->cancelExtract()).show();
                });
            }catch(Exception e){runOnUiThread(()->endImport("Ekstrak gagal: "+e.getMessage()));}
        },"vyora-extract").start();
    }
    void cancelExtract(){
        ProjectFiles.Stage stage=pendingStage;pendingStage=null;importStatus.setText("Membersihkan file sementara…");
        new Thread(()->{if(stage!=null)stage.discard();runOnUiThread(()->endImport("Ekstraksi dibatalkan."));},"vyora-cleanup").start();
    }
    void finishExtract(File source){
        ProjectFiles.Stage stage=pendingStage;pendingStage=null;if(stage==null)return;
        importProgress.setVisibility(View.VISIBLE);importStatus.setText("Menyimpan proyek…");
        new Thread(()->{
            try{
                File f=stage.finish(source);
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    loadProjects(f.getName());zipLabel.setText(f.getName());
                    if(pendingZip!=null)try{getContentResolver().releasePersistableUriPermission(pendingZip,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
                    pendingZip=null;pendingName=null;
                    endImport("Ekstrak berhasil. Proyek siap untuk NPM Install.");toast("Ekstrak berhasil: "+f.getName());
                });
            }catch(Exception e){stage.discard();runOnUiThread(()->endImport("Gagal menyimpan: "+e.getMessage()));}
        },"vyora-finish").start();
    }
    void endImport(String message){loading=false;if(isDestroyed())return;importProgress.setVisibility(View.GONE);importStatus.setText(message);uploadButton.setEnabled(!RunnerService.busy());extractButton.setEnabled(pendingZip!=null&&!RunnerService.busy());}
    void run(String operation){if(loading||RunnerService.busy()){toast("Proses lain masih aktif");return;}String name=selected();if(name==null){toast("Import ZIP dulu");return;}if(!RunnerService.runtimeReady(this)){toast("Runtime Node belum dipaketkan");return;}
        Runnable launch=()->{Intent i=new Intent(this,RunnerService.class).setAction(RunnerService.ACTION_RUN).putExtra("project",name).putExtra("operation",operation).putExtra("entry",entry.getText().toString());startForegroundService(i);};
        if(operation.equals("version"))launch.run();else new AlertDialog.Builder(this).setTitle("Jalankan kode lokal?").setMessage("Kode dan script dependency dapat membaca file privat runner dan mengakses internet. Lanjutkan hanya untuk SC tepercaya.").setNegativeButton("Batal",null).setPositiveButton("Jalankan",(d,w)->launch.run()).show();
    }
    void stop(){if(RunnerService.busy())startService(new Intent(this,RunnerService.class).setAction(RunnerService.ACTION_STOP));else toast("Tidak ada proses aktif");}
    void files(){if(loading){toast("Tunggu proses ekstraksi atau backup selesai");return;}try{browse(selectedRoot(),selectedRoot());}catch(Exception e){toast(e.getMessage());}}
    void browse(File root,File dir){
        File[] children=dir.listFiles(f->!Files.isSymbolicLink(f.toPath()));if(children==null)return;Arrays.sort(children,Comparator.comparing(File::getName));
        String[] labels=new String[children.length+(dir.equals(root)?0:1)];int offset=dir.equals(root)?0:1;if(offset==1)labels[0]="← ..";
        for(int i=0;i<children.length;i++)labels[i+offset]=(children[i].isDirectory()?"[DIR] ":"")+children[i].getName();
        new AlertDialog.Builder(this).setTitle(dir.getName()).setItems(labels,(d,w)->{if(offset==1&&w==0){browse(root,dir.getParentFile());return;}File f=children[w-offset];if(f.isDirectory())browse(root,f);else manage(root,dir,f);}).setNeutralButton("Kelola folder",(d,w)->{if(dir.equals(root)){toast("Folder proyek utama tidak dapat diubah dari sini");browse(root,dir);}else manage(root,dir.getParentFile(),dir);}).setNegativeButton("Tutup",null).show();
    }
    void manage(File root,File parent,File file){
        String[] choices=file.isDirectory()?new String[]{"Buka folder","Ganti nama","Hapus"}:new String[]{"Buka / edit","Ganti nama","Hapus"};
        new AlertDialog.Builder(this).setTitle(file.getName()).setItems(choices,(d,w)->{
            if(w==0){if(file.isDirectory())browse(root,file);else edit(file);return;}
            if(loading||RunnerService.busy()){toast("Stop proses sebelum mengubah file");return;}
            if(w==1){
                EditText name=new EditText(this);name.setSingleLine(true);name.setText(file.getName());name.selectAll();
                new AlertDialog.Builder(this).setTitle("Ganti nama").setView(name).setNegativeButton("Batal",null).setPositiveButton("Simpan",(di,which)->{
                    try{
                        if(loading||RunnerService.busy())throw new IOException("Proses sedang aktif");
                        String n=name.getText().toString().trim();
                        if(n.isEmpty()||n.equals(".")||n.equals("..")||n.contains("/")||n.contains("\\"))throw new IOException("Nama tidak valid");
                        File dest=ProjectFiles.safe(root,root.toPath().relativize(new File(parent,n).toPath()).toString());
                        if(dest.exists())throw new IOException("Nama sudah ada");
                        if(!file.renameTo(dest))throw new IOException("Gagal mengganti nama");
                        toast("Nama diperbarui");
                    }catch(Exception e){toast(e.getMessage());}
                    browse(root,parent);
                }).show();
            }else new AlertDialog.Builder(this).setTitle("Hapus "+file.getName()+"?").setMessage("File atau folder akan dihapus permanen. Pastikan sudah ada backup.").setNegativeButton("Batal",null).setPositiveButton("Hapus",(di,which)->{
                if(loading||RunnerService.busy()){toast("Proses sedang aktif");return;}
                loading=true;new Thread(()->{ProjectFiles.deleteTree(file);runOnUiThread(()->{loading=false;if(!isDestroyed()){toast(file.exists()?"Tidak semua file berhasil dihapus":"Dihapus");loadProjects(root.getName());browse(root,parent);}});},"vyora-delete").start();
            }).show();
        }).setNegativeButton("Kembali",(d,w)->browse(root,parent)).show();
    }
    void edit(File file){if(loading||RunnerService.busy()){toast("Stop proses sebelum edit");return;}try{
        String n=file.getName().toLowerCase(Locale.ROOT);if(!(n.endsWith(".js")||n.endsWith(".cjs")||n.endsWith(".mjs")||n.endsWith(".json")||n.endsWith(".txt")||n.endsWith(".md")||n.endsWith(".env")||n.endsWith(".yml")||n.endsWith(".yaml"))||file.length()>1000000){toast("Editor hanya untuk file teks hingga 1 MB");return;}
        EditText field=new EditText(this);field.setTypeface(Typeface.MONOSPACE);field.setTextSize(12);field.setGravity(Gravity.TOP);field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);field.setText(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));ScrollView scroll=new ScrollView(this);scroll.addView(field);
        new AlertDialog.Builder(this).setTitle(file.getName()).setView(scroll).setNegativeButton("Batal",null).setPositiveButton("Simpan",(d,w)->{try{if(loading||RunnerService.busy())throw new IOException("Proses sedang aktif");Files.write(file.toPath(),field.getText().toString().getBytes(StandardCharsets.UTF_8));toast("Tersimpan");}catch(Exception e){toast(e.getMessage());}}).show();
    }catch(Exception e){toast(e.getMessage());}}
}
