package id.vyora.runner;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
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
    private final int BG=Color.rgb(16,21,31), PANEL=Color.rgb(27,37,51), FG=Color.rgb(232,239,246), MINT=Color.rgb(104,216,203), MUTED=Color.rgb(165,182,199);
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
    void button(LinearLayout r,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(FG);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PANEL));r.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));b.setOnClickListener(v->action.run());}
    EditText input(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextColor(FG);e.setHintTextColor(MUTED);return e;}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        LinearLayout outer=column();outer.setBackgroundColor(BG);outer.setPadding(dp(18),dp(14),dp(18),dp(10));setContentView(outer);
        TextView title=text("VYORA / RUNNER",24,MINT);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);add(outer,title,-2);
        runtime=text("",13,MUTED);add(outer,runtime,-2);space(outer,10);
        LinearLayout top=row();button(top,"+ Import ZIP",this::pickZip);button(top,"Backup",this::pickBackup);add(outer,top,-2);
        projects=new Spinner(this);projects.setBackgroundColor(PANEL);add(outer,projects,48);
        entry=input("Entrypoint, mis. index.js");entry.setText("index.js");add(outer,entry,48);
        LinearLayout actions=row();button(actions,"NPM Install",()->run("install"));button(actions,"Start",()->run("start"));button(actions,"Stop",this::stop);add(outer,actions,-2);
        LinearLayout actions2=row();button(actions2,"NPM Start",()->run("npmstart"));button(actions2,"Node -v",()->run("version"));button(actions2,"Files",this::files);add(outer,actions2,-2);
        LinearLayout statusRow=row();status=text("Idle",14,MINT);statusRow.addView(status,new LinearLayout.LayoutParams(0,dp(32),1));TextView clear=text("Clear",14,MUTED);clear.setPadding(dp(12),dp(4),dp(4),0);clear.setOnClickListener(v->RunnerService.clear());statusRow.addView(clear);add(outer,statusRow,-2);
        consoleScroll=new ScrollView(this);consoleScroll.setBackgroundColor(Color.rgb(6,11,18));consoleScroll.setFillViewport(true);logs=text("Import ZIP untuk mulai. Jalankan hanya SC yang tepercaya.",12,Color.rgb(151,228,188));logs.setTypeface(Typeface.MONOSPACE);logs.setTextIsSelectable(true);logs.setPadding(dp(12),dp(12),dp(12),dp(12));consoleScroll.addView(logs);outer.addView(consoleScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout io=row();stdin=input("Input console / pairing");io.addView(stdin,new LinearLayout.LayoutParams(0,dp(48),3));button(io,"Send",()->{RunnerService.input(stdin.getText().toString());stdin.setText("");});add(outer,io,-2);
        projects.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){if(pos>=0&&pos<names.length)guessEntry(names[pos]);}});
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
