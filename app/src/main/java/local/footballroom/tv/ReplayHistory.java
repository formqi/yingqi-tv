package local.footballroom.tv;
import java.util.*;
import org.json.*;

final class ReplayHistory {
    private final LinkedHashMap<String,Long> positions=new LinkedHashMap<>();
    ReplayHistory(String raw){
        try{
            JSONArray rows=new JSONArray(raw);
            for(int i=Math.max(0,rows.length()-100);i<rows.length();i++){
                JSONArray row=rows.optJSONArray(i);
                if(row!=null&&!row.optString(0).isEmpty())positions.put(row.optString(0),Math.max(0,row.optLong(1)));
            }
        }catch(JSONException ignored){}
    }
    boolean watched(String key){return positions.containsKey(key);}
    long position(String key){return positions.getOrDefault(key,0L);}
    void save(String key,long ms,long duration,boolean ended){
        positions.remove(key);
        positions.put(key,ended||(duration>0&&ms>=duration)?0L:Math.max(0,ms));
        while(positions.size()>100)positions.remove(positions.keySet().iterator().next());
    }
    String encode(){
        JSONArray rows=new JSONArray();
        for(Map.Entry<String,Long> entry:positions.entrySet())
            rows.put(new JSONArray().put(entry.getKey()).put(entry.getValue().longValue()));
        return rows.toString();
    }
}
