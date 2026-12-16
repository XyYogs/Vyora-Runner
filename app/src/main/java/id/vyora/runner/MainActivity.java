package id.vyora.runner;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.graphics.Typeface;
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
    private int BG, PANEL, FG, ACCENT, MUTED, STROKE, SURFACE;
    private boolean darkTheme=true;
    private void applyPalette(){
        BG=darkTheme?Color.rgb(11,7,21):Color.rgb(248,244,255);
        PANEL=darkTheme?Color.rgb(24,17,38):Color.WHITE;
        SURFACE=darkTheme?Color.rgb(37,25,58):Color.rgb(241,232,255);
        FG=darkTheme?Color.rgb(248,241,255):Color.rgb(42,27,62);
        ACCENT=darkTheme?Color.rgb(196,151,255):Color.rgb(132,78,211);
        MUTED=darkTheme?Color.rgb(184,168,204):Color.rgb(119,101,143);
        STROKE=darkTheme?Color.rgb(62,43,89):Color.rgb(226,212,246);
    }
    android.graphics.drawable.GradientDrawable shape(int color,int stroke,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(color);d.setCornerRadius(dp(radius));
        if(stroke!=0)d.setStroke(dp(1),stroke);
        return d;
    }
    LinearLayout card(){
        LinearLayout v=column();v.setPadding(dp(16),dp(15),dp(16),dp(15));
        v.setBackground(shape(PANEL,STROKE,22));return v;
    }
    TextView heading(String s){TextView t=text(s,16,FG);t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    void section(LinearLayout parent,String title){TextView t=heading(title);add(parent,t,-2);space(parent,10);}
    void styleInput(EditText e){
        e.setSingleLine(true);e.setPadding(dp(13),0,dp(13),0);
        e.setBackground(shape(SURFACE,STROKE,14));
    }
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView status, runtime, logs;
    private EditText entry, stdin;
    private Spinner projects;
    private ScrollView consoleScroll;
    private String[] names=new String[0];
    private String previousLog="", backupName;
    private boolean loading=false;
    private final Runnable refresh=new Runnable(){public void run(){
        status.setText(RunnerService.status());
        runtime.setText(RunnerService.runtimeReady(MainActivity.this)?"Node runtime terpasang • ARM64":"Build preview • runtime Node belum terpasang");
        String current=RunnerService.console();
        if(!current.equals(previousLog)){boolean atBottom=consoleScroll.getChildAt(0).getBottom()-consoleScroll.getHeight()-consoleScroll.getScrollY()<dp(50);logs.setText(current);previousLog=current;if(atBottom)consoleScroll.post(()->consoleScroll.fullScroll(View.FOCUS_DOWN));}
        handler.postDelayed(this,500);
    }};
    int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    TextView text(String value,int size,int color){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);return t;}
    LinearLayout column(){LinearLayout a=new LinearLayout(this);a.setOrientation(LinearLayout.VERTICAL);return a;}
    LinearLayout row(){LinearLayout a=new LinearLayout(this);a.setOrientation(LinearLayout.HORIZONTAL);return a;}
    void add(LinearLayout a,View v,int h){a.addView(v,new LinearLayout.LayoutParams(-1,h<0?h:dp(h)));}
    void space(LinearLayout a,int n){add(a,new View(this),n);}
    void button(LinearLayout r,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setAllCaps(false);b.setTextColor(FG);b.setMinHeight(dp(44));b.setPadding(dp(5),0,dp(5),0);b.setBackground(shape(SURFACE,STROKE,14));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(46),1);lp.setMargins(dp(3),0,dp(3),0);r.addView(b,lp);b.setOnClickListener(v->action.run());}
    EditText input(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextColor(FG);e.setHintTextColor(MUTED);return e;}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        darkTheme=getPreferences(MODE_PRIVATE).getBoolean("dark_theme",true);applyPalette();
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        if(Build.VERSION.SDK_INT>=23)getWindow().getDecorView().setSystemUiVisibility(darkTheme?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        LinearLayout outer=column();outer.setBackgroundColor(BG);
        outer.setPadding(dp(18),dp(12),dp(18),dp(12));setContentView(outer);

        LinearLayout brand=row();brand.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout mark=new FrameLayout(this);
        mark.setBackground(shape(SURFACE,ACCENT,16));mark.setClipToOutline(true);
        TextView fallback=text("V",29,ACCENT);fallback.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        fallback.setGravity(Gravity.CENTER);mark.addView(fallback,new FrameLayout.LayoutParams(-1,-1));
        try(InputStream avatar=getAssets().open("vyora-avatar.webp.b64");ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] buffer=new byte[4096];int count;while((count=avatar.read(buffer))!=-1)bytes.write(buffer,0,count);
            byte[] imageBytes=Base64.decode(bytes.toByteArray(),Base64.DEFAULT);
            Bitmap bitmap=BitmapFactory.decodeByteArray(imageBytes,0,imageBytes.length);
            if(bitmap!=null){ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setScaleType(ImageView.ScaleType.CENTER_CROP);mark.addView(image,new FrameLayout.LayoutParams(-1,-1));fallback.setVisibility(View.GONE);}
        }catch(Exception ignored){}
        brand.addView(mark,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout brandText=column();brandText.setPadding(dp(11),0,0,0);
        TextView eyebrow=text("WHATSAPP AUTOMATION",9,MUTED);eyebrow.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        add(brandText,eyebrow,-2);
        TextView title=text("VYORA MD",23,FG);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);add(brandText,title,-2);
        brand.addView(brandText,new LinearLayout.LayoutParams(0,-2,1));
        TextView theme=text(darkTheme?"☀":"☾",22,ACCENT);theme.setGravity(Gravity.CENTER);
        theme.setBackground(shape(PANEL,STROKE,15));brand.addView(theme,new LinearLayout.LayoutParams(dp(46),dp(46)));
        theme.setOnClickListener(v->{getPreferences(MODE_PRIVATE).edit().putBoolean("dark_theme",!darkTheme).apply();recreate();});
        add(outer,brand,-2);space(outer,17);

        ScrollView page=new ScrollView(this);page.setFillViewport(false);
        LinearLayout content=column();content.setPadding(0,0,0,dp(8));page.addView(content);
        LinearLayout hero=card();
        TextView tag=text("VYORA MD  •  ANDROID RUNNER",10,ACCENT);tag.setTypeface(Typeface.DEFAULT,Typeface.BOLD);add(hero,tag,-2);
        space(hero,7);
        TextView headline=text("Your bot. Your control.",23,FG);headline.setTypeface(Typeface.DEFAULT,Typeface.BOLD);add(hero,headline,-2);
        space(hero,5);
        TextView subtitle=text("Your WhatsApp companion, now in your control.",13,MUTED);add(hero,subtitle,-2);
        space(hero,14);
        LinearLayout statusRow=row();statusRow.setGravity(Gravity.CENTER_VERTICAL);
        status=text("●  Idle",13,ACCENT);status.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        statusRow.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        runtime=text("Runtime belum tersedia",11,MUTED);runtime.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        statusRow.addView(runtime,new LinearLayout.LayoutParams(0,-2,1));
        add(hero,statusRow,-2);add(content,hero,-2);space(content,13);

        LinearLayout projectCard=card();section(projectCard,"Project workspace");
        TextView helper=text("Import source VYORA MD atau pilih project yang sudah tersimpan.",12,MUTED);add(projectCard,helper,-2);space(projectCard,10);
        projects=new Spinner(this);projects.setBackground(shape(SURFACE,STROKE,14));add(projectCard,projects,48);space(projectCard,8);
        entry=input("Entrypoint, mis. index.js");entry.setText("index.js");styleInput(entry);add(projectCard,entry,48);space(projectCard,10);
        LinearLayout importRow=row();button(importRow,"＋ Import ZIP",this::pickZip);button(importRow,"Backup",this::pickBackup);add(projectCard,importRow,-2);
        add(content,projectCard,-2);space(content,13);

        LinearLayout controlCard=card();section(controlCard,"Runtime controls");
        LinearLayout actions=row();button(actions,"NPM Install",()->run("install"));button(actions,"Start bot",()->run("start"));add(controlCard,actions,-2);space(controlCard,7);
        LinearLayout actions2=row();button(actions2,"NPM Start",()->run("npmstart"));button(actions2,"Node -v",()->run("version"));button(actions2,"Files",this::files);add(controlCard,actions2,-2);
        add(content,controlCard,-2);space(content,13);

        LinearLayout consoleCard=card();LinearLayout consoleHead=row();consoleHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView consoleTitle=heading("Live console");consoleHead.addView(consoleTitle,new LinearLayout.LayoutParams(0,-2,1));
        TextView clear=text("CLEAR",10,ACCENT);clear.setTypeface(Typeface.DEFAULT,Typeface.BOLD);clear.setPadding(dp(10),dp(7),dp(10),dp(7));clear.setBackground(shape(SURFACE,STROKE,10));clear.setOnClickListener(v->RunnerService.clear());consoleHead.addView(clear);
        add(consoleCard,consoleHead,-2);space(consoleCard,9);
        consoleScroll=new ScrollView(this);consoleScroll.setBackground(shape(darkTheme?Color.rgb(5,12,18):Color.rgb(235,243,242),STROKE,15));consoleScroll.setFillViewport(true);
        logs=text("Import ZIP untuk mulai. Jalankan hanya source code yang kamu percaya.",12,darkTheme?Color.rgb(151,228,188):Color.rgb(40,112,93));
        logs.setTypeface(Typeface.MONOSPACE);logs.setTextIsSelectable(true);logs.setPadding(dp(12),dp(12),dp(12),dp(12));consoleScroll.addView(logs);
        consoleCard.addView(consoleScroll,new LinearLayout.LayoutParams(-1,dp(230)));
        space(consoleCard,9);
        LinearLayout io=row();stdin=input("Input console / pairing");styleInput(stdin);io.addView(stdin,new LinearLayout.LayoutParams(0,dp(48),3));
        button(io,"Send",()->{RunnerService.input(stdin.getText().toString());stdin.setText("");});add(consoleCard,io,-2);
        space(consoleCard,8);
        LinearLayout stopRow=row();button(stopRow,"Stop process",this::stop);add(consoleCard,stopRow,-2);
        add(content,consoleCard,-2);
        outer.addView(page,new LinearLayout.LayoutParams(-1,0,1));

        projects.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){}public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){if(pos>=0&&pos<names.length)guessEntry(names[pos]);}});
        loadProjects(null);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},10);
    }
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
    void pickZip(){if(loading||RunnerService.busy()){toast("Hentikan proses terlebih dahulu");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,IMPORT);}
    void pickBackup(){if(loading||RunnerService.busy()){toast("Stop bot sebelum backup");return;}backupName=selected();if(backupName==null){toast("Pilih proyek");return;}new AlertDialog.Builder(this).setTitle("Backup privat").setMessage("Backup mencakup source, database dan session jika ada. Session bersifat rahasia; jangan bagikan ZIP.").setNegativeButton("Batal",null).setPositiveButton("Lanjut",(d,w)->{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,backupName+"-backup.zip");startActivityForResult(i,BACKUP);}).show();}
    String displayName(Uri uri){try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return "bot.zip";}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();loading=true;
        if(request==IMPORT){String n=displayName(uri);new Thread(()->{try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("File tidak bisa dibaca");File f=ProjectFiles.importZip(this,in,n);runOnUiThread(()->{loadProjects(f.getName());toast("Import berhasil");});}catch(Exception e){runOnUiThread(()->toast(e.getMessage()));}finally{runOnUiThread(()->loading=false);}}).start();}
        else if(request==BACKUP){String n=backupName;new Thread(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("Tujuan tidak bisa ditulis");ProjectFiles.backup(ProjectFiles.safe(ProjectFiles.root(this),n),out);runOnUiThread(()->toast("Backup selesai"));}catch(Exception e){runOnUiThread(()->toast(e.getMessage()));}finally{runOnUiThread(()->loading=false);}}).start();}
        else loading=false;
    }
    void run(String operation){if(loading||RunnerService.busy()){toast("Proses lain masih aktif");return;}String name=selected();if(name==null){toast("Import ZIP dulu");return;}if(!RunnerService.runtimeReady(this)){toast("Runtime Node belum dipaketkan");return;}
        Runnable launch=()->{Intent i=new Intent(this,RunnerService.class).setAction(RunnerService.ACTION_RUN).putExtra("project",name).putExtra("operation",operation).putExtra("entry",entry.getText().toString());startForegroundService(i);};
        if(operation.equals("version"))launch.run();else new AlertDialog.Builder(this).setTitle("Jalankan kode lokal?").setMessage("Kode dan script dependency dapat membaca file privat runner dan mengakses internet. Lanjutkan hanya untuk SC tepercaya.").setNegativeButton("Batal",null).setPositiveButton("Jalankan",(d,w)->launch.run()).show();
    }
    void stop(){if(RunnerService.busy())startService(new Intent(this,RunnerService.class).setAction(RunnerService.ACTION_STOP));else toast("Tidak ada proses aktif");}
    void files(){try{browse(selectedRoot(),selectedRoot());}catch(Exception e){toast(e.getMessage());}}
    void browse(File root,File dir){
        File[] children=dir.listFiles(f->!Files.isSymbolicLink(f.toPath()));if(children==null)return;Arrays.sort(children,Comparator.comparing(File::getName));
        String[] labels=new String[children.length+(dir.equals(root)?0:1)];int offset=dir.equals(root)?0:1;if(offset==1)labels[0]="← ..";
        for(int i=0;i<children.length;i++)labels[i+offset]=(children[i].isDirectory()?"[DIR] ":"")+children[i].getName();
        new AlertDialog.Builder(this).setTitle(dir.getName()).setItems(labels,(d,w)->{if(offset==1&&w==0){browse(root,dir.getParentFile());return;}File f=children[w-offset];if(f.isDirectory())browse(root,f);else edit(f);}).setNegativeButton("Tutup",null).show();
    }
    void edit(File file){if(RunnerService.busy()){toast("Stop proses sebelum edit");return;}try{
        String n=file.getName().toLowerCase(Locale.ROOT);if(!(n.endsWith(".js")||n.endsWith(".cjs")||n.endsWith(".mjs")||n.endsWith(".json")||n.endsWith(".txt")||n.endsWith(".md")||n.endsWith(".env")||n.endsWith(".yml")||n.endsWith(".yaml"))||file.length()>1000000){toast("Editor hanya untuk file teks hingga 1 MB");return;}
        EditText field=new EditText(this);field.setTypeface(Typeface.MONOSPACE);field.setTextSize(12);field.setGravity(Gravity.TOP);field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);field.setText(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));ScrollView scroll=new ScrollView(this);scroll.addView(field);
        new AlertDialog.Builder(this).setTitle(file.getName()).setView(scroll).setNegativeButton("Batal",null).setPositiveButton("Simpan",(d,w)->{try{if(RunnerService.busy())throw new IOException("Proses sedang aktif");Files.write(file.toPath(),field.getText().toString().getBytes(StandardCharsets.UTF_8));toast("Tersimpan");}catch(Exception e){toast(e.getMessage());}}).show();
    }catch(Exception e){toast(e.getMessage());}}
}
