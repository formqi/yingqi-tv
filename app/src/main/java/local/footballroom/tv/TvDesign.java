package local.footballroom.tv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.LinearLayout;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.widget.TextView;

final class TvDesign {
    // The container owns the gaps, including between different kinds of controls.
    static final int CONTROL_GAP = 9;
    static void space(LinearLayout group) {
        if (group.getDividerDrawable()!=null) return;
        android.graphics.drawable.GradientDrawable gap=new android.graphics.drawable.GradientDrawable();
        gap.setColor(android.graphics.Color.TRANSPARENT);
        int size=dp(group.getContext(),CONTROL_GAP);
        gap.setSize(size,size);
        group.setDividerDrawable(gap);
        group.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
    }
    static final int ACTION_INSET=12;
    static void styleAction(TextView button){
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
    }

    static final int WHITE=0xfffafafd, INK=0xff16151b;
    static void backdrop(View v) {
        if(BG==0xff000000){v.setBackgroundColor(BG);return;}
        GradientDrawable glow=new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientCenter(.25f,-.30f);
        glow.setGradientRadius(v.getResources().getDisplayMetrics().widthPixels*.88f);
        glow.setColors(new int[]{SELECTED, light?0xfff6f8fe:BG==0xff09090b?0xff141416:BG==0xff08090e?0xff141322:0xff101c29,BG});
        v.setBackground(glow);
    }
    static GradientDrawable glass(Context c,int radius){
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{light?0xfaffffff:0xed000000 | ((PANEL+0x101010)&0xffffff),PANEL});
        g.setCornerRadius(dp(c,radius));
        g.setStroke(1,0x29ffffff);
        return g;
    }
    static GradientDrawable overlay(Context c,int radius){
        GradientDrawable panel=glass(c,radius);
        panel.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        panel.setColors(new int[]{light?0xf5ffffff:0xe6000000|(PANEL&0xffffff),light?0xe8e6eef9:0xf5000000|(BG&0xffffff)});
        return panel;
    }

    // ListView moves selection between rows. Standalone options receive focus directly.
    static void option(TextView item,boolean listRow){
        Context c=item.getContext();
        int[] active={listRow?android.R.attr.state_selected:android.R.attr.state_focused};
        int[] pressed={android.R.attr.state_pressed},checked={android.R.attr.state_checked};
        int radius=listRow?15:28;
        StateListDrawable bg=new StateListDrawable();
        bg.addState(active,surface(c,WHITE,0,radius,0));
        bg.addState(pressed,surface(c,WHITE,0,radius,0));
        bg.addState(checked,surface(c,FOCUS,0,radius,0));
        bg.addState(new int[]{},surface(c,0x12ffffff,0,radius,0));
        item.setBackground(bg);
        item.setTextColor(new ColorStateList(new int[][]{active,pressed,checked,{}},
                new int[]{INK,INK,WHITE,TEXT}));
    }

    static boolean motion(Context c){
        return !c.getSharedPreferences("kickoff",Context.MODE_PRIVATE).getBoolean("lite",false) && !((android.app.ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE)).isLowRamDevice()
                && (android.os.Build.VERSION.SDK_INT<26||android.animation.ValueAnimator.areAnimatorsEnabled());
    }
    static void searchField(android.widget.EditText field){
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        field.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.nav_search,0,0,0);
        field.setCompoundDrawablePadding(dp(field.getContext(),10));
        if(android.os.Build.VERSION.SDK_INT>=23)field.setCompoundDrawableTintList(ColorStateList.valueOf(MUTED));
    }
    static void dissolve(View v,android.graphics.drawable.Drawable next){
        android.graphics.drawable.Drawable old=v.getBackground();
        if(old instanceof android.graphics.drawable.TransitionDrawable)
            old=((android.graphics.drawable.TransitionDrawable)old).getDrawable(1);
        if(old==null||!motion(v.getContext())||!v.isShown()){v.setBackground(next);return;}
        android.graphics.drawable.TransitionDrawable fade=new android.graphics.drawable.TransitionDrawable(
                new android.graphics.drawable.Drawable[]{old,next});
        v.setBackground(fade);
        fade.startTransition(270);
    }
    static void atmosphere(View page,android.graphics.Bitmap bitmap,int tone){
        if(BG==android.graphics.Color.BLACK)return;
        int dark=androidx.core.graphics.ColorUtils.blendARGB(BG,tone,.36f);
        GradientDrawable glow=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{dark,BG,PANEL});
        if(bitmap==null||!motion(page.getContext())){dissolve(page,glow);return;}
        PosterBackdrop poster=new PosterBackdrop(bitmap,0);
        GradientDrawable shade=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(BG&0xffffff)|0xb5000000,(BG&0xffffff)|0xe4000000,BG});
        GradientDrawable edge=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{dark,(BG&0xffffff)|0xa0000000,0x00000000});
        dissolve(page,new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{poster,shade,edge}));
    }
    static void pulse(View v){
        if(!motion(v.getContext()))return;
        v.setScaleX(1.14f);v.setScaleY(1.14f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(420).start();
    }
    static void enter(View v){
        if(v==null||!motion(v.getContext()))return;
        v.setTranslationY(dp(v.getContext(),9));
        v.setAlpha(.74f);
        v.animate().translationY(0).alpha(1).setDuration(185).start();
    }
    static void frost(android.view.Window window,int radius){
        if(android.os.Build.VERSION.SDK_INT<31)return;
        Context c=window.getContext();
        if(!motion(c)||!window.getWindowManager().isCrossWindowBlurEnabled())return;
        window.setBackgroundDrawable(surface(c,0x01000000,0,radius,0));
        window.setBackgroundBlurRadius(dp(c,22));
    }
    static void slideIn(android.view.Window window,int inset){
        android.view.WindowManager.LayoutParams p=window.getAttributes();
        p.x=inset;
        window.setAttributes(p);
        View body=window.findViewById(android.R.id.content);
        if(body==null||!motion(body.getContext()))return;
        body.setTranslationX(dp(body.getContext(),64));
        body.setAlpha(.5f);
        body.animate().translationX(0).alpha(1).setDuration(210).start();
    }
    static void island(LinearLayout row){
        Context c=row.getContext();
        space(row);
        int inset=dp(c,4);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(inset,inset,inset,inset);
        row.setBackground(glass(c,32));
        row.setElevation(dp(c,4));
    }
    static void pill(TextView b,boolean quiet){
        Context c=b.getContext();
        if(motion(c)){
            android.animation.StateListAnimator anim=new android.animation.StateListAnimator();
            for(boolean on:new boolean[]{true,false}){
                float size=on?1.035f:1f;
                android.animation.ObjectAnimator a=android.animation.ObjectAnimator.ofPropertyValuesHolder(b,
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X,size),
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y,size),
                        android.animation.PropertyValuesHolder.ofFloat(View.TRANSLATION_Z,on?dp(c,5):0));
                a.setDuration(190);
                a.setInterpolator(new android.view.animation.OvershootInterpolator(.8f));
                anim.addState(on?new int[]{android.R.attr.state_focused}:new int[]{},a);
            }
            b.setStateListAnimator(anim);
        }else b.setStateListAnimator(null);
        b.setIncludeFontPadding(false);
        b.setGravity(android.view.Gravity.CENTER);
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},
                {android.R.attr.state_focused},{android.R.attr.state_pressed},{android.R.attr.state_selected},{}},
                new int[]{light?0xff737784:0x80ffffff,light?WHITE:INK,INK,WHITE,quiet?MUTED:TEXT}));
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},surface(c,light?FOCUS:WHITE,0,32,0));
        bg.addState(new int[]{android.R.attr.state_pressed},surface(c,0xffdbdbe4,0,32,0));
        bg.addState(new int[]{android.R.attr.state_selected},surface(c,FOCUS,0,32,0));
        bg.addState(new int[]{},surface(c,quiet?0:light?0x14002450:0x1affffff,0,32,0));
        b.setBackground(bg);
    }
    static void controlLabel(TextView button,String title){
        if(!title.contentEquals(button.getContentDescription()==null?"":button.getContentDescription()))button.setContentDescription(title);
        if(button.getCompoundDrawablesRelative()[0]==null||button.getResources().getBoolean(R.bool.mobile_app)){
            if(!title.contentEquals(button.getText()))button.setText(title);
            return;
        }
        boolean active=button.hasFocus();
        int spacing=active?dp(button.getContext(),7):0;
        if(button.getCompoundDrawablePadding()!=spacing)button.setCompoundDrawablePadding(spacing);
        String text=active?title:"";
        if(!text.contentEquals(button.getText()))button.setText(text);
    }
    static void control(TextView button,int drawable){
        if(android.os.Build.VERSION.SDK_INT<23||button.getResources().getBoolean(R.bool.mobile_app))return;
        String title=button.getText().toString();
        icon(button,drawable);
        button.setMinWidth(dp(button.getContext(),40));
        button.setMinimumWidth(dp(button.getContext(),40));
        button.setPadding(dp(button.getContext(),11),0,dp(button.getContext(),11),0);
        controlLabel(button,title);
        View.OnFocusChangeListener existing=button.getOnFocusChangeListener();
        button.setOnFocusChangeListener((v,active)->{
            controlLabel(button,button.getContentDescription().toString());
            if(existing!=null)existing.onFocusChange(v,active);
        });
    }
    static void icon(TextView button,int id){
        if(android.os.Build.VERSION.SDK_INT<23)return;
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(id,0,0,0);
        button.setCompoundDrawableTintList(button.getTextColors());
        button.setCompoundDrawablePadding(dp(button.getContext(),6));
    }

    static final int DEFAULT_THEME=3;
    static int BG,PANEL,BORDER,TEXT=WHITE,MUTED,ACCENT,LIVE=0xffffbc88,FOCUS,SELECTED;
    static { apply(DEFAULT_THEME); }
    static boolean light;
    static boolean day(){
        int hour=java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return dayAt(hour);
    }
    static boolean dayAt(int hour){
        return hour>=7&&hour<19;
    }
    static void apply(int index) {
        if(index==5)index=day()?4:DEFAULT_THEME;
        light=index==4;
        TEXT=light?INK:WHITE;
        LIVE=light?0xffab421e:0xffffbc88;
        int[] palette= light?new int[]{0xffedf1f7,0xffffffff,0xffcad3de,0xff005ebd,0xff0065c7,0xffd4e7ff,0xff526070}:index==DEFAULT_THEME ? new int[]{0xff09090b,0xff222225,0xff424245,0xff72baff,0xff006bd6,0xff292b30,0xffc2c2c7}
                : index==1 ? new int[]{0xff0e1721,0xff182939,0xff375570,0xff99d8ff,0xff28567e,0xff203e56,0xffb5cddd}
                : index==2 ? new int[]{0xff000000,0xff101010,0xff363636,0xffbeefda,0xff295448,0xff18352b,0xffbababa}
                : new int[]{0xff08090e,0xff222229,0xff404049,0xffd2bbff,0xff7257bc,0xff433463,0xffbcbac9};
        BG=palette[0]; PANEL=palette[1]; BORDER=palette[2]; ACCENT=palette[3];
        FOCUS=palette[4]; SELECTED=palette[5]; MUTED=palette[6];
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable surface(Context context, int fill, int border, int corner, int stroke) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(fill);
        result.setCornerRadius(dp(context,corner));
        if (stroke > 0) result.setStroke(dp(context,stroke),border);
        return result;
    }

    static StateListDrawable heroButton(Context context){
        StateListDrawable result=new StateListDrawable();
        result.addState(new int[]{android.R.attr.state_focused},surface(context,0x15000000,WHITE,13,2));
        result.addState(new int[]{},surface(context,0,0,13,0));
        return result;
    }

    static StateListDrawable selectable(Context context, int corner) {
        StateListDrawable result = new StateListDrawable();
        result.addState(new int[]{android.R.attr.state_focused},surface(context,SELECTED,WHITE,corner,2));
        result.addState(new int[]{android.R.attr.state_selected},surface(context,SELECTED,BORDER,corner,1));
        result.addState(new int[]{},surface(context,PANEL,0,corner,0));
        return result;
    }

    static TextView text(Context context, String value, int size, int color) {
        TextView result = new TextView(context);
        result.setText(value);
        result.setTextSize(size);
        result.setTextColor(color);
        return result;
    }

    static TextView compactLabel(Context context, String value, int size, int color, boolean bold) {
        TextView result = text(context,value,size,color);
        result.setSingleLine(true);
        result.setEllipsize(TextUtils.TruncateAt.END);
        result.setIncludeFontPadding(false);
        if (bold) result.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return result;
    }
}
