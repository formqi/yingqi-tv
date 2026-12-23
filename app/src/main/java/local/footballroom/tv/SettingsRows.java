package local.footballroom.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import static local.footballroom.tv.TvDesign.*;

final class SettingsRows {
    static void toggle(LinearLayout parent, Toggle toggle) {
        space(parent);
        parent.addView(toggle,new LinearLayout.LayoutParams(-1,dp(parent.getContext(),46)));
    }
    private static android.graphics.drawable.StateListDrawable rowBackground(Context c){
        android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},surface(c,WHITE,0,14,0));
        bg.addState(new int[]{android.R.attr.state_pressed},surface(c,SELECTED,0,14,0));
        bg.addState(new int[]{},surface(c,0x13ffffff,0,14,0));
        return bg;
    }
    static void section(LinearLayout parent,String title){
        Context c=parent.getContext();
        TextView label=compactLabel(c,title,13,ACCENT,true);
        label.setPadding(dp(c,10),parent.getChildCount()==0?0:dp(c,5),0,0);
        parent.addView(label);
    }
    static void action(LinearLayout parent,String name,String value,Runnable click){
        action(parent,name,value,detail->click.run());
    }
    static LinearLayout action(LinearLayout parent,String name,String value,java.util.function.Consumer<TextView> click){
        Context c=parent.getContext();
        LinearLayout row=new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c,15),0,dp(c,14),0);
        row.setFocusable(true);

        TextView label=compactLabel(c,name,16,TEXT,false);
        TextView detail=compactLabel(c,value,14,MUTED,false);
        detail.setMaxWidth(dp(c,140));
        row.setOnClickListener(v->click.accept(detail));
        TextView arrow=compactLabel(c,"  ›",22,MUTED,false);
        row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(detail);
        row.addView(arrow);
        row.setBackground(rowBackground(c));
        row.setOnFocusChangeListener((v,on)->{
            label.setTextColor(on?INK:TEXT);
            detail.setTextColor(on?0xff52525a:MUTED);
            arrow.setTextColor(on?INK:MUTED);
        });
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(c,46));
        space(parent);
        parent.addView(row,lp);
        return row;
    }
    static final class Toggle extends CompoundButton {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private float position;
        private ValueAnimator animator;
        Toggle(Context c,String label,boolean enabled){
            super(c);
            setButtonDrawable((android.graphics.drawable.Drawable)null);
            setText(label);
            setTextSize(16);
            setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            setPadding(dp(c,15),0,dp(c,74),0);
            setSingleLine(true);
            setEllipsize(android.text.TextUtils.TruncateAt.END);
            setFocusable(true);
            setClickable(true);
            setBackground(rowBackground(c));
            setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused},{}},new int[]{INK,TEXT}));
            setChecked(enabled);
            position=enabled?1:0;
        }
        @Override public CharSequence getAccessibilityClassName(){return "android.widget.Switch";}
        @Override public void setChecked(boolean checked){
            super.setChecked(checked);
            float end=checked?1:0;
            if(animator!=null)animator.cancel();
            if(!isAttachedToWindow()||!motion(getContext())){position=end;invalidate();return;}
            animator=ValueAnimator.ofFloat(position,end);
            animator.setDuration(155);
            animator.addUpdateListener(a->{position=(float)a.getAnimatedValue();invalidate();});
            animator.start();
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float d=getResources().getDisplayMetrics().density;
            float x=getWidth()-60*d,y=getHeight()/2f;
            paint.setColor(isChecked()?0xff30bd62:0xff636366);
            canvas.drawRoundRect(x,y-13*d,x+45*d,y+13*d,13*d,13*d,paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(x+(13+19*position)*d,y,10.8f*d,paint);
        }
    }
}
