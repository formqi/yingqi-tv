package local.footballroom.tv;

import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
import java.util.*;

public class PlaybackUpgradeTest {
    @Test public void themeBoundary(){
        assertFalse(TvDesign.dayAt(6));assertTrue(TvDesign.dayAt(7));
        assertTrue(TvDesign.dayAt(18));assertFalse(TvDesign.dayAt(19));
    }
    @Test public void backupPreferences()throws Exception{
        ProfileBackup original=new ProfileBackup();
        for(String key:ProfileBackup.CHAT)original.levels.put(key,1);
        original.levels.put("previewTime",2);
        original.levels.put("refreshMinutes",15);
        for(String key:ProfileBackup.SWITCHES)original.switches.put(key,key.equals("lite"));
        ProfileBackup restored=ProfileBackup.parse(original.json());
        assertEquals(original.switches,restored.switches);
        assertEquals(original.levels,restored.levels);
        JSONObject legacy=new JSONObject(original.json());
        legacy.remove("switches");legacy.remove("levels");
        assertTrue(ProfileBackup.parse(legacy.toString()).levels.isEmpty());
    }
    @Test(expected=JSONException.class) public void invalidIndex()throws Exception{
        ProfileBackup p=new ProfileBackup();
        p.levels.put("previewTime",3);
        ProfileBackup.parse(p.json());
    }
    private VodCatalog.Film film(JSONObject data){
        return new VodCatalog.Film(new VodCatalog.Source("test","https://example.org/"),data);
    }
    @Test public void releaseDateUsesPremiereBeforeSourceUpdate()throws Exception{
        VodCatalog.Film f=film(new JSONObject().put("vod_year","2026").put("vod_pubdate","2026年2月3日(中国大陆)").put("vod_time","2026-11-01"));
        assertEquals(20260203,DiscoveryRows.release(f,20261201));
        assertEquals(0,DiscoveryRows.release(f,20260101));
        assertEquals(20260203,DiscoveryRows.release(film(f.snapshot()),20261201));
        assertEquals(0,DiscoveryRows.date("2025-02-29"));
        assertEquals(20240229,DiscoveryRows.date("2024/2/29"));
        assertEquals(20240101,DiscoveryRows.date("1704067200"));
    }
    @Test public void expandedChartKeepsRankBeyondFirstFourteen()throws Exception{
        List<VodCatalog.Film> films=new ArrayList<>();
        int year=Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")).get(Calendar.YEAR)-1;
        for(int day=1;day<=18;day++)films.add(film(new JSONObject().put("vod_name","film"+day)
            .put("vod_year",year).put("vod_hits_day",day).put("vod_pubdate",year+"-01-"+day)
            .put("vod_score",day<=2?"4.0":"8.5")));
        Map<String,List<VodCatalog.Film>> rails=new LinkedHashMap<>();
        DiscoveryRows.add(rails,films);
        for(String name:new String[]{"新上线","今日热门","近期高分"}){
            List<VodCatalog.Film> full=DiscoveryRows.all(name,films);
            assertEquals(rails.get(name),full.subList(0,14));
            assertEquals(name.equals("近期高分")?16:18,full.size());
        }
        assertEquals("film18",rails.get("新上线").get(0).title);
    }
    @Test public void stationNames(){
        assertEquals("CCTV5+",StationGuide.channel("CCTV-5+ 体育赛事"));
        assertEquals("辽宁卫视",StationGuide.channel("辽宁卫视 HD"));
        assertEquals("",StationGuide.channel("私人频道"));
    }
    @Test public void scheduleBoundaries()throws Exception{
        JSONArray rows=new JSONArray("[{start:'19:00',end:'20:00',title:'新闻'},{start:'20:00',end:'00:00',title:'比赛'}]");
        assertEquals("正在播   19:00   新闻\n\n接下来   20:00   比赛",StationGuide.nowNext(rows,"19:59"));
        assertEquals("正在播   20:00   比赛",StationGuide.nowNext(rows,"20:00"));
    }
    @Test public void officialClock()throws Exception{
        JSONObject data=new JSONObject("{program:[{st:3600,et:7200,t:'新闻'},{st:7200,et:7300,t:'比赛'}]}");
        assertEquals("正在播   09:00   新闻\n\n接下来   10:00   比赛",StationGuide.official(data,7199));
        assertEquals("",StationGuide.official(data,9999));
    }
    @Test public void wrongDuration(){
        assertTrue(DiscoveryRows.mismatch(2600000,3000000));
        assertFalse(DiscoveryRows.mismatch(2600000,2610000));
        assertFalse(DiscoveryRows.mismatch(-1,2600000));
    }
    @Test public void wrongEpisode(){
        assertEquals(-1,VodShelf.match(Collections.singletonList("第2集"),"正片"));
        assertEquals(0,VodShelf.match(Collections.singletonList("第02集"),"2"));
    }
    @Test public void filterBurst(){
        DanmakuLanes lanes=new DanmakuLanes();
        lanes.filter=true;
        lanes.submit(Arrays.asList(new KqtDanmaku.Message("x","好球",1100),new KqtDanmaku.Message("y","好球",1300)),1300);
        lanes.advance(1300,0,1,2,3,s->25);
        assertEquals(1,lanes.active().size());
    }
    @Test public void autoThemeBackup()throws Exception{
        ProfileBackup p=new ProfileBackup();p.theme=5;
        assertEquals(5,ProfileBackup.parse(p.json()).theme);
    }
}
