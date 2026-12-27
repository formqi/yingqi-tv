package local.footballroom.tv;

import java.util.*;
import org.json.*;

/** Read public messages scoped to one broadcast. Sequence numbers are not timestamps. */
final class HaixingChat implements RoomDanmaku.Feed {
    private final String anchor,broadcast;
    private final Cursor cursor=new Cursor();
    private boolean first=true;
    HaixingChat(LiveSource.Stream stream){
        anchor=HaixingPortal.id(stream.referer);
        broadcast=stream.broadcastId;
    }
    static boolean supports(LiveSource.Stream stream){
        return !stream.broadcastId.isEmpty() && HaixingPortal.modern(stream.referer);
    }
    public List<KqtDanmaku.Message> recent()throws Exception{
        JSONArray rows=HaixingPortal.messages(anchor,broadcast);
        List<KqtDanmaku.Message> batch=cursor.accept(rows,System.currentTimeMillis());
        if(first||!batch.isEmpty()){
            android.util.Log.i("YingqiTV","海星弹幕 "+(first?"历史 "+rows.length():"新增 "+batch.size()));
            first=false;
        }
        return batch;
    }
    static final class Cursor {
        private long latest,previous;
        List<KqtDanmaku.Message> accept(JSONArray rows,long now){
            TreeMap<Long,String> fresh=new TreeMap<>();
            long max=latest;
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row==null)continue;
                long seq=row.optLong("msg_seq",0);
                if(seq<=latest)continue;
                max=Math.max(max,seq);
                Object value=row.opt("msg_content");
                if(!(value instanceof String))continue;
                String text=((String)value).replaceAll("[\\p{Cc}\\p{Cf}]+"," ").trim();
                if(text.isEmpty()||text.startsWith("{")||text.contains("://"))continue;
                if(text.codePointCount(0,text.length())>72)text=text.substring(0,text.offsetByCodePoints(0,72))+"…";
                fresh.put(seq,text);
            }
            long elapsed=now-previous;
            boolean active=previous!=0&&elapsed>=0&&elapsed<15000;
            previous=now;latest=max;
            List<KqtDanmaku.Message> result=new ArrayList<>();
            if(!active)return result;
            while(fresh.size()>16)fresh.pollFirstEntry();
            long sent=now-Math.min(elapsed/2,1500);
            for(Map.Entry<Long,String> row:fresh.entrySet())
                result.add(new KqtDanmaku.Message("hx-"+row.getKey(),row.getValue(),sent++));
            return result;
        }
    }
}
