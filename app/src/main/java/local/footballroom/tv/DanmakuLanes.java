package local.footballroom.tv;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

final class DanmakuLanes {
    static final long CROSS_SCREEN_MS = 7000;
    private static final long MAX_LATE_MS = 5000;

    interface Measure { float width(String text); }

    static final class Item {
        final String text;
        final int lane;
        final long started;
        final float width;

        Item(String text, int lane, long started, float width) {
            this.text = text;
            this.lane = lane;
            this.started = started;
            this.width = width;
        }
    }

    private final PriorityQueue<KqtDanmaku.Message> waiting = new PriorityQueue<>(
            16, Comparator.comparingLong(message -> message.sentAt));
    private final Map<String, Long> seen = new LinkedHashMap<>();
    private final List<Item> active = new ArrayList<>();

    void submit(List<KqtDanmaku.Message> batch, long now) {
        seen.entrySet().removeIf(entry -> entry.getValue() < now - 120000);
        for (KqtDanmaku.Message item : batch) {
            if (seen.putIfAbsent(item.id, item.sentAt) == null) waiting.add(item);
        }
        while (seen.size() > 500) seen.remove(seen.keySet().iterator().next());
        while (waiting.size() > 150) waiting.poll();
    }

    List<Item> active() {
        return active;
    }

    void advance(long videoTime, long motionTime, float speed, int laneCount, float gap, Measure measure) {
        for (int i = active.size() - 1; i >= 0; i--) {
            Item item = active.get(i);
            if ((motionTime - item.started - CROSS_SCREEN_MS) * speed >= item.width) active.remove(i);
        }
        while (!waiting.isEmpty() && waiting.peek().sentAt <= videoTime) {
            KqtDanmaku.Message next = waiting.peek();
            if (videoTime - next.sentAt > MAX_LATE_MS) {
                waiting.poll();
                continue;
            }
            int lane = firstFreeLane(motionTime, speed, laneCount, gap);
            if (lane < 0) return;
            waiting.poll();
            active.add(new Item(next.text, lane, motionTime, measure.width(next.text)));
        }
    }

    private int firstFreeLane(long motionTime, float speed, int count, float gap) {
        for (int lane = 0; lane < count; lane++) {
            boolean free = true;
            for (int i = 0; i < active.size(); i++) {
                Item item = active.get(i);
                if (item.lane == lane && (motionTime - item.started) * speed < item.width + gap) {
                    free = false;
                    break;
                }
            }
            if (free) return lane;
        }
        return -1;
    }

    void clear() {
        waiting.clear();
        seen.clear();
        active.clear();
    }
}
