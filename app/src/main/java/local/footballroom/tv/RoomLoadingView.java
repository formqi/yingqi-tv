package local.footballroom.tv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.TrafficStats;
import android.os.Process;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.Locale;

import static local.footballroom.tv.TvDesign.*;

final class RoomLoadingView extends LinearLayout {
    private final TextView speed;
    private long lastRxBytes;
    private long lastRxTime;

    RoomLoadingView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(dp(context,14),dp(context,14),dp(context,14),dp(context,11));
        setBackground(surface(context,PANEL,BORDER,18,1));
        ProgressBar spinner = new ProgressBar(context);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        spinner.setContentDescription("正在加载直播");
        addView(spinner,new LayoutParams(dp(context,34),dp(context,34)));
        speed = text(context,"— KB/s",14,TEXT);
        speed.setTypeface(Typeface.MONOSPACE);
        speed.setGravity(Gravity.CENTER);
        LayoutParams spacing = new LayoutParams(-1,-2);
        spacing.topMargin = dp(context,9);
        addView(speed,spacing);
        setVisibility(GONE);
    }

    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!isShown()) return;
            long now = SystemClock.elapsedRealtime();
            long bytes = TrafficStats.getUidRxBytes(Process.myUid());
            if (lastRxBytes >= 0 && bytes >= lastRxBytes && now > lastRxTime) {
                double kb = (bytes - lastRxBytes) * 1000.0 / (now - lastRxTime) / 1024;
                speed.setText(kb >= 1024 ? String.format(Locale.ROOT,"%.1f MB/s",kb / 1024)
                        : String.format(Locale.ROOT,"%.0f KB/s",kb));
            }
            lastRxTime = now;
            lastRxBytes = bytes;
            postDelayed(this,500);
        }
    };

    void setLoading(boolean visible) {
        int requested = visible ? VISIBLE : GONE;
        if (getVisibility() == requested) return;
        setVisibility(requested);
        removeCallbacks(sample);
        if (visible) {
            lastRxBytes = TrafficStats.getUidRxBytes(Process.myUid());
            lastRxTime = SystemClock.elapsedRealtime();
            speed.setText("— KB/s");
            postDelayed(sample,500);
        }
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(sample);
        super.onDetachedFromWindow();
    }
}
