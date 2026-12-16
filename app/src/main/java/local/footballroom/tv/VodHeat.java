package local.footballroom.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import static local.footballroom.tv.VodCatalog.*;

final class VodHeat {
    private final Map<String,Integer> movies=new HashMap<>(),series=new HashMap<>();

    static String endpoint(boolean tv,int limit,int offset) {
        return "https://movie.douban.com/j/search_subjects?type="+(tv?"tv":"movie")
                +"&tag=%E7%83%AD%E9%97%A8&sort=recommend&page_limit="+limit+"&page_start="+offset;
    }

    // Ranking entries are discovery metadata, never playable URLs.
    static final Source CHART=new Source("豆瓣","https://movie.douban.com/");
    static List<Film> movieCards(JSONArray items) throws Exception {
        return cards(items,"电影");
    }

    static String chartUrl(String kind,int offset) throws Exception {
        String tag;
        switch (kind) {
            case "电影": case "剧集": tag="热门"; break;
            case "综艺": tag="综艺"; break;
            case "动漫": tag="动画"; break;
            case "纪录": tag="纪录片"; break;
            default: throw new IllegalArgumentException(kind);
        }
        return endpoint(!kind.equals("电影")&&!kind.equals("动漫"),50,offset)
                .replace("%E7%83%AD%E9%97%A8",java.net.URLEncoder.encode(tag,"UTF-8"));
    }

    static List<Film> cards(JSONArray items,String kind) throws Exception {
        List<Film> result=new ArrayList<>();
        for (int i=0;i<items.length();i++) {
            JSONObject item=items.optJSONObject(i);
            if (item==null || item.optString("title").trim().isEmpty()) continue;
            result.add(new Film(CHART,new JSONObject()
                    .put("vod_name",item.getString("title")).put("vod_id",item.optString("id"))
                    .put("vod_pic",item.optString("cover")).put("vod_score",item.optString("rate"))
                    .put("type_name",kind)));
        }
        return result;
    }

    private static String key(String value) {
        return value.replace(" ","").replace("　","").replace("：",":").toLowerCase(Locale.ROOT);
    }

    static boolean matchesChartTitle(String title,String term) {
        String normalized=key(title);
        String expected=key(term);
        return !expected.isEmpty() && normalized.contains(expected);
    }

    void update(boolean tv,JSONArray items) {
        Map<String,Integer> next=new HashMap<>();
        for (int i=0;i<items.length();i++) {
            JSONObject item=items.optJSONObject(i);
            if (item==null) continue;
            String title=key(item.optString("title"));
            if (!title.isEmpty()&&!next.containsKey(title)) next.put(title,2*i+(tv?1:0));
        }
        if (next.isEmpty()) return;
        Map<String,Integer> target=tv?series:movies;
        target.clear();
        target.putAll(next);
    }

    int rank(Film f) {
        String name=key(f.title);
        String type=category(f.type);
        Integer m=movies.get(name),s=series.get(name);
        if (type.equals("电影")) s=null;
        if (type.equals("剧集")||type.equals("综艺")||type.equals("短剧")) m=null;
        return Math.min(m==null?Integer.MAX_VALUE:m,s==null?Integer.MAX_VALUE:s);
    }

    void sort(List<Film> films) {
        Collections.sort(films,(a,b)->Integer.compare(rank(a),rank(b)));
    }
}
