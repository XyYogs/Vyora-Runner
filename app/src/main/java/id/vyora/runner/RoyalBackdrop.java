package id.vyora.runner;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.util.Random;

/** Static, low-contrast celestial backdrop. No timer, animation or network. */
final class RoyalBackdrop extends Drawable {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] points=new float[72];
    private Shader base,upper,lower;
    private int alpha=255;
    RoyalBackdrop(){
        Random random=new Random(841);
        for(int i=0;i<points.length;i++)points[i]=random.nextFloat();
    }
    @Override protected void onBoundsChange(Rect b){
        super.onBoundsChange(b);
        float w=Math.max(1,b.width()),h=Math.max(1,b.height());
        base=new LinearGradient(0,0,w,h,new int[]{0xff10091e,0xff1b0c2c,0xff0d0817},new float[]{0,.48f,1},Shader.TileMode.CLAMP);
        upper=new RadialGradient(w*.92f,h*.13f,w*.78f,new int[]{0x664b2379,0x202b1548,0x00000000},null,Shader.TileMode.CLAMP);
        lower=new RadialGradient(w*.05f,h*.83f,w*.92f,new int[]{0x554b226f,0x201d0b3a,0x00000000},null,Shader.TileMode.CLAMP);
    }
    @Override public void draw(Canvas c){
        Rect b=getBounds();float w=b.width(),h=b.height();if(w<=0||h<=0||base==null)return;
        c.save();c.translate(b.left,b.top);
        p.setStyle(Paint.Style.FILL);p.setAlpha(alpha);
        for(Shader s:new Shader[]{base,upper,lower}){p.setShader(s);c.drawRect(0,0,w,h,p);}
        p.setShader(null);
        float unit=Math.max(1,w/360f);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(unit*.65f);
        p.setColor(0x224b2e75);
        c.drawOval(w*.55f,-h*.2f,w*1.4f,h*.45f,p);
        c.drawOval(w*.59f,-h*.16f,w*1.36f,h*.41f,p);
        c.drawOval(-w*.48f,h*.61f,w*.55f,h*1.16f,p);
        c.drawOval(-w*.40f,h*.65f,w*.47f,h*1.12f,p);
        p.setStyle(Paint.Style.FILL);
        for(int i=0;i<points.length;i+=3){
            float x=points[i]*w,y=points[i+1]*h,r=(.45f+.65f*points[i+2])*unit;
            p.setColor(i%12==0?0x60ddbaff:0x399a72c9);
            c.drawCircle(x,y,r,p);
            if(i%12==0){p.setStrokeWidth(unit*.5f);c.drawLine(x-2.7f*unit,y,x+2.7f*unit,y,p);c.drawLine(x,y-2.7f*unit,x,y+2.7f*unit,p);}
        }
        c.restore();
    }
    @Override public void setAlpha(int a){alpha=a;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
