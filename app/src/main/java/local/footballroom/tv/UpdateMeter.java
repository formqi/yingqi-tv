package local.footballroom.tv;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.Locale;
import static local.footballroom.tv.TvDesign.*;

final class UpdateMeter extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ring=new RectF();
    private final Typeface medium=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final UpdateTransfer task;
    private final float unit;
    private long lastTime,lastBytes;
    private String percent="0%",speed="",amount="";
    private float sweep;
    UpdateMeter(Context context,UpdateTransfer task){
        super(context);
        this.task=task;
        unit=context.getResources().getDisplayMetrics().density;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }
    static String rate(long bytes,long millis){
        double bps=1000.0*Math.max(0,bytes)/Math.max(1,millis);
        if(bps>=1048576)return String.format(Locale.ROOT,"%.2f MB/s",bps/1048576);
        if(bps>=1024)return String.format(Locale.ROOT,"%.1f KB/s",bps/1024);
        return Math.round(bps)+" B/s";
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            long now=SystemClock.elapsedRealtime(),n=task.bytes;
            String stage=task.status;
            percent=n*100/task.size+"%";
            sweep=360f*n/task.size;
            speed=stage.isEmpty()?rate(n-lastBytes,now-lastTime):stage;
            amount=String.format(Locale.ROOT,"%.2f / %.2f MB",n/1048576.0,task.size/1048576.0);
            lastBytes=n;lastTime=now;
            setContentDescription(percent+"，"+speed+"，"+amount);
            invalidate();
            postDelayed(this,1000);
        }
    };
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        lastTime=SystemClock.elapsedRealtime();lastBytes=task.bytes;
        tick.run();
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
    @Override protected void onMeasure(int w,int h){
        setMeasuredDimension(MeasureSpec.getSize(w),resolveSize(Math.round(202*unit),h));
    }
    private void label(Canvas c,String value,float y,float size,int color){
        paint.setColor(color);paint.setTextSize(size);
        c.drawText(value,0,y-(paint.ascent()+paint.descent())/2,paint);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        float scale=Math.min(unit,Math.min(getWidth()/210f,getHeight()/202f));
        c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(scale,scale);
        ring.set(-68,-94,68,42);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(8);
        paint.setColor((TEXT&0xffffff)|0x22_000000);
        c.drawOval(ring,paint);
        paint.setColor(ACCENT);
        if(sweep>0)c.drawArc(ring,-90,sweep,false,paint);
        paint.setStyle(Paint.Style.FILL);paint.setTypeface(medium);
        label(c,percent,-26,32,TEXT);
        label(c,speed,65,18,TEXT);
        paint.setTypeface(Typeface.DEFAULT);
        label(c,amount,89,14,MUTED);
        c.restore();
    }
}
