package local.footballroom.tv;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class HaixingNativeTest {
    private static final String ROOT="webrtc://pull.xzss.tv/live/";
    @Test public void keepsQueryAndPrefersOriginal()throws Exception{
        JSONObject q=new JSONObject();
        for(String key:new String[]{"ud","hd","sd","smooth"})q.put(key,ROOT+key);
        JSONObject info=new JSONObject().put("id",33).put("pull_original",ROOT+"abc?x=1%2F2&y=3").put("clarity",q);
        List<LiveSource.Stream> list=HaixingPortal.nativeStreams(info,"https://hx.live/live/12");
        assertEquals(10,list.size());
        assertEquals("https://pull.xzss.tv/live/abc.flv?x=1%2F2&y=3",list.get(0).url);
        assertEquals("https://pull.xzss.tv/live/abc.m3u8?x=1%2F2&y=3",list.get(1).url);
        assertTrue(HaixingChat.supports(list.get(0)));
        List<Integer> order=LineQuality.preferred(list,Collections.emptyMap());
        assertEquals(Arrays.asList(0,1,2,3),order.subList(0,4));
        Map<LiveSource.Stream,LineQuality> known=new HashMap<>();
        known.put(list.get(0),new LineQuality(1280,720,false));
        known.put(list.get(2),new LineQuality(1920,1080,false));
        assertEquals(Arrays.asList(2,3,0,1),LineQuality.preferred(list,known).subList(0,4));
        assertEquals(2,known.size());
    }
    @Test public void fixedOnly(){
        for(String value:new String[]{ROOT+"stream?tabr_bitrates=x",ROOT+"..",ROOT+"x#bad","webrtc://pull.xzss.tv.example/live/1"})
            assertFalse(HaixingPortal.fixed(value));
    }
    private JSONObject msg(int n,String text)throws Exception{return new JSONObject().put("msg_seq",n).put("msg_content",text);}
    @Test public void ignoreBacklogTrackFreshMessagesAcrossPolls()throws Exception{
        HaixingChat.Cursor c=new HaixingChat.Cursor();
        JSONArray a=new JSONArray().put(msg(45,"old"));
        assertTrue(c.accept(a,10000).isEmpty());
        a.put(msg(50,"second")).put(msg(48,"first")).put(msg(50,"second")).put(msg(47," "));
        List<KqtDanmaku.Message> fresh=c.accept(a,12500);
        assertEquals(2,fresh.size());assertEquals("first",fresh.get(0).text);
        assertEquals(11250,fresh.get(0).sentAt);
        assertTrue(c.accept(a,15000).isEmpty());
        assertTrue(c.accept(a.put(msg(55,"stale")),45000).isEmpty());
    }
    @Test public void emptyRoomCanReceiveFirstMessage()throws Exception{
        HaixingChat.Cursor c=new HaixingChat.Cursor();
        c.accept(new JSONArray(),10000);
        assertEquals(1,c.accept(new JSONArray().put(msg(3,"加油")),12000).size());
    }
}
