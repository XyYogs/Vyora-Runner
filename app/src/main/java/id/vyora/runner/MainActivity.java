package id.vyora.runner;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.PixelFormat;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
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
import java.util.concurrent.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

public final class MainActivity extends Activity {
    private static final int IMPORT=100, BACKUP=101, EXPORT_LOG=102, SMART_UPDATE=105, EXPORT_DOCTOR=107;
    private final int BG=0xff10101d, PANEL=0xff1c1a2d, FG=0xfff6f1ff, MUTED=0xffbdb4d0, BORDER=0xff38334f, RED=0xffffa5b9, FIELD=0xff111120;
    private int MINT=0xffc5a7ff, GREEN=0xffede4ff;
    private final int SUCCESS=0xff86e2ca;
    private TextView greeting,heroStatus;
    private LinearLayout importProgressRow;
    private PanelMode panelMode;
    private LinearLayout projectCard,header,terminalHost,heroCard;
    private TextView terminalProject,projectStats,dependencyStats,emptyProject,graphStatus,fontLabel,entryLabel;
    private Button fullButton,refreshStats,storageScanButton,storageCleanButton;
    private TextView storageSummary,storageBreakdown;
    private LinearLayout storageCard;
    private boolean storageBusy;
    private StorageAudit.Report storageReport;
    private boolean fullscreen=false,imeVisible=false,followLog=true,terminalProblems=false;
    private String terminalQuery="";
    private TerminalPalette.Kind terminalKind;
    private boolean revealLog=false,compactLog=true;

