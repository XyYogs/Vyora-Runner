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
    private static final int IMPORT=100, BACKUP=101, EXPORT_LOG=102;
    private final int BG=0xff0b0d17, PANEL=0xff171a2a, FG=0xfff3f1ff, MINT=0xffae92ff, MUTED=0xffa5a8bb, BORDER=0xff303449, GREEN=0xff77e4b2, RED=0xffff9d9d;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView status, runtime, logs, zipLabel, importStatus, cpuValue, memoryValue, uptimeValue, retryValue, activeLabel, projectCount, terminalState, processLabel;
    private CheckBox autoRestart;
    private ScrollView page;
    private LinearLayout[] screens;
    private Button[] tabs;
    private final List<Button> launchButtons=new ArrayList<>(),stopButtons=new ArrayList<>();
    private int currentTab=0;
    private String pendingLog;
    private Button uploadButton, extractButton, recoverButton;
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
        boolean busy=RunnerService.busy();
        if(!loading){
            String state=busy?RunnerService.status():RunnerService.lastExit()==Integer.MIN_VALUE?"Idle":"Exit "+RunnerService.lastExit();
            status.setText(state);status.setTextColor(busy?GREEN:RunnerService.lastExit()!=Integer.MIN_VALUE&&RunnerService.lastExit()!=0?RED:MUTED);
            terminalState.setText(state);
        }
        boolean ready=RunnerService.runtimeReady(MainActivity.this);
        runtime.setText(ready?"Node.js tersedia • ARM64":"Runtime Node belum tersedia");
        runtime.setTextColor(ready?GREEN:MUTED);
        uploadButton.setEnabled(!loading&&!busy);
        extractButton.setEnabled(pendingZip!=null&&!loading&&!busy);
        recoverButton.setEnabled(pendingZip!=null&&!loading&&!busy);
        projects.setEnabled(!loading&&!busy);
        autoRestart.setEnabled(!loading&&!busy);
        for(Button b:launchButtons)b.setEnabled(!loading&&!busy&&ready&&selected()!=null);
        for(Button b:stopButtons)b.setEnabled(busy);
        MonitorSnapshot snap=RunnerService.metrics();
        cpuValue.setText(snap.cpuText());memoryValue.setText(snap.memoryText());
        uptimeValue.setText(formatUptime(RunnerService.uptime()));
        retryValue.setText(RunnerService.retries()+"/"+RetryPolicy.MAX_RETRIES);
        processLabel.setText(snap.processes==0?"Telemetri belum tersedia":snap.processes+" proses Node • RAM RSS gabungan");
        activeLabel.setText(busy?"Aktif: "+RunnerService.activeProject()+" • "+RunnerService.activeOperation():"Tidak ada proses aktif");
        if(currentTab==2){
            String current=RunnerService.console();
            if(!current.equals(previousLog)){
                boolean atBottom=consoleScroll.getChildAt(0).getBottom()-consoleScroll.getHeight()-consoleScroll.getScrollY()<dp(50);
                logs.setText(current.isEmpty()?"Belum ada output. Jalankan bot dari Dashboard.":current);
                previousLog=current;
                if(atBottom)consoleScroll.post(()->consoleScroll.fullScroll(View.FOCUS_DOWN));
            }
        }
        handler.postDelayed(this,500);
    }};
    private String formatUptime(long millis){
        long sec=millis/1000;return String.format(Locale.US,"%02d:%02d:%02d",sec/3600,(sec/60)%60,sec%60);
    }
    private TextView metric(LinearLayout r,String name,String initial){
        LinearLayout tile=column();tile.setPadding(dp(12),dp(10),dp(10),dp(10));tile.setBackground(shape(0xff101321,BORDER,12));
        TextView caption=text(name,12,MUTED);add(tile,caption,-2);space(tile,6);
        TextView value=text(initial,22,FG);value.setTypeface(Typeface.DEFAULT,Typeface.BOLD);add(tile,value,-2);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(tile,p);
        return value;
    }
    private void showTab(int which){
        currentTab=Math.max(0,Math.min(which,2));
        for(int i=0;i<3;i++){
            screens[i].setVisibility(i==currentTab?View.VISIBLE:View.GONE);
            tabs[i].setBackground(shape(i==currentTab?MINT:PANEL,i==currentTab?0:BORDER,10));
            tabs[i].setTextColor(i==currentTab?0xff100b22:FG);
        }
        if(currentTab==2){
            String current=RunnerService.console();logs.setText(current.isEmpty()?"Belum ada output. Jalankan bot dari Dashboard.":current);previousLog=current;
            consoleScroll.post(()->consoleScroll.fullScroll(View.FOCUS_DOWN));
        }
        page.post(()->page.scrollTo(0,0));
    }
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
    Button button(LinearLayout r,String label,Runnable action,boolean primary){Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setAllCaps(false);b.setTextColor(primary?0xff100b22:FG);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setBackground(shape(primary?MINT:0xff22263a,primary?0:BORDER,10));b.setPadding(dp(4),0,dp(4),0);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(b,p);b.setOnClickListener(v->action.run());return b;}
    EditText input(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextColor(FG);e.setHintTextColor(MUTED);e.setTextSize(13);e.setPadding(dp(12),0,dp(12),0);e.setBackground(shape(0xff100d1b,BORDER,10));return e;}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        page=new ScrollView(this);page.setFillViewport(true);page.setBackgroundColor(BG);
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
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.runner_icon);mark.setScaleType(ImageView.ScaleType.FIT_CENTER);head.addView(mark,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout heading=column();heading.setPadding(dp(12),0,0,0);
        TextView title=text("VYORA Runner",23,FG);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);add(heading,title,-2);
        runtime=text("Memeriksa runtime…",12,MUTED);add(heading,runtime,-2);
        head.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView version=text("v0.3.1",12,MINT);head.addView(version,new LinearLayout.LayoutParams(-2,-2));
        add(outer,head,-2);space(outer,14);

        LinearLayout projectCard=card();LinearLayout projectHead=row();projectHead.setGravity(Gravity.CENTER_VERTICAL);
        projectCount=text("Proyek",13,MUTED);projectHead.addView(projectCount,new LinearLayout.LayoutParams(0,-2,1));
        status=text("Idle",13,MUTED);status.setTypeface(Typeface.DEFAULT,Typeface.BOLD);projectHead.addView(status,new LinearLayout.LayoutParams(-2,-2));add(projectCard,projectHead,-2);
        projects=new Spinner(this);projects.setBackgroundTintList(ColorStateList.valueOf(MINT));add(projectCard,projects,46);
        entry=input("Entrypoint, mis. index.js");entry.setText("index.js");add(projectCard,entry,44);
        add(outer,projectCard,-2);space(outer,10);

        LinearLayout nav=row();tabs=new Button[3];
        tabs[0]=button(nav,"Dashboard",()->showTab(0));tabs[1]=button(nav,"Proyek",()->showTab(1));tabs[2]=button(nav,"Terminal",()->showTab(2));
        add(outer,nav,-2);space(outer,10);
        screens=new LinearLayout[]{column(),column(),column()};
        for(LinearLayout screen:screens)add(outer,screen,-2);
        
        LinearLayout monitor=card();section(monitor,"Monitoring bot");
        activeLabel=text("Tidak ada proses aktif",13,MUTED);add(monitor,activeLabel,-2);space(monitor,6);
        LinearLayout m1=row();cpuValue=metric(m1,"CPU • 1 core","—");memoryValue=metric(m1,"RAM RSS","—");add(monitor,m1,-2);
        LinearLayout m2=row();uptimeValue=metric(m2,"Uptime","00:00:00");retryValue=metric(m2,"Restart","0/3");add(monitor,m2,-2);
        processLabel=text("Telemetri belum tersedia",11,MUTED);space(monitor,6);add(monitor,processLabel,-2);
        add(screens[0],monitor,-2);space(screens[0],12);
        LinearLayout controlCard=card();section(controlCard,"Kontrol bot");
        LinearLayout actions=row();launchButtons.add(button(actions,"NPM Install",()->run("install")));launchButtons.add(button(actions,"Start",()->run("start"),true));stopButtons.add(button(actions,"Stop",this::stop));add(controlCard,actions,-2);
        LinearLayout actions2=row();launchButtons.add(button(actions2,"NPM Start",()->run("npmstart")));launchButtons.add(button(actions2,"Node -v",()->run("version")));add(controlCard,actions2,-2);
        autoRestart=new CheckBox(this);autoRestart.setText("Auto restart saat Start gagal (maks. 3x)");autoRestart.setTextSize(12);autoRestart.setTextColor(FG);autoRestart.setButtonTintList(ColorStateList.valueOf(MINT));add(controlCard,autoRestart,-2);
        TextView autoHint=text("Khusus Start langsung; tidak berlaku untuk NPM Start atau instalasi.",11,MUTED);add(controlCard,autoHint,-2);
        add(screens[0],controlCard,-2);space(screens[0],12);
        LinearLayout shortcuts=row();button(shortcuts,"Kelola proyek",()->showTab(1));button(shortcuts,"Buka terminal",()->showTab(2));add(screens[0],shortcuts,-2);

        LinearLayout importCard=card();section(importCard,"Import proyek");
        zipLabel=text("Belum ada ZIP dipilih",13,MUTED);zipLabel.setMaxLines(2);add(importCard,zipLabel,-2);
        LinearLayout zipActions=row();uploadButton=button(zipActions,"Pilih ZIP",this::pickZip);extractButton=button(zipActions,"Extract / Unzip",this::extractZip,true);extractButton.setEnabled(false);add(importCard,zipActions,-2);
        LinearLayout recoveryActions=row();recoverButton=button(recoveryActions,"Pulihkan data backup",this::recoverBackup);recoverButton.setEnabled(false);add(importCard,recoveryActions,-2);
        importProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);importProgress.setIndeterminate(true);importProgress.setIndeterminateTintList(ColorStateList.valueOf(MINT));importProgress.setVisibility(View.GONE);add(importCard,importProgress,8);
        importStatus=text("ZIP akan diekstrak ke penyimpanan privat aplikasi.",12,MUTED);add(importCard,importStatus,-2);
        add(screens[1],importCard,-2);space(screens[1],12);
        LinearLayout projectTools=card();section(projectTools,"Kelola proyek terpilih");
        LinearLayout fileActions=row();button(fileActions,"File manager",this::files);button(fileActions,"Backup ZIP",this::pickBackup);add(projectTools,fileActions,-2);
        LinearLayout manageActions=row();button(manageActions,"Ganti nama",this::renameProject);button(manageActions,"Hapus proyek",this::deleteProject);add(projectTools,manageActions,-2);
        add(screens[1],projectTools,-2);

        LinearLayout terminalCard=card();LinearLayout statusRow=row();statusRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView terminalTitle=text("Terminal",16,FG);terminalTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);statusRow.addView(terminalTitle,new LinearLayout.LayoutParams(0,dp(34),1));
        terminalState=text("Idle",12,GREEN);statusRow.addView(terminalState,new LinearLayout.LayoutParams(-2,dp(34)));add(terminalCard,statusRow,-2);
        consoleScroll=new ScrollView(this);consoleScroll.setBackground(shape(0xff080a11,0,10));consoleScroll.setFillViewport(true);
        logs=text("Belum ada output. Jalankan bot dari Dashboard.",12,GREEN);logs.setTypeface(Typeface.MONOSPACE);logs.setTextIsSelectable(true);logs.setPadding(dp(12),dp(12),dp(12),dp(12));consoleScroll.addView(logs);
        add(terminalCard,consoleScroll,Math.max(300,Math.min(520,getResources().getConfiguration().screenHeightDp-330)));
        consoleScroll.setOnTouchListener((v,event)->{int a=event.getActionMasked();v.getParent().requestDisallowInterceptTouchEvent(a!=MotionEvent.ACTION_UP&&a!=MotionEvent.ACTION_CANCEL);return false;});
        space(terminalCard,8);LinearLayout io=row();stdin=input("Input console / pairing");io.addView(stdin,new LinearLayout.LayoutParams(0,dp(48),3));button(io,"Kirim",()->{RunnerService.input(stdin.getText().toString());stdin.setText("");},true);add(terminalCard,io,-2);
        LinearLayout logActions=row();button(logActions,"Simpan log",this::pickLog);button(logActions,"Clear",()->{RunnerService.clear();logs.setText("Log dikosongkan.");});stopButtons.add(button(logActions,"Stop",this::stop));add(terminalCard,logActions,-2);
        add(screens[2],terminalCard,-2);
        if(state!=null&&state.getString("zipUri")!=null){pendingZip=Uri.parse(state.getString("zipUri"));pendingName=state.getString("zipName","bot.zip");zipLabel.setText(pendingName);}
        projects.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){if(pos>=0&&pos<names.length){guessEntry(names[pos]);getPreferences(MODE_PRIVATE).edit().putString("selectedProject",names[pos]).apply();}}});
        String preferred=RunnerService.busy()?RunnerService.activeProject():getPreferences(MODE_PRIVATE).getString("selectedProject",null);
        loadProjects(preferred);
        if(state!=null){backupName=state.getString("backupName");autoRestart.setChecked(state.getBoolean("autoRestart",false));}
        showTab(state!=null?state.getInt("tab",0):names.length==0?1:RunnerService.busy()?2:0);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},10);
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("tab",currentTab);out.putString("backupName",backupName);out.putBoolean("autoRestart",autoRestart.isChecked());if(pendingZip!=null){out.putString("zipUri",pendingZip.toString());out.putString("zipName",pendingName);}}
    @Override protected void onDestroy(){if(pendingStage!=null){ProjectFiles.Stage stage=pendingStage;pendingStage=null;new Thread(stage::discard,"vyora-cleanup").start();}super.onDestroy();}
    @Override protected void onStart(){super.onStart();handler.post(refresh);}
    @Override protected void onStop(){handler.removeCallbacks(refresh);super.onStop();}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void loadProjects(String select){
        File[] folders=ProjectFiles.root(this).listFiles(f->f.isDirectory()&&!Files.isSymbolicLink(f.toPath())&&!f.getName().startsWith(".")&&new File(f,"package.json").isFile());
        if(folders==null)folders=new File[0];Arrays.sort(folders,Comparator.comparing(File::getName));
        projectCount.setText("Proyek • "+folders.length);names=new String[folders.length];for(int x=0;x<folders.length;x++)names[x]=folders[x].getName();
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
    void pickLog(){
        String snapshot=RunnerService.console();if(snapshot.isEmpty()){toast("Belum ada log");return;}
        new AlertDialog.Builder(this).setTitle("Simpan log terminal privat").setMessage("Log terbaru dapat berisi nomor, kode pairing atau informasi rahasia. Periksa sebelum dibagikan.")
            .setNegativeButton("Batal",null).setPositiveButton("Simpan",(d,w)->{pendingLog=snapshot;
                Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE,"vyora-log-"+System.currentTimeMillis()+".txt");startActivityForResult(i,EXPORT_LOG);
            }).show();
    }
    void renameProject(){
        if(loading||RunnerService.busy()){toast("Stop bot sebelum mengganti nama");return;}
        String n=selected();if(n==null){toast("Pilih proyek");return;}
        EditText name=input("Nama proyek");name.setText(n);name.selectAll();
        new AlertDialog.Builder(this).setTitle("Ganti nama proyek").setView(name).setNegativeButton("Batal",null).setPositiveButton("Simpan",(d,w)->{
            try{
                if(loading||RunnerService.busy())throw new IOException("Proses sedang aktif");
                String target=name.getText().toString().trim();
                if(target.equals(n))return;
                if(!target.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,99}"))throw new IOException("Gunakan huruf, angka, titik, strip atau underscore (maks. 100)");
                File root=ProjectFiles.root(this),from=ProjectFiles.safe(root,n),to=ProjectFiles.safe(root,target);
                if(to.exists()||Files.isSymbolicLink(to.toPath()))throw new IOException("Nama sudah ada");
                if(!from.renameTo(to))throw new IOException("Gagal mengganti nama");
                loadProjects(target);toast("Nama proyek diperbarui");
            }catch(Exception e){toast(e.getMessage());}
        }).show();
    }
    void deleteProject(){
        if(loading||RunnerService.busy()){toast("Stop bot sebelum menghapus proyek");return;}
        String name=selected();if(name==null){toast("Pilih proyek");return;}
        new AlertDialog.Builder(this).setTitle("Hapus "+name+"?").setMessage("Source, database, node_modules dan session proyek akan dihapus permanen. Backup ZIP terlebih dahulu.")
            .setNegativeButton("Batal",null).setPositiveButton("Hapus",(d,w)->{
                if(loading||RunnerService.busy()){toast("Proses sedang aktif");return;}
                loading=true;
                new Thread(()->{try{
                    File f=ProjectFiles.safe(ProjectFiles.root(this),name);ProjectFiles.deleteTree(f);
                    runOnUiThread(()->{if(!isDestroyed()){loadProjects(null);toast(f.exists()?"Sebagian file gagal dihapus":"Proyek dihapus");}});
                }catch(Exception e){runOnUiThread(()->toast(e.getMessage()));}finally{runOnUiThread(()->loading=false);}},"vyora-project-delete").start();
            }).show();
    }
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
        else if(request==EXPORT_LOG){
            String snapshot=pendingLog==null?RunnerService.console():pendingLog;pendingLog=null;
            new Thread(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){
                if(out==null)throw new IOException("Tujuan tidak dapat ditulis");
                out.write(snapshot.getBytes(StandardCharsets.UTF_8));runOnUiThread(()->toast("Log tersimpan"));
            }catch(Exception e){runOnUiThread(()->toast("Gagal menyimpan log: "+e.getMessage()));}},"vyora-log-export").start();
        }
        else if(request==BACKUP){
            if(loading||RunnerService.busy()){toast("Hentikan proses dahulu");return;}
            if(backupName==null){toast("Pilih proyek dan ulangi backup");return;}
            verifiedBackup(uri,backupName);
        }
    }
    private void progress(String phase,int entries,long bytes){
        runOnUiThread(()->{if(!isDestroyed())importStatus.setText(String.format(Locale.US,"%s: %,d file • %.1f MB",phase,entries,bytes/1048576.0));});
    }
    private void verifiedBackup(Uri uri,String name){
        loading=true;showTab(1);importProgress.setVisibility(View.VISIBLE);importStatus.setText("Menyiapkan backup privat…");
        new Thread(()->{
            File temp=null;
            try{
                temp=File.createTempFile("vyora-export-",".zip",getCacheDir());
                try(OutputStream out=new FileOutputStream(temp)){
                    ProjectFiles.backup(ProjectFiles.safe(ProjectFiles.root(this),name),out,(count,bytes)->progress("Membuat ZIP",count,bytes));
                }
                ZipIntegrity.Stats stats=ZipIntegrity.verify(temp,(count,bytes)->progress("Validasi CRC",count,bytes));
                byte[] expected;
                try(InputStream in=new FileInputStream(temp);OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException("Tujuan tidak bisa ditulis");
                    expected=ZipIntegrity.copyDigest(in,out,(count,bytes)->progress("Menulis backup",stats.entries,bytes));
                }
                byte[] actual;
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException("Backup tidak dapat dibaca ulang");
                    actual=ZipIntegrity.copyDigest(in,null,(count,bytes)->progress("Verifikasi hasil ekspor",stats.entries,bytes));
                }
                if(!java.security.MessageDigest.isEqual(expected,actual))throw new IOException("Isi backup hasil ekspor berbeda dari arsip asli");
                long size=temp.length();
                runOnUiThread(()->{endImport(String.format(Locale.US,"Backup terverifikasi: %,d file • %.1f MB",stats.entries,size/1048576.0));toast("Backup selesai dan terverifikasi");});
            }catch(Exception e){
                runOnUiThread(()->{endImport("Backup belum terverifikasi: "+e.getMessage());toast("Jangan hapus proyek atau uninstall. Ulangi backup.");});
            }finally{if(temp!=null)temp.delete();}
        },"vyora-verified-backup").start();
    }
    private int countFiles(File dir){
        if(!dir.exists())return 0;if(dir.isFile())return 1;
        File[] children=dir.listFiles();int n=0;if(children!=null)for(File child:children)n+=countFiles(child);return n;
    }
    void recoverBackup(){
        if(loading||RunnerService.busy()){toast("Stop bot sebelum pemulihan");return;}
        if(pendingZip==null){toast("Pilih ZIP backup yang rusak");return;}
        final String baseName=selected();if(baseName==null){toast("Import SC original Android Edition terlebih dahulu, tanpa menjalankan bot.");return;}
        final Uri backup=pendingZip;
        try{
            File base=selectedRoot();
            if(new File(base,"session/creds.json").isFile())throw new IOException("Pilih SC original yang belum pairing (proyek baru), bukan bot aktif.");
            if(!new File(base,"index.js").isFile()||!new File(base,"database").isDirectory())throw new IOException("Pilih source VYORA MD Android Edition yang bersih.");
        }catch(Exception e){toast(e.getMessage());return;}
        new AlertDialog.Builder(this).setTitle("Pulihkan data dari ZIP rusak")
            .setMessage("Buat salinan baru dari "+baseName+" lalu pulihkan file utuh dari database, database legacy, dan session. Pemindaian berhenti pada entri rusak pertama. Kredensial dan data mungkin tidak lengkap; pairing ulang bisa diperlukan. ZIP asli dan proyek dasar tidak diubah.")
            .setNegativeButton("Batal",null).setPositiveButton("Pulihkan",(d,w)->{
                if(loading||RunnerService.busy()){toast("Proses sedang aktif");return;}
                loading=true;importProgress.setVisibility(View.VISIBLE);importStatus.setText("Memindai data yang masih utuh…");
                new Thread(()->{
                    File stage=null;
                    try{
                        stage=Files.createTempDirectory(ProjectFiles.root(this).toPath(),".recovery-").toFile();
                        ZipIntegrity.Recovery report;
                        try(InputStream in=getContentResolver().openInputStream(backup)){
                            if(in==null)throw new IOException("Backup tidak dapat dibaca");
                            report=ZipIntegrity.recoverData(in,stage,(n,bytes)->progress("Memindai backup",n,bytes));
                        }
                        int sessions=countFiles(new File(stage,"session"));
                        boolean restoreSession=false;
                        File creds=new File(stage,"session/creds.json");
                        if(creds.isFile()&&creds.length()<1024*1024){
                            try{
                                org.json.JSONObject json=new org.json.JSONObject(new String(Files.readAllBytes(creds.toPath()),StandardCharsets.UTF_8));
                                restoreSession=json.optBoolean("registered",false);
                            }catch(Exception ignored){}
                        }
                        int recoverable=report.recovered-(restoreSession?0:sessions);
                        if(recoverable==0)throw new IOException("Tidak ditemukan database atau session lengkap sebelum bagian ZIP rusak. SC original tetap aman.");
                        File base=ProjectFiles.safe(ProjectFiles.root(this),baseName);
                        if(new File(base,"session/creds.json").isFile())throw new IOException("SC dasar tidak lagi bersih");
                        File recovered=ProjectFiles.recoveredProject(this,base,stage,restoreSession,(n,bytes)->progress("Membuat salinan proyek",n,bytes));
                        String detail=(report.damaged?"Pemindaian berhenti pada entri rusak; ":"")+recoverable+" file data utuh disalin. "+(restoreSession?"creds.json ikut dipulihkan; session belum dijamin lengkap.":"Session tidak dipulihkan, pairing ulang diperlukan.");
                        runOnUiThread(()->{if(isDestroyed())return;loadProjects(recovered.getName());endImport(detail);
                            new AlertDialog.Builder(this).setTitle("Salinan pemulihan dibuat").setMessage(detail+" Instal npm pada proyek baru lalu uji. Jangan hapus backup asli.").setPositiveButton("OK",null).show();});
                    }catch(Exception e){runOnUiThread(()->endImport("Pemulihan gagal: "+e.getMessage()));}
                    finally{if(stage!=null)ProjectFiles.deleteTree(stage);}
                },"vyora-recover").start();
            }).show();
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
            }catch(Exception e){runOnUiThread(()->endImport("Ekstrak gagal: "+e.getMessage()+". Jika ini backup rusak, import SC original kemudian gunakan Pulihkan data backup."));}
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
                    loadProjects(f.getName());zipLabel.setText(f.getName());showTab(0);
                    if(pendingZip!=null)try{getContentResolver().releasePersistableUriPermission(pendingZip,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
                    pendingZip=null;pendingName=null;
                    endImport("Ekstrak berhasil. Proyek siap untuk NPM Install.");toast("Ekstrak berhasil: "+f.getName());
                });
            }catch(Exception e){stage.discard();runOnUiThread(()->endImport("Gagal menyimpan: "+e.getMessage()));}
        },"vyora-finish").start();
    }
    void endImport(String message){loading=false;if(isDestroyed())return;importProgress.setVisibility(View.GONE);importStatus.setText(message);uploadButton.setEnabled(!RunnerService.busy());extractButton.setEnabled(pendingZip!=null&&!RunnerService.busy());}
    void run(String operation){if(loading||RunnerService.busy()){toast("Proses lain masih aktif");return;}String name=selected();if(name==null){toast("Import ZIP dulu");return;}if(!RunnerService.runtimeReady(this)){toast("Runtime Node belum dipaketkan");return;}
        final String commandEntry=entry.getText().toString();final boolean auto=autoRestart.isChecked()&&operation.equals("start");
        Runnable launch=()->{if(loading||RunnerService.busy()){toast("Proses lain masih aktif");return;}
            Intent i=new Intent(this,RunnerService.class).setAction(RunnerService.ACTION_RUN).putExtra("project",name).putExtra("operation",operation).putExtra("entry",commandEntry).putExtra("autoRestart",auto);
            startForegroundService(i);showTab(2);
        };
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


