package local.footballroom.tv;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.widget.TextView;

final class TvDesign {
    static final int BG = 0xff18141d;
    static final int PANEL = 0xff27212f;
    static final int BORDER = 0xff493e54;
    static final int TEXT = 0xfffbf4ff;
    static final int MUTED = 0xffc1b6cd;
    static final int ACCENT = 0xffe1b8ff;
    static final int LIVE = 0xffffbc88;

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

    static StateListDrawable selectable(Context context, int corner) {
        StateListDrawable result = new StateListDrawable();
        result.addState(new int[]{android.R.attr.state_focused},surface(context,0xff594068,ACCENT,corner,2));
        result.addState(new int[]{android.R.attr.state_selected},surface(context,0xff43314f,0xff826497,corner,1));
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