    private Button problemFilter,searchFilter;
    private LinearLayout clockCard,clockGrid;
    private ImageView heroPortrait;
    private android.graphics.drawable.Animatable liveVyora;
    private int logFont=12;
    private TrendView cpuTrend,ramTrend;
    private long lastTrendAt=0,lastTrendUptime=0;
    private String trendProject="";
    private final ExecutorService statWorker=Executors.newSingleThreadExecutor();
    private Future<?> statTask;
    private int statGeneration=0;
    private final List<Button> manageButtons=new ArrayList<>();
    private final int ACCENT_INK=0xff1e1031;
    private LinearLayout bottomNav;
    private TextView screenTitle;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView status, runtime, logs, zipLabel, importStatus, cpuValue, memoryValue, uptimeValue, retryValue, activeLabel, projectCount, terminalState, processLabel;
    private CheckBox autoRestart;
    private ScrollView page;
    private LinearLayout[] screens;
    private Button[] tabs;
    private final List<Button> launchButtons=new ArrayList<>(),stopButtons=new ArrayList<>();
    private int currentTab=0;
    private String pendingLog, pendingDiagnostic;
    private Button uploadButton, extractButton, recoverButton;
    private ProgressBar importProgress;
    private Uri pendingZip, panelZip;
    private String panelZipName;
    private boolean panelZipPicking;
    private String pendingName;
    private ProjectFiles.Stage pendingStage;
    private EditText entry, stdin;
    private Spinner projects;
    private ScrollView consoleScroll;
    private String[] names=new String[0];
    private String previousLog="", backupName, updateTarget;
    private boolean loading=false, lowResourceMode=false, uiActive=false;
    private final Runnable refresh=new Runnable(){public void run(){
        boolean busy=RunnerService.busy();
        if(loading){status.setText("Memproses…");status.setTextColor(MINT);}else{
            String state=localState(busy);
            int tone=busy?SUCCESS:RunnerService.lastExit()!=Integer.MIN_VALUE&&RunnerService.lastExit()!=0?RED:MUTED;
            if(!state.contentEquals(status.getText()))status.setText(state);
            status.setTextColor(tone);
            terminalState.setText(busy&&"install".equals(RunnerService.activeOperation())?state+" · "+formatUptime(RunnerService.uptime()):state);terminalState.setTextColor(tone);
        }
        boolean ready=RunnerService.runtimeReady(MainActivity.this);
        runtime.setText(ready?"●  Node.js siap  ·  ARM64":"○  Runtime belum tersedia");
        runtime.setTextColor(ready?SUCCESS:MUTED);
        String welcome=greetingText();if(!welcome.contentEquals(greeting.getText()))greeting.setText(welcome);
        String hero=loading?"Vyora sedang menyiapkan proyekmu…":busy?("install".equals(RunnerService.activeOperation())?"Vyora sedang memasang dependensi…":"Vyora sedang menjaga prosesmu."):!ready?"Runtime belum tersedia.":selected()==null?"Pilih ZIP untuk memulai.":RunnerService.lastExit()!=Integer.MIN_VALUE&&RunnerService.lastExit()!=0?"Ada masalah. Yuk, periksa Terminal.":"Vyora siap menemanimu.";
        if(!hero.contentEquals(heroStatus.getText())){heroStatus.setText(hero);heroStatus.setTextColor(!busy&&!loading&&RunnerService.lastExit()!=Integer.MIN_VALUE&&RunnerService.lastExit()!=0?RED:busy?SUCCESS:MUTED);if(!lowResourceMode&&currentTab==0&&heroPortrait!=null){heroPortrait.animate().cancel();heroPortrait.setAlpha(.8f);heroPortrait.animate().alpha(1f).setDuration(220).start();}}
        importProgressRow.setVisibility(importProgress.getVisibility()==View.VISIBLE?View.VISIBLE:View.GONE);
        uploadButton.setEnabled(!loading&&!busy);
        extractButton.setEnabled(pendingZip!=null&&!loading&&!busy);
        recoverButton.setEnabled(pendingZip!=null&&!loading&&!busy);
        projects.setEnabled(!loading&&!busy);
        autoRestart.setEnabled(!loading&&!busy);
        for(Button b:launchButtons)b.setEnabled(!loading&&!busy&&ready&&selected()!=null&&(panelMode==null||!panelMode.locked()));
        if(panelMode!=null)panelMode.tick(currentTab==4);
        for(Button b:stopButtons)b.setEnabled(busy&&!RunnerService.maintenance());
        for(Button b:manageButtons)b.setEnabled(!loading&&!busy&&selected()!=null);
        refreshStats.setEnabled(!loading&&selected()!=null);
        if(storageScanButton!=null){
            storageScanButton.setEnabled(!loading&&!storageBusy);
            storageCleanButton.setEnabled(!loading&&!storageBusy&&!busy&&storageReport!=null&&storageReport.npmBytes>0&&(panelMode==null||!panelMode.locked()));
        }
        emptyProject.setVisibility(selected()==null?View.VISIBLE:View.GONE);
        projects.setVisibility(selected()==null?View.GONE:View.VISIBLE);
        entry.setVisibility(selected()==null?View.GONE:View.VISIBLE);entryLabel.setVisibility(selected()==null?View.GONE:View.VISIBLE);
        MonitorSnapshot snap=RunnerService.metrics();
        updateTrends(snap,busy);
        cpuValue.setText(snap.cpuText());memoryValue.setText(snap.memoryText());
        uptimeValue.setText(formatUptime(RunnerService.uptime()));
        retryValue.setText(RunnerService.retries()+"/"+RetryPolicy.MAX_RETRIES);
        processLabel.setText(snap.processes==0?(busy?"Menunggu data penggunaan…":"Mulai bot untuk melihat penggunaan"):snap.processes+" proses Node • RAM RSS gabungan");
        activeLabel.setText(busy?"Aktif: "+RunnerService.activeProject()+" • "+RunnerService.activeOperation():"Tidak ada proses aktif");
        terminalProject.setText((busy?"Aktif: "+RunnerService.activeProject()+" · "+RunnerService.activeOperation():selected()==null?"Belum ada proyek":selected())+(revealLog?" · Data asli":" · Data tersamar"));
        if(currentTab==2){
            String current=RunnerService.console();
            if(!current.equals(previousLog)){
                boolean atBottom=consoleScroll.getChildAt(0).getBottom()-consoleScroll.getHeight()-consoleScroll.getScrollY()<dp(50);
                renderTerminal(current);
                previousLog=current;
                if(followLog&&atBottom)consoleScroll.post(()->consoleScroll.fullScroll(View.FOCUS_DOWN));
            }
        }
        if(uiActive)handler.postDelayed(this,LitePolicy.refreshMs(lowResourceMode,currentTab,loading||storageBusy||RunnerService.maintenance()));
    }};
    private String localState(boolean busy){
        if(!busy)return RunnerService.lastExit()==Integer.MIN_VALUE?"Siap / berhenti":RunnerService.lastExit()==0?"Proses selesai":"Proses gagal (Exit "+RunnerService.lastExit()+")";
        String state=RunnerService.status();
        if(state.startsWith("Restart"))return "Memulai ulang · "+RunnerService.retries();
        if(state.equals("Stopping"))return "Menghentikan…";
        if(RunnerService.maintenance())return "Memperbarui proyek";
        if(state.equals("Preparing"))return "Menyiapkan…";
        switch(RunnerService.activeOperation()){
            case "install":return "Memasang npm";
            case "version":return "Memeriksa Node";
            case "start":case "npmstart":return "Bot berjalan";
            default:return "Proses aktif";
        }
    }
    private void renderTerminal(String raw){
        if(raw.isEmpty()&&!terminalProblems&&terminalQuery.isEmpty()){logs.setText("Belum ada output. Jalankan bot dari Dashboard.");return;}
        logs.setText(TerminalStyle.render(raw,terminalProblems,terminalQuery,terminalKind,revealLog,compactLog));
    }
    private void filterTerminal(){
        if(problemFilter!=null)problemFilter.setText(terminalProblems?"Masalah ✓":terminalKind!=null?"Filter aktif":"Semua log");
        if(searchFilter!=null)searchFilter.setText(terminalQuery.isEmpty()?"Cari log":"Cari ✓");
        renderTerminal(RunnerService.console());
        consoleScroll.post(()->consoleScroll.fullScroll(View.FOCUS_DOWN));
    }
    private void logOptions(){
        String[] actions={revealLog?"Sembunyikan data pribadi":"Tampilkan log asli / pairing",compactLog?"Tampilkan detail teknis":"Ringkas banner dan pesan teknis","Lihat detail plugin gagal","Reset semua filter"};
        new AlertDialog.Builder(this).setTitle("Opsi terminal").setItems(actions,(d,w)->{
            if(w==0)toggleLogPrivacy();else if(w==1){compactLog=!compactLog;filterTerminal();}
            else if(w==2)legacyDetails();else{terminalKind=null;terminalProblems=false;terminalQuery="";filterTerminal();}
        }).setNegativeButton("Tutup",null).show();
    }
    private void toggleLogPrivacy(){
        if(revealLog){revealLog=false;filterTerminal();return;}
        new AlertDialog.Builder(this).setTitle("Tampilkan data asli?")
            .setMessage("Log dapat memuat nomor, email, token dan kode pairing. Jangan rekam atau bagikan layar ini. Penyembunyian aktif kembali saat keluar Terminal.")
            .setNegativeButton("Batal",null).setPositiveButton("Tampilkan",(d,w)->{revealLog=true;filterTerminal();}).show();
    }
    private void legacyDetails(){
        String name=RunnerService.busy()?RunnerService.activeProject():selected();
        if(name==null||name.isEmpty()){toast("Pilih proyek dulu");return;}
        new Thread(()->{
            try{
                File root=ProjectFiles.safe(ProjectFiles.root(this),name);
                File detail=ProjectFiles.safe(root,"tmp/legacy-failed.log");
                if(!detail.isFile())throw new IOException("Laporan belum ada");
                byte[] bytes;try(InputStream in=new FileInputStream(detail)){bytes=new byte[65536];int n=0,r;while(n<bytes.length&&(r=in.read(bytes,n,bytes.length-n))>0)n+=r;bytes=Arrays.copyOf(bytes,n);}
                String report=LogPrivacy.mask(TerminalPalette.plain(new String(bytes,StandardCharsets.UTF_8)));
                runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())new AlertDialog.Builder(this).setTitle("Detail plugin gagal · maks. 64 KiB").setMessage(report).setPositiveButton("Tutup",null).show();});
            }catch(Exception e){runOnUiThread(()->toast("Detail belum tersedia. Periksa file tmp/legacy-failed.log pada proyek."));}
        },"vyora-detail").start();
    }
    private void searchTerminal(){
        EditText field=input("Kata kunci log");field.setText(terminalQuery);field.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle("Cari pada terminal").setView(field)
          .setNegativeButton("Batal",null).setNeutralButton("Reset",(d,w)->{terminalQuery="";filterTerminal();})
          .setPositiveButton("Cari",(d,w)->{terminalQuery=field.getText().toString().trim();filterTerminal();}).show();
    }
    private boolean doctorRunning;
    private void runDoctor(){
        if(doctorRunning){toast("Pemeriksaan masih berjalan");return;}
        if(loading||RunnerService.busy()){toast("Stop proses sebelum memeriksa runtime");return;}
        doctorRunning=true;
        final Context context=getApplicationContext();
        new Thread(()->{
            String report;
            try{report=RuntimeDoctor.inspect(context);}catch(Exception e){report="Pemeriksaan gagal ("+e.getClass().getSimpleName()+")";}
            final String snapshot=report;
            runOnUiThread(()->{
                doctorRunning=false;
                if(isDestroyed()||isFinishing())return;
                showDiagnostic(snapshot);
            });
        },"vyora-doctor").start();
    }
    private void quickHealth(){
        try{showDiagnostic(RuntimeDoctor.deviceHealth(getApplicationContext()));}
        catch(Exception e){toast("Kesehatan perangkat tidak tersedia");}
    }
    private void showDiagnostic(String report){
        new AlertDialog.Builder(this).setTitle("♔ VYORA Runtime Doctor").setMessage(report)
            .setNeutralButton("Salin",(d,w)->{
                android.content.ClipboardManager clip=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                clip.setPrimaryClip(ClipData.newPlainText("Runtime Doctor",report));toast("Laporan disalin");
            }).setNegativeButton("Simpan",(d,w)->{
                pendingDiagnostic=report;
                Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE,"vyora-diagnostic-"+System.currentTimeMillis()+".txt");
                startActivityForResult(i,EXPORT_DOCTOR);
            }).setPositiveButton("Tutup",null).show();
    }
    private void requestNotificationPermission(){
        if(!isFinishing()&&!isDestroyed()&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},10);
    }
    private void refreshClocks(){
        if(clockCard==null)return;
        SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        clockCard.setVisibility(prefs.getBoolean("worldClockVisible",true)?View.VISIBLE:View.GONE);
        clockGrid.removeAllViews();
        List<String> zones=WorldClock.selection(prefs.getString("worldClockZones",WorldClock.DEFAULT));
        String fmt=WorldClock.timeFormat(prefs.getBoolean("worldClock24",true));
        LinearLayout r=null;
        for(int i=0;i<zones.size();i++){
            if(i%2==0){r=row();add(clockGrid,r,-2);}
            String zone=zones.get(i);
            LinearLayout tile=column();tile.setPadding(dp(11),dp(10),dp(10),dp(10));tile.setBackground(shape(FIELD,BORDER,14));
            add(tile,text(WorldClock.name(zone),13,GREEN),-2);space(tile,3);
            TextClock clock=new TextClock(this);clock.setTimeZone(zone);clock.setFormat12Hour(fmt);clock.setFormat24Hour(fmt);
            clock.setTextColor(FG);clock.setTypeface(Typeface.MONOSPACE);clock.setSingleLine(true);clock.setTextSize(19);
            clock.setAutoSizeTextTypeUniformWithConfiguration(12,19,1,android.util.TypedValue.COMPLEX_UNIT_SP);add(tile,clock,32);
            TextClock date=new TextClock(this);date.setTimeZone(zone);date.setFormat12Hour(WorldClock.dateFormat());date.setFormat24Hour(WorldClock.dateFormat());
            date.setTextColor(MUTED);date.setTextSize(11);add(tile,date,-2);
            LinearLayout.LayoutParams weight=new LinearLayout.LayoutParams(0,-2,1);weight.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(tile,weight);
        }
        if(zones.size()%2!=0&&r!=null)r.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
    }
    private void chooseClockCities(){
        SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        List<String> current=WorldClock.selection(prefs.getString("worldClockZones",WorldClock.DEFAULT));
        boolean[] checked=new boolean[WorldClock.ZONES.length];
        for(int i=0;i<checked.length;i++)checked[i]=current.contains(WorldClock.ZONES[i]);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Jam dunia · pilih maks. "+WorldClock.MAX+" kota")
            .setMultiChoiceItems(WorldClock.CITIES,checked,(d,w,on)->checked[w]=on)
            .setNegativeButton("Batal",null).setPositiveButton("Simpan",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            List<String> selected=new ArrayList<>();for(int i=0;i<checked.length;i++)if(checked[i])selected.add(WorldClock.ZONES[i]);
            if(selected.isEmpty()||selected.size()>WorldClock.MAX){toast("Pilih 1–"+WorldClock.MAX+" kota");return;}
            prefs.edit().putString("worldClockZones",String.join(",",selected)).apply();refreshClocks();dialog.dismiss();
        }));
        dialog.show();
    }
    private String formatUptime(long millis){
        long sec=millis/1000;return String.format(Locale.US,"%02d:%02d:%02d",sec/3600,(sec/60)%60,sec%60);
    }
    private TextView metric(LinearLayout r,String name,String initial,int color){
        LinearLayout tile=column();tile.setPadding(dp(13),dp(12),dp(10),dp(12));tile.setBackground(shape(FIELD,BORDER,14));
        TextView caption=text(name,11,MUTED);caption.setLetterSpacing(.035f);add(tile,caption,-2);space(tile,7);
        TextView value=text(initial,23,color);value.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));value.setMaxLines(1);value.setAutoSizeTextTypeUniformWithConfiguration(14,23,1,android.util.TypedValue.COMPLEX_UNIT_SP);add(tile,value,32);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(tile,p);
        return value;
    }
    private void jumpTo(View view){
        Rect r=new Rect();view.getDrawingRect(r);page.offsetDescendantRectToMyCoords(view,r);page.smoothScrollTo(0,r.top);
    }
    private void showTab(int which){
        if(which!=2){fullscreen=false;revealLog=false;}
        currentTab=Math.max(0,Math.min(which,4));
        String[] labels={"Dashboard","Proyek","Terminal","Pengaturan","Pterodactyl"};
        page.setVisibility(currentTab==2?View.GONE:View.VISIBLE);
        terminalHost.setVisibility(currentTab==2?View.VISIBLE:View.GONE);
        projectCard.setVisibility(currentTab<2?View.VISIBLE:View.GONE);
        if(heroCard!=null)heroCard.setVisibility(currentTab==0?View.VISIBLE:View.GONE);
        applyFullscreen();
        screenTitle.setText(labels[currentTab]);
        for(int i=0;i<5;i++){
            screens[i].setVisibility(i==currentTab?View.VISIBLE:View.GONE);
            boolean selected=i==currentTab;
            tabs[i].setBackground(touchSurface(selected?0xff332a49:BG,selected?0xff69548a:0,16));
            tabs[i].setTextColor(selected?MINT:MUTED);
            tabs[i].setCompoundDrawablesWithIntrinsicBounds(null,new NavIcon(i,selected?MINT:MUTED),null,null);
            tabs[i].setSelected(selected);
        }
        if(currentTab==2){
            String current=RunnerService.console();renderTerminal(current);previousLog=current;
            consoleScroll.post(()->consoleScroll.fullScroll(View.FOCUS_DOWN));
        }
        liveVyoraVisible(currentTab==0);
        if(currentTab==1)scanProject();
        if(currentTab==4&&panelMode!=null)panelMode.tick(true);
        page.post(()->page.scrollTo(0,0));
        refreshNow();
    }
    private void refreshNow(){if(uiActive){handler.removeCallbacks(refresh);handler.post(refresh);}}
    private void applyLiteMode(boolean enabled){
        lowResourceMode=enabled;getPreferences(MODE_PRIVATE).edit().putBoolean("lowResourceMode",enabled).apply();
        if(heroPortrait!=null){heroPortrait.animate().cancel();heroPortrait.setAlpha(1f);if(liveVyora!=null)liveVyora.stop();liveVyora=null;heroPortrait.setOnClickListener(null);heroPortrait.setClickable(false);heroPortrait.setImageResource(R.drawable.vyora_character);heroPortrait.setContentDescription("Ilustrasi karakter Vyora");if(!enabled)setupLiveVyora();liveVyoraVisible(uiActive&&currentTab==0);}
        cpuTrend.clear();ramTrend.clear();lastTrendAt=0;
        if(importProgressRow!=null&&importProgressRow.getChildCount()>0)importProgressRow.getChildAt(0).invalidate();
        refreshNow();
    }
    private String greetingText(){
        int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour<4?"Selamat malam!":hour<11?"Selamat pagi!":hour<15?"Selamat siang!":hour<18?"Selamat sore!":"Selamat malam!";
    }
    private void setupLiveVyora(){
        if(lowResourceMode||Build.VERSION.SDK_INT<28||heroPortrait==null)return;
        try{
            android.graphics.drawable.Drawable art=android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(getResources(),R.drawable.vyora_live));
            if(!(art instanceof android.graphics.drawable.AnimatedImageDrawable))return;
            android.graphics.drawable.AnimatedImageDrawable animated=(android.graphics.drawable.AnimatedImageDrawable)art;
            animated.setRepeatCount(1);liveVyora=animated;
            heroPortrait.setImageDrawable(animated);
            heroPortrait.setContentDescription("Vyora bergerak. Ketuk untuk memutar animasi lagi.");
            heroPortrait.setOnClickListener(v->{if(liveVyora!=null){liveVyora.stop();liveVyora.start();}});
        }catch(Exception ignored){heroPortrait.setImageResource(R.drawable.vyora_character);}
    }
    private void liveVyoraVisible(boolean visible){
        if(Build.VERSION.SDK_INT>=28&&liveVyora!=null){if(visible&&!lowResourceMode){if(!liveVyora.isRunning())liveVyora.start();}else liveVyora.stop();}
    }
    private ImageView characterImage(){
        ImageView image=new ImageView(this);image.setImageResource(R.drawable.vyora_character);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackground(shape(FIELD,BORDER,14));image.setClipToOutline(true);
        image.setContentDescription("Ilustrasi karakter Vyora");return image;
    }
    private final class ButterflyView extends View{
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        ButterflyView(){super(MainActivity.this);setContentDescription("Pemrosesan sedang berlangsung");}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);float scale=Math.min(getWidth(),getHeight())/32f;
            c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(scale,scale);
            float flap=lowResourceMode?1f:.55f+.45f*(float)Math.abs(Math.sin(SystemClock.uptimeMillis()/190.0));
            for(int side:new int[]{-1,1}){
                c.save();c.scale(side*flap,1f);
                Path upper=new Path();upper.moveTo(0,1);upper.cubicTo(3,-9,14,-14,13,-4);upper.cubicTo(12,2,5,4,0,1);upper.close();
                paint.setStyle(Paint.Style.FILL);paint.setColor(MINT);c.drawPath(upper,paint);
                Path lower=new Path();lower.moveTo(0,1);lower.cubicTo(7,3,10,10,6,11);lower.cubicTo(1,10,0,5,0,1);lower.close();
                paint.setColor(GREEN);c.drawPath(lower,paint);c.restore();
            }
            paint.setColor(0xffe9d4ff);paint.setStrokeWidth(1.6f);paint.setStrokeCap(Paint.Cap.ROUND);c.drawLine(0,-4,0,6,paint);c.restore();
            if(!lowResourceMode&&isShown())postInvalidateDelayed(55);
        }
    }
    /** Remote panel session. No credential persistence; local process and authenticated remote mode are mutually exclusive. */
    private final class PanelMode {
        private final ExecutorService worker=Executors.newSingleThreadExecutor();
        private EditText domain,key,id;
        private CheckBox showKey;
        private TextView connection,serverName,serverState,cpu,ram,disk,panelUptime,message,powerFeedback,smartStatus;
        private Button connect,disconnect,refresh,start,stop,restart,kill,consoleButton,filesButton,connectionDetail,smartUpdateButton,panelPickButton,panelClearButton;
        private TextView panelZipLabel;
        private String lastPanelError;
        private PanelRemoteUi remoteUi;
        private final PanelProfiles profiles=new PanelProfiles(MainActivity.this);
        private Button saveProfile,selectProfile;
        private TextView profileStatus;
        private PanelClient client;private PanelClient.Details details;private PanelClient.Stats stats;
        private boolean pending=false,powerPending=false,powerConfirming=false,destroyed=false;
        private int generation=0;private long nextPoll=0;
        private String lastPowerSignal="",lastPowerResult="";private long lastPowerAt=0;
        PanelMode(LinearLayout screen){
            LinearLayout setup=card();section(setup,"Koneksi Pterodactyl");
            add(setup,text("Kelola server panel melalui Client API. Mode lokal tetap terpisah.",12,MUTED),-2);space(setup,12);
            domain=input("https://panel.example.com");domain.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);domain.setSaveEnabled(false);
            add(setup,text("Domain panel (HTTPS)",12,FG),-2);space(setup,5);add(setup,domain,48);space(setup,10);
            key=input("Client API Key");key.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);key.setTypeface(Typeface.MONOSPACE);
            key.setSaveEnabled(false);key.setFreezesText(false);key.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            add(setup,text("Client API Key · API Credentials",12,FG),-2);space(setup,5);add(setup,key,48);
            showKey=new CheckBox(MainActivity.this);showKey.setText("Tampilkan API Key");showKey.setTextColor(FG);add(setup,showKey,-2);
            showKey.setOnCheckedChangeListener((v,on)->{key.setTransformationMethod(on?null:android.text.method.PasswordTransformationMethod.getInstance());key.setSelection(key.length());});space(setup,10);
            id=input("1a7ce997");id.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);id.setSaveEnabled(false);
            add(setup,text("Server ID / identifier",12,FG),-2);space(setup,5);add(setup,id,48);
            space(setup,8);add(setup,text("Key hanya digunakan untuk sesi aplikasi ini. Jangan bagikan key atau jalankan SC yang tidak dipercaya.",11,MUTED),-2);
            LinearLayout actions=row();connect=button(actions,"Hubungkan",this::connect,true);disconnect=button(actions,"Putuskan",this::disconnect);add(setup,actions,-2);
            connection=tag("● Belum terhubung",MUTED,0xff180e29);space(setup,5);add(setup,connection,-2);
            LinearLayout errorActions=row();connectionDetail=button(errorActions,"Detail koneksi",()->{if(lastPanelError!=null)new AlertDialog.Builder(MainActivity.this).setTitle("Detail koneksi").setMessage(lastPanelError).setPositiveButton("Tutup",null).show();});add(setup,errorActions,-2);connectionDetail.setVisibility(View.GONE);
            add(screen,setup,-2);space(screen,12);
            LinearLayout profileCard=card();section(profileCard,"Profil server");
            profileStatus=text("",12,MUTED);add(profileCard,profileStatus,-2);
            LinearLayout profileRow=row();saveProfile=button(profileRow,"Simpan profil",this::saveProfile);
            selectProfile=button(profileRow,"Pilih / kelola",this::chooseProfile,true);add(profileCard,profileRow,-2);
            add(profileCard,text("Hanya nama, domain dan Server ID yang disimpan. Masukkan API Key lagi saat berpindah.",11,MUTED),-2);
            add(screen,profileCard,-2);space(screen,12);updateProfiles();
            LinearLayout monitor=card();section(monitor,"Server remote");
            serverName=text("—",18,FG);serverName.setTypeface(Typeface.DEFAULT,Typeface.BOLD);serverName.setMaxLines(3);add(monitor,serverName,-2);
            serverState=text("Status belum tersedia",12,MUTED);add(monitor,serverState,-2);space(monitor,8);
            LinearLayout a=row();cpu=metric(a,"CPU · %","—",MINT);ram=metric(a,"RAM","—",GREEN);add(monitor,a,-2);
            LinearLayout b=row();disk=metric(b,"Disk","—",GREEN);panelUptime=metric(b,"Uptime","—",FG);add(monitor,b,-2);
            LinearLayout reload=row();refresh=button(reload,"Perbarui status",()->query(false));add(monitor,reload,-2);
            message=text("Hubungkan server untuk melihat status.",12,MUTED);space(monitor,5);add(monitor,message,-2);add(screen,monitor,-2);space(screen,12);
            LinearLayout controls=card();section(controls,"Power control");
            LinearLayout row=row();start=button(row,"Start",()->confirm("start"),true);stop=button(row,"Stop",()->confirm("stop"));restart=button(row,"Restart",()->confirm("restart"));add(controls,row,-2);
            LinearLayout emergency=row();kill=button(emergency,"Stop Paksa",()->confirm("kill"));add(controls,emergency,-2);
            powerFeedback=text("Aksi ini mengubah keadaan server hosting, bukan proses Node lokal. Izin API server tetap berlaku.",11,MUTED);add(controls,powerFeedback,-2);
            add(screen,controls,-2);space(screen,12);
            LinearLayout remoteTools=card();section(remoteTools,"Alat server remote");
            LinearLayout tools=row();consoleButton=button(tools,"Live console",()->{if(remoteUi!=null)remoteUi.openConsole();},true);
            filesButton=button(tools,"File manager",()->{if(remoteUi!=null)remoteUi.openFiles();});add(remoteTools,tools,-2);
            add(remoteTools,text("Akses mengikuti izin server. Transfer maks. 128 MB, edit teks maks. 1 MB. Jangan bagikan log atau session WhatsApp.",11,MUTED),-2);
            add(screen,remoteTools,-2);space(screen,12);
            LinearLayout updates=card();section(updates,"Smart Update · Server");
            add(updates,text("Update SC berbasis SHA-256. Stop server dahulu. Source lama dicadangkan; data privat dan dependency tidak ditimpa.",13,MUTED),-2);
            space(updates,8);panelZipLabel=text("",13,FG);add(updates,panelZipLabel,-2);
            LinearLayout pick=row();panelPickButton=button(pick,"Pilih ZIP update",MainActivity.this::pickPanelZip);panelClearButton=button(pick,"Hapus pilihan",MainActivity.this::clearPanelZip);add(updates,pick,-2);
            LinearLayout smart=row();smartUpdateButton=button(smart,"Analisis Smart Update",this::smartUpdate,true);add(updates,smart,-2);
            smartStatus=text("",12,MUTED);add(updates,smartStatus,-2);
            add(screen,updates,-2);render();
        }
        boolean locked(){return client!=null||pending;}
        private void panelError(Exception e){
            lastPanelError=PanelClient.friendly(e);connectionDetail.setVisibility(View.VISIBLE);
        }
        private void clearPanelError(){lastPanelError=null;connectionDetail.setVisibility(View.GONE);}
        private String friendlySummary(Exception e){
            if(e instanceof PanelClient.HttpError){
                switch(((PanelClient.HttpError)e).status){
                    case 401:return "API Key ditolak. Periksa key.";
                    case 403:return "Tidak memiliki izin akses server.";
                    case 404:return "Server tidak ditemukan. Periksa domain dan ID.";
                    case 409:return "Server sibuk. Tunggu dan cek status.";
                    case 422:return "Aksi ditolak. Periksa data dan status server.";
                    case 429:return "Terlalu banyak permintaan. Tunggu sebentar.";
                    default:return "Panel belum dapat merespons permintaan.";
                }
            }
            return PanelClient.friendly(e);
        }
        private void render(){
            boolean linked=client!=null&&details!=null;
            boolean remoteBusy=panelZipPicking||(remoteUi!=null&&remoteUi.occupied());
            domain.setEnabled(client==null&&!pending);key.setEnabled(client==null&&!pending);showKey.setEnabled(client==null&&!pending);id.setEnabled(client==null&&!pending);
            connect.setEnabled(client==null&&!pending&&!RunnerService.busy()&&!loading);
            disconnect.setEnabled(client!=null&&!powerPending&&!remoteBusy);refresh.setEnabled(linked&&!pending&&!remoteBusy);
            consoleButton.setEnabled(linked&&!pending&&!remoteBusy&&details.has("websocket.connect"));
            filesButton.setEnabled(linked&&!pending&&!remoteBusy&&details.has("file.read"));
            boolean updateAllowed=linked&&!pending&&!remoteBusy&&!powerConfirming&&PanelSmartUpdate.permitted(details)&&stats!=null&&!stats.suspended;
            boolean offline=stats!=null&&PanelPowerPolicy.offlineForUpdate(stats.state,stats.suspended);
            panelPickButton.setEnabled(!remoteBusy&&!pending&&!powerConfirming);
            panelClearButton.setEnabled(panelZip!=null&&!remoteBusy&&!pending&&!powerConfirming);
            panelZipLabel.setText(panelZip==null?"Belum ada ZIP dipilih":"ZIP dipilih · "+panelZipName);
            smartUpdateButton.setEnabled(updateAllowed&&(offline?panelZip!=null:can("stop")||"stopping".equals(stats.state)||"unknown".equals(stats.state)));
            smartUpdateButton.setText(offline?"Analisis Smart Update":can("stop")?"Stop untuk Smart Update":"Cek status server");
            smartStatus.setText(!linked?"Hubungkan server dahulu.":!PanelSmartUpdate.permitted(details)?"Izin file/archive belum lengkap. Periksa akun Client API.":stats==null?"Perbarui status dahulu.":stats.suspended?"Server ditangguhkan.":offline?(panelZip==null?"Server offline · pilih ZIP.":"Server offline · siap analisis ZIP.") :can("stop")?"Server masih "+stats.state+". Stop dahulu; ZIP dapat dipilih sebelumnya.":"Tunggu offline atau periksa izin Stop. Smart Update tidak berjalan saat server aktif.");
            saveProfile.setEnabled(!pending&&!remoteBusy);selectProfile.setEnabled(!pending&&!remoteBusy);
            start.setEnabled(can("start"));stop.setEnabled(can("stop"));restart.setEnabled(can("restart"));kill.setEnabled(can("kill"));
            String state=stats==null?"unknown":stats.state;
            String hint="starting".equals(state)?"Server masih starting. Stop/Restart tersedia sesuai izin; cek Live console jika status menetap.":"Start hanya saat offline; Stop Paksa hanya jika diperlukan.";
            if(linked&&!details.allows("stop"))hint="Izin control.stop tidak tersedia. Periksa akun Client API.";
            if(!lastPowerResult.isEmpty()){hint=lastPowerResult+"\nStatus aktual: "+state+". "+hint;if(lastPowerAt>0&&SystemClock.elapsedRealtime()-lastPowerAt>20000&&(("stop".equals(lastPowerSignal)||"kill".equals(lastPowerSignal))&&!"offline".equals(state)))hint+="\nServer belum offline. Cek console atau hubungi hosting; perintah tidak diulang otomatis.";}
            powerFeedback.setText(hint);
            if(details==null){serverName.setText("Belum ada server terhubung");}else serverName.setText(details.name+" · "+details.id);
            if(stats==null){serverState.setText(linked?"Menunggu status server":"Hubungkan server untuk melihat resource");serverState.setTextColor(MUTED);cpu.setText("—");ram.setText("—");disk.setText("—");panelUptime.setText("—");}
            else{
                serverState.setText(stats.suspended?"Suspended":stats.state);serverState.setTextColor("running".equals(stats.state)&&!stats.suspended?SUCCESS:MUTED);
                cpu.setText(Double.isFinite(stats.cpu)&&stats.cpu>=0?String.format(Locale.US,"%.1f%%",stats.cpu):"—");
                ram.setText(bytes(stats.memory));disk.setText(bytes(stats.disk));panelUptime.setText(stats.uptime<0?"—":formatUptime(stats.uptime));
            }
        }
        private void updateProfiles(){profileStatus.setText(profiles.list().size()+" / "+PanelProfiles.MAX+" profil tersimpan");}
        private void saveProfile(){
            if(pending||(remoteUi!=null&&remoteUi.occupied()))return;
            PanelEndpoint endpoint;
            try{endpoint=client!=null?client.endpoint:new PanelEndpoint(domain.getText().toString(),id.getText().toString());}
            catch(IllegalArgumentException e){toast(e.getMessage());return;}
            EditText label=input("Nama profil");label.setText(details==null?endpoint.server:details.name);
            new AlertDialog.Builder(MainActivity.this).setTitle("Simpan profil").setView(label)
                .setNegativeButton("Batal",null).setPositiveButton("Simpan",(d,w)->{
                    try{if(profiles.save(new PanelProfile(label.getText().toString(),endpoint))){toast("Profil tersimpan tanpa API Key");updateProfiles();}else toast("Profil gagal disimpan.");}
                    catch(IllegalArgumentException e){toast(e.getMessage());}
                }).show();
        }
        private void chooseProfile(){
            if(pending||(remoteUi!=null&&remoteUi.occupied()))return;
            List<PanelProfile> saved=profiles.list();
            if(saved.isEmpty()){toast("Belum ada profil. Isi domain dan Server ID, lalu simpan.");return;}
            String[] labels=new String[saved.size()];for(int i=0;i<labels.length;i++)labels[i]=saved.get(i).display();
            new AlertDialog.Builder(MainActivity.this).setTitle("Pilih profil server").setItems(labels,(d,w)->{
                PanelProfile p=saved.get(w);
                new AlertDialog.Builder(MainActivity.this).setTitle(p.label)
                    .setItems(new String[]{"Gunakan profil","Hapus profil"},(x,action)->{
                        if(action==0){
                            Runnable use=()->{
                                if(pending||(remoteUi!=null&&remoteUi.occupied())){toast("Tunggu proses remote selesai.");return;}
                                if(client!=null)disconnect();
                                if(client!=null)return;
                                domain.setText(p.endpoint.origin);id.setText(p.endpoint.server);key.setText("");
                                message.setText("Profil dipilih. Isi Client API Key kemudian Hubungkan.");key.requestFocus();
                            };
                            if(client!=null)new AlertDialog.Builder(MainActivity.this).setTitle("Ganti server aktif?").setMessage("Sesi panel sekarang akan diputus. Proses hosting tetap berjalan.")
                                .setNegativeButton("Batal",null).setPositiveButton("Ganti",(v,b)->use.run()).show();
                            else use.run();
                        }else new AlertDialog.Builder(MainActivity.this).setTitle("Hapus profil "+p.label+"?")
                            .setMessage("Hanya profil dari APK yang dihapus, bukan server hosting.")
                            .setNegativeButton("Batal",null).setPositiveButton("Hapus",(v,b)->{if(profiles.remove(p)){updateProfiles();toast("Profil dihapus");}else toast("Penghapusan gagal.");}).show();
                    }).setNegativeButton("Batal",null).show();
            }).setNegativeButton("Tutup",null).show();
        }
        private String bytes(long b){return b<0?"—":b>=1073741824L?String.format(Locale.US,"%.2f GB",b/1073741824.0):String.format(Locale.US,"%.1f MB",b/1048576.0);}
        private boolean can(String signal){
            if(panelZipPicking||client==null||details==null||stats==null||pending||stats.suspended||(remoteUi!=null&&remoteUi.occupied())||!details.allows(signal))return false;
            return PanelPowerPolicy.stateAllows(signal,stats.state);
        }
        private void connect(){
            if(locked()||RunnerService.busy()||loading){toast("Stop mode lokal atau tunggu proses dulu.");return;}
            PanelClient c;
            try{c=new PanelClient(new PanelEndpoint(domain.getText().toString(),id.getText().toString()),key.getText().toString());}
            catch(IllegalArgumentException e){connection.setText(e.getMessage());connection.setTextColor(RED);return;}
            // Never persist or echo the key. Clear the input as soon as a session begins.
            key.setText("");showKey.setChecked(false);clearPanelError();lastPowerResult="";lastPowerSignal="";lastPowerAt=0;client=c;details=null;stats=null;pending=true;int ticket=++generation;
            connection.setText("Menghubungkan…");connection.setTextColor(MINT);message.setText("Memeriksa akses server…");render();
            worker.submit(()->{
                try{
                    PanelClient.Details d=c.details();
                    PanelClient.Stats st=null;String note="Koneksi terverifikasi.";
                    try{st=c.stats();}catch(Exception e){note="Server ditemukan; resource belum tersedia: "+PanelClient.friendly(e);}
                    final PanelClient.Stats readyStats=st;final String result=note;
                    runOnUiThread(()->{if(!valid(ticket,c))return;details=d;remoteUi=new PanelRemoteUi(MainActivity.this,c,d);stats=readyStats;pending=false;nextPoll=SystemClock.elapsedRealtime()+15000;
                        connection.setText("Terhubung · "+c.endpoint.origin);connection.setTextColor(SUCCESS);message.setText(result);render();});
                }catch(Exception e){String error=friendlySummary(e);runOnUiThread(()->{if(!valid(ticket,c))return;panelError(e);c.close();client=null;pending=false;details=null;stats=null;connection.setText(error);connection.setTextColor(RED);message.setText("Koneksi belum terbentuk.");render();});}
            });
        }
        private boolean valid(int ticket,PanelClient c){return !destroyed&&!isDestroyed()&&ticket==generation&&client==c;}
        void tick(boolean visible){
            if(destroyed)return;
            render();
            if(visible&&!panelZipPicking&&client!=null&&details!=null&&!pending&&!powerConfirming&&(remoteUi==null||!remoteUi.occupied())&&SystemClock.elapsedRealtime()>=nextPoll)query(true);
        }
        private void query(boolean automatic){
            if(panelZipPicking||client==null||details==null||pending||destroyed||(remoteUi!=null&&remoteUi.occupied()))return;
            PanelClient c=client;int ticket=generation;pending=true;render();
            if(!automatic)message.setText("Memperbarui resource server…");
            worker.submit(()->{
                PanelClient.Details verified=null;
                try{
                    verified=automatic?null:c.details();final PanelClient.Details current=verified;PanelClient.Stats st=c.stats();
                    runOnUiThread(()->{if(!valid(ticket,c))return;if(current!=null){closeRemote();details=current;remoteUi=new PanelRemoteUi(MainActivity.this,c,current);}stats=st;pending=false;nextPoll=SystemClock.elapsedRealtime()+15000;
                        clearPanelError();connection.setText("Terhubung · "+c.endpoint.origin);connection.setTextColor(SUCCESS);message.setText("Resource diperbarui dari panel.");render();});
                }catch(Exception e){
                    int code=statusCode(e),detailCode=0;
                    if(PanelPowerPolicy.authRejected(code)&&verified==null){
                        try{verified=c.details();}catch(Exception auth){detailCode=statusCode(auth);}
                    }
                    final PanelClient.Details current=verified;final boolean denied=PanelPowerPolicy.disconnectForAuth(code,detailCode);
                    runOnUiThread(()->{if(!valid(ticket,c))return;panelError(e);stats=null;pending=false;nextPoll=SystemClock.elapsedRealtime()+60000;
                        if(denied){closeRemote();c.close();client=null;details=null;connection.setText("Akses panel ditolak");connection.setTextColor(RED);message.setText("Hubungkan ulang dengan Client API Key. ZIP tetap dipilih.");}
                        else {if(current!=null){closeRemote();details=current;remoteUi=new PanelRemoteUi(MainActivity.this,c,current);}
                            connection.setText("Sesi panel dipertahankan · status belum tersedia");connection.setTextColor(MINT);
                            message.setText(PanelClient.friendly(e)+" · Perbarui status. Power dan Smart Update menunggu status aktual.");}
                        render();});
                }
            });
        }
        private int statusCode(Exception e){return e instanceof PanelClient.HttpError?((PanelClient.HttpError)e).status:0;}
        private void smartUpdate(){
            if(client==null||details==null||stats==null||pending||powerConfirming||(remoteUi!=null&&remoteUi.occupied()))return;
            if(!PanelSmartUpdate.permitted(details)){toast("Izin file/archive belum lengkap.");return;}
            if(PanelPowerPolicy.offlineForUpdate(stats.state,stats.suspended)){
                if(panelZip==null){toast("Pilih ZIP update dahulu.");return;}
                if(remoteUi!=null)remoteUi.openSmartUpdate(panelZip,panelZipName);
            }else if(can("stop")){
                confirm("stop");
            }else{
                toast("Smart Update menunggu status offline. Periksa status/izin Stop.");
                query(false);
            }
        }
        private void confirm(String signal){
            if(!can(signal)||powerConfirming)return;
            final PanelClient c=client;
            powerConfirming=true;
            boolean force="kill".equals(signal);
            AlertDialog dialog=new AlertDialog.Builder(MainActivity.this).setTitle(force?"Stop paksa server?":signal.substring(0,1).toUpperCase(Locale.ROOT)+signal.substring(1)+" server?")
                .setMessage("Server: "+details.name+" ("+details.id+") di "+c.endpoint.origin+"\nStatus: "+stats.state+
                    (force?"\n\nProses akan dihentikan paksa; data yang belum tersimpan dapat hilang. Gunakan hanya jika Stop biasa tidak berhasil.":"stop".equals(signal)?"\nSmart Update baru dapat digunakan setelah status offline terverifikasi.":""))
                .setNegativeButton("Batal",null).setPositiveButton(force?"Stop Paksa":"Lanjut",(d,w)->{
                    powerConfirming=false;if(client==c&&can(signal))power(signal);else toast("Status atau sesi panel sudah berubah.");
                }).create();
            dialog.setOnDismissListener(d->{powerConfirming=false;render();});dialog.show();
        }
        private void power(String signal){
            if(!can(signal))return;
            PanelClient c=client;int ticket=generation;pending=true;powerPending=true;message.setText("Mengirim "+signal+" ke panel…");lastPowerSignal=signal;lastPowerAt=0;lastPowerResult="Memeriksa status dan izin "+signal+"…";render();
            worker.submit(()->{
                String note;boolean accepted=false;
                try{
                    PanelClient.Details current=c.details();PanelClient.Stats actual=c.stats();
                    if(!PanelPowerPolicy.can(signal,actual.state,actual.suspended,current.allows(signal),false))throw new PanelClient.SafeError("Aksi "+signal+" tidak tersedia pada status/izin aktual ("+actual.state+").");
                    if(PanelPowerPolicy.needsRecoveryCheck(signal)&&current.has("file.read")&&PanelSmartUpdate.hasPendingRecovery(new PanelRemote(c)))throw new PanelClient.SafeError("Recovery Smart Update masih tertunda. Periksa file vyora-recovery di root sebelum Start.");
                    c.power(signal);accepted=true;note="Perintah "+signal+" diterima panel; hasil belum dipastikan.";
                }catch(Exception e){note=PanelClient.friendly(e)+" · Perbarui status sebelum mengulang.";}
                final String result=note;final boolean sent=accepted;
                runOnUiThread(()->{if(!valid(ticket,c))return;pending=false;powerPending=false;stats=null;lastPowerResult=result;lastPowerAt=sent?SystemClock.elapsedRealtime():0;message.setText(result);nextPoll=SystemClock.elapsedRealtime()+1500;render();});
            });
        }
        private void disconnect(){
            if(powerPending||(remoteUi!=null&&remoteUi.occupied()))return;
            closeRemote();generation++;if(client!=null)client.close();client=null;details=null;stats=null;pending=false;powerConfirming=false;lastPowerResult="";lastPowerSignal="";lastPowerAt=0;key.setText("");clearPanelError();
            connection.setText("Koneksi diputus · server tetap berjalan sesuai statusnya");connection.setTextColor(MUTED);message.setText("Hubungkan lagi dengan Client API Key.");render();
        }
        void hideKey(){if(showKey!=null)showKey.setChecked(false);}
        void closeRemote(){if(remoteUi!=null)remoteUi.close();remoteUi=null;}
        void destroy(){destroyed=true;closeRemote();generation++;if(client!=null)client.close();client=null;worker.shutdownNow();}
    }

    private void applyFullscreen(){
        header.setVisibility(fullscreen?View.GONE:View.VISIBLE);
        bottomNav.setVisibility(fullscreen||imeVisible?View.GONE:View.VISIBLE);
        fullButton.setText(fullscreen?"↙  Kecilkan":"↗  Layar penuh");fullButton.setContentDescription(fullscreen?"Keluar layar penuh":"Masuk layar penuh");
    }
    @Override public void onBackPressed(){
        if(fullscreen){fullscreen=false;applyFullscreen();return;}
        if(currentTab!=0){showTab(0);return;}
        super.onBackPressed();
    }
    private void updateTrends(MonitorSnapshot snap,boolean busy){
        long uptime=RunnerService.uptime(),now=SystemClock.elapsedRealtime();
        String name=busy?RunnerService.activeProject():"";
        if(!name.equals(trendProject)||uptime<lastTrendUptime){cpuTrend.clear();ramTrend.clear();trendProject=name;lastTrendAt=0;}
        lastTrendUptime=uptime;
        if(!busy||snap.processes==0){graphStatus.setText("Menunggu telemetri Node.js");}
        else graphStatus.setText(lowResourceMode?"Lite · sampel grafik sekitar 3 detik":"Sampel setiap 2 detik · hingga 60 detik terakhir");
        if(lastTrendAt>0&&now-lastTrendAt>6500){cpuTrend.clear();ramTrend.clear();}
        if(now-lastTrendAt>=LitePolicy.trendMs(lowResourceMode)){lastTrendAt=now;
            cpuTrend.push(busy&&snap.processes>0?snap.cpu:Double.NaN);
            ramTrend.push(busy&&snap.processes>0?snap.rss/1048576.0:Double.NaN);
        }
    }
    private final class TrendView extends View{
        final int color;final String unit;final double floor;final ArrayDeque<Double> samples=new ArrayDeque<>();
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        TrendView(int color,String unit,double floor){super(MainActivity.this);this.color=color;this.unit=unit;this.floor=floor;setContentDescription("Grafik "+unit+" dari telemetri");}
        void clear(){samples.clear();invalidate();}
        void push(double v){if(samples.size()>=30)samples.removeFirst();samples.addLast(v);invalidate();}
        @Override protected void onDraw(Canvas c){super.onDraw(c);
            float left=dp(8),right=getWidth()-dp(8),top=dp(7),bottom=getHeight()-dp(20);
            if(right<=left||bottom<=top)return;
            double peak=floor;int valid=0;for(double v:samples)if(Double.isFinite(v)){peak=Math.max(peak,v);valid++;}
            pen.setStrokeWidth(dp(1));pen.setColor(BORDER);pen.setStyle(Paint.Style.STROKE);
            for(int i=0;i<=2;i++){float y=top+(bottom-top)*i/2f;c.drawLine(left,y,right,y,pen);}
            pen.setStyle(Paint.Style.FILL);pen.setTextSize(dp(10));pen.setColor(MUTED);
            c.drawText("0",left,getHeight()-dp(4),pen);String max=String.format(Locale.US,"%.0f %s",peak,unit);c.drawText(max,right-pen.measureText(max),getHeight()-dp(4),pen);
            if(valid==0){String msg="Belum ada data";c.drawText(msg,(getWidth()-pen.measureText(msg))/2,(top+bottom)/2,pen);return;}
            pen.setColor(color);pen.setStrokeWidth(dp(2));pen.setStrokeCap(Paint.Cap.ROUND);int i=0;boolean last=false;float px=0,py=0;
            for(double v:samples){float x=left+(right-left)*(30-samples.size()+i++)/29f;if(!Double.isFinite(v)){last=false;continue;}float y=bottom-(float)(v/peak)*(bottom-top);
                if(last)c.drawLine(px,py,x,y,pen);else c.drawCircle(x,y,dp(2),pen);
                last=true;px=x;py=y;}
        }
    }
    private String sizeLabel(long bytes){
        if(bytes>=1073741824L)return String.format(Locale.US,"%.2f GB",bytes/1073741824.0);
        if(bytes>=1048576L)return String.format(Locale.US,"%.1f MB",bytes/1048576.0);
        return String.format(Locale.US,"%.1f KB",bytes/1024.0);
    }
    private void scanStorage(){
        if(loading||storageBusy)return;
        storageBusy=true;storageReport=null;
        storageScanButton.setEnabled(false);storageCleanButton.setEnabled(false);
        storageSummary.setText("Mengukur penyimpanan…");storageBreakdown.setText("");
        statWorker.submit(()->{
            try{
                File files=getFilesDir(),cache=getCacheDir();
                StorageAudit.Report result=StorageAudit.scan(files,cache);
                long free=files.getUsableSpace(),total=files.getTotalSpace();
                runOnUiThread(()->{
                    if(isDestroyed())return;storageBusy=false;storageReport=result;
                    storageSummary.setText("Ruang perangkat tersedia: "+sizeLabel(free)+" / "+sizeLabel(total)+"\nFile privat + cache: "+sizeLabel(result.total())+(result.partial?" (sebagian)":""));
                    StringBuilder details=new StringBuilder();
                    for(int i=0;i<StorageAudit.LABELS.length;i++)details.append(StorageAudit.LABELS[i]).append(" · ").append(sizeLabel(result.bytes[i])).append("\n");
                    details.append("\nCache npm yang dapat dibersihkan: ").append(sizeLabel(result.npmBytes));
                    if(free<512L*1024*1024)details.append("\n\nRuang sangat terbatas. Hindari ekstrak ZIP, instal dependency dan update sampai ruang bertambah.");
                    if(result.partial)details.append("\nPemindaian dibatasi waktu/jumlah file; angka minimum.");
                    details.append("\nAPK terpasang dan file unduhan di luar aplikasi tidak termasuk.");
                    storageBreakdown.setText(details.toString());
                });
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()){storageBusy=false;storageSummary.setText("Pemindaian belum selesai. Coba lagi.");}});}
        });
    }
    private void cleanStorage(){
        if(loading||storageBusy||RunnerService.busy()||(panelMode!=null&&panelMode.locked())||storageReport==null||storageReport.npmBytes<=0)return;
        new AlertDialog.Builder(this).setTitle("Bersihkan cache npm?")
            .setMessage("Hanya cache unduhan dan log npm dalam cache aplikasi yang dihapus. Instalasi npm berikutnya mungkin perlu mengunduh ulang. Source, database, session, backup, runtime, dan node_modules tidak disentuh. Hentikan bot sebelum melanjutkan.")
            .setNegativeButton("Batal",null).setPositiveButton("Bersihkan",(d,w)->{
                if(loading||storageBusy||(panelMode!=null&&panelMode.locked())||!RunnerService.beginMaintenance()){toast("Tunggu proses selesai.");return;}
                loading=true;storageBusy=true;storageCleanButton.setEnabled(false);storageScanButton.setEnabled(false);
                storageSummary.setText("Membersihkan cache npm…");
                new Thread(()->{
                    String note;
                    try{StorageAudit.CleanResult result=StorageAudit.cleanNpm(getCacheDir());note="Cache npm dibersihkan: "+sizeLabel(result.bytes)+(result.failed>0?" · sebagian file tidak dapat dibersihkan":"");}
                    catch(Exception e){note="Pembersihan tidak selesai; periksa ulang penyimpanan.";}
                    finally{RunnerService.endMaintenance();}
                    final String result=note;runOnUiThread(()->{loading=false;storageBusy=false;if(!isDestroyed()){toast(result);scanStorage();}});
                },"vyora-storage-clean").start();
            }).show();
    }
    private void scanProject(){
        if(projectStats==null)return;
        if(statTask!=null)statTask.cancel(true);final int generation=++statGeneration;
        String name=selected();
        if(name==null){projectStats.setText("Belum ada proyek");dependencyStats.setText("Import ZIP untuk memulai.");return;}
        if(loading){projectStats.setText("Pemindaian menunggu proses selesai.");return;}
        projectStats.setText("Menghitung file dan ukuran…");dependencyStats.setText("Memeriksa node_modules…");
        statTask=statWorker.submit(()->{
            try{
                File base=ProjectFiles.safe(ProjectFiles.root(this),name);
                final long[] count={0,0};final boolean[] partial={false};
                long deadline=SystemClock.elapsedRealtime()+5000;
                Files.walkFileTree(base.toPath(),new SimpleFileVisitor<java.nio.file.Path>(){
                    private boolean stop(){if(Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline||count[0]>=100000){partial[0]=true;return true;}return false;}
                    @Override public FileVisitResult preVisitDirectory(java.nio.file.Path dir,BasicFileAttributes attrs){return stop()?FileVisitResult.TERMINATE:FileVisitResult.CONTINUE;}
                    @Override public FileVisitResult visitFile(java.nio.file.Path f,BasicFileAttributes attrs){
                        if(stop())return FileVisitResult.TERMINATE;
                        if(attrs.isRegularFile()){count[0]++;count[1]=Math.min(Long.MAX_VALUE-attrs.size(),count[1])+attrs.size();}return FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFileFailed(java.nio.file.Path file,IOException e){partial[0]=true;return stop()?FileVisitResult.TERMINATE:FileVisitResult.CONTINUE;}
                });
                if(Thread.currentThread().isInterrupted())return;
                boolean modules=new File(base,"node_modules").isDirectory();
                String size=String.format(Locale.US,"%,d file · %.1f MB%s",count[0],count[1]/1048576.0,partial[0]?" (sebagian)":"");
                String dep=modules?"node_modules ditemukan · kelengkapan belum diverifikasi":"node_modules belum ada";
                runOnUiThread(()->{if(!isDestroyed()&&generation==statGeneration&&name.equals(selected())){projectStats.setText(size);dependencyStats.setText(dep);}});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&generation==statGeneration){projectStats.setText("Info proyek tidak tersedia");dependencyStats.setText("Coba perbarui pemindaian.");}});}
        });
    }
    int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(true);return t;}
    LinearLayout column(){LinearLayout a=new LinearLayout(this);a.setOrientation(LinearLayout.VERTICAL);return a;}
    LinearLayout row(){LinearLayout a=new LinearLayout(this);a.setOrientation(LinearLayout.HORIZONTAL);return a;}
    void add(LinearLayout a,View v,int h){a.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));}
    void space(LinearLayout a,int n){add(a,new View(this),n);}
    GradientDrawable shape(int fill,int stroke,int radius){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    GradientDrawable gradient(int from,int to,int stroke,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{from,to});d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    RippleDrawable touchSurface(int fill,int stroke,int radius){return new RippleDrawable(ColorStateList.valueOf(0x24ffffff),shape(fill,stroke,radius),shape(Color.WHITE,0,radius));}
    LinearLayout card(){LinearLayout v=column();v.setPadding(dp(18),dp(18),dp(18),dp(18));v.setBackground(gradient(PANEL,0xff181727,BORDER,22));return v;}
    void section(LinearLayout parent,String label){TextView t=text(label,19,FG);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));add(parent,t,-2);space(parent,10);}
    TextView tag(String label,int color,int fill){TextView t=text(label,11,color);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));t.setPadding(dp(9),dp(5),dp(9),dp(5));t.setBackground(shape(fill,0,8));return t;}
    Button button(LinearLayout r,String label,Runnable action){return button(r,label,action,false);}
    Button button(LinearLayout r,String label,Runnable action,boolean primary){
        Button b=new Button(this);b.setText(label);b.setTextSize(13);b.setAllCaps(false);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        boolean stop=label.equals("Stop")||label.equals("Hapus proyek")||label.equals("Rollback");
        int tone=primary?ACCENT_INK:stop?RED:FG;
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xffb2a4c8,tone}));
        StateListDrawable states=new StateListDrawable();states.addState(new int[]{-android.R.attr.state_enabled},shape(0xff211f30,0xff38334f,14));
        states.addState(new int[]{},primary?new RippleDrawable(ColorStateList.valueOf(0x22000000),gradient(MINT,GREEN,0,14),shape(Color.WHITE,0,12)):touchSurface(stop?0xff392131:0xff302941,stop?0xffad5274:0xff54476e,14));
        b.setBackground(states);b.setPadding(dp(5),0,dp(5),0);b.setMinHeight(0);b.setMinimumHeight(0);b.setMinWidth(0);b.setMinimumWidth(0);b.setStateListAnimator(null);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(54),1);p.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(b,p);b.setOnClickListener(v->action.run());return b;
    }
    EditText input(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextColor(FG);e.setHintTextColor(MUTED);e.setTextSize(13);e.setTypeface(Typeface.MONOSPACE);e.setPadding(dp(12),0,dp(12),0);e.setBackground(shape(FIELD,BORDER,10));return e;}
    private Button navButton(LinearLayout r,String label,int index){
        Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setAllCaps(false);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setGravity(Gravity.CENTER);b.setPadding(0,dp(8),0,dp(7));b.setCompoundDrawablePadding(dp(4));b.setStateListAnimator(null);b.setMinHeight(0);b.setMinimumHeight(0);b.setMinimumWidth(0);b.setMinWidth(0);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(64),1);p.setMargins(dp(1),0,dp(1),0);r.addView(b,p);b.setOnClickListener(v->showTab(index));return b;
    }
    private final class NavIcon extends Drawable{
        private final int kind,color; private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        NavIcon(int kind,int color){this.kind=kind;this.color=color;}
        @Override public int getIntrinsicWidth(){return dp(22);}
        @Override public int getIntrinsicHeight(){return dp(22);}
        @Override public void draw(Canvas c){
            Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
            paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.8f);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);
            if(kind==0){c.drawRoundRect(3,3,10,10,1.4f,1.4f,paint);c.drawRoundRect(14,3,21,10,1.4f,1.4f,paint);c.drawRoundRect(3,14,10,21,1.4f,1.4f,paint);c.drawRoundRect(14,14,21,21,1.4f,1.4f,paint);}
            else if(kind==1){Path p=new Path();p.moveTo(3,7);p.lineTo(3,5);p.lineTo(10,5);p.lineTo(12,8);p.lineTo(21,8);p.lineTo(21,19);p.lineTo(3,19);p.close();c.drawPath(p,paint);}
            else if(kind==2){c.drawRoundRect(3,4,21,20,2,2,paint);Path p=new Path();p.moveTo(7,8);p.lineTo(11,12);p.lineTo(7,16);c.drawPath(p,paint);c.drawLine(13,16,17,16,paint);}
            else if(kind==4){c.drawRoundRect(3,4,21,10,1.5f,1.5f,paint);c.drawRoundRect(3,14,21,20,1.5f,1.5f,paint);c.drawCircle(7,7,0.8f,paint);c.drawCircle(7,17,0.8f,paint);c.drawLine(12,7,17,7,paint);c.drawLine(12,17,17,17,paint);}
            else{c.drawCircle(12,12,3,paint);c.drawCircle(12,12,8,paint);for(int i=0;i<8;i++){double a=Math.PI*i/4;c.drawLine(12+(float)Math.cos(a)*8,12+(float)Math.sin(a)*8,12+(float)Math.cos(a)*10.5f,12+(float)Math.sin(a)*10.5f,paint);}}
            c.restore();
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    @Override public void onCreate(Bundle state){super.onCreate(state);
        android.content.SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        lowResourceMode=prefs.getBoolean("lowResourceMode",false);
        if(prefs.getBoolean("mintTheme",false)){MINT=0xffe0d5f5;GREEN=0xffb77aff;}
        logFont=Math.max(10,Math.min(18,prefs.getInt("consoleFont",12)));
        followLog=prefs.getBoolean("followLog",true);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        LinearLayout root=column();if(prefs.getBoolean("royalBackdrop",true))root.setBackground(new RoyalBackdrop());else root.setBackgroundColor(BG);root.setFocusableInTouchMode(true);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
                android.graphics.Insets ime=insets.getInsets(android.view.WindowInsets.Type.ime());v.setPadding(bars.left,bars.top,bars.right,Math.max(bars.bottom,ime.bottom));
                imeVisible=insets.isVisible(android.view.WindowInsets.Type.ime());if(bottomNav!=null)bottomNav.setVisibility(imeVisible||fullscreen?View.GONE:View.VISIBLE);
            }
            return insets;
        });
        LinearLayout head=row();header=head;head.setPadding(dp(18),dp(12),dp(18),dp(12));head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.runner_icon);mark.setScaleType(ImageView.ScaleType.FIT_CENTER);head.addView(mark,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout heading=column();heading.setPadding(dp(10),0,dp(5),0);
        TextView title=text("VYORA RUNNER",20,FG);title.setTypeface(Typeface.create("sans-serif-black",Typeface.BOLD));title.setLetterSpacing(.035f);add(heading,title,-2);
        runtime=text("Memeriksa runtime…",11,MUTED);runtime.setMaxLines(2);add(heading,runtime,-2);
        head.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView version=tag("0.17.5",MINT,0xff342048);head.addView(version,new LinearLayout.LayoutParams(-2,-2));add(root,head,-2);
        page=new ScrollView(this);page.setFillViewport(true);page.setClipToPadding(false);page.setVerticalScrollBarEnabled(false);page.setPadding(dp(16),0,dp(16),dp(16));
        root.addView(page,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout outer=column();page.addView(outer,new ScrollView.LayoutParams(-1,-2));
        screenTitle=text("Dashboard",30,FG);screenTitle.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));add(outer,screenTitle,-2);space(outer,12);

        projectCard=card();projectCard.setBackground(gradient(0xff27243d,0xff1b192d,0xff51436b,22));LinearLayout projectHead=row();projectHead.setGravity(Gravity.CENTER_VERTICAL);
        projectCount=text("Proyek • 0",12,MUTED);projectHead.addView(projectCount,new LinearLayout.LayoutParams(0,-2,1));
        status=tag("Idle",MUTED,0xff180e29);status.setMaxLines(2);status.setMaxWidth(dp(160));projectHead.addView(status,new LinearLayout.LayoutParams(-2,-2));add(projectCard,projectHead,-2);
        projects=new Spinner(this,Spinner.MODE_DROPDOWN);projects.setBackgroundTintList(ColorStateList.valueOf(MINT));projects.setPopupBackgroundDrawable(shape(PANEL,BORDER,10));add(projectCard,projects,48);
        emptyProject=text("Belum ada proyek · import ZIP",14,MUTED);emptyProject.setPadding(0,dp(8),0,dp(8));emptyProject.setOnClickListener(v->showTab(1));add(projectCard,emptyProject,-2);
        entryLabel=text("ENTRYPOINT",10,MUTED);entryLabel.setLetterSpacing(.10f);add(projectCard,entryLabel,-2);space(projectCard,4);
        entry=input("index.js");entry.setText("index.js");add(projectCard,entry,42);
        add(outer,projectCard,-2);space(outer,14);
        screens=new LinearLayout[]{column(),column(),column(),column(),column()};for(int i=0;i<screens.length;i++)if(i!=2)add(outer,screens[i],-2);

        LinearLayout hero=card();heroCard=hero;hero.setBackground(gradient(0xff452d70,0xff24233b,0xff7656a2,24));hero.setPadding(dp(14),dp(12),dp(12),dp(12));
        LinearLayout heroRow=row();heroRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout heroCopy=column();TextView heroLabel=text("ROYAL ASSISTANT",10,GREEN);heroLabel.setLetterSpacing(.14f);add(heroCopy,heroLabel,-2);space(heroCopy,5);
        greeting=text(greetingText(),23,FG);greeting.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));add(heroCopy,greeting,-2);space(heroCopy,5);
        heroStatus=text("Vyora siap membantu menjalankan bot.",12,MUTED);add(heroCopy,heroStatus,-2);
        heroRow.addView(heroCopy,new LinearLayout.LayoutParams(0,-2,1));ImageView portrait=characterImage();heroPortrait=portrait;setupLiveVyora();
        LinearLayout.LayoutParams portraitParams=new LinearLayout.LayoutParams(dp(104),dp(104));portraitParams.setMargins(dp(9),0,0,0);heroRow.addView(portrait,portraitParams);
        add(hero,heroRow,-2);LinearLayout.LayoutParams heroParams=new LinearLayout.LayoutParams(-1,-2);heroParams.bottomMargin=dp(14);outer.addView(hero,2,heroParams);

        LinearLayout monitor=card();section(monitor,"Live monitoring");
        activeLabel=text("Tidak ada proses aktif",12,MUTED);add(monitor,activeLabel,-2);space(monitor,8);
        LinearLayout m1=row();cpuValue=metric(m1,"CPU · 1 core","—",MINT);memoryValue=metric(m1,"RAM RSS","—",GREEN);add(monitor,m1,-2);
        LinearLayout m2=row();uptimeValue=metric(m2,"Uptime","00:00:00",FG);retryValue=metric(m2,"Restart","0/3",FG);add(monitor,m2,-2);
        processLabel=text("Telemetri belum tersedia",11,MUTED);space(monitor,7);add(monitor,processLabel,-2);
        add(screens[0],monitor,-2);space(screens[0],12);
        LinearLayout controlCard=card();section(controlCard,"Kontrol bot");
        LinearLayout primaryActions=row();launchButtons.add(button(primaryActions,"▶  Start",()->run("start"),true));stopButtons.add(button(primaryActions,"Stop",this::stop));add(controlCard,primaryActions,-2);
        LinearLayout actions=row();launchButtons.add(button(actions,"NPM Install",()->run("install")));launchButtons.add(button(actions,"NPM Start",()->run("npmstart")));launchButtons.add(button(actions,"Node -v",()->run("version")));add(controlCard,actions,-2);
        space(controlCard,7);autoRestart=new CheckBox(this);autoRestart.setText("Auto restart saat Start gagal (maks. 3x)");autoRestart.setTextSize(12);autoRestart.setTextColor(FG);autoRestart.setButtonTintList(ColorStateList.valueOf(GREEN));add(controlCard,autoRestart,-2);
        TextView autoHint=text("Khusus Start langsung, bukan NPM Start atau instalasi.",11,MUTED);add(controlCard,autoHint,-2);
        add(screens[0],controlCard,-2);space(screens[0],12);
        LinearLayout trends=card();section(trends,"Riwayat penggunaan");
        graphStatus=text("Menunggu telemetri Node.js",12,MUTED);add(trends,graphStatus,-2);space(trends,8);
        LinearLayout charts=row();
        LinearLayout c1=column(),c2=column();add(c1,text("CPU · %",12,MINT),-2);cpuTrend=new TrendView(MINT,"%",100);add(c1,cpuTrend,104);
        add(c2,text("RAM · MB",12,GREEN),-2);ramTrend=new TrendView(GREEN,"MB",128);add(c2,ramTrend,104);
        charts.addView(c1,new LinearLayout.LayoutParams(0,-2,1));charts.addView(c2,new LinearLayout.LayoutParams(0,-2,1));add(trends,charts,-2);add(screens[0],trends,-2);
        clockCard=card();section(clockCard,"Jam dunia");
        clockGrid=column();add(clockCard,clockGrid,-2);
        LinearLayout clockActions=row();button(clockActions,"Pilih kota",this::chooseClockCities);add(clockCard,clockActions,-2);
        space(screens[0],12);add(screens[0],clockCard,-2);refreshClocks();

        LinearLayout importCard=card();section(importCard,"Import proyek");
        LinearLayout fileWell=column();fileWell.setBackground(shape(FIELD,0xff563478,14));fileWell.setPadding(dp(13),dp(12),dp(13),dp(12));
        TextView fileLabel=text("ARSIP ZIP",10,MINT);fileLabel.setLetterSpacing(.12f);add(fileWell,fileLabel,-2);
        zipLabel=text("Belum ada ZIP dipilih",14,FG);zipLabel.setMaxLines(3);space(fileWell,4);add(fileWell,zipLabel,-2);add(importCard,fileWell,-2);space(importCard,8);
        LinearLayout zipActions=row();uploadButton=button(zipActions,"Pilih ZIP",this::pickZip);extractButton=button(zipActions,"Extract / Unzip",this::extractZip,true);extractButton.setEnabled(false);add(importCard,zipActions,-2);
        importProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);importProgress.setIndeterminate(true);importProgress.setIndeterminateTintList(ColorStateList.valueOf(MINT));importProgress.setVisibility(View.GONE);
        importProgressRow=row();importProgressRow.setGravity(Gravity.CENTER_VERTICAL);importProgressRow.setVisibility(View.GONE);
        ButterflyView butterfly=new ButterflyView();importProgressRow.addView(butterfly,new LinearLayout.LayoutParams(dp(32),dp(32)));
        LinearLayout.LayoutParams barParams=new LinearLayout.LayoutParams(0,dp(8),1);barParams.setMargins(dp(8),0,0,0);importProgressRow.addView(importProgress,barParams);add(importCard,importProgressRow,-2);
        importStatus=text("ZIP akan diekstrak ke penyimpanan privat aplikasi.",12,MUTED);space(importCard,6);add(importCard,importStatus,-2);
        LinearLayout recoveryActions=row();recoverButton=button(recoveryActions,"Pulihkan data backup",this::recoverBackup);recoverButton.setEnabled(false);space(importCard,8);add(importCard,recoveryActions,-2);
        add(screens[1],importCard,-2);space(screens[1],12);
        LinearLayout projectTools=card();section(projectTools,"Workspace");
        projectStats=text("Belum ada proyek",14,FG);dependencyStats=text("Import ZIP untuk memulai.",12,MUTED);add(projectTools,projectStats,-2);add(projectTools,dependencyStats,-2);
        LinearLayout statActions=row();refreshStats=button(statActions,"Perbarui info proyek",this::scanProject);add(projectTools,statActions,-2);
        LinearLayout fileActions=row();manageButtons.add(button(fileActions,"File manager",this::files));manageButtons.add(button(fileActions,"Backup ZIP",this::pickBackup));add(projectTools,fileActions,-2);
        LinearLayout manageActions=row();manageButtons.add(button(manageActions,"Ganti nama",this::renameProject));add(projectTools,manageActions,-2);
        LinearLayout updateActions=row();
        manageButtons.add(button(updateActions,"Smart Update",this::pickSmartUpdate,true));

        add(projectTools,updateActions,-2);
        add(projectTools,text("Update lokal: hanya source yang diizinkan; sesi, data, konfigurasi dan node_modules tetap.",11,MUTED),-2);
        add(screens[1],projectTools,-2);space(screens[1],12);
        storageCard=card();section(storageCard,"Storage Manager");
        add(storageCard,text("Lihat ruang internal yang dipakai semua proyek dan cache Runner. Pemindaian tidak mengubah file.",12,MUTED),-2);
        space(storageCard,6);storageSummary=text("Belum dipindai",15,FG);add(storageCard,storageSummary,-2);
        storageBreakdown=text("",12,MUTED);add(storageCard,storageBreakdown,-2);
        LinearLayout storageActions=row();storageScanButton=button(storageActions,"Pindai storage",this::scanStorage,true);storageCleanButton=button(storageActions,"Bersihkan npm",this::cleanStorage);storageCleanButton.setEnabled(false);add(storageCard,storageActions,-2);
        add(storageCard,text("Pembersihan hanya untuk cache unduhan dan log npm. Memerlukan bot berhenti.",11,MUTED),-2);
        add(screens[1],storageCard,-2);space(screens[1],12);
        LinearLayout providerCard=card();section(providerCard,"Provider AI · VYORA");
        add(providerCard,text("Atur Groq untuk proyek lokal V13. Token disimpan di proyek privat, bukan di chat.",12,MUTED),-2);
        LinearLayout providerActions=row();manageButtons.add(button(providerActions,"Pengaturan AI",this::openLocalAiSettings,true));add(providerCard,providerActions,-2);
        add(screens[1],providerCard,-2);space(screens[1],12);
        LinearLayout danger=card();section(danger,"Recovery & penghapusan");
        add(danger,text("Rollback mengembalikan source dari Smart Update terakhir. Hapus proyek menghapus seluruh data secara permanen.",12,MUTED),-2);
        LinearLayout dangerActions=row();manageButtons.add(button(dangerActions,"Rollback",this::rollbackSmartUpdate));manageButtons.add(button(dangerActions,"Hapus proyek",this::deleteProject));add(danger,dangerActions,-2);add(screens[1],danger,-2);

        terminalHost=column();terminalHost.setPadding(dp(12),dp(4),dp(12),dp(8));root.addView(terminalHost,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout terminalCard=card();terminalCard.setPadding(dp(12),dp(10),dp(12),dp(12));LinearLayout statusRow=row();statusRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView terminalTitle=text(">_  Console",16,FG);terminalTitle.setTypeface(Typeface.MONOSPACE);statusRow.addView(terminalTitle,new LinearLayout.LayoutParams(0,dp(36),1));terminalTitle.setGravity(Gravity.CENTER_VERTICAL);
        terminalState=tag("Idle",GREEN,0xff180e29);terminalState.setMaxWidth(dp(150));statusRow.addView(terminalState,new LinearLayout.LayoutParams(-2,-2));add(terminalCard,statusRow,-2);
        terminalProject=text("Belum ada proyek",12,MUTED);terminalProject.setMaxLines(2);add(terminalCard,terminalProject,-2);
        LinearLayout fullActions=row();fullButton=button(fullActions,"Fullscreen",()->{fullscreen=!fullscreen;applyFullscreen();});button(fullActions,"↓ Terbaru",()->consoleScroll.post(()->consoleScroll.fullScroll(View.FOCUS_DOWN)));add(terminalCard,fullActions,-2);space(terminalCard,4);
        LinearLayout filterActions=row();problemFilter=button(filterActions,"Semua log",()->{boolean filtered=terminalKind!=null;terminalKind=null;terminalProblems=!filtered&&!terminalProblems;filterTerminal();});searchFilter=button(filterActions,"Cari log",this::searchTerminal);button(filterActions,"Opsi log",this::logOptions);add(terminalCard,filterActions,-2);
        LinearLayout legend=row();
        String[] legendNames={"Vyora","Sukses","Peringatan","Error"};TerminalPalette.Kind[] kinds={TerminalPalette.Kind.VYORA,TerminalPalette.Kind.SUCCESS,TerminalPalette.Kind.WARN,TerminalPalette.Kind.ERROR};
        for(int i=0;i<legendNames.length;i++){final TerminalPalette.Kind kind=kinds[i];Button chip=button(legend,legendNames[i],()->{terminalProblems=false;terminalKind=terminalKind==kind?null:kind;filterTerminal();});chip.setTextColor(kind.color);chip.setTextSize(11);}
        add(terminalCard,legend,-2);
        space(terminalCard,5);
        consoleScroll=new ScrollView(this);consoleScroll.setBackground(shape(0xff0b0c17,0xff38334f,14));consoleScroll.setFillViewport(true);
        logs=text("Belum ada output. Jalankan bot dari Dashboard.",logFont,0xffe3d8fa);logs.setTypeface(Typeface.create("monospace",Typeface.NORMAL));logs.setTextIsSelectable(true);logs.setPadding(dp(12),dp(12),dp(12),dp(12));logs.setLineSpacing(dp(2),1f);consoleScroll.addView(logs);
        terminalCard.addView(consoleScroll,new LinearLayout.LayoutParams(-1,0,1));
        consoleScroll.setOnTouchListener((v,event)->{int a=event.getActionMasked();v.getParent().requestDisallowInterceptTouchEvent(a!=MotionEvent.ACTION_UP&&a!=MotionEvent.ACTION_CANCEL);return false;});
        space(terminalCard,8);LinearLayout io=row();stdin=input("Input console / pairing");io.addView(stdin,new LinearLayout.LayoutParams(0,dp(56),3));button(io,"Kirim",()->{RunnerService.input(stdin.getText().toString());stdin.setText("");},true);add(terminalCard,io,-2);
        LinearLayout logActions=row();button(logActions,"Simpan log",this::pickLog);button(logActions,"Clear",()->{RunnerService.clear();previousLog="";renderTerminal("");});stopButtons.add(button(logActions,"Stop",this::stop));add(terminalCard,logActions,-2);
        terminalHost.addView(terminalCard,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout settingsJump=card();section(settingsJump,"Pengaturan");
        add(screens[3],settingsJump,-2);space(screens[3],12);
        LinearLayout settings=card();section(settings,"Tampilan & terminal");
        CheckBox colorTheme=new CheckBox(this);colorTheme.setText("Tema Silver Lilac (aksen perak)");colorTheme.setTextColor(FG);colorTheme.setButtonTintList(ColorStateList.valueOf(MINT));colorTheme.setChecked(prefs.getBoolean("mintTheme",false));add(settings,colorTheme,-2);
        colorTheme.setOnClickListener(v->{if(loading||RunnerService.busy()){colorTheme.setChecked(prefs.getBoolean("mintTheme",false));toast("Stop proses sebelum mengganti tema");return;}prefs.edit().putBoolean("mintTheme",colorTheme.isChecked()).apply();recreate();});
        fontLabel=text("Ukuran font terminal · "+logFont+" sp",14,FG);space(settings,8);add(settings,fontLabel,-2);
        SeekBar fontSlider=new SeekBar(this);fontSlider.setMax(8);fontSlider.setProgress(logFont-10);fontSlider.setContentDescription("Ukuran font terminal");add(settings,fontSlider,48);
        fontSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){logFont=10+progress;fontLabel.setText("Ukuran font terminal · "+logFont+" sp");logs.setTextSize(logFont);}
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){prefs.edit().putInt("consoleFont",logFont).apply();}
        });
        CheckBox follow=new CheckBox(this);follow.setText("Ikuti output baru saat di bagian bawah");follow.setTextColor(FG);follow.setChecked(followLog);add(settings,follow,-2);follow.setOnCheckedChangeListener((v,checked)->{followLog=checked;prefs.edit().putBoolean("followLog",checked).apply();});
        CheckBox backdrop=new CheckBox(this);backdrop.setText("Latar nebula Royal Violet");backdrop.setTextColor(FG);backdrop.setButtonTintList(ColorStateList.valueOf(MINT));backdrop.setChecked(prefs.getBoolean("royalBackdrop",true));add(settings,backdrop,-2);
        backdrop.setOnCheckedChangeListener((v,checked)->{prefs.edit().putBoolean("royalBackdrop",checked).apply();if(checked)root.setBackground(new RoyalBackdrop());else root.setBackgroundColor(BG);});
        add(screens[3],settings,-2);space(screens[3],12);
        LinearLayout clockSettings=card();section(clockSettings,"Jam dunia");
        CheckBox clockVisible=new CheckBox(this);clockVisible.setText("Tampilkan di Dashboard");clockVisible.setTextColor(FG);clockVisible.setChecked(prefs.getBoolean("worldClockVisible",true));add(clockSettings,clockVisible,-2);
        clockVisible.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("worldClockVisible",on).apply();refreshClocks();});
        CheckBox clock24=new CheckBox(this);clock24.setText("Format digital 24 jam");clock24.setTextColor(FG);clock24.setChecked(prefs.getBoolean("worldClock24",true));add(clockSettings,clock24,-2);
        clock24.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("worldClock24",on).apply();refreshClocks();});
        LinearLayout clockSettingsActions=row();button(clockSettingsActions,"Ubah kota",this::chooseClockCities);add(clockSettings,clockSettingsActions,-2);
        add(screens[3],clockSettings,-2);space(screens[3],12);
        LinearLayout health=card();section(health,"Runtime Doctor");
        CheckBox lite=new CheckBox(this);lite.setText("Lite Mode · hemat resource");lite.setTextColor(FG);lite.setButtonTintList(ColorStateList.valueOf(MINT));lite.setChecked(lowResourceMode);add(health,lite,-2);
        add(health,text("Kurangi animasi dan refresh lokal. Telemetri lebih jarang setelah Start/NPM Start berikutnya. Fitur bot dan data tetap sama.",12,MUTED),-2);
        lite.setOnCheckedChangeListener((v,on)->applyLiteMode(on));space(health,10);
        add(health,text("Periksa Node, npm, SQLite, FFmpeg, penyimpanan dan status notifikasi tanpa menjalankan proyek.",13,MUTED),-2);
        LinearLayout doctorActions=row();button(doctorActions,"Periksa runtime",this::runDoctor,true);button(doctorActions,"Kesehatan HP",this::quickHealth,false);add(health,doctorActions,-2);
        LinearLayout notificationActions=row();button(notificationActions,"Izin notifikasi",()->{
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestNotificationPermission();
            else if(!getSystemService(NotificationManager.class).areNotificationsEnabled()) {
                Intent i=new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName());startActivity(i);
            }else toast("Notifikasi sudah diizinkan");
        });add(health,notificationActions,-2);
        CheckBox awake=new CheckBox(this);awake.setText("Jaga CPU aktif saat bot berjalan (opsional)");awake.setTextColor(FG);awake.setChecked(prefs.getBoolean("keepAwake",false));add(health,awake,-2);
        awake.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("keepAwake",on).apply());
        add(health,text("Berlaku saat Start/NPM Start berikutnya. Dapat menambah konsumsi baterai; tidak menjamin bebas dari penghentian Android.",11,MUTED),-2);
        add(screens[3],health,-2);space(screens[3],12);
        LinearLayout about=card();section(about,"About VYORA");
        LinearLayout identity=row();identity.setGravity(Gravity.CENTER_VERTICAL);
        ImageView profile=characterImage();identity.addView(profile,new LinearLayout.LayoutParams(dp(86),dp(86)));
        LinearLayout bio=column();bio.setPadding(dp(12),0,0,0);TextView brand=text("Vyora",25,FG);brand.setTypeface(Typeface.create("serif",Typeface.BOLD));add(bio,brand,-2);add(bio,text("Asisten WhatsApp",13,MINT),-2);
        identity.addView(bio,new LinearLayout.LayoutParams(0,-2,1));add(about,identity,-2);space(about,10);
        add(about,text("Ramah, teliti, tenang dan hangat. Vyora membantu dengan fitur yang cepat, simpel, dan lengkap.",13,FG),-2);space(about,10);
        add(about,text("Pemilik: Yoga Sopan",14,FG),-2);
        add(about,text("Versi 0.17.5 · Royal Midnight · ARM64",12,MUTED),-2);
        add(about,text("Repository: XyYogs/Vyora-Runner",12,MUTED),-2);space(about,10);
        add(about,text("Changelog 0.17.6",14,FG),-2);add(about,text("Pengaturan AI lokal · OpenH264 · Lite Mode dan Storage Manager tetap tersedia",12,MUTED),-2);
        LinearLayout aboutActions=row();button(aboutActions,"Buka repository",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/XyYogs/Vyora-Runner")));}catch(Exception e){toast("Browser tidak tersedia");}});add(about,aboutActions,-2);add(screens[3],about,-2);
        LinearLayout jumpA=row();button(jumpA,"Tampilan",()->jumpTo(settings));add(settingsJump,jumpA,-2);
        LinearLayout jumpB=row();button(jumpB,"Jam dunia",()->jumpTo(clockSettings));button(jumpB,"Runtime",()->jumpTo(health));button(jumpB,"Tentang",()->jumpTo(about));add(settingsJump,jumpB,-2);
        String savedPanelZip=state!=null?state.getString("panelZipUri"):prefs.getString("panelZipUri",null);
        if(savedPanelZip!=null){panelZip=Uri.parse(savedPanelZip);panelZipName=state!=null?state.getString("panelZipName","bot.zip"):prefs.getString("panelZipName","bot.zip");}
        panelMode=new PanelMode(screens[4]);
        if(state!=null){panelMode.domain.setText(state.getString("panelDomain",""));panelMode.id.setText(state.getString("panelId",""));
            if(state.getBoolean("panelLinked",false))panelMode.message.setText("Sesi perlu dihubungkan ulang. Pilihan ZIP tidak dihapus.");}

        bottomNav=column();bottomNav.setBackgroundColor(BG);View line=new View(this);line.setBackgroundColor(BORDER);add(bottomNav,line,1);
        LinearLayout nav=row();nav.setPadding(dp(5),dp(6),dp(5),dp(7));tabs=new Button[5];tabs[0]=navButton(nav,"Beranda",0);tabs[1]=navButton(nav,"Proyek",1);tabs[2]=navButton(nav,"Terminal",2);tabs[4]=navButton(nav,"Hosting",4);tabs[3]=navButton(nav,"Setelan",3);add(bottomNav,nav,-2);add(root,bottomNav,-2);setContentView(root);
        root.requestFocus();root.requestApplyInsets();
        if(state!=null&&state.getString("zipUri")!=null){pendingZip=Uri.parse(state.getString("zipUri"));pendingName=state.getString("zipName","bot.zip");zipLabel.setText(pendingName);}
        projects.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){if(pos>=0&&pos<names.length){guessEntry(names[pos]);getPreferences(MODE_PRIVATE).edit().putString("selectedProject",names[pos]).apply();if(currentTab==1)scanProject();}}});
        String preferred=RunnerService.busy()?RunnerService.activeProject():getPreferences(MODE_PRIVATE).getString("selectedProject",null);
        loadProjects(preferred);
        autoRestart.setChecked(state!=null?state.getBoolean("autoRestart",false):prefs.getBoolean("autoRestartDefault",false));
        autoRestart.setOnCheckedChangeListener((v,checked)->prefs.edit().putBoolean("autoRestartDefault",checked).apply());
        if(state!=null){backupName=state.getString("backupName");updateTarget=state.getString("updateTarget");fullscreen=state.getBoolean("fullscreen",false);}
        if(state==null&&!lowResourceMode){mark.setAlpha(.35f);mark.setScaleX(.9f);mark.setScaleY(.9f);mark.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start();}
        showTab(state!=null?state.getInt("tab",0):RunnerService.busy()?2:0);
        if(state==null)requestNotificationPermission();
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("tab",currentTab);out.putBoolean("fullscreen",fullscreen);out.putString("backupName",backupName);out.putString("updateTarget",updateTarget);out.putBoolean("autoRestart",autoRestart.isChecked());if(panelMode!=null){out.putString("panelDomain",panelMode.domain.getText().toString());out.putString("panelId",panelMode.id.getText().toString());out.putBoolean("panelLinked",panelMode.client!=null);}if(panelZip!=null){out.putString("panelZipUri",panelZip.toString());out.putString("panelZipName",panelZipName);}if(pendingZip!=null){out.putString("zipUri",pendingZip.toString());out.putString("zipName",pendingName);}}
    @Override protected void onDestroy(){liveVyoraVisible(false);if(panelMode!=null)panelMode.destroy();if(statTask!=null)statTask.cancel(true);statWorker.shutdownNow();if(pendingStage!=null){ProjectFiles.Stage stage=pendingStage;pendingStage=null;new Thread(stage::discard,"vyora-cleanup").start();}super.onDestroy();}
    @Override protected void onStart(){super.onStart();uiActive=true;liveVyoraVisible(currentTab==0);refreshNow();}
    @Override protected void onStop(){uiActive=false;liveVyoraVisible(false);handler.removeCallbacks(refresh);if(panelMode!=null){panelMode.hideKey();if(panelMode.remoteUi!=null)panelMode.remoteUi.background();}revealLog=false;if(logs!=null)renderTerminal(RunnerService.console());super.onStop();}
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void loadProjects(String select){
        File[] folders=ProjectFiles.root(this).listFiles(f->f.isDirectory()&&!Files.isSymbolicLink(f.toPath())&&!f.getName().startsWith(".")&&new File(f,"package.json").isFile());
        if(folders==null)folders=new File[0];Arrays.sort(folders,Comparator.comparing(File::getName));
        projectCount.setText("Proyek • "+folders.length);emptyProject.setVisibility(folders.length==0?View.VISIBLE:View.GONE);projects.setVisibility(folders.length==0?View.GONE:View.VISIBLE);names=new String[folders.length];for(int x=0;x<folders.length;x++)names[x]=folders[x].getName();
        ArrayAdapter<String> a=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names){
            private TextView item(int position,boolean dropdown){TextView v=text(getItem(position),dropdown?14:16,FG);v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));v.setPadding(dp(6),dp(12),dp(22),dp(12));v.setGravity(Gravity.CENTER_VERTICAL);v.setMaxLines(dropdown?3:1);if(!dropdown)v.setEllipsize(TextUtils.TruncateAt.END);return v;}
            @Override public View getView(int position,View convertView,android.view.ViewGroup parent){return item(position,false);}
            @Override public View getDropDownView(int position,View convertView,android.view.ViewGroup parent){return item(position,true);}
        };projects.setAdapter(a);
        if(select!=null)for(int x=0;x<names.length;x++)if(names[x].equals(select)){projects.setSelection(x);break;}
        if(currentTab==1)scanProject();
    }
    String selected(){int i=projects.getSelectedItemPosition();return i>=0&&i<names.length?names[i]:null;}
    File selectedRoot()throws IOException{String n=selected();if(n==null)throw new IOException("Import proyek dulu");return ProjectFiles.safe(ProjectFiles.root(this),n);}
    void guessEntry(String n){try{
        File root=ProjectFiles.safe(ProjectFiles.root(this),n);
        org.json.JSONObject pkg=new org.json.JSONObject(new String(Files.readAllBytes(new File(root,"package.json").toPath()),StandardCharsets.UTF_8));
        String main=pkg.optString("main","index.js");entry.setText(main.isEmpty()?"index.js":main);
    }catch(Exception e){entry.setText("index.js");}}
    void pickZip(){if(loading||RunnerService.busy()){toast("Hentikan proses dulu");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,IMPORT);}
    void pickSmartUpdate(){
        if(loading||RunnerService.busy()){toast("Stop bot dulu");return;}
        if(panelMode!=null&&panelMode.locked()){toast("Putuskan koneksi panel dulu");return;}
        updateTarget=selected();if(updateTarget==null){toast("Pilih proyek aktif");return;}
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(i,SMART_UPDATE);
    }
    void prepareSmartUpdate(Uri uri){
        final String target=updateTarget;updateTarget=null;
        if(target==null||!target.equals(selected())||loading||RunnerService.busy()||(panelMode!=null&&panelMode.locked())){toast("Pilih ulang proyek dan Smart Update");return;}
        loading=true;showTab(1);importProgress.setVisibility(View.VISIBLE);importStatus.setText("Memeriksa ZIP update…");
        new Thread(()->{
            ProjectFiles.Stage stage=null;
            try(InputStream in=getContentResolver().openInputStream(uri)){
                if(in==null)throw new IOException("ZIP tidak bisa dibaca");
                File project=ProjectFiles.safe(ProjectFiles.root(this),target);
                if(SmartUpdate.needsRecovery(project))throw new IOException("Rollback update sebelumnya dulu");
                stage=ProjectFiles.stageZip(this,in,displayName(uri),(count,bytes)->progress("Memeriksa ZIP",count,bytes));
                if(stage.candidates.size()!=1)throw new IOException("ZIP harus berisi satu proyek");
                File source=stage.candidates.get(0);
                org.json.JSONObject oldPkg=new org.json.JSONObject(new String(Files.readAllBytes(new File(project,"package.json").toPath()),StandardCharsets.UTF_8));
                org.json.JSONObject newPkg=new org.json.JSONObject(new String(Files.readAllBytes(new File(source,"package.json").toPath()),StandardCharsets.UTF_8));
                if(oldPkg.optString("name").isEmpty()||!oldPkg.optString("name").equals(newPkg.optString("name")))throw new IOException("Nama paket berbeda; import sebagai proyek baru agar tidak menimpa bot lain");
                SmartUpdate.Plan plan=SmartUpdate.plan(project,source);
                final ProjectFiles.Stage ready=stage;stage=null;
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()){new Thread(ready::discard).start();return;}
                    pendingStage=ready;importProgress.setVisibility(View.GONE);
                    if(plan.changes.isEmpty()){pendingStage=null;new Thread(ready::discard).start();endImport("Tidak ada perubahan source yang diizinkan.");return;}
                    Runnable cancel=()->{pendingStage=null;new Thread(ready::discard).start();endImport("Update dibatalkan.");};
                    new AlertDialog.Builder(this).setTitle("Preview Smart Update • "+target).setMessage(plan.preview()+"\n\nGunakan SC tepercaya. File di luar daftar dan file lama yang tidak ada di ZIP tidak dihapus.")
                        .setNegativeButton("Batal",(d,w)->cancel.run()).setOnCancelListener(d->cancel.run())
                        .setPositiveButton("Backup & Update",(d,w)->{
                            pendingStage=null;
                            if(!target.equals(selected())||(panelMode!=null&&panelMode.locked())||!RunnerService.beginMaintenance()){cancel.run();return;}
                            importProgress.setVisibility(View.VISIBLE);importStatus.setText("Mencadangkan source dan menerapkan update…");
                            new Thread(()->{
                                String message;
                                try{SmartUpdate.apply(plan);message="Update berhasil: "+plan.changes.size()+" file. "+(plan.dependencies?"Manifest berubah; cek NPM Install sebelum Start.":"Manifest tidak berubah; node_modules dipertahankan.");}
                                catch(Exception e){message="Update gagal: "+e.getMessage()+". Periksa ZIP dan ruang penyimpanan, lalu ulangi.";}
                                finally{ready.discard();RunnerService.endMaintenance();}
                                final String result=message;runOnUiThread(()->endImport(result));
                            },"vyora-smart-update").start();
                        }).show();
                });
            }catch(Exception e){if(stage!=null)stage.discard();runOnUiThread(()->endImport("Update gagal: "+e.getMessage()));}
        },"vyora-update-preview").start();
    }
    void rollbackSmartUpdate(){
        if(loading||RunnerService.busy()||(panelMode!=null&&panelMode.locked())){toast("Stop bot dan putuskan panel dulu");return;}
        final String target=selected();if(target==null)return;
        new AlertDialog.Builder(this).setTitle("Rollback "+target+"?").setMessage("Perubahan source sejak Smart Update terakhir dapat tertimpa. Hanya source yang diubah Smart Update dikembalikan. Session, data serta node_modules tidak disentuh; dependency perlu dicek jika manifest berubah.")
          .setNegativeButton("Batal",null).setPositiveButton("Rollback",(d,w)->{
            if(!target.equals(selected())||!RunnerService.beginMaintenance()){toast("Proyek atau proses berubah");return;}
            loading=true;importProgress.setVisibility(View.VISIBLE);importStatus.setText("Memulihkan source…");
            new Thread(()->{String message;
                try{message=SmartUpdate.rollback(ProjectFiles.safe(ProjectFiles.root(this),target))?"Rollback selesai. Cek dependency sebelum Start.":"Tidak ada update untuk dikembalikan.";}
                catch(Exception e){message="Rollback belum selesai: "+e.getMessage();}
                finally{RunnerService.endMaintenance();}
                final String result=message;runOnUiThread(()->endImport(result));},"vyora-update-rollback").start();
          }).show();
    }
    void pickBackup(){if(loading||RunnerService.busy()){toast("Stop bot sebelum backup");return;}backupName=selected();if(backupName==null){toast("Pilih proyek");return;}new AlertDialog.Builder(this).setTitle("Backup privat").setMessage("Backup mencakup source, database dan session jika ada. Session bersifat rahasia; jangan bagikan ZIP.").setNegativeButton("Batal",null).setPositiveButton("Lanjut",(d,w)->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,backupName+"-backup.zip");startActivityForResult(i,BACKUP);}).show();}
    void pickLog(){
        String snapshot=RunnerService.console();if(snapshot.isEmpty()){toast("Belum ada log");return;}
        new AlertDialog.Builder(this).setTitle("Simpan log terminal privat").setMessage("Nomor, email dan pola kredensial yang dikenali akan disamarkan. Log masih mungkin memuat data privat yang tidak terdeteksi. Periksa sebelum dibagikan.")
            .setNegativeButton("Batal",null).setPositiveButton("Simpan",(d,w)->{pendingLog=LogPrivacy.mask(TerminalPalette.plain(snapshot));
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
        new AlertDialog.Builder(this).setTitle("Hapus "+name+"?").setMessage("Source, database, node_modules dan session proyek akan dihapus permanen. Backup ZIP dulu.")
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
    private void pickPanelZip(){
        if(panelZipPicking||panelMode==null||panelMode.pending||(panelMode.remoteUi!=null&&panelMode.remoteUi.occupied()))return;
        panelZipPicking=true;panelMode.render();
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),PanelRemoteUi.SMART);}
        catch(Exception e){panelZipPicking=false;panelMode.render();toast("Pemilih ZIP tidak tersedia.");}
    }
    private void clearPanelZip(){
        Uri old=panelZip;panelZip=null;panelZipName=null;
        getPreferences(MODE_PRIVATE).edit().remove("panelZipUri").remove("panelZipName").apply();
        if(old!=null&&!old.equals(pendingZip))try{getContentResolver().releasePersistableUriPermission(old,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
        if(panelMode!=null)panelMode.render();
    }
    private void panelZipResult(int result,Intent data){
        panelZipPicking=false;
        if(result==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri uri=data.getData();String name=displayName(uri);
            if(!uri.equals(panelZip))clearPanelZip();
            panelZip=uri;panelZipName=name;
            try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                getPreferences(MODE_PRIVATE).edit().putString("panelZipUri",uri.toString()).putString("panelZipName",name).apply();
                toast("ZIP disimpan. Hubungkan server jika perlu, lalu Analisis Smart Update.");
            }catch(Exception e){toast("ZIP dipilih untuk sesi ini. Penyedia file tidak memberi izin akses permanen.");}
        }
        if(panelMode!=null)panelMode.render();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PanelRemoteUi.SMART){panelZipResult(result,data);return;}
        if(request==PanelRemoteUi.UPLOAD||request==PanelRemoteUi.DOWNLOAD){if(panelMode!=null&&panelMode.remoteUi!=null)panelMode.remoteUi.activityResult(request,result,data);return;}
        if(result!=RESULT_OK||data==null||data.getData()==null){if(request==EXPORT_DOCTOR)pendingDiagnostic=null;if(request==EXPORT_LOG)pendingLog=null;return;}
        Uri uri=data.getData();
        if(request==SMART_UPDATE){prepareSmartUpdate(uri);return;}
        if(request==IMPORT){
            if(loading||RunnerService.busy()){toast("Hentikan proses dulu");return;}
            if(pendingZip!=null&&!pendingZip.equals(uri)&&!pendingZip.equals(panelZip)){
                try{getContentResolver().releasePersistableUriPermission(pendingZip,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            }
            try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
            pendingZip=uri;pendingName=displayName(uri);zipLabel.setText(pendingName);
            importStatus.setText("ZIP dipilih. Tekan Extract / Unzip.");extractButton.setEnabled(true);
        }
        else if(request==EXPORT_DOCTOR){
            String snapshot=pendingDiagnostic;pendingDiagnostic=null;
            if(snapshot==null){toast("Ulangi pemeriksaan untuk menyimpan laporan");return;}
            new Thread(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){
                if(out==null)throw new IOException("Tujuan tidak dapat ditulis");
                out.write(snapshot.getBytes(StandardCharsets.UTF_8));
                runOnUiThread(()->toast("Laporan diagnostik tersimpan"));
            }catch(Exception e){runOnUiThread(()->toast("Gagal menyimpan laporan"));}},"vyora-doctor-export").start();
        }
        else if(request==EXPORT_LOG){
            String snapshot=pendingLog;pendingLog=null;if(snapshot==null){toast("Ulangi Simpan log");return;}
            new Thread(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){
                if(out==null)throw new IOException("Tujuan tidak dapat ditulis");
                out.write(snapshot.getBytes(StandardCharsets.UTF_8));runOnUiThread(()->toast("Log tersimpan"));
            }catch(Exception e){runOnUiThread(()->toast("Gagal menyimpan log: "+e.getMessage()));}},"vyora-log-export").start();
        }
        else if(request==BACKUP){
            if(loading||RunnerService.busy()){toast("Hentikan proses dulu");return;}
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
        final String baseName=selected();if(baseName==null){toast("Import SC original Android Edition dulu, tanpa menjalankan bot.");return;}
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
        if(pendingZip==null){toast("Pilih ZIP dulu");return;}
        if(loading||RunnerService.busy()){toast("Hentikan proses dulu");return;}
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
                    if(pendingZip!=null&&!pendingZip.equals(panelZip))try{getContentResolver().releasePersistableUriPermission(pendingZip,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
                    pendingZip=null;pendingName=null;
                    endImport("Ekstrak berhasil. Proyek siap untuk NPM Install.");toast("Ekstrak berhasil: "+f.getName());
                });
            }catch(Exception e){stage.discard();runOnUiThread(()->endImport("Gagal menyimpan: "+e.getMessage()));}
        },"vyora-finish").start();
    }
    void endImport(String message){loading=false;if(isDestroyed())return;importProgress.setVisibility(View.GONE);importStatus.setText(message);importStatus.setTextColor(message.toLowerCase(Locale.ROOT).contains("gagal")?RED:MUTED);uploadButton.setEnabled(!RunnerService.busy());extractButton.setEnabled(pendingZip!=null&&!RunnerService.busy());if(currentTab==1)scanProject();}
    void run(String operation){if(panelMode!=null&&panelMode.locked()){toast("Putuskan koneksi Panel sebelum menjalankan mode lokal.");return;}if(loading||RunnerService.busy()){toast("Proses lain masih aktif");return;}String name=selected();if(name==null){toast("Import ZIP dulu");return;}if(!RunnerService.runtimeReady(this)){toast("Runtime Node belum dipaketkan");return;}
        final String commandEntry=entry.getText().toString();final boolean auto=autoRestart.isChecked()&&operation.equals("start");
        Runnable launch=()->{if(panelMode!=null&&panelMode.locked()){toast("Putuskan koneksi Panel dulu.");return;}if(loading||RunnerService.busy()){toast("Proses lain masih aktif");return;}
            Intent i=new Intent(this,RunnerService.class).setAction(RunnerService.ACTION_RUN).putExtra("project",name).putExtra("operation",operation).putExtra("entry",commandEntry).putExtra("autoRestart",auto).putExtra("keepAwake",getPreferences(MODE_PRIVATE).getBoolean("keepAwake",false)).putExtra("lowResourceMode",lowResourceMode);
            startForegroundService(i);showTab(2);
        };
        if(operation.equals("version"))launch.run();else new AlertDialog.Builder(this).setTitle("Jalankan kode lokal?").setMessage("Kode dan script dependency dapat membaca file privat runner dan mengakses internet. Lanjutkan hanya untuk SC tepercaya.").setNegativeButton("Batal",null).setPositiveButton("Jalankan",(d,w)->launch.run()).show();
    }
    void stop(){if(RunnerService.maintenance()){toast("Tunggu Smart Update selesai");return;}if(RunnerService.busy())startService(new Intent(this,RunnerService.class).setAction(RunnerService.ACTION_STOP));else toast("Tidak ada proses aktif");}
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
    private static final String GROQ_URL="https://api.groq.com/openai/v1/chat/completions";
    private static final String GROQ_MODEL="llama-3.1-8b-instant";
    // Only small regular files in the selected local project's private directory.
    private org.json.JSONObject readAiConfig(File file)throws Exception{
        java.nio.file.Path p=file.toPath();
        if(!Files.exists(p,LinkOption.NOFOLLOW_LINKS))return null;
        if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)>16384)throw new IOException("Konfigurasi provider tidak valid");
        return new org.json.JSONObject(new String(Files.readAllBytes(p),StandardCharsets.UTF_8));
    }
    private void saveAiConfig(File root,org.json.JSONObject config)throws Exception{
        java.nio.file.Path target=new File(root,"providers.local.json").toPath();
        if(Files.exists(target,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(target,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Konfigurasi provider tidak aman");
        byte[] bytes=(config.toString(2)+"\n").getBytes(StandardCharsets.UTF_8);
        if(bytes.length>16384)throw new IOException("Konfigurasi terlalu besar");
        File temp=File.createTempFile(".provider-",".tmp",root);
        try{
            android.system.Os.chmod(temp.getAbsolutePath(),0600);
            try(FileOutputStream out=new FileOutputStream(temp)){out.write(bytes);out.getFD().sync();}
            Files.move(temp.toPath(),target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{if(temp.exists())temp.delete();}
    }
    private void openLocalAiSettings(){
        if(loading||storageBusy||RunnerService.busy()){toast("Stop bot dulu");return;}
        if(panelMode!=null&&panelMode.locked()){toast("Putuskan koneksi Panel sebelum mengatur proyek lokal");return;}
        final String name=selected();
        if(name==null){toast("Pilih proyek VYORA dulu");return;}
        try{
            final File root=selectedRoot();
            org.json.JSONObject pkg=new org.json.JSONObject(new String(Files.readAllBytes(new File(root,"package.json").toPath()),StandardCharsets.UTF_8));
            if(!"vyora-core".equals(pkg.optString("name"))||!pkg.optString("version").startsWith("13.")){toast("Pengaturan ini khusus VYORA Core V13");return;}
            org.json.JSONObject local=readAiConfig(new File(root,"providers.local.json"));
            org.json.JSONObject seed=local==null?readAiConfig(new File(root,"providers.seed.private.json")):null;
            org.json.JSONObject current=local!=null?local:seed;
            org.json.JSONObject ai=current==null?null:current.optJSONObject("ai");
            boolean isGroq=ai!=null&&GROQ_URL.equals(ai.optString("url"));
            boolean hasLocalKey=local!=null&&isGroq&&!ai.optString("apiKey").isEmpty();
            LinearLayout form=column();form.setPadding(dp(20),dp(6),dp(20),dp(8));
            add(form,text("Proyek: "+name,13,FG),-2);
            add(form,text("Provider: Groq (endpoint resmi tetap).",12,MUTED),-2);
            CheckBox enable=new CheckBox(this);enable.setText("Aktifkan AI");enable.setTextColor(FG);enable.setChecked(ai==null||ai.optBoolean("enabled",false));add(form,enable,-2);
            add(form,text("Model",12,FG),-2);
            EditText model=input("Model Groq");model.setText(isGroq?ai.optString("model",GROQ_MODEL):GROQ_MODEL);model.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(120)});add(form,model,48);
            space(form,8);add(form,text("API key Groq",12,FG),-2);
            EditText key=input(hasLocalKey?"Kosong = pertahankan key lokal":"Tempel API key baru");
            key.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            key.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
            key.setSaveEnabled(false);key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            key.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2048)});add(form,key,48);
            add(form,text("Key lama tidak ditampilkan. Aktifkan hanya dengan key Groq milikmu. Jangan bagikan backup proyek yang berisi konfigurasi privat.",12,MUTED),-2);
            if(ai!=null&&!isGroq)add(form,text("Simpan dengan AI aktif akan mengganti provider sebelumnya ke Groq.",12,MUTED),-2);
            ScrollView scroll=new ScrollView(this);scroll.addView(form);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Pengaturan Provider AI").setView(scroll).setNegativeButton("Batal",null).setPositiveButton("Simpan",null).create();
            dialog.setOnDismissListener(d->key.getText().clear());
            if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.show();
            if(dialog.getWindow()!=null){dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                boolean locked=false;
                try{
                    if(loading||storageBusy||RunnerService.busy()||!name.equals(selected())||(panelMode!=null&&panelMode.locked())){toast("Stop bot dan pilih ulang proyek");return;}
                    if(!RunnerService.beginMaintenance()){toast("Proses sedang aktif");return;}
                    locked=true;
                    File currentRoot=selectedRoot();
                    if(!root.equals(currentRoot))throw new IOException("Proyek berubah");
                    org.json.JSONObject fresh=readAiConfig(new File(root,"providers.local.json"));
                    org.json.JSONObject existing=fresh==null?null:fresh.optJSONObject("ai");
                    org.json.JSONObject next=fresh==null?new org.json.JSONObject():fresh;
                    if(fresh==null&&seed!=null&&seed.optJSONObject("download")!=null)
                        next.put("download",seed.optJSONObject("download"));
                    if(enable.isChecked()){
                        String m=model.getText().toString().trim(),k=key.getText().toString().trim();
                        if(!m.matches("[A-Za-z0-9._:/-]{1,120}")){toast("Nama model tidak valid");return;}
                        if(k.isEmpty()&&existing!=null&&GROQ_URL.equals(existing.optString("url")))k=existing.optString("apiKey");
                        if(!k.matches("gsk_[A-Za-z0-9_-]{12,2044}")){toast("Masukkan API key Groq yang valid (gsk_...)");return;}
                        org.json.JSONObject updated=new org.json.JSONObject();
                        updated.put("enabled",true);updated.put("name","Groq");updated.put("url",GROQ_URL);updated.put("model",m);updated.put("apiKey",k);
                        next.put("ai",updated);
                    }else{
                        org.json.JSONObject disabled=existing==null?new org.json.JSONObject():existing;
                        disabled.put("enabled",false);next.put("ai",disabled);
                    }
                    saveAiConfig(root,next);key.getText().clear();dialog.dismiss();
                    toast("Konfigurasi AI tersimpan. Start bot lalu jalankan .providercheck.");
                }catch(Exception e){toast("Konfigurasi tidak tersimpan. Periksa file provider atau ruang penyimpanan.");}
                finally{if(locked)RunnerService.endMaintenance();}
            });
        }catch(Exception e){toast("Konfigurasi provider tidak dapat dibaca. Periksa proyek dan file JSON.");}
    }

}



