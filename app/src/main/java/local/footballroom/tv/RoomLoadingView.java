package local.footballroom.tv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

import static local.footballroom.tv.TvDesign.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class RoomLoadingView extends LinearLayout {
    static final class LineTransfer implements TransferListener {
        long bytes() { return received.get(); }
        private final AtomicLong received = new AtomicLong();

        @Override public void onTransferInitializing(DataSource source, DataSpec spec, boolean network) {}
        @Override public void onTransferStart(DataSource source, DataSpec spec, boolean network) {}
        @Override public void onTransferEnd(DataSource source, DataSpec spec, boolean network) {}

        @Override public void onBytesTransferred(DataSource source, DataSpec spec, boolean network, int bytes) {
            if (network) received.addAndGet(bytes);
        }
    }

    private final TextView speed;
    private final TextView hint;
    private LineTransfer transfer;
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
        hint = text(context,"",12,TEXT);
        hint.setGravity(Gravity.CENTER);
        hint.setVisibility(GONE);
        addView(hint,new LayoutParams(-1,-2));
        setVisibility(GONE);
    }

    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!isShown() || transfer == null) return;
            long now = SystemClock.elapsedRealtime();
            long bytes = transfer.received.get();
            if (now > lastRxTime) {
                double kb = (bytes - lastRxBytes) * 1000.0 / (now - lastRxTime) / 1024;
                String value = kb >= 1024 ? String.format(Locale.ROOT,"%.1f MB/s",kb / 1024)
                        : String.format(Locale.ROOT,"%.0f KB/s",kb);
                if (!value.contentEquals(speed.getText())) speed.setText(value);
            }
            lastRxTime = now;
            lastRxBytes = bytes;
            postDelayed(this,500);
        }
    };

    void setTransfer(LineTransfer transfer) {
        this.transfer = transfer;
        resetSample();
    }

    void showHint(String message) {
        hint.setText(message);
        hint.setVisibility(message.isEmpty() ? GONE : VISIBLE);
    }

    void setLoading(boolean visible) {
        int requested = visible ? VISIBLE : GONE;
        if (getVisibility() == requested) return;
        setVisibility(requested);
        showHint("");
        resetSample();
    }

    private void resetSample() {
        removeCallbacks(sample);
        if (getVisibility() == VISIBLE) {
            lastRxBytes = transfer == null ? 0 : transfer.received.get();
            lastRxTime = SystemClock.elapsedRealtime();
            speed.setText("— KB/s");
            if (transfer != null) postDelayed(sample,500);
        }
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(sample);
        super.onDetachedFromWindow();
    }
}
