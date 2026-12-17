package local.footballroom.tv;
import java.util.*;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
import static local.footballroom.tv.VodCatalog.*;

public class VodShelfTest {
    private Film film(int site,int year,String type) throws Exception {
        return new Film(DEFAULTS.get(site),new JSONObject().put("vod_id",site+1)
            .put("vod_name","一部电影").put("vod_year",year).put("type_name",type)
            .put("vod_content","<p>简介</p>"));
    }
    @Test public void groupsByTitleYearAndMedium() throws Exception {
        Film a=film(0,2015,"科幻片");
        assertEquals(a.key(),film(1,2015,"动作片").key());
        assertNotEquals(a.key(),film(0,2016,"科幻片").key());
        assertNotEquals(a.key(),film(0,2015,"国产剧").key());
        assertEquals("简介",a.summary);
        assertEquals("综艺",category("大陆综艺"));
        assertEquals("纪录",category("纪录片"));
        assertEquals("短剧",category("短剧"));
    }
    @Test public void restoreLatestAndRespectDisabled() throws Exception {
        VodShelf shelf=new VodShelf("[]");
        shelf.put(film(0,2015,"喜剧片"),"HD",110);
        shelf.put(film(1,2015,"剧情片"),"正片",240);
        VodShelf copy=new VodShelf(shelf.json());
        assertEquals(1,copy.entries.size());
        assertEquals(240,copy.entries.values().iterator().next().getLong("ms"));
        assertEquals(1,copy.available(DEFAULTS).size());
        assertTrue(copy.available(Collections.singletonList(DEFAULTS.get(0))).isEmpty());
    }
    @Test public void checkpointsPreserveOlderEpisodesAndLegacyProgress() throws Exception {
        Film show=film(0,2026,"国产剧");
        VodShelf shelf=new VodShelf("[]");
        shelf.put(show,"第1集",300);
        shelf.entries.get(show.key()).put("duration",1000);
        shelf.checkpoint(show,"第2集",900,1000,true);
        shelf.checkpoint(show,"第3集",175,500,false);
        VodShelf copy=new VodShelf(shelf.json());
        assertEquals(30,copy.watched(show,"第1集"));
        assertEquals(100,copy.watched(show,"第2集"));
        assertEquals(35,copy.watched(show,"第3集"));
        assertEquals(0,copy.watched(show,"第4集"));
        assertEquals(175,copy.entries.get(show.key()).getLong("ms"));
    }

    @Test public void episodesMatchAcrossProviders() {
        assertEquals(1,VodShelf.match(Arrays.asList("01","02","04"),"第2集"));
        assertEquals(-1,VodShelf.match(Arrays.asList("第1集","第3集"),"02"));
        assertEquals(0,VodShelf.match(Collections.singletonList("HD"),"正片"));
    }

    @Test public void heatUsesRankNotScoreAndLeavesUnmatchedStable() throws Exception {
        VodHeat heat=new VodHeat();
        heat.update(false,new org.json.JSONArray("[{title:'首位',rate:'6'},{title:'次位',rate:'9'}]"));
        heat.update(true,new org.json.JSONArray("[{title:'剧集'}]"));
        List<Film> items=new ArrayList<>();
        for (String title:Arrays.asList("甲","次位","乙","剧集","首位"))
            items.add(new Film(DEFAULTS.get(0),new JSONObject().put("vod_name",title)
                    .put("type_name",title.equals("剧集")?"国产剧":"剧情片")));
        heat.sort(items);
        List<String> names=new ArrayList<>();
        for (Film f:items) names.add(f.title);
        assertEquals(Arrays.asList("首位","剧集","次位","甲","乙"),names);
    }

    @Test public void movieTabFollowsChartWithoutAnyProviderResults() throws Exception {
        List<Film> chart=VodHeat.movieCards(new org.json.JSONArray(
                "[{id:1,title:'榜首',rate:'5.1',cover:'https://test.example/a.jpg'},{id:2,title:'第二',rate:'9.6'}]"));
        assertEquals(2,chart.size());
        assertEquals("榜首",chart.get(0).title);
        assertEquals("5.1",chart.get(0).score);
        assertEquals("https://test.example/a.jpg",chart.get(0).poster);
        assertSame(VodHeat.CHART,chart.get(1).source);
        assertTrue(VodHeat.matchesChartTitle("泥 面人（国语）","泥面人"));
        assertFalse(VodHeat.matchesChartTitle("第三起凶案","泥面人"));
    }
}