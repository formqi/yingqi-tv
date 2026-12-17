package local.footballroom.tv;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import static local.footballroom.tv.TvDesign.*;

final class UiFeedback {
    private static final Object BANNER=new Object();
    static void show(Context c,String message,int duration){
        if(!(c instanceof Activity))return;
        Activity host=(Activity)c;
        host.runOnUiThread(()->{
            if(host.isFinishing()||host.isDestroyed())return;
            ViewGroup root=host.findViewById(android.R.id.content);
            if(root==null)return;
            View prior=root.findViewWithTag(BANNER);
            if(prior!=null){prior.animate().cancel();root.removeView(prior);}
            TextView note=text(c,message,15,TEXT);
            note.setTag(BANNER);
            note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            note.setGravity(Gravity.CENTER);
            note.setMaxWidth(Math.min(dp(c,520),c.getResources().getDisplayMetrics().widthPixels-dp(c,28)));
            note.setBackground(glass(c,24));
            note.setPadding(dp(c,20),dp(c,11),dp(c,20),dp(c,11));
            note.setElevation(dp(c,12));
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
            lp.topMargin=dp(c,18);
            root.addView(note,lp);
            boolean animate=motion(c);
            if(animate){
                note.setAlpha(0);
                note.setTranslationY(-dp(c,14));
                note.animate().translationY(0).alpha(1).setDuration(180).start();
            }
            note.postDelayed(()->{
                if(note.getParent()!=root)return;
                if(!animate){root.removeView(note);return;}
                note.animate().alpha(0).translationY(-dp(c,10)).setDuration(160)
                        .withEndAction(()->root.removeView(note)).start();
            },duration);
        });
    }

    static final class Spinner extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean animate;
        Spinner(Context c){
            super(c);
            animate=motion(c);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(TEXT);
            setContentDescription("加载中");
        }
        @Override protected void onDraw(Canvas canvas){
            float r=Math.min(getWidth(),getHeight())*.5f;
            paint.setStrokeWidth(r*.19f);
            canvas.translate(getWidth()/2f,getHeight()/2f);
            int tick=animate?(int)(SystemClock.uptimeMillis()/85%10):0;
            canvas.rotate(tick*36f);
            for(int i=0;i<10;i++){
                paint.setAlpha(48+i*23);
                canvas.drawLine(0,-r*.56f,0,-r*.87f,paint);
                canvas.rotate(36);
            }
            if(animate&&isShown()&&getWindowVisibility()==VISIBLE)postInvalidateDelayed(85);
        }
    }
}
