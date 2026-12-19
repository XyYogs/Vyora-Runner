package id.vyora.runner;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.File;

/** Offline intro; custom audio never escapes the visible intro lifecycle. */
final class VyoraIntro {
    private static final int MIDNIGHT=0xff10091e;
    private final Dialog dialog;
    private final VideoView video;
    private final ProgressBar progress;
    private final TextView caption;
    private final Runnable updateProgress=new Runnable(){public void run(){
        if(closed)return;
        try{
            int duration=video.getDuration();
            if(started&&duration>0){progress.setIndeterminate(false);progress.setMax(duration);progress.setProgress(Math.min(duration,video.getCurrentPosition()));caption.setText("Royal Butterfly Awakening");}
        }catch(RuntimeException ignored){}
        handler.postDelayed(this,100);
    }};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable timeout=this::close;
    private final Runnable musicTimeout=this::fallbackMusic;
    private final boolean sound;
    private final float volume;
    private MediaPlayer music,videoPlayer;
    private boolean musicReady=false,videoReady=false,started=false,closed=false,silent=false;
    private final Runnable fade=new Runnable(){public void run(){
        if(closed||!started||music==null)return;
        try{
            int remaining=video.getDuration()-video.getCurrentPosition();
            float v=volume*Math.max(0,Math.min(1,remaining/650f));
            music.setVolume(v,v);
            handler.postDelayed(this,70);
        }catch(RuntimeException ignored){}
    }};
    VyoraIntro(Activity a,boolean sound,int percent,File custom,Runnable finished){
        this.sound=sound;volume=Math.max(0,Math.min(100,percent))/100f;
        dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        FrameLayout root=new FrameLayout(a);root.setBackgroundColor(MIDNIGHT);
        video=new VideoView(a);video.setBackgroundColor(MIDNIGHT);
        video.setAudioFocusRequest(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        root.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        Button skip=new Button(a);skip.setText("Lewati");skip.setTextColor(0xfff5eaff);skip.setAllCaps(false);
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xd938224f);bg.setCornerRadius(60);skip.setBackground(bg);
        FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);
        int m=(int)(20*a.getResources().getDisplayMetrics().density+.5f);pos.setMargins(m,m,m,m);
        root.addView(skip,pos);
        LinearLayout lower=new LinearLayout(a);lower.setOrientation(LinearLayout.VERTICAL);lower.setPadding(m,m/2,m,m);lower.setBackgroundColor(0x9910091e);
        caption=new TextView(a);caption.setText("Menyiapkan Royal Butterfly Awakening…");caption.setTextColor(0xfff5eaff);caption.setTextSize(12);lower.addView(caption);
        progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffbd91ff));progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xffbd91ff));
        progress.setContentDescription("Progres video pembuka");lower.addView(progress,new LinearLayout.LayoutParams(-1,Math.max(6,m/4)));
        FrameLayout.LayoutParams foot=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);root.addView(lower,foot);skip.setContentDescription("Lewati video pembuka Vyora");skip.setOnClickListener(v->close());
        dialog.setContentView(root);dialog.setCancelable(true);
        dialog.setOnDismissListener(d->{cleanup();if(!a.isFinishing()&&!a.isDestroyed()&&!silent&&finished!=null)finished.run();});
        video.setOnPreparedListener(mp->{if(closed)return;videoPlayer=mp;videoReady=true;startWhenReady();});
        video.setOnCompletionListener(mp->close());
        video.setOnErrorListener((mp,what,extra)->{handler.post(this::close);return true;});
        dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setLayout(-1,-1);w.setNavigationBarColor(MIDNIGHT);w.setStatusBarColor(MIDNIGHT);w.setBackgroundDrawableResource(android.R.color.transparent);}
        handler.postDelayed(timeout,15000);handler.post(updateProgress);
        if(sound&&volume>0&&custom!=null&&custom.isFile()){
            try{
                music=new MediaPlayer();
                music.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
                music.setDataSource(custom.getAbsolutePath());
                music.setOnPreparedListener(mp->{if(closed||music!=mp)return;musicReady=true;handler.removeCallbacks(musicTimeout);startWhenReady();});
                music.setOnErrorListener((mp,what,extra)->{if(music==mp)fallbackMusic();return true;});
                music.prepareAsync();
                handler.postDelayed(musicTimeout,1800);
            }catch(Exception e){releaseMusic();musicReady=true;}
        }else musicReady=true;
        try{video.setVideoURI(Uri.parse("android.resource://"+a.getPackageName()+"/"+R.raw.vyora_intro));}
        catch(RuntimeException e){handler.post(this::close);}
    }
    private void startWhenReady(){
        if(closed||started||!videoReady||!musicReady)return;
        started=true;
        try{
            setVideoVolume(music==null&&sound?volume:0);
            video.setBackgroundColor(android.graphics.Color.TRANSPARENT);video.start();
            if(music!=null){
                try{music.setVolume(volume,volume);music.setLooping(false);music.start();handler.post(fade);}
                catch(RuntimeException e){releaseMusic();setVideoVolume(sound?volume:0);}
            }
        }catch(RuntimeException e){handler.post(this::close);}
    }
    private void setVideoVolume(float v){if(videoPlayer!=null)try{videoPlayer.setVolume(v,v);}catch(RuntimeException ignored){}}
    private void fallbackMusic(){
        if(closed)return;
        releaseMusic();musicReady=true;
        if(started)setVideoVolume(sound?volume:0);else startWhenReady();
    }
    private void releaseMusic(){
        handler.removeCallbacks(fade);handler.removeCallbacks(musicTimeout);
        MediaPlayer old=music;music=null;
        if(old!=null)try{old.release();}catch(RuntimeException ignored){}
    }
    void cancel(){silent=true;close();}
    void close(){if(!closed){cleanup();dialog.dismiss();}}
    private void cleanup(){
        if(closed)return;closed=true;handler.removeCallbacksAndMessages(null);releaseMusic();
        try{video.stopPlayback();}catch(RuntimeException ignored){}
        videoPlayer=null;
    }
}
