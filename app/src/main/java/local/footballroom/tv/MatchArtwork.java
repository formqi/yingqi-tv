package local.footballroom.tv;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Edge-to-edge sports artwork with a quiet left edge for names and scores. */
final class MatchArtwork extends View implements PosterCache.Target {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final String sport;
    private final int tint;
    private Bitmap image;
    private Shader light,shade,base;
    private final RectF crop=new RectF();
    private final Path ball=new Path();

    MatchArtwork(Context c,String sport,int seed) {
        super(c);
        this.sport=sport;
        int[] colors={0xff7954da,0xff23637b,0xff575cc1,0xff8f477d,0xff236d66,0xff4e4591};
        if(TvDesign.BG==0xff09090b) colors=new int[]{0xff2465ab,0xff285371,0xff404e66,0xff426180,0xff286575,0xff335d95};
        tint=sport.equals("篮球")?0xffb45138:sport.equals("电竞")?TvDesign.BG==0xff09090b?0xff485ec6:0xff7f42ac:colors[Math.abs(seed%colors.length)];
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        for(int i=0;i<5;i++){
            double a=i*Math.PI*2/5-Math.PI/2;
            float x=(float)Math.cos(a),y=(float)Math.sin(a);
            if(i==0)ball.moveTo(x*22,y*22);else ball.lineTo(x*22,y*22);
        }
        ball.close();
    }
    @Override public void show(Bitmap value){
        image=value;invalidate();
        if(isAttachedToWindow()&&getParent() instanceof MatchCard)((MatchCard)getParent()).artReady();
    }
    Bitmap poster(){return image;}
    int tone(){return tint;}
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        if(w<=0||h<=0)return;
        light=new RadialGradient(w*.88f,h*.2f,w*.85f,tint,0xff20202c,Shader.TileMode.CLAMP);
        shade=new LinearGradient(0,0,w,0,new int[]{0xff101116,0xf4101116,0xa5101116,0x47101116},
                new float[]{0,.42f,.73f,1},Shader.TileMode.CLAMP);
        base=new LinearGradient(0,0,0,h,0x7210121b,0x9010121b,Shader.TileMode.CLAMP);
    }
    @Override protected void onDraw(Canvas c){
        int w=getWidth(),h=getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(light);
        c.drawRect(0,0,w,h,paint);
        paint.setShader(null);
        if(image!=null){
            float scale=Math.max(.75f*w/image.getWidth(),(float)h/image.getHeight());
            float x=image.getWidth()*scale,y=image.getHeight()*scale;
            float center=Math.min(w*.74f,w-x/2);
            crop.set(center-x/2,(h-y)/2,center+x/2,(h+y)/2);
            paint.setColor(Color.WHITE);
            c.drawBitmap(image,null,crop,paint);
            paint.setShader(shade);
            c.drawRect(0,0,w,h,paint);
            paint.setShader(base);
            c.drawRect(0,0,w,h,paint);
            paint.setShader(null);
            return;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f);
        paint.setColor(0x12ffffff);
        for(int i=1;i<=4;i++)c.drawCircle(w*.88f,h*.78f,h*(.46f+i*.21f),paint);
        c.save();
        c.translate(w*.90f,h*.84f);
        c.rotate(-22);
        c.scale(h/135f,h/135f);
        paint.setColor(0x19ffffff);
        paint.setStrokeWidth(2.4f);
        paint.setStyle(Paint.Style.STROKE);
        if(sport.equals("电竞")){
            c.drawRoundRect(-74,-39,74,39,27,27,paint);
            c.drawLine(-52,0,-22,0,paint);c.drawLine(-37,-15,-37,15,paint);
            c.drawCircle(29,-9,6,paint);c.drawCircle(46,7,6,paint);
        }else{
            c.drawCircle(0,0,69,paint);
            if(sport.equals("篮球")){
                c.drawLine(0,-69,0,69,paint);c.drawLine(-69,0,69,0,paint);
                c.drawArc(-125,-71,-22,71,-69,138,false,paint);
                c.drawArc(22,-71,125,71,111,138,false,paint);
            }else{
                c.drawPath(ball,paint);
                for(int i=0;i<5;i++){
                    c.drawLine(0,-22,0,-52,paint);
                    c.drawLine(0,-52,-26,-64,paint);
                    c.drawLine(0,-52,26,-64,paint);
                    c.rotate(72);
                }
            }
        }
        c.restore();
    }
}
