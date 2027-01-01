package local.footballroom.tv;
import static org.junit.Assert.*;
import org.junit.Test;
import java.util.*;
import org.json.*;

public class HaixingPortalTest {
    @Test public void mobileShareUsesSameAnchor(){
        String mobile="https://m.xiaozhen9.tv/live/371793";
        String desktop="https://sban.top/live/371793";
        assertEquals(mobile,PhoneLink.normalize("真实足球 "+mobile+"/?from=share"));
        for(String url:Arrays.asList(mobile,desktop)){
            assertTrue(HaixingPortal.modern(url));
            assertEquals("https://hx.live/live/371793",HaixingPortal.canonical(url));
        }
        assertTrue(ReplayGuide.sameRoom(mobile,desktop));
        assertFalse(HaixingPortal.room("https://m.xiaozhen9.tv.example.com/live/371793"));
    }
    @Test public void stableKeys(){
        assertEquals("https://hx.live/live/678",HaixingPortal.canonical("https://sban.top/live/678/?track=1"));
        assertEquals("https://hxty4.com/live/9",HaixingPortal.canonical("https://11254shop.top/live/9"));
        assertTrue(ReplayGuide.sameRoom("https://11254shop.top/live/9","https://www.hxty4.com/live/9"));
        assertFalse(ReplayGuide.sameRoom("https://hx.live/live/9","https://hxty4.com/live/9"));
        assertFalse(HaixingPortal.room("https://not.hx.live/live/9"));
        assertFalse(HaixingPortal.room("https://hx.live@other.com/live/9"));
        assertEquals("https://sban.top/live/87",PhoneLink.normalize("直播 https://sban.top/live/87?x=123"));
    }
    @Test public void onlyHttpsRedirects()throws Exception{
        assertEquals("https://example.org",HaixingPortal.origin("https://example.org/live?abc"));
        for(String value:Arrays.asList("http://example.org","https://localhost","https://127.0.0.1","https://a@b.com","https://example.org:8443"))
            assertThrows(Exception.class,()->HaixingPortal.origin(value));
    }
    @Test public void liveAnchorWithPlaybackFlagIsListed()throws Exception{
        JSONObject info=new JSONObject().put("uid",371793).put("user_nickname","真实足球")
            .put("title","阿先生VS利雅得新月").put("type",0).put("islive",1)
            .put("is_playback",1).put("deletetime",0);
        assertTrue(HaixingPortal.live(info));
        List<LiveSource.Room> rooms=HaixingPortal.pages(page->new JSONObject()
            .put("current_page",1).put("last_page",1).put("data",new JSONArray().put(info)));
        assertEquals(1,rooms.size());
        assertEquals("https://hx.live/live/371793",rooms.get(0).url);
        assertFalse(HaixingPortal.live(info.put("deletetime",123)));
        assertFalse(HaixingPortal.live(info.put("deletetime",0).put("islive",0)));
    }
    @Test public void pagesSkipReplayAndDuplicateAnchors()throws Exception{
        List<LiveSource.Room> result=HaixingPortal.pages(page->{
            JSONArray rows=new JSONArray();
            for(int id:new int[]{1,page,3,4})rows.put(new JSONObject().put("islive",id==3?0:1)
                .put("uid",id).put("type",id==1?0:1).put("is_playback",0).put("title",id==4?"对阵回放":"对阵").put("user_nickname","解说"));
            return new JSONObject().put("current_page",page).put("last_page",2).put("data",rows);
        });
        assertEquals(2,result.size());
        assertEquals("足球",result.get(0).sport);
        assertEquals("篮球",result.get(1).sport);
        assertEquals("https://hx.live/live/2",result.get(1).url);
    }

    @Test public void preserveAlternateSourcesWithoutDuplicateUrls()throws Exception{
        JSONObject info=new JSONObject().put("pull","webrtc://a/main").put("pull_original","webrtc://a/main")
            .put("clarity",new JSONObject().put("hd","https://a/hd.m3u8").put("sd","https://a/sd.flv"))
            .put("clarity_quick",new JSONObject().put("hd","https://b/hd.m3u8").put("sd","https://a/sd.flv"))
            .put("pull_quick_original","https://b/ori.m3u8");
        Map<String,String> sources=HaixingPortal.offered(info);
        assertEquals(5,sources.size());
        assertEquals("ori",sources.get("webrtc://a/main"));
        assertEquals("hd",sources.get("https://b/hd.m3u8"));
    }

    @Test public void rtcNeverBecomesAWebPlayer()throws Exception{
        JSONObject row=new JSONObject().put("pull","webrtc://a/live");
        assertFalse(HaixingPortal.onlyRtc(row));
        row.put("clarity",new JSONObject().put("hd","webrtc://a/hd"));
        assertTrue(HaixingPortal.onlyRtc(row));
        assertThrows(HaixingPortal.UnsupportedStream.class,()->HaixingPortal.nativeStreams(row,"https://hx.live/live/1"));
    }
    @Test public void mixedRoomKeepsAllNativeFormatsOnly()throws Exception{
        JSONObject row=new JSONObject().put("pull","webrtc://a/live")
            .put("clarity",new JSONObject().put("hd","https://a/a.m3u8?x=2").put("ud","https://a/live/1"))
            .put("clarity_quick",new JSONObject().put("hd","https://b/a.flv").put("sd","https://a/a.m3u8?x=2"));
        assertFalse(HaixingPortal.onlyRtc(row));
        List<LiveSource.Stream> streams=HaixingPortal.nativeStreams(row,"https://hx.live/live/1");
        assertEquals(2,streams.size());
        assertEquals(androidx.media3.common.MimeTypes.APPLICATION_M3U8,streams.get(0).mimeType);
        assertEquals(androidx.media3.common.MimeTypes.VIDEO_FLV,streams.get(1).mimeType);
    }
    @Test public void htmlNotPlayableEvenIfHttps()throws Exception{
        assertThrows(java.io.IOException.class,()->HaixingPortal.nativeStreams(
            new JSONObject().put("pull","https://hx.live/live/1"),"https://hx.live/live/1"));
    }

    @Test public void listSkipsRtcButKeepsIncompleteAndMixedRows()throws Exception{
        JSONArray rows=new JSONArray();
        for(int id=1;id<=3;id++){
            JSONObject row=new JSONObject().put("uid",id).put("islive",1).put("title","比赛").put("type",0).put("pull","webrtc://a/live");
            if(id!=2)row.put("clarity",new JSONObject().put("sd","webrtc://a/sd"));
            if(id==3)row.put("clarity_quick",new JSONObject().put("hd","https://b/hd.m3u8"));
            rows.put(row);
        }
        List<LiveSource.Room> rooms=HaixingPortal.pages(page->new JSONObject()
            .put("current_page",1).put("last_page",1).put("data",rows));
        assertEquals(2,rooms.size());
        assertEquals("https://hx.live/live/2",rooms.get(0).url);
        assertEquals("https://hx.live/live/3",rooms.get(1).url);
    }
}
