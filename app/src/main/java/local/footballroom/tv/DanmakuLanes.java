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
    long crossing=CROSS_SCREEN_MS;
    boolean filter;
    private final Map<String,Long> recent=new LinkedHashMap<>();
    private float[] blocked=new float[16];
    private final List<Item> active = new ArrayList<>();

    void submit(List<KqtDanmaku.Message> batch, long now) {
        seen.entrySet().removeIf(entry -> entry.getValue() < now - 120000);
        for (KqtDanmaku.Message item : batch) {
            if(seen.putIfAbsent(item.id,item.sentAt)!=null)continue;
            if(filter){
                String key=item.text.trim();
                Long last=recent.get(key);
                if(last!=null && Math.abs(item.sentAt-last)<6000)continue;
                recent.put(key,item.sentAt);
                if(recent.size()>300)recent.remove(recent.keySet().iterator().next());
            }
            waiting.add(item);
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
            if ((motionTime - item.started - crossing) * speed >= item.width) active.remove(i);
        }
        if(waiting.isEmpty()||laneCount<=0||speed<=0)return;
        if(blocked.length<laneCount)blocked=new float[laneCount];
        java.util.Arrays.fill(blocked,0,laneCount,0f);
        for(int i=0;i<active.size();i++){
            Item item=active.get(i);
            if(item.lane<laneCount)blocked[item.lane]=Math.max(blocked[item.lane],
                    item.width+gap-(motionTime-item.started)*speed);
        }
        int lane=0;
        int budget=4;
        while(!waiting.isEmpty()&&waiting.peek().sentAt<=videoTime && budget>0){
            KqtDanmaku.Message next=waiting.peek();
            if(videoTime-next.sentAt>MAX_LATE_MS){waiting.poll();continue;}
            while(lane<laneCount&&blocked[lane]>0)lane++;
            if(lane>=laneCount)return;
            waiting.poll();
            active.add(new Item(next.text,lane++,motionTime,measure.width(next.text)));
            budget--;
        }
    }

    void resetMotion(){active.clear();}

    void clear() {
        waiting.clear();
        seen.clear(); recent.clear();
        active.clear();
    }
}
