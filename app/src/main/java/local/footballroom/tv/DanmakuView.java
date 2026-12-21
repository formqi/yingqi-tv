package local.footballroom.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import java.util.List;

final class DanmakuView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DanmakuLanes lanes = new DanmakuLanes();
    private final DanmakuLanes.Measure measure = paint::measureText;
    private float displayFraction = 1f / 3;
    private long videoTime = DanmakuTimeline.UNKNOWN;
    private long videoSampleAt;
    private long motionTime;
    private long motionSampleAt = SystemClock.uptimeMillis();
    private boolean running;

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

    private List<String> blocked=java.util.Collections.emptyList();
    private boolean safeZone;
    void configure(android.content.SharedPreferences prefs){
        List<String> next=StreamHealth.words(prefs.getString("chatWords",""));
        boolean safe=prefs.getBoolean("chatSafe",true);
        if(!next.equals(blocked)||safe!=safeZone)lanes.clear();
        blocked=next;
        safeZone=safe;
        int size=16+3*prefs.getInt("chatSize",1);
        long duration=9000-2000*prefs.getInt("chatSpeed",1);
        float pixels=size*getResources().getDisplayMetrics().scaledDensity;
        if(pixels!=paint.getTextSize()||duration!=lanes.crossing)lanes.resetMotion();
        lanes.crossing=duration;
        lanes.filter=prefs.getInt("chatFilter",1)==1;
        paint.setTextSize(pixels);
        paint.setAlpha(135+60*prefs.getInt("chatAlpha",2));
        invalidate();
    }

    void submit(List<KqtDanmaku.Message> batch, long now) {
        if(!blocked.isEmpty()){
            List<KqtDanmaku.Message> clean=new java.util.ArrayList<>();
            for(KqtDanmaku.Message msg:batch)if(!StreamHealth.hidden(msg.text,blocked))clean.add(msg);
            batch=clean;
        }
        lanes.submit(batch, now);
        if (running) postInvalidateOnAnimation();
    }

    void updateTime(long value) {
        long now = SystemClock.uptimeMillis();
        updateMotion(now);
        if(running&&value!=DanmakuTimeline.UNKNOWN){
            long predicted=videoTime+now-videoSampleAt;
            long drift=value-predicted;
            if(Math.abs(drift)>4500) lanes.resetMotion();
            else if(Math.abs(drift)<350)value=predicted+drift/3;
        }
        videoTime = value;
        videoSampleAt = now;
        running = value != DanmakuTimeline.UNKNOWN;
        if (running) postInvalidateOnAnimation();
    }

    private void updateMotion(long now) {
        if (running) motionTime += now - motionSampleAt;
        motionSampleAt = now;
    }

    void clear() {
        lanes.clear();
        updateTime(DanmakuTimeline.UNKNOWN);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (getWidth() == 0) return;
        long now = SystemClock.uptimeMillis();
        updateMotion(now);
        float spacing = paint.getTextSize() * 1.45f;
        int top=safeZone?Math.min(getHeight()/8, TvDesign.dp(getContext(),62)):0;
        int areaHeight = Math.max(0,Math.round(getHeight() * displayFraction)-top);
        int maxLanes = Math.max(0, (int) ((areaHeight - paint.descent()) / spacing));
        float speed = (float) getWidth() / lanes.crossing;
        if (running) {
            lanes.advance(videoTime + now - videoSampleAt, motionTime, speed, maxLanes, spacing, measure);
        }
        List<DanmakuLanes.Item> visible = lanes.active();
        if (visible.isEmpty()) return;
        int savedCanvas = canvas.save();
        canvas.translate(0,top);
        canvas.clipRect(0, 0, getWidth(), areaHeight);
        for (int i = 0; i < visible.size(); i++) {
            DanmakuLanes.Item item = visible.get(i);
            if (item.lane >= maxLanes) continue;
            float x = getWidth() - (motionTime - item.started) * speed;
            canvas.drawText(item.text, x, (item.lane + 1) * spacing, paint);
        }
        if (running) postInvalidateOnAnimation();
        canvas.restoreToCount(savedCanvas);
    }
}
