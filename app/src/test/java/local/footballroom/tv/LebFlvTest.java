package local.footballroom.tv;
import static org.junit.Assert.*;
import org.junit.Test;
import java.nio.ByteBuffer;

public class LebFlvTest {
    @Test public void configAndKeyframe(){
        LebFlv mux=new LebFlv();
        try{
            byte[] param={0,0,0,1,103,66,0,30,0,0,1,104,1};
            byte[] cfg=mux.frame(1,0,0,param);
            assertEquals(9,cfg[0]);assertEquals(0,cfg[12]);
            assertEquals(66,cfg[17]);assertEquals(0,mux.frame(1,0,0,param).length);
            byte[] video=mux.frame(3,1034,1000,new byte[]{0,0,1,101,7,8});
            assertEquals(23,video[11]);assertEquals(1,video[12]);assertEquals(34,video[15]);
            assertEquals(3,ByteBuffer.wrap(video).getInt(16));
            assertEquals(video.length-4,ByteBuffer.wrap(video).getInt(video.length-4));
        }catch(Exception e){throw new AssertionError(e);}
    }
    @Test public void aacAndClock()throws Exception{
        LebFlv mux=new LebFlv();
        byte[] init=mux.frame(2,0,0,new byte[]{17,-112});
        assertEquals(8,init[0]);assertEquals(0,init[12]);
        byte[] audio=mux.frame(5,28560018,28560018,new byte[]{1,2,3});
        assertEquals(0,audio[6]);assertEquals(1,audio[12]);
        assertEquals(22,mux.frame(5,28560040,28560040,new byte[]{4,5})[6]);
    }
    @Test public void noOriginalFallbackOrForeignHost()throws Exception{
        assertTrue(HaixingPortal.renditions(new org.json.JSONObject().put("pull_original","webrtc://pull.xzss.tv/live/test"),url->!url.isEmpty()).isEmpty());
        assertFalse(LebSource.supports("webrtc://pull.xzss.tv.fake.com/live/1"));
        assertFalse(LebSource.supports("webrtc://pull.xzss.tv/"));
    }

    @Test public void preferHighestExplicitTierAndKeepFallbacks() throws Exception {
        org.json.JSONObject room=new org.json.JSONObject().put("clarity",new org.json.JSONObject()
            .put("sd","webrtc://a/low").put("smooth","webrtc://a/base").put("ud","webrtc://a/full").put("hd","webrtc://a/high"));
        java.util.Map<String,String> routes=HaixingPortal.renditions(room,u->u.startsWith("webrtc://"));
        assertEquals(java.util.Arrays.asList("ud","hd","sd","ld"),new java.util.ArrayList<>(routes.values()));
        java.util.List<LiveSource.Stream> streams=new java.util.ArrayList<>();
        routes.forEach((u,q)->streams.add(new LiveSource.Stream(q,u,"video/x-flv","")));
        java.util.Collections.reverse(streams);
        assertEquals(java.util.Arrays.asList(3,2,1,0),LineQuality.preferred(streams,java.util.Collections.emptyMap()));
    }
    @Test public void skipUnavailableAndDuplicateTiers() throws Exception {
        org.json.JSONObject room=new org.json.JSONObject().put("clarity",new org.json.JSONObject()
            .put("hd","webrtc://a/one").put("sd","webrtc://a/one").put("ud","https://a/index.html"))
            .put("clarity_quick",new org.json.JSONObject().put("smooth","webrtc://a/base"));
        assertEquals(java.util.Arrays.asList("hd","ld"),new java.util.ArrayList<>(HaixingPortal.renditions(room,u->u.startsWith("webrtc://")).values()));
    }
}
