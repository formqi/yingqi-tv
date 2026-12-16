package local.footballroom.tv;

import org.json.JSONArray;
import java.text.SimpleDateFormat;
import java.util.*;

final class MatchGuide {
    static final long LEAD = 5 * 60_000L;
    static final class Fixture {
        final String title, league, sport, key, home, away;
        final long start;
        Fixture(String sport,String league,String home,String away,long start) {
            this.home = home; this.away = away;
            this.sport = sport;
            this.league = league;
            this.start = start;
            title = home.trim() + " vs " + away.trim();
            key = sport + "/" + normalize(title) + "/" + start / 60_000;
        }
        String description() {
            return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(start))
                    + "  " + league + "  " + title;
        }
    }

    static long chinaTime(String value) {
        String text = value.trim();
        if (!text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}(:[0-9]{2})?")) return 0;
        SimpleDateFormat format = new SimpleDateFormat(text.length()==16 ? "yyyy-MM-dd HH:mm" : "yyyy-MM-dd HH:mm:ss",Locale.CHINA);
        format.setLenient(false);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        try { return format.parse(text).getTime(); }
        catch (java.text.ParseException invalid) { return 0; }
    }

    static void collect(List<Fixture> out,String sport,String league,String home,String away,long start) {
        long now = System.currentTimeMillis();
        if (out == null || start <= now || start > now + 7 * 86400000L || sport.isEmpty()
                || home.trim().isEmpty() || away.trim().isEmpty()) return;
        out.add(new Fixture(sport,league,home,away,start));
    }

    static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[\\s　·.-]+","")
                .replace("皇家马德里","皇马").replace("巴塞罗那","巴萨");
    }

    static boolean follows(Collection<String> teams, String title) {
        if (teams.isEmpty()) return false;
        String text = normalize(title);
        for (String team : teams) {
            String key = normalize(team);
            if (!key.isEmpty() && text.contains(key)) return true;
        }
        return false;
    }

    static List<Fixture> schedule(List<Fixture> fixtures,String sport,boolean mine,Collection<String> teams,long now) {
        List<Fixture> result=new ArrayList<>();
        for (Fixture game:fixtures) {
            if (game.start<=now || game.start-now>7L*86400000L) continue;
            if (!sport.equals("全部")&&!sport.equals(game.sport)) continue;
            if (!mine||follows(teams,game.title)) result.add(game);
        }
        Collections.sort(result,(a,b)->Long.compare(a.start,b.start));
        return result;
    }

    interface Deliver { boolean show(Fixture fixture); }

    // Retain only delivered keys that still have a future kickoff. Failed delivery can be
    // retried on resume when Android has denied notification permission.
    static long plan(Iterable<Fixture> fixtures,long now,Set<String> sent,Set<String> keep,Deliver deliver) {
        long next = Long.MAX_VALUE;
        for (Fixture f : fixtures) {
            if (f.start <= now || keep.contains(f.key)) continue;
            if (sent.contains(f.key)) { keep.add(f.key); continue; }
            long due = f.start - LEAD;
            if (due > now) next = Math.min(next,due);
            else if (deliver.show(f)) keep.add(f.key);
        }
        return next;
    }

    static final class Recent {
        final LinkedHashMap<String,String> items = new LinkedHashMap<>();
        Recent(String raw) {
            try {
                JSONArray rows = new JSONArray(raw);
                for (int i=0;i<Math.min(rows.length(),30);i++) {
                    JSONArray row = rows.optJSONArray(i);
                    if (row!=null && !row.optString(0).isEmpty()) items.put(row.optString(0),row.optString(1));
                }
            } catch (org.json.JSONException ignored) {}
        }
        String visit(String key,String title) {
            LinkedHashMap<String,String> old = new LinkedHashMap<>(items);
            items.clear();
            items.put(key,title);
            for (Map.Entry<String,String> e : old.entrySet()) {
                if (items.size() == 30) break;
                if (!e.getKey().equals(key)) items.put(e.getKey(),e.getValue());
            }
            JSONArray result = new JSONArray();
            for (Map.Entry<String,String> e : items.entrySet())
                result.put(new JSONArray().put(e.getKey()).put(e.getValue()));
            return result.toString();
        }
    }
}
