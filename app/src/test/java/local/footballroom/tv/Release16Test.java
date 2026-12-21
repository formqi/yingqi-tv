package local.footballroom.tv;

import java.util.*;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class Release16Test {
    @Test public void noFirstFrameAndFrozenVideo(){
        for(int frames:new int[]{0,90}){
            StreamHealth h=new StreamHealth();
            for(int i=0;i<3;i++)assertFalse(h.frozen(true,frames,frames));
            assertTrue(h.frozen(true,frames,frames));
        }
    }
    @Test public void pauseAndProgressResetDetection(){
        StreamHealth h=new StreamHealth();
        for(int i=0;i<40;i++)assertFalse(h.frozen(i%4!=0,0,0));
        for(int i=0;i<40;i++)assertFalse(h.frozen(true,i,i-1));
    }
    @Test public void wordsAreLiteralAndBounded(){
        List<String> w=StreamHealth.words("广告，ABC abc [x]、广告");
        assertEquals(3,w.size());
        assertFalse(StreamHealth.hidden("x",w));
        assertTrue(StreamHealth.hidden("xxAbc",w));
        assertTrue(StreamHealth.hidden("这里有广告",w));
    }
    @Test public void estimatedDelayRejectsClockSkew(){
        assertEquals(7822L,StreamHealth.delay(17822,10000));
        assertEquals(-1,StreamHealth.delay(10000,10100));
        assertEquals(-1,StreamHealth.delay(140000,1));
    }
    @Test public void explicitEsportsOverridesMixedChannel(){
        assertEquals("电竞",SportsCatalog.sport("2","电竞 欧联 Glitch Agency vs Natus Vincere"));
        assertEquals("篮球",SportsCatalog.sport("2","欧联"));
    }
    @Test public void phaseAndClock(){
        assertEquals("还有2分钟",StreamHealth.time(61000,0,"未开始"));
        assertEquals("中场",StreamHealth.time(61000,70000,"中场"));
        assertEquals("",StreamHealth.time(0,90000,""));
        assertEquals("已开赛5分",StreamHealth.time(100,300100,""));
    }
    @Test public void historyBackup()throws Exception{
        ProfileBackup p=new ProfileBackup();
        p.history.put("tv:1","频道");p.history.put("event:海星体育:9","比赛");
        p.words="过滤";p.safe=false;
        ProfileBackup q=ProfileBackup.parse(p.json());
        assertEquals(p.history,q.history);
        assertEquals(p.words,q.words);
        assertFalse(q.safe);
    }
    @Test public void estimateOnlyWithEpisodeNumbers()throws Exception{
        JSONObject row=new JSONObject().put("label","第03集");
        assertEquals(3,VodShelf.remaining(row,"更新至6集"));
        assertEquals(-1,VodShelf.remaining(row,"全2集"));
        assertEquals(-1,VodShelf.remaining(row,"高清"));
    }
    @Test public void separateProviders(){
        Map<String,List<SportsCatalog.Event>> list=new LinkedHashMap<>();
        for(String provider:new String[]{"A","B"}){
            SportsCatalog.Event e=SportsCatalog.event(provider,"足球","","西甲","巴萨","皇马","1",Collections::emptyList);
            MatchListing.append(list,Collections.singletonList(e),"全部",Competition.ALL,"巴塞罗那 vs 皇家马德里",provider);
        }
        assertEquals(2,list.size());
    }
}
