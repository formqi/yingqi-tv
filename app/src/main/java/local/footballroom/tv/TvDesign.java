package local.footballroom.tv;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.widget.TextView;

final class TvDesign {
    static final int ACTION_INSET=12;
    static void styleAction(TextView button){
        button.setTextSize(15);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
    }

    static int BG = 0xff18141d;
    static int PANEL = 0xff27212f;
    static int BORDER = 0xff493e54;
    static int TEXT = 0xfffbf4ff;
    static int MUTED = 0xffc1b6cd;
    static int ACCENT = 0xffe1b8ff;
    static int LIVE = 0xffffbc88;

    static int FOCUS=0xff594068, SELECTED=0xff43314f;
    static void apply(int index) {
        int[] palette= index==1 ? new int[]{0xff0e1721,0xff182939,0xff375570,0xff99d8ff,0xff28567e,0xff203e56,0xffb5cddd}
                : index==2 ? new int[]{0xff000000,0xff101010,0xff363636,0xffbeefda,0xff295448,0xff18352b,0xffbababa}
                : new int[]{0xff18141d,0xff27212f,0xff493e54,0xffe1b8ff,0xff594068,0xff43314f,0xffc1b6cd};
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
        result.addState(new int[]{android.R.attr.state_focused},surface(context,0x44000000,ACCENT,12,2));
        result.addState(new int[]{},surface(context,0x22000000,0,12,0));
        return result;
    }

    static StateListDrawable selectable(Context context, int corner) {
        StateListDrawable result = new StateListDrawable();
        result.addState(new int[]{android.R.attr.state_focused},surface(context,FOCUS,ACCENT,corner,2));
        result.addState(new int[]{android.R.attr.state_selected},surface(context,SELECTED,BORDER,corner,1));
        result.addState(new int[]{},surface(context,PANEL,BORDER,corner,1));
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
