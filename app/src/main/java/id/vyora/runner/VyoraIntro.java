package id.vyora.runner;
import android.app.*;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;

/** Short offline MP4; always skippable and time-bounded if the device cannot decode. */
final class VyoraIntro {
    private final Dialog dialog;
    private final VideoView video;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable timeout=this::close;
    private boolean closed=false, silent=false;
    VyoraIntro(Activity a,Runnable finished){
        dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        FrameLayout root=new FrameLayout(a);root.setBackgroundColor(0xff0c0717);
        ImageView fallback=new ImageView(a);fallback.setScaleType(ImageView.ScaleType.FIT_CENTER);
        fallback.setImageResource(R.drawable.vyora_character);
        root.addView(fallback,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        video=new VideoView(a);
        root.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        Button skip=new Button(a);skip.setText("Lewati");skip.setTextColor(0xfff5eaff);skip.setAllCaps(false);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(0xff38224f);bg.setCornerRadius(60);skip.setBackground(bg);
        FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);
        int m=(int)(20*a.getResources().getDisplayMetrics().density+.5f);pos.setMargins(m,m,m,m);
        root.addView(skip,pos);skip.setContentDescription("Lewati video pembuka Vyora");skip.setOnClickListener(v->close());
        dialog.setContentView(root);dialog.setCancelable(true);
        dialog.setOnDismissListener(d->{cleanup();if(!a.isFinishing()&&!a.isDestroyed()&&!silent&&finished!=null)finished.run();});
        video.setOnPreparedListener(mp->{if(closed)return;mp.setVolume(0,0);video.setVisibility(View.VISIBLE);video.start();});
        video.setOnCompletionListener(mp->close());
        video.setOnErrorListener((mp,what,extra)->{close();return true;});
        dialog.show();
        Window w=dialog.getWindow();if(w!=null){w.setLayout(-1,-1);w.setNavigationBarColor(0xff0c0717);}
        handler.postDelayed(timeout,5500);
        try{video.setVideoURI(Uri.parse("android.resource://"+a.getPackageName()+"/"+R.raw.vyora_intro));}
        catch(RuntimeException e){close();}
    }
    void cancel(){silent=true;close();}
    void close(){if(!closed)dialog.dismiss();}
    private void cleanup(){if(closed)return;closed=true;handler.removeCallbacks(timeout);try{video.stopPlayback();}catch(RuntimeException ignored){}}
}
