package local.footballroom.tv;

import java.util.*;
import org.json.*;

final class ProfileBackup {
    final Map<String,String> links=new LinkedHashMap<>();
    final Set<String> teams=new LinkedHashSet<>();
    final Map<String,String> history=new LinkedHashMap<>();
    String words;
    boolean safe=true;
    boolean danmaku,reminders;
    int color,area,theme;
    static final String[] CHAT={"chatAlpha","chatSize","chatSpeed","chatFilter"};
    static final String[] SWITCHES={"silentPreview","lite","resumeStation","frequent","anchorAlerts","replays","lowLatency","warmBackup","adaptive"};
    final Map<String,Integer> levels=new LinkedHashMap<>();
    final Map<String,Boolean> switches=new LinkedHashMap<>();

    String json() throws JSONException {
        String text=new JSONObject().put("yingqi",1).put("links",new JSONObject(links))
                .put("teams",new JSONArray(teams)).put("danmaku",danmaku).put("reminders",reminders)
                .put("color",color).put("area",area).put("theme",theme)
                .put("recent",new JSONArray(history.keySet())).put("titles",new JSONObject(history))
                .put("words",words).put("safe",safe)
                .put("levels",new JSONObject(levels)).put("switches",new JSONObject(switches)).toString();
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
        JSONArray recent=o.optJSONArray("recent");
        if(recent!=null){
            if(recent.length()>30)throw new JSONException("recent");
            for(int i=0;i<recent.length();i++){
                String id=recent.getString(i),title=o.getJSONObject("titles").getString(id);
                if(id.length()>2048 || title.length()>512 || title.contains("\n") || title.contains("\r"))throw new JSONException("title");
                p.history.put(id,title);
            }
        }
        if(o.has("words")){
            p.words=o.getString("words");
            if(p.words.length()>320)throw new JSONException("words");
            p.safe=o.optBoolean("safe",true);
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
        if(p.color<0 || p.color>3 || p.area<0 || p.area>2 || p.theme<0 || p.theme>5) throw new JSONException("option");
        JSONObject levels=o.optJSONObject("levels"),switches=o.optJSONObject("switches");
        if(levels!=null)for(String key:new String[]{"chatAlpha","chatSize","chatSpeed","chatFilter","previewTime","refreshMinutes"}){
            if(!levels.has(key))continue;
            Object rawValue=levels.get(key);
            if(!(rawValue instanceof Integer))throw new JSONException("level");
            int value=(Integer)rawValue;
            if(key.equals("refreshMinutes")?!Arrays.asList(0,2,5,10,15).contains(value):
                    value<0||value>(key.equals("chatFilter")?1:2))throw new JSONException("level");
            p.levels.put(key,value);
        }
        if(switches!=null)for(String key:SWITCHES)if(switches.has(key))p.switches.put(key,switches.getBoolean(key));
        return p;
    }
}
