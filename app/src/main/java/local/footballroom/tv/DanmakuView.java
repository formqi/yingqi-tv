package local.footballroom.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

final class DanmakuView extends View {
    private static final long TRAVEL_MS = 7000;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<KqtDanmaku.Message> messages = new ArrayList<>();
    private float displayFraction = 1f / 3;
    private long videoTime = DanmakuTimeline.UNKNOWN;

    DanmakuView(Context context) {
        super(context);
        float density = getResources().getDisplayMetrics().scaledDensity;
        paint.setTextSize(19 * density);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        paint.setColor(Color.WHITE);
        paint.setShadowLayer(3 * density, 1, 2, Color.BLACK);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setAppearance(int color, float fraction) {
        paint.setColor(color);
        displayFraction = fraction;
        invalidate();
    }

    void submit(List<KqtDanmaku.Message> batch, long now) {
        messages.removeIf(message -> message.sentAt < now - 120000);
        for (KqtDanmaku.Message item : batch) {
            boolean present = false;
            for (KqtDanmaku.Message stored : messages) {
                if (stored.id.equals(item.id)) {
                    present = true;
                    break;
                }
            }
            if (!present) messages.add(item);
        }
        messages.sort((first, second) -> Long.compare(first.sentAt, second.sentAt));
        if (messages.size() > 150) messages.subList(0, messages.size() - 150).clear();
    }

    void updateTime(long value) {
        if (videoTime == value) return;
        videoTime = value;
        invalidate();
    }

    void clear() {
        messages.clear();
        updateTime(DanmakuTimeline.UNKNOWN);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (videoTime == DanmakuTimeline.UNKNOWN) return;
        float spacing = paint.getTextSize() * 1.45f;
        int areaHeight = Math.round(getHeight() * displayFraction);
        int maxLanes = Math.max(0, (int) ((areaHeight - paint.descent()) / spacing));
        int savedCanvas = canvas.save();
        canvas.clipRect(0, 0, getWidth(), areaHeight);
        int lane = 0;
        for (int index = messages.size() - 1; index >= 0 && lane < maxLanes; index--) {
            KqtDanmaku.Message message = messages.get(index);
            long elapsed = videoTime - message.sentAt;
            if (elapsed < 0) continue;
            if (elapsed >= TRAVEL_MS) break;
            float width = paint.measureText(message.text);
            float x = getWidth() - (getWidth() + width) * elapsed / TRAVEL_MS;
            float y = (lane + 1) * spacing;
            canvas.drawText(message.text, x, y, paint);
            lane++;
        }
        canvas.restoreToCount(savedCanvas);
    }
}
