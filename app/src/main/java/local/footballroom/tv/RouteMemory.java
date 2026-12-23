package local.footballroom.tv;

import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;

/** Keep reliability local, bounded, and independent of expiring URL parameters. */
final class RouteMemory {
    private static final long DAY = 86_400_000L;
    private final LinkedHashMap<String, Integer> scores = new LinkedHashMap<>();
    private final Map<String, Long> updated = new HashMap<>();
    private final LinkedHashMap<String, LineQuality> measured = new LinkedHashMap<>();
    private final Map<String, Long> measuredAt = new HashMap<>();

    RouteMemory(String raw, long now) {
        try {
            JSONArray rows = new JSONArray(raw);
            for (int i=0; i<Math.min(100,rows.length()); i++) {
                JSONArray row = rows.optJSONArray(i);
                if (row == null || now < row.optLong(2) || now - row.optLong(2) >= DAY) continue;
                scores.put(row.optString(0),row.optInt(1));
                updated.put(row.optString(0),row.optLong(2));
            }
        } catch (JSONException ignored) {}
    }

    private static String key(LiveSource.Stream s) {
        int end = s.url.indexOf('?');
        String path = end < 0 ? s.url : s.url.substring(0,end);
        return Integer.toHexString(path.hashCode()) + "/" + Integer.toHexString((s.label + s.mimeType).hashCode());
    }

    synchronized String record(LiveSource.Stream stream,int change,long now) {
        String k = key(stream);
        int value = Math.max(-5,Math.min(3,score(k,now)+change));
        scores.remove(k);
        scores.put(k,value);
        updated.put(k,now);
        if (scores.size()>100) {
            String first = scores.keySet().iterator().next();
            scores.remove(first);
            updated.remove(first);
        }
        JSONArray rows = new JSONArray();
        for (String id : scores.keySet())
            rows.put(new JSONArray().put(id).put(scores.get(id)).put(updated.get(id)));
        return rows.toString();
    }

    synchronized int reliability(LiveSource.Stream stream,long now){
        return score(key(stream),now);
    }

    private int score(String k,long now) {
        Long t = updated.get(k);
        return t == null || now < t || now-t >= DAY ? 0 : scores.get(k);
    }

    synchronized List<Integer> order(List<LiveSource.Stream> options,Map<LiveSource.Stream,LineQuality> qualities,long now) {
        Map<LiveSource.Stream,Integer> ratings = new HashMap<>();
        for (LiveSource.Stream stream : options) ratings.put(stream,score(key(stream),now));
        return LineQuality.preferred(options,qualities,ratings);
    }

    synchronized void cache(LiveSource.Stream stream,LineQuality quality,long now) {
        if (quality == null) return;
        String k = key(stream);
        measured.put(k,quality);
        measuredAt.put(k,now);
        if (measured.size()>60) {
            String first = measured.keySet().iterator().next();
            measured.remove(first);
            measuredAt.remove(first);
        }
    }

    synchronized LineQuality lookup(LiveSource.Stream stream,long now) {
        String k = key(stream);
        Long t = measuredAt.get(k);
        return t!=null && now>=t && now-t<120_000 ? measured.get(k) : null;
    }
}
