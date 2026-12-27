package local.footballroom.tv;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class SportsExtraTest {
    @Test public void badEdgesExpireAndDoNotLeak(){
        SportsHealth health=new SportsHealth();
        health.failure("https://a.test/room1",1);
        assertEquals(0,health.penalty("https://a.test/room2","",5));
        health.failure("https://a.test/room3",100);
        assertEquals(1,health.penalty("https://a.test/room2","",101));
        assertEquals(0,health.penalty("https://b.test/room2","",101));
        assertEquals(0,health.penalty("https://a.test/room2","",180101));
        assertTrue(health.penalty("https://a.test/room2","画中画",180101)>0);
    }
    @Test public void stagnantFrames(){
        SportsHealth h=new SportsHealth();
        for(int i=0;i<10;i++)assertFalse(h.unchanged(new int[]{0,0}));
        for(int i=0;i<5;i++)assertFalse(h.unchanged(new int[]{0x404040,0xeeffaa}));
        assertTrue(h.unchanged(new int[]{0x404040,0xeeffaa}));
        assertFalse(h.unchanged(new int[]{0x444444,0x111111}));
    }
    @Test public void smallMovingInset(){
        SportsHealth health=new SportsHealth();
        for(int i=0;i<=7;i++){
            int[] frame=new int[576];Arrays.fill(frame,0x505050);
            for(int y=3;y<10;y++)for(int x=4;x<15;x++)frame[y*32+x]=i%2==0?0xa0a0a0:0x404040;
            assertEquals(i==7,health.unchanged(frame));
        }
    }
    @Test public void publicReplayOnly(){
        String url="https://v.duoduocdn.com/f.mp4?a=1&b=2";
        assertEquals(Collections.singleton(url),SportsExtra.media("<a href='http://v.duoduocdn.com/f.mp4?a=1&amp;b=2'>录像</a><a href='https://v.duoduocdn.com.bad.test/evil.mp4'>x</a>"));
    }
    @Test public void nestedRecordingsAndTimeWindow()throws Exception{
        JSONObject row=new JSONObject().put("start_time",1000000).put("sdate","2026-12-26").put("type","football")
            .put("league",new JSONObject().put("name_cn","甲级")).put("home_team","蓝队").put("visit_team","红队")
            .put("luxiang_url","/zuqiu/2026/1226-match123v-luxiang.htm");
        JSONArray items=new JSONArray().put(new JSONObject().put("list",new JSONArray().put(row))).put(row);
        Map<String,SportsExtra.Recording> map=new HashMap<>();
        SportsExtra.collect(items,1000000000L+259200001L,map);assertTrue(map.isEmpty());
        SportsExtra.collect(items,1000000001L,map);assertEquals(1,map.size());
        SportsExtra.Recording r=map.values().iterator().next();
        assertTrue(r.matches("2026-12-26","甲级","红队"));
        assertFalse(r.matches("","乙级","红队"));assertFalse(r.matches("","","绿队"));
    }
    @Test public void westLiveCard(){
        String row="<li class='fixture-row is-live match--bb'><time datetime='2026-12-27T11:30:00Z'></time><div class='fixture-league'>NBL</div><a href='/matches/30058'></a><div class='team--home'><span class='team__name'>A</span></div><div class='team--away'><span class='team__name'>B</span></div></li>";
        long now=MatchGuide.chinaTime("2026-12-27 19:30:00");
        List<SportsCatalog.Event> list=SportsExtra.parse(SportsCatalog.XIXI,SportsExtra.mirrors.get(0),row,now,null);
        assertEquals(1,list.size());assertEquals("篮球",list.get(0).sport);assertEquals(now,list.get(0).kickoff);
        assertTrue(SportsExtra.parse(SportsCatalog.XIXI,SportsExtra.mirrors.get(0),row.replace("is-live","is-ns"),now,null).isEmpty());
    }
}
