package id.vyora.runner;

import android.app.*;
import android.content.*;
import android.os.*;
import android.system.Os;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class RunnerService extends Service {
    public static final String ACTION_RUN="id.vyora.runner.RUN", ACTION_STOP="id.vyora.runner.STOP";
    private static final Object LOCK=new Object();
    private static final StringBuilder LOG=new StringBuilder();
    private static volatile boolean running=false, stopping=false;
    private static volatile java.lang.Process child;
    private static volatile String status="Idle";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    static boolean busy(){return running;}
    static String status(){return status;}
    static String console(){synchronized(LOCK){return LOG.toString();}}
    static void append(String s){synchronized(LOCK){LOG.append(s); if(LOG.length()>160000)LOG.delete(0,LOG.length()-120000);}}
    static void clear(){synchronized(LOCK){LOG.setLength(0);}}
    static void input(String s){
        java.lang.Process p=child; if(p==null) {append("\n[Runner] Tidak ada proses aktif.\n"); return;}
        new Thread(()->{try{OutputStream o=p.getOutputStream(); synchronized(o){o.write((s+"\n").getBytes(StandardCharsets.UTF_8));o.flush();}}catch(Exception e){append("\n[Input] "+e.getMessage()+"\n");}}).start();
    }
    static File node(Context c){return new File(c.getApplicationInfo().nativeLibraryDir,"libnode_exec.so");}
    static boolean runtimeReady(Context c){return node(c).isFile()&&node(c).canExecute();}
    static File npm(Context c){return new File(c.getFilesDir(),"runtime/npm/bin/npm-cli.js");}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        if(ACTION_STOP.equals(i.getAction())){stopProcess(); return START_NOT_STICKY;}
        if(!ACTION_RUN.equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        synchronized(LOCK){if(running){append("\n[Runner] Proses masih aktif.\n");return START_NOT_STICKY;}running=true;stopping=false;}
        startForeground(41,notification("Menyiapkan proses"));
        final String project=i.getStringExtra("project"), operation=i.getStringExtra("operation"), entry=i.getStringExtra("entry");
        new Thread(()->execute(project,operation,entry),"vyora-worker").start();
        return START_NOT_STICKY;
    }
    private Notification notification(String text){
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("runner","Bot Runner",NotificationManager.IMPORTANCE_LOW));
        PendingIntent launch=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,RunnerService.class).setAction(ACTION_STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"runner").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("VYORA Runner").setContentText(text).setContentIntent(launch).addAction(android.R.drawable.ic_media_pause,"Stop",stop).setOngoing(true).build();
    }
    private void extractAssets(String path,File target) throws IOException {
        String[] list=getAssets().list(path);
        if(list!=null&&list.length>0){target.mkdirs();for(String n:list)extractAssets(path+"/"+n,new File(target,n));}
        else {target.getParentFile().mkdirs();try(InputStream in=getAssets().open(path);OutputStream out=new FileOutputStream(target)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}}
    }
    private File runtimeBin() throws Exception {
        File base=new File(getFilesDir(),"runtime");base.mkdirs();
        File bin=new File(base,"bin");bin.mkdirs();
        link(node(this),new File(bin,"node"));
        File ffmpeg=new File(getApplicationInfo().nativeLibraryDir,"libffmpeg_exec.so");
        if(ffmpeg.isFile())link(ffmpeg,new File(bin,"ffmpeg"));
        if(!npm(this).exists()) {
            String[] assets=getAssets().list("npm");
            if(assets!=null&&assets.length>0)extractAssets("npm",new File(base,"npm"));
        }
        return bin;
    }
    private static void link(File src,File dest) throws Exception {
        if(dest.exists()||java.nio.file.Files.isSymbolicLink(dest.toPath()))dest.delete();
        Os.symlink(src.getAbsolutePath(),dest.getAbsolutePath());
    }
    private void execute(String name,String op,String entry){
        java.lang.Process local=null;
        try{
            if(!runtimeReady(this))throw new IOException("Runtime Node Android belum dipaketkan. Build dengan runtime pack terlebih dahulu.");
            File bin=runtimeBin(),dir=ProjectFiles.safe(ProjectFiles.root(this),name==null?"":name);
            if(!dir.isDirectory()||!new File(dir,"package.json").isFile())throw new IOException("Proyek tidak ditemukan");
            ArrayList<String> args=new ArrayList<>();args.add(node(this).getAbsolutePath());
            if("install".equals(op)||"npmstart".equals(op)){
                if(!npm(this).isFile())throw new IOException("npm runtime belum tersedia");
                args.add(npm(this).getAbsolutePath());
                if("install".equals(op)){args.add("install");args.add("--no-audit");args.add("--no-fund");}
                else args.add("start");
            }else if("version".equals(op)){args.add("--version");}
            else{if(entry==null||entry.trim().isEmpty())throw new IOException("Masukkan entrypoint");File js=ProjectFiles.safe(dir,entry.trim());if(!js.isFile())throw new IOException("Entrypoint tidak ditemukan");args.add(js.getAbsolutePath());}
            ProcessBuilder pb=new ProcessBuilder(args).directory(dir).redirectErrorStream(true);
            Map<String,String> env=pb.environment();
            env.put("PATH",bin.getAbsolutePath()+":"+getApplicationInfo().nativeLibraryDir+":/system/bin:/system/xbin");
            env.put("LD_LIBRARY_PATH",getApplicationInfo().nativeLibraryDir);
            env.put("HOME",getFilesDir().getAbsolutePath());env.put("TMPDIR",getCacheDir().getAbsolutePath());
            env.put("npm_config_script_shell","/system/bin/sh");env.put("npm_config_cache",new File(getCacheDir(),"npm").getAbsolutePath());
            status="Running: "+op;append("\n$ "+op+" ("+name+")\n");
            synchronized(LOCK){if(stopping)throw new IOException("Dibatalkan");local=pb.start();child=local;}
            getSystemService(NotificationManager.class).notify(41,notification(status));
            try(Reader r=new InputStreamReader(local.getInputStream(),StandardCharsets.UTF_8)){char[] b=new char[2048];int n;while((n=r.read(b))!=-1)append(new String(b,0,n));}
            int exit=local.waitFor();append("\n[Exit "+exit+"]\n");
        }catch(Exception e){append("\n[Runner] "+e.getMessage()+"\n");}
        finally{
            if(local!=null&&local.isAlive())local.destroyForcibly();
            synchronized(LOCK){child=null;running=false;stopping=false;status="Idle";}
            MAIN.post(()->{if(!running){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}});
        }
    }
    private void stopProcess(){synchronized(LOCK){stopping=true;status="Stopping";java.lang.Process p=child;if(p!=null){p.destroy();MAIN.postDelayed(()->{if(p.isAlive())p.destroyForcibly();},2500);}}}
    @Override public void onDestroy(){if(running)stopProcess();super.onDestroy();}
}
