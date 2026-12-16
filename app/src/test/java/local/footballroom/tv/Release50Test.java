package local.footballroom.tv;
import java.util.*;
import static local.footballroom.tv.VodCatalog.*;
import static org.junit.Assert.*;
import org.junit.Test;
import org.json.JSONObject;

public class Release50Test {
    private Film film(String name,String type,String year,String rating)throws Exception{
        return new Film(DEFAULTS.get(0),new JSONObject().put("vod_name",name).put("type_name",type)
            .put("vod_area","中国大陆").put("vod_year",year).put("vod_score",rating)
            .put("vod_director","导演甲").put("vod_actor_pic","https://test.example/a.jpg"));
    }
    @Test public void combinesAllFiltersAndOrdering()throws Exception{
        VodLibrary f=new VodLibrary();
        f.area="中国大陆"; f.type="剧情片"; f.year="2025"; f.minScore=7; f.order=1;
        List<Film> list=new ArrayList<>(Arrays.asList(film("甲","剧情片","2025","7.1"),film("乙","剧情片","2025","8.3"),
                film("丙","动画片","2025","9.1"),film("丁","剧情片","2024","8"),film("戊","剧情片","2025","")));
        f.apply(list);
        assertEquals(2,list.size());assertEquals("乙",list.get(0).title);
        f.area="日本";f.apply(list);assertTrue(list.isEmpty());
    }
    @Test public void snapshotPreservesCredits()throws Exception{
        Film a=film("甲","剧情片","2025","8");Film b=new Film(a.source,a.snapshot());
        assertEquals("导演甲",b.director);assertEquals("https://test.example/a.jpg",b.photos);
    }
    @Test public void replaysNeedBothSidesAndSportsEvidence()throws Exception{
        String title="皇家马德里 vs 巴塞罗那";
        assertTrue(ReplayGuide.accepts(title,film("巴萨对阵皇马 全场回放","比赛","2026","")));
        assertFalse(ReplayGuide.accepts(title,film("巴萨纪录片","纪录片","2026","")));
        assertFalse(ReplayGuide.accepts(title,film("皇马与巴萨","剧情片","2026","")));
        assertFalse(ReplayGuide.accepts("主播",film("主播回放","体育","2026","")));
    }
    @Test public void backoffIsBounded(){
        assertEquals(0,VodLibrary.retryAfter(1));assertEquals(60000,VodLibrary.retryAfter(2));
        assertEquals(3600000,VodLibrary.retryAfter(99));
    }
    @Test public void releaseTagsDoNotAcceptPaths(){
        assertEquals("1.4",AppUpdates.releaseVersion("release-1.4"));
        assertEquals("1.4.2",AppUpdates.releaseVersion("v1.4.2"));
        assertEquals("",AppUpdates.releaseVersion("v../1.4"));
        assertEquals("",AppUpdates.releaseVersion("v1.4-test"));
    }
    @Test public void burstHasFrameBudgetAndDropsStale(){
        DanmakuLanes lanes=new DanmakuLanes();
        List<KqtDanmaku.Message> burst=new ArrayList<>();
        for(int i=0;i<1000;i++)burst.add(new KqtDanmaku.Message(""+i,"消息",1000+i));
        lanes.submit(burst,2000);lanes.advance(2000,0,1,20,20,s->100);
        assertEquals(4,lanes.active().size());
        lanes.advance(2000,16,1,20,20,s->100);
        assertEquals(8,lanes.active().size());
        lanes.resetMotion();lanes.advance(10000,8000,1,20,20,s->100);
        assertTrue(lanes.active().isEmpty());
    }
}
