package local.footballroom.tv;

import org.json.*;
import java.util.*;
import static local.footballroom.tv.VodCatalog.*;

final class VodShelf {
    final LinkedHashMap<String,JSONObject> entries=new LinkedHashMap<>();

    VodShelf(String raw) {
        try {
            JSONArray arr=new JSONArray(raw);
            for (int i=0;i<arr.length();i++) {
                JSONObject item=arr.getJSONObject(i);
                entries.put(item.getString("key"),item);
            }
        } catch (Exception ignored) {}
    }

    void put(Film film,String label,long offset) throws Exception {
        JSONObject item=film.snapshot().put("key",film.key()).put("label",label).put("ms",offset);
        entries.remove(film.key());
        entries.put(film.key(),item);
        if (entries.size()>100) entries.remove(entries.keySet().iterator().next());
    }

    List<Film> available(List<Source> sources) {
        List<Film> result=new ArrayList<>();
        for (JSONObject item:entries.values()) {
            for (Source s:sources) if (s.url.equals(item.optString("site"))) {
                result.add(new Film(s,item));
                break;
            }
        }
        Collections.reverse(result);
        return result;
    }

    void checkpoint(Film film,String label,long offset,long duration,boolean ended)throws Exception{
        JSONObject previous=entries.get(film.key());
        JSONObject episodes=previous==null?null:previous.optJSONObject("episodeProgress");
        if(episodes==null){
            episodes=new JSONObject();
            if(previous!=null&&!previous.optString("label").isEmpty())
                episodes.put(previous.optString("label"),progress(previous));
        }
        put(film,label,ended?0:offset);
        JSONObject row=entries.get(film.key());
        row.put("duration",duration);
        episodes.put(label,ended?100:progress(row));
        row.put("episodeProgress",episodes);
    }
    int watched(Film film,String label){
        JSONObject row=entries.get(film.key());
        if(row==null)return 0;
        JSONObject episodes=row.optJSONObject("episodeProgress");
        return episodes!=null?episodes.optInt(label):label.equals(row.optString("label"))?progress(row):0;
    }

    static int progress(JSONObject row) {
        if (row==null) return 0;
        long duration=row.optLong("duration"),position=row.optLong("ms");
        if (duration<=0 || position<=0) return 0;
        return (int)Math.min(100,100.0*position/duration);
    }

    int updateCount(List<Source> enabled) {
        Set<String> sites=new HashSet<>();
        for (Source source:enabled) sites.add(source.url);
        int count=0;
        for (JSONObject row:entries.values())
            if (row.optBoolean("updated")&&sites.contains(row.optString("site"))) count++;
        return count;
    }

    static void refresh(JSONObject row,Film item,long time) throws Exception {
        row.put("checked",time);
        String old=row.optString("vod_remarks");
        if (!item.remark.isEmpty()&&!old.equals(item.remark)) {
            int previous=count(old),next=count(item.remark);
            if (next>=0 && previous>=0 && next<previous) return;
            if (!old.isEmpty() && (previous<0 || next<0 || next>previous)) row.put("updated",true);
            row.put("vod_remarks",item.remark);
        }
    }

    static int remaining(JSONObject row,String remark){
        int total=count(remark);
        if(total<=0||total>2000 || row==null)return -1;
        String last=number(row.optString("label"));
        if(last.isEmpty()||last.length()>4)return -1;
        int index=Integer.parseInt(last);
        return index>total?-1:total-index;
    }
    private static int count(String text) {
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("([0-9]{1,8})[集期话]").matcher(text);
        return m.find()?Integer.parseInt(m.group(1)):-1;
    }

    String json() { return new JSONArray(entries.values()).toString(); }

    static int match(List<String> labels,String saved) {
        if (saved.isEmpty()) return -1;
        int index=labels.indexOf(saved);
        if (index>=0) return index;
        if (labels.size()==1 && labels.get(0).matches("(?i)HD|正片|高清|全集|[0-9]+p|蓝光|超清") && saved.matches("(?i)HD|正片|高清|全集|[0-9]+p")) return 0;
        String num=number(saved);
        if (!num.isEmpty()) for (int i=0;i<labels.size();i++)
            if (num.equals(number(labels.get(i)))) return i;
        return -1;
    }

    private static String number(String label) {
        label=label.replace(" ","");
        return label.matches("第?0*[0-9]+[集期]?") ? label.replaceFirst("^第?0*","").replaceFirst("[集期]$","") : "";
    }
}
