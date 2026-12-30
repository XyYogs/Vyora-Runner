package id.vyora.runner;

import android.app.*;
import android.content.*;
import android.os.*;
import android.system.Os;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;

public final class RunnerService extends Service {
    public static final String ACTION_RUN="id.vyora.runner.RUN", ACTION_STOP="id.vyora.runner.STOP";
    private static final Object LOCK=new Object();
    private static final StringBuilder LOG=new StringBuilder();
    private static volatile boolean running=false, stopping=false, maintenance=false;
    private static volatile java.lang.Process child;
    private PowerManager.WakeLock wakeLock;
    private static volatile boolean wakeHeld;
    static boolean wakeHeld(){return wakeHeld;}
    private static volatile String status="Idle", activeProject="", activeOperation="";
    private static volatile long startedAt=0;
    private static volatile int retryCount=0, lastExit=Integer.MIN_VALUE;
    private static volatile MonitorSnapshot metrics=MonitorSnapshot.EMPTY;
    static String activeProject(){return activeProject;}
    static String activeOperation(){return activeOperation;}
    static int retries(){return retryCount;}
    static int lastExit(){return lastExit;}
    static MonitorSnapshot metrics(){return metrics;}
    static long uptime(){long t=startedAt;return t==0?0:Math.max(0,SystemClock.elapsedRealtime()-t);}
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    static boolean busy(){return running||maintenance;}
    static boolean maintenance(){return maintenance;}
    static boolean beginMaintenance(){synchronized(LOCK){if(running||maintenance)return false;maintenance=true;status="Smart Update";return true;}}
    static void endMaintenance(){synchronized(LOCK){maintenance=false;status="Idle";}}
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
        if(ACTION_STOP.equals(i.getAction())){if(!maintenance)stopProcess(); return START_NOT_STICKY;}
        if(!ACTION_RUN.equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        synchronized(LOCK){if(running||maintenance){append("\n[Runner] Proses masih aktif.\n");return START_NOT_STICKY;}running=true;stopping=false;status="Preparing";retryCount=0;lastExit=Integer.MIN_VALUE;}
        startForeground(41,notification("Menyiapkan proses"));
        final String project=i.getStringExtra("project"), operation=i.getStringExtra("operation"), entry=i.getStringExtra("entry");
        activeProject=project==null?"":project;
        activeOperation=operation==null?"":operation;
        final boolean auto=i.getBooleanExtra("autoRestart",false);
        final int sampleMs=LitePolicy.telemetryMs(i.getBooleanExtra("lowResourceMode",false));
        if(i.getBooleanExtra("keepAwake",false)&&("start".equals(operation)||"npmstart".equals(operation))){
            try{
                wakeLock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"VYORA:local-runner");
                wakeLock.setReferenceCounted(false);wakeLock.acquire();wakeHeld=wakeLock.isHeld();
            }catch(RuntimeException e){append("[Runner] Opsi jaga CPU aktif tidak tersedia.\n");}
        }
        new Thread(()->execute(project,operation,entry,auto,sampleMs),"vyora-worker").start();
        return START_NOT_STICKY;
    }
    private Notification notification(String text){
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("runner","Bot Runner",NotificationManager.IMPORTANCE_LOW));
        PendingIntent launch=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,RunnerService.class).setAction(ACTION_STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"runner").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("VYORA Runner").setContentText(text).setContentIntent(launch).addAction(android.R.drawable.ic_media_pause,"Stop",stop).setOngoing(true).build();
    }
    private void ensureNpm(File base) throws IOException {
        String digest;
        try(InputStream in=getAssets().open("npm-runtime.sha256")){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[128];
            int n;while((n=in.read(buf))!=-1){if(out.size()+n>128)throw new IOException("Identitas paket npm tidak valid");out.write(buf,0,n);}
            digest=new String(out.toByteArray(),StandardCharsets.US_ASCII).trim();
        }catch(IOException e){throw new IOException("Paket npm runtime tidak tersedia atau rusak",e);}
        File dest=new File(base,"npm");
        if(NpmRuntime.ready(dest,digest))return;
        append("\n[Runner] Menyiapkan paket npm lengkap...\n");
        try(InputStream in=getAssets().open("npm-runtime.zip")){NpmRuntime.install(base,in,digest);}
        append("[Runner] Paket npm siap.\n");
    }
    private File runtimeBin() throws Exception {
        File base=new File(getFilesDir(),"runtime");base.mkdirs();
        File bin=new File(base,"bin");bin.mkdirs();
        link(node(this),new File(bin,"node"));
        for(String tool:new String[]{"ffmpeg","ffprobe"}){
            File media=new File(getApplicationInfo().nativeLibraryDir,"lib"+tool+"_exec.so");
            File target=new File(bin,tool);
            if(media.isFile()&&media.canExecute()){
                link(media,target);
                append("[Runner] "+tool+" ARM64 tersedia (binary terpaket; cek versi untuk uji runtime).\n");
            }else{
                if(java.nio.file.Files.isSymbolicLink(target.toPath()))java.nio.file.Files.deleteIfExists(target.toPath());
                append("[Runner] "+tool+" tidak tersedia.\n");
            }
        }
        prepareGit(base,bin);
        ensureNpm(base);
        return bin;
    }
    private void prepareGit(File base, File bin) throws Exception {
        File git=new File(getApplicationInfo().nativeLibraryDir,"libgit_exec.so");
        File http=new File(getApplicationInfo().nativeLibraryDir,"libgit_remote_http_exec.so");
        if(!git.isFile()||!git.canExecute()||!http.isFile()||!http.canExecute())
            throw new IOException("Runtime Git ARM64 tidak lengkap. Instal APK Runner yang lengkap.");
        link(git,new File(bin,"git"));
        link(http,new File(bin,"git-remote-http"));
        link(http,new File(bin,"git-remote-https"));
        File templates=new File(base,"git-templates");
        if(!templates.isDirectory()&&!templates.mkdirs())throw new IOException("Git templates tidak tersedia");
        // Trust Android system CA roots only, never disable TLS validation.
        java.security.KeyStore roots=java.security.KeyStore.getInstance("AndroidCAStore");
        roots.load(null);
        File pem=new File(base,"git-ca.pem");
        File tmp=File.createTempFile("git-ca-",".pem",base);
        int count=0;
        try {
            try(Writer writer=new OutputStreamWriter(new FileOutputStream(tmp),StandardCharsets.US_ASCII)){
                Enumeration<String> aliases=roots.aliases();
                while(aliases.hasMoreElements()){
                    String alias=aliases.nextElement();
                    if(!alias.startsWith("system:"))continue;
                    java.security.cert.Certificate cert=roots.getCertificate(alias);
                    if(cert==null)continue;
                    writer.write("-----BEGIN CERTIFICATE-----\n");
                    writer.write(java.util.Base64.getMimeEncoder(64,new byte[]{10}).encodeToString(cert.getEncoded()));
                    writer.write("\n-----END CERTIFICATE-----\n");
                    count++;
                }
            }
            if(count==0)throw new IOException("Android system CA tidak tersedia");
            java.nio.file.Files.move(tmp.toPath(),pem.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }finally{tmp.delete();}
        append("[Runner] Git ARM64 + HTTPS siap (CA sistem: "+count+").\n");
    }
    private static void configureGit(Map<String,String> env, File bin) {
        File base=bin.getParentFile();
        env.put("npm_config_git",new File(bin,"git").getAbsolutePath());
        env.put("GIT_EXEC_PATH",bin.getAbsolutePath());
        env.put("GIT_SSL_CAINFO",new File(base,"git-ca.pem").getAbsolutePath());
        env.put("GIT_TEMPLATE_DIR",new File(base,"git-templates").getAbsolutePath());
        env.put("GIT_TERMINAL_PROMPT","0");
        env.put("GIT_CONFIG_NOSYSTEM","1");
        // Public GitHub dependencies commonly use SSH URLs; npm can use HTTPS instead.
        String[] urls={"ssh://git@github.com/","git@github.com:","git://github.com/"};
        env.put("GIT_CONFIG_COUNT",Integer.toString(urls.length));
        for(int i=0;i<urls.length;i++){
            env.put("GIT_CONFIG_KEY_"+i,"url.https://github.com/.insteadOf");
            env.put("GIT_CONFIG_VALUE_"+i,urls[i]);
        }
    }
    private static void link(File src,File dest) throws Exception {
        if(dest.exists()||java.nio.file.Files.isSymbolicLink(dest.toPath()))dest.delete();
        Os.symlink(src.getAbsolutePath(),dest.getAbsolutePath());
    }
    private void warnNativeDependencies(File dir) {
        try {
            JSONObject json=new JSONObject(new String(java.nio.file.Files.readAllBytes(
                new File(dir,"package.json").toPath()),StandardCharsets.UTF_8));
            Set<String> found=new LinkedHashSet<>();
            String[] nativeNames={"better-sqlite3","sqlite3","sharp","@napi-rs/canvas","canvas",
                "ffmpeg-static","@ffmpeg-installer/ffmpeg","@ffprobe-installer/ffprobe","@zapo-js/voip"};
            for(String section:new String[]{"dependencies","optionalDependencies","devDependencies"}){
                JSONObject deps=json.optJSONObject(section);
                if(deps!=null)for(String dependency:nativeNames)if(deps.has(dependency))found.add(dependency);
            }
            if(!found.isEmpty())append("\n[Kompatibilitas] Dependency yang mungkin membutuhkan binary Android: "
                +String.join(", ",found)+".\n"
                +"[Kompatibilitas] Node-gyp CLI tersedia, tetapi compiler C/C++ dan Python belum dibundel; FFmpeg/FFprobe diperiksa terpisah.\n");
        }catch(Exception e){append("\n[Runner] Tidak dapat membaca daftar dependency: "+e.getMessage()+"\n");}
    }
    private File entryFile(File dir,String entry)throws IOException {
        if(entry==null||entry.trim().isEmpty())throw new IOException("Masukkan entrypoint, mis. index.js");
        String value=entry.trim();
        File js=ProjectFiles.safe(dir,value);
        if(!js.isFile()&&value.startsWith("node "))js=ProjectFiles.safe(dir,value.substring(5).trim());
        if(!js.isFile())throw new IOException("Entrypoint tidak ditemukan: "+value+". Masukkan nama file, tanpa argumen shell.");
        return js;
    }
    private void execute(String name,String op,String entry,boolean auto,int sampleMs){
        try{
            while(!stopping){
                int exit=executeOnce(name,op,entry,sampleMs);
                lastExit=exit;
                if(!RetryPolicy.shouldRetry(auto,stopping,op,exit,retryCount))break;
                retryCount++;
                status="Restart "+retryCount+"/"+RetryPolicy.MAX_RETRIES;
                append("\n[Runner] Bot keluar dengan kode "+exit+". Restart "+retryCount+"/"+RetryPolicy.MAX_RETRIES+" dalam 5 detik. Tekan Stop untuk membatalkan.\n");
                getSystemService(NotificationManager.class).notify(41,notification(status));
                long deadline=SystemClock.elapsedRealtime()+RetryPolicy.DELAY_MS;
                synchronized(LOCK){
                    while(!stopping){
                        long delay=deadline-SystemClock.elapsedRealtime();
                        if(delay<=0)break;
                        LOCK.wait(delay);
                    }
                }
            }
            if(!stopping&&auto&&"start".equals(op)&&retryCount>=RetryPolicy.MAX_RETRIES&&lastExit!=0)
                append("[Runner] Batas auto restart tercapai. Periksa log sebelum mencoba lagi.\n");
        }catch(Exception e){if(!stopping){lastExit=1;append("\n[Runner] "+e.getMessage()+"\n");}}
        finally{
            if(!stopping&&lastExit!=Integer.MIN_VALUE&&lastExit!=0){
                getSharedPreferences("runtime_health",MODE_PRIVATE).edit()
                    .putLong("failureTime",System.currentTimeMillis()).putInt("exit",lastExit)
                    .putString("operation",Arrays.asList("install","start","npmstart","version").contains(op)?op:"unknown").apply();
            }
            releaseWake();
            synchronized(LOCK){child=null;startedAt=0;metrics=MonitorSnapshot.EMPTY;running=false;stopping=false;status="Idle";activeProject="";activeOperation="";}
            MAIN.post(()->{if(!running){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}});
        }
    }
    private File monitorScript() throws IOException{
        File target=new File(getFilesDir(),"runtime/vyora-monitor.cjs");
        try(InputStream in=getAssets().open("vyora-monitor.cjs")){
            java.nio.file.Files.copy(in,target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }
    private void collectMetrics(java.lang.Process process,File dir,int sampleMs){
        Thread sampler=new Thread(()->{
            while(child==process&&process.isAlive()){
                MonitorSnapshot snapshot=MonitorSnapshot.read(dir,System.currentTimeMillis());
                synchronized(LOCK){if(child==process)metrics=snapshot;}
                try{Thread.sleep(sampleMs);}catch(InterruptedException e){return;}
            }
        },"vyora-telemetry");
        sampler.setDaemon(true);sampler.start();
    }
    private int executeOnce(String name,String op,String entry,int sampleMs)throws Exception{
        java.lang.Process local=null;File monitorDir=null;
        try{
            if(!runtimeReady(this))throw new IOException("Runtime Node Android belum dipaketkan. Build dengan runtime pack terlebih dahulu.");
            File bin=runtimeBin(),dir=ProjectFiles.safe(ProjectFiles.root(this),name==null?"":name);
            if(!dir.isDirectory()||!new File(dir,"package.json").isFile())throw new IOException("Proyek tidak ditemukan");
            if(SmartUpdate.needsRecovery(dir))throw new IOException("Smart Update belum selesai. Gunakan Rollback sebelum menjalankan bot.");
            ArrayList<String> args=new ArrayList<>();args.add(node(this).getAbsolutePath());
            if("install".equals(op)||"npmstart".equals(op)){
                if(!npm(this).isFile())throw new IOException("npm runtime belum tersedia");
                args.add(npm(this).getAbsolutePath());
                if("install".equals(op)){if(dir.getUsableSpace()<64L*1024*1024)throw new IOException("Penyimpanan kosong kurang dari 64 MB; kosongkan ruang sebelum NPM Install.");warnNativeDependencies(dir);args.add("install");args.add("--no-audit");args.add("--no-fund");args.add("--foreground-scripts");}
                else args.add("start");
            }else if("version".equals(op)){args.add("--version");}
            else{args.add(entryFile(dir,entry).getAbsolutePath());}
            ProcessBuilder pb=new ProcessBuilder(args).directory(dir).redirectErrorStream(true);
            Map<String,String> env=pb.environment();
            env.put("PATH",bin.getAbsolutePath()+":"+getApplicationInfo().nativeLibraryDir+":/system/bin:/system/xbin");
            env.put("LD_LIBRARY_PATH",getApplicationInfo().nativeLibraryDir);
            configureGit(env,bin);
            for(String tool:new String[]{"ffmpeg","ffprobe"}){
                File executable=new File(getApplicationInfo().nativeLibraryDir,"lib"+tool+"_exec.so");
                if(executable.isFile()&&executable.canExecute())env.put(tool.toUpperCase(java.util.Locale.ROOT)+"_PATH",executable.getAbsolutePath());
            }
            env.put("HOME",getFilesDir().getAbsolutePath());env.put("TMPDIR",getCacheDir().getAbsolutePath());
            env.put("VYORA_ANDROID_CLI","1");env.put("npm_config_script_shell","/system/bin/sh");env.put("npm_config_cache",new File(getCacheDir(),"npm").getAbsolutePath());
            if("start".equals(op)||"npmstart".equals(op)){
                try{
                    File script=monitorScript();
                    monitorDir=java.nio.file.Files.createTempDirectory(getCacheDir().toPath(),"vyora-monitor-").toFile();
                    env.put("VYORA_MONITOR_DIR",monitorDir.getAbsolutePath());
                    env.put("VYORA_MONITOR_INTERVAL_MS",Integer.toString(sampleMs));
                    String old=env.get("NODE_OPTIONS");
                    env.put("NODE_OPTIONS",(old==null?"":old+" ")+"--require=\""+script.getAbsolutePath()+"\"");
                }catch(IOException e){append("[Runner] Telemetri tidak tersedia: "+e.getMessage()+"\n");}
            }
            status="Running: "+op;append("\n$ "+op+" ("+name+")\n");
            synchronized(LOCK){if(stopping)throw new IOException("Dibatalkan");local=pb.start();child=local;startedAt=SystemClock.elapsedRealtime();metrics=MonitorSnapshot.EMPTY;}
            if(monitorDir!=null)collectMetrics(local,monitorDir,sampleMs);
            getSystemService(NotificationManager.class).notify(41,notification(status));
            try(Reader r=new InputStreamReader(local.getInputStream(),StandardCharsets.UTF_8)){char[] b=new char[2048];int n;while((n=r.read(b))!=-1)append(new String(b,0,n));}
            int exit=local.waitFor();append("\n[Exit "+exit+"]\n");
            if(exit!=0&&!stopping&&"install".equals(op))append("[Runner] Instalasi gagal. Baca error package di atas. CLI JavaScript didukung; addon native tetap membutuhkan build atau binary Android ARM64 yang kompatibel. Jangan gunakan Start sebelum dependency wajib terpasang.\n");
            return exit;
        }finally{
            if(local!=null&&local.isAlive())local.destroyForcibly();
            synchronized(LOCK){child=null;startedAt=0;metrics=MonitorSnapshot.EMPTY;}
            if(monitorDir!=null)ProjectFiles.deleteTree(monitorDir);
        }
    }
    private void stopProcess(){synchronized(LOCK){stopping=true;status="Stopping";LOCK.notifyAll();java.lang.Process p=child;if(p!=null){p.destroy();MAIN.postDelayed(()->{if(p.isAlive())p.destroyForcibly();},2500);}}}
    private synchronized void releaseWake(){if(wakeLock!=null){if(wakeLock.isHeld())wakeLock.release();wakeLock=null;}wakeHeld=false;}
    @Override public void onDestroy(){if(running)stopProcess();releaseWake();super.onDestroy();}
}


