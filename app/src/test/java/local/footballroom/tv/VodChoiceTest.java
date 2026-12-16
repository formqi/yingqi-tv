package local.footballroom.tv;

import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import static local.footballroom.tv.VodCatalog.*;

public class VodChoiceTest {
    private Film film(String year,String type,String remark) throws Exception {
        return new Film(DEFAULTS.get(0),new JSONObject().put("vod_id","a")
                .put("vod_name","春天").put("vod_year",year).put("type_name",type).put("vod_remarks",remark));
    }

    private VodChoice pick(Film film,String url,String label,int height,long latency) {
        Line route=new Line("线路");
        route.labels.add(label);
        route.urls.add(url);
        VodChoice choice=new VodChoice(film,Collections.singletonList(route),0,latency);
        choice.height=height;
        return choice;
    }

    @Test public void avoidsRemakesAndOtherMedia() throws Exception {
        Film movie=film("2025","喜剧片","");
        assertFalse(VodChoice.matches(movie,film("2018","剧情片","")));
        assertFalse(VodChoice.matches(movie,film("2025","韩剧","")));
        Film rank=VodHeat.cards(new JSONArray("[{title:'春天'}]"),"剧集").get(0);
        assertFalse(VodChoice.matches(rank,movie));
        assertTrue(VodChoice.matches(rank,film("2025","国产剧","")));
    }

    @Test public void picksQualityThenLatencyAndSkipsFailures() throws Exception {
        Film f=film("2023","剧情片","");
        VodChoice a=pick(f,"a","正片",720,90),b=pick(f,"b","HD",1080,300),c=pick(f,"c","正片",1080,200);
        List<VodChoice> found=Arrays.asList(a,b,c);
        assertSame(c,VodChoice.best(found,f,"",Collections.emptySet()));
        c.failed=true;
        assertSame(b,VodChoice.best(found,f,"",Collections.emptySet()));
        assertSame(a,VodChoice.best(found,f,"正片",Collections.singleton("b")));
    }

    @Test public void matchesOnlyCurrentEpisodeAndDoesNotCycle() throws Exception {
        Film f=film("2025","美剧","");
        VodChoice a=pick(f,"a","第 3 集",720,100),b=pick(f,"b","02",1080,30);
        assertSame(a,VodChoice.best(Arrays.asList(a,b),f,"03",Collections.emptySet()));
        assertNull(VodChoice.best(Arrays.asList(a,b),f,"03",Collections.singleton("a")));
    }

    @Test public void updateFlagSurvivesRestartAndIgnoresOlderData() throws Exception {
        VodShelf shelf=new VodShelf("[]");
        Film f=film("2025","国产剧","更新至09集");
        shelf.put(f,"第2集",45000);
        JSONObject row=shelf.entries.get(f.key());
        VodShelf.refresh(row,film("2025","国产剧","第9集"),1);
        assertFalse(row.optBoolean("updated"));
        VodShelf.refresh(row,film("2025","国产剧","更新至10集"),2);
        VodShelf.refresh(row,f,3);
        JSONObject copy=new VodShelf(shelf.json()).entries.get(f.key());
        assertEquals("更新至10集",copy.getString("vod_remarks"));
        assertTrue(copy.getBoolean("updated"));
        assertEquals(45000,copy.getLong("ms"));
    }

    @Test public void chartEndpointsRespectCategoryAndPage() throws Exception {
        for (String kind:Arrays.asList("电影","剧集","综艺","动漫","纪录")) {
            String url=java.net.URLDecoder.decode(VodHeat.chartUrl(kind,50),"UTF-8");
            assertTrue(url.contains("page_start=50"));
            assertTrue(url.contains("type="+(kind.equals("电影")||kind.equals("动漫")?"movie":"tv")));
            if (kind.equals("动漫")) assertTrue(url.contains("tag=动画"));
            if (kind.equals("纪录")) assertTrue(url.contains("tag=纪录片"));
        }
    }
}
