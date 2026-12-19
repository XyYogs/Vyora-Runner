package id.vyora.runner;

import android.app.NotificationManager;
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
        out.append("Node: ").append(probe(c,RunnerService.node(c),"--version")).append('\n');
        out.append("SQLite: ").append(probe(c,RunnerService.node(c),"-e","const {DatabaseSync}=require('node:sqlite');const d=new DatabaseSync(':memory:');d.exec('SELECT 1');d.close()")).append('\n');
        for(String tool:new String[]{"ffmpeg","ffprobe"}){
            File f=new File(c.getApplicationInfo().nativeLibraryDir,"lib"+tool+"_exec.so");
            out.append(tool).append(": ").append(probe(c,f,"-version")).append('\n');
        }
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
