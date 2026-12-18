package id.vyora.runner;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Only stores user-selected audio in private app storage, outside all bot projects. */
final class IntroMusic {
    static final long MAX_BYTES=32L*1024*1024;
    static final String NAME_KEY="introCustomName";
    static File file(Context c){return new File(c.getFilesDir(),"vyora-intro-audio");}
    static File selected(Context c,SharedPreferences prefs){
        File f=file(c);
        return prefs.contains(NAME_KEY)&&f.isFile()&&f.length()>0?f:null;
    }
    static synchronized void importAudio(Context c,SharedPreferences prefs,Uri uri,String name) throws IOException {
        File temp=File.createTempFile("vyora-intro-",".tmp",c.getFilesDir());
        try{
            try(InputStream in=c.getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(temp)){
                if(in==null)throw new IOException("File audio tidak dapat dibaca");
                byte[] buf=new byte[64*1024];int n;long total=0;
                while((n=in.read(buf))!=-1){total+=n;if(total>MAX_BYTES)throw new IOException("Maksimal 32 MB");out.write(buf,0,n);}
                if(total==0)throw new IOException("File audio kosong");
                out.getFD().sync();
            }
            MediaMetadataRetriever retriever=new MediaMetadataRetriever();
            try{
                retriever.setDataSource(temp.getAbsolutePath());
                String audio=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
                String duration=retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if(!"yes".equalsIgnoreCase(audio)||duration==null||Long.parseLong(duration)<=0)
                    throw new IOException("Format audio tidak didukung");
            }catch(RuntimeException e){throw new IOException("Format audio tidak didukung",e);}
            finally{try{retriever.release();}catch(Exception ignored){}}
            Files.move(temp.toPath(),file(c).toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            prefs.edit().putString(NAME_KEY,name==null||name.trim().isEmpty()?"Audio custom":name).apply();
        }finally{if(temp.exists())temp.delete();}
    }
    static synchronized void reset(Context c,SharedPreferences prefs){
        prefs.edit().remove(NAME_KEY).apply();file(c).delete();
    }
}
