package local.footballroom.tv;

import java.util.*;
import org.json.*;

final class ProfileBackup {
    final Map<String,String> links=new LinkedHashMap<>();
    final Set<String> teams=new LinkedHashSet<>();
    boolean danmaku,reminders;
    int color,area,theme;

    String json() throws JSONException {
        String text=new JSONObject().put("yingqi",1).put("links",new JSONObject(links))
                .put("teams",new JSONArray(teams)).put("danmaku",danmaku).put("reminders",reminders)
                .put("color",color).put("area",area).put("theme",theme).toString();
        if(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>131072) throw new JSONException("size");
        return text;
    }

    static ProfileBackup parse(String raw) throws JSONException {
        if(raw.length()>131072) throw new JSONException("size");
        JSONObject o=new JSONObject(raw);
        if(o.getInt("yingqi")!=1) throw new JSONException("version");
        ProfileBackup p=new ProfileBackup();
        JSONObject links=o.getJSONObject("links");
        Iterator<String> iter=links.keys();
        while(iter.hasNext()) {
            String k=iter.next(), name=links.getString(k);
            if(k.length()>2048 || name.length()>256 || name.contains("\n") || name.contains("\r")) throw new JSONException("link");
            p.links.put(k,name);
        }
        JSONArray names=o.getJSONArray("teams");
        for(int i=0;i<names.length();i++) {
            String name=names.getString(i).trim();
            if(name.isEmpty() || name.length()>128) throw new JSONException("team");
            p.teams.add(name);
        }
        p.danmaku=o.getBoolean("danmaku");
        p.reminders=o.getBoolean("reminders");
        p.color=o.getInt("color"); p.area=o.getInt("area"); p.theme=o.getInt("theme");
        if(p.color<0 || p.color>3 || p.area<0 || p.area>2 || p.theme<0 || p.theme>TvDesign.DEFAULT_THEME) throw new JSONException("option");
        return p;
    }
}
