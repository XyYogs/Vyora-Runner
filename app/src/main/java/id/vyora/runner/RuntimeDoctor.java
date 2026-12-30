package id.vyora.runner;

import android.app.NotificationManager;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.BatteryManager;
import android.os.Debug;
import android.os.PowerManager;
import android.security.NetworkSecurityPolicy;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.StatFs;
import java.io.File;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Read-only, bounded local probes. Never executes project code or logs secrets. */
final class RuntimeDoctor {
    private RuntimeDoctor(){}
    static String inspect(Context c){
        StringBuilder out=new StringBuilder();
        out.append("Android ").append(Build.VERSION.RELEASE).append(" · ").append(Build.SUPPORTED_ABIS[0]).append('\n');
        out.append(deviceHealth(c)).append("\n");
        out.append("Node: ").append(probe(c,RunnerService.node(c),"--version")).append('\n');
        out.append("SQLite: ").append(probe(c,RunnerService.node(c),"-e","const {DatabaseSync}=require('node:sqlite');const d=new DatabaseSync(':memory:');d.exec('SELECT 1');d.close()")).append('\n');
        for(String tool:new String[]{"ffmpeg","ffprobe"}){
            File f=new File(c.getApplicationInfo().nativeLibraryDir,"lib"+tool+"_exec.so");
            out.append(tool).append(": ").append(probe(c,f,"-version")).append('\n');
        }
        out.append("Git ARM64: ").append(probe(c,new File(c.getApplicationInfo().nativeLibraryDir,"libgit_exec.so"),"--version")).append('\n');
        File gitHttp=new File(c.getApplicationInfo().nativeLibraryDir,"libgit_remote_http_exec.so");
        out.append("Git HTTPS helper: ").append(gitHttp.isFile()&&gitHttp.canExecute()?"terpaket (koneksi belum diuji)":"tidak tersedia").append('\n');
        out.append("npm bundle SHA-256: ").append(verifyBundle(c)).append('\n');
        out.append("npm terpasang: ").append(RunnerService.npm(c).isFile()?probe(c,RunnerService.node(c),RunnerService.npm(c).getAbsolutePath(),"--version"):"belum diekstrak (normal sebelum penggunaan pertama)").append('\n');
        StatFs fs=new StatFs(c.getFilesDir().getAbsolutePath());
        out.append(String.format(Locale.ROOT,"Storage kosong: %.1f / %.1f GB%n",fs.getAvailableBytes()/1073741824.0,fs.getTotalBytes()/1073741824.0));
        out.append("Notifikasi: ").append(c.getSystemService(NotificationManager.class).areNotificationsEnabled()?"diizinkan":"dinonaktifkan").append('\n');
        SharedPreferences p=c.getSharedPreferences("runtime_health",Context.MODE_PRIVATE);
        if(p.contains("exit"))out.append("Kegagalan proses terakhir: ").append(p.getString("operation","unknown")).append(" · Exit ").append(p.getInt("exit",-1)).append(" · ").append(new java.util.Date(p.getLong("failureTime",0))).append('\n');
        out.append("\nTes lokal; bukan uji bot, koneksi WA atau panel. Laporan tidak memuat log mentah, sesi, token atau nama proyek.");
        return out.toString();
    }
    /** Quick read-only snapshot; does not start subprocesses. */
    static String deviceHealth(Context c){
        StringBuilder out=new StringBuilder();
        out.append("Kesehatan perangkat\n");
        Intent battery=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(battery!=null){
            int level=battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1), scale=battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
            int temp=battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Integer.MIN_VALUE);
            int status=battery.getIntExtra(BatteryManager.EXTRA_STATUS,BatteryManager.BATTERY_STATUS_UNKNOWN);
            out.append("Baterai: ").append(level>=0&&scale>0?Math.round(level*100.0/scale)+"%":"tidak tersedia");
            if(status==BatteryManager.BATTERY_STATUS_CHARGING||status==BatteryManager.BATTERY_STATUS_FULL)out.append(" · terhubung daya");
            out.append('\n');
            if(temp!=Integer.MIN_VALUE)out.append(String.format(Locale.ROOT,"Suhu baterai: %.1f °C%n",temp/10.0));
        }
        PowerManager power=c.getSystemService(PowerManager.class);
        if(power!=null){
            out.append("Penghemat baterai: ").append(power.isPowerSaveMode()?"aktif":"nonaktif").append('\n');
            if(Build.VERSION.SDK_INT>=29){
                String[] thermal={"normal","ringan","sedang","berat","kritis","darurat","shutdown"};
                int state=power.getCurrentThermalStatus();
                out.append("Thermal Android: ").append(state>=0&&state<thermal.length?thermal[state]:"tidak diketahui").append('\n');
            }
        }
        out.append("Wake lock Runner: ").append(RunnerService.wakeHeld()?"aktif":"nonaktif").append('\n');
        ActivityManager am=c.getSystemService(ActivityManager.class);
        if(am!=null){
            ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();am.getMemoryInfo(memory);
            out.append(String.format(Locale.ROOT,"RAM tersedia: %.0f / %.0f MB%s%n",memory.availMem/1048576.0,memory.totalMem/1048576.0,memory.lowMemory?" · sistem memori rendah":""));
        }
        Debug.MemoryInfo appMemory=new Debug.MemoryInfo();Debug.getMemoryInfo(appMemory);
        out.append(String.format(Locale.ROOT,"PSS proses aplikasi: %.1f MB (tidak termasuk Node)%n",appMemory.getTotalPss()/1024.0));
        int flags=c.getApplicationInfo().flags;
        out.append("Debuggable: ").append((flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0?"ya":"tidak").append('\n');
        out.append("Android allowBackup: ").append((flags&ApplicationInfo.FLAG_ALLOW_BACKUP)!=0?"ya":"tidak").append('\n');
        NetworkSecurityPolicy policy=NetworkSecurityPolicy.getInstance();
        out.append("Cleartext localhost: ").append(policy.isCleartextTrafficPermitted("localhost")?"diizinkan":"diblokir").append('\n');
        out.append("Cleartext 127.0.0.1: ").append(policy.isCleartextTrafficPermitted("127.0.0.1")?"diizinkan":"diblokir").append('\n');
        out.append("Cleartext domain uji: ").append(policy.isCleartextTrafficPermitted("example.invalid")?"diizinkan":"diblokir").append(" (kebijakan Android, bukan tes jaringan/Node)\n");
        out.append("Sertifikat APK SHA-256:\n").append(signingFingerprint(c)).append('\n');
        return out.toString();
    }
    @SuppressWarnings("deprecation")
    private static String signingFingerprint(Context c){
        try{
            PackageManager pm=c.getPackageManager();
            Signature[] signers=Build.VERSION.SDK_INT>=28
                ?pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES).signingInfo.getApkContentsSigners()
                :pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNATURES).signatures;
            StringBuilder result=new StringBuilder();
            for(Signature s:signers){
                if(result.length()>0)result.append('\n');
                for(byte b:MessageDigest.getInstance("SHA-256").digest(s.toByteArray()))result.append(String.format(Locale.ROOT,"%02x",b&255));
            }
            return result.length()>0?result.toString():"tidak tersedia";
        }catch(Exception e){return "tidak tersedia";}
    }
    private static String probe(Context c,File binary,String... args){
        if(!binary.isFile()||!binary.canExecute())return "tidak tersedia";
        java.lang.Process process=null;File output=null;
        try{
            output=File.createTempFile("vyora-doctor-",".txt",c.getCacheDir());
            String[] command=new String[args.length+1];command[0]=binary.getAbsolutePath();System.arraycopy(args,0,command,1,args.length);
            ProcessBuilder pb=new ProcessBuilder(command).directory(c.getCacheDir()).redirectErrorStream(true).redirectOutput(output);
            pb.environment().put("LD_LIBRARY_PATH",c.getApplicationInfo().nativeLibraryDir);
            pb.environment().put("HOME",c.getFilesDir().getAbsolutePath());
            pb.environment().remove("NODE_OPTIONS");
            process=pb.start();process.getOutputStream().close();
            if(!process.waitFor(8,TimeUnit.SECONDS))return "timeout";
            return process.exitValue()==0?"berjalan":"gagal (Exit "+process.exitValue()+")";
        }catch(Exception e){return "gagal dieksekusi ("+e.getClass().getSimpleName()+")";}
        finally{if(process!=null&&process.isAlive())process.destroyForcibly();if(output!=null)output.delete();}
    }
    private static String verifyBundle(Context c){
        try(InputStream expected=c.getAssets().open("npm-runtime.sha256");InputStream payload=c.getAssets().open("npm-runtime.zip")){
            byte[] hash=new byte[129];int n=expected.read(hash);
            if(n<64||n>128)return "identitas tidak valid";
            String wanted=new String(hash,0,n,java.nio.charset.StandardCharsets.US_ASCII).trim();
            MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] chunk=new byte[65536];
            while((n=payload.read(chunk))!=-1)digest.update(chunk,0,n);
            StringBuilder actual=new StringBuilder();for(byte b:digest.digest())actual.append(String.format(Locale.ROOT,"%02x",b&255));
            return actual.toString().equalsIgnoreCase(wanted)?"cocok":"TIDAK COCOK";
        }catch(Exception e){return "tidak dapat diverifikasi";}
    }
}
