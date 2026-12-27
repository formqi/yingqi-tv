package local.footballroom.tv;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class SportsRecoveryTest {
    @Test public void coversAllEvenWithEarlyTimeout(){
        for(int count:new int[]{8,12,19}){
            SportsRotation rotation=new SportsRotation();
            List<String> ids=new ArrayList<>();
            for(int i=0;i<count;i++)ids.add(""+i);
            Set<String> seen=new HashSet<>();
            for(int i=0;i<count;i++){
                String id=rotation.order(ids).get(0);
                seen.add(id); rotation.checked(id);
                Collections.rotate(ids,1);
            }
            assertEquals(count,seen.size());
        }
    }
    @Test public void validityExpiresOrFailsImmediately(){
        SportsRotation rotation=new SportsRotation();
        rotation.success("a",100);
        assertTrue(rotation.valid("a",101));
        assertFalse(rotation.valid("a",120101));
        rotation.success("a",130000);
        rotation.failed("a");
        assertFalse(rotation.valid("a",130001));
    }
    @Test public void replayTracksWatchedAndResumeSeparately(){
        ReplayHistory history=new ReplayHistory("");
        history.save("first",50000,90000,false);
        history.save("last",30000,30000,true);
        ReplayHistory restored=new ReplayHistory(history.encode());
        assertEquals(50000,restored.position("first"));
        assertEquals(0,restored.position("last"));
        assertTrue(restored.watched("last"));
        assertFalse(restored.watched("other"));
        restored.save("first",0,90000,false);
        assertEquals(0,restored.position("first"));
    }
    @Test public void historyIsBoundedAndRecovers(){
        ReplayHistory history=new ReplayHistory("invalid");
        for(int i=0;i<150;i++)history.save("r"+i,i,20000,false);
        assertFalse(history.watched("r0"));
        assertTrue(history.watched("r149"));
    }
    @Test public void detectMovingAdInStaticFrame(){
        SportsHealth h=new SportsHealth();
        for(int i=0;i<8;i++){
            int[] frame=new int[576]; Arrays.fill(frame,0x808080);
            for(int y=0;y<18;y++)for(int x=0;x<32;x++)if(y==0||y==17||x==0||x==31)
                frame[y*32+x]=i%2==0?0x202020:0xe0e0e0;
            assertEquals(i==7,h.unchanged(frame));
        }
    }
    @Test public void recheckingReplacesExpiredMediaAddresses()throws Exception{
        int[] calls={0};
        SportsExtra.ReplayLookup lookup=new SportsExtra.ReplayLookup(Collections.singletonList(
            new LiveSource.Stream("回放","https://example.org/old.mp4","video/mp4",null)),()->{
                calls[0]++;
                return Collections.singletonList(new LiveSource.Stream("回放",
                    "https://example.org/fresh"+calls[0]+".mp4","video/mp4",null));
            });
        assertTrue(lookup.load().get(0).url.contains("old"));
        assertEquals(0,calls[0]);
        assertTrue(lookup.load().get(0).url.contains("fresh1"));
        assertTrue(lookup.load().get(0).url.contains("fresh2"));
    }
    @Test public void distinguishesTimeoutFromOtherSourceFailures(){
        assertEquals("网络超时",SportsExtra.problem(new java.io.IOException(new java.net.SocketTimeoutException())));
        assertEquals("域名解析失败",SportsExtra.problem(new java.net.UnknownHostException()));
        assertEquals("请求失败",SportsExtra.problem(new java.io.IOException()));
    }
}
