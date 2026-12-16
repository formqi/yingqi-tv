package local.footballroom.tv;

import java.util.*;
import java.io.*;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import static local.footballroom.tv.VodCatalog.*;

public class GuideUpgradeTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    @Test public void scheduleUsesSevenDayWindowAndOrdersKickoffs() {
        long now=5000000L,week=7L*86400000;
        List<MatchGuide.Fixture> games=new ArrayList<>();
        for (long delay:new long[]{week,0,-1,week+1,60000})
            games.add(new MatchGuide.Fixture("足球","西甲","皇家马德里","巴塞罗那",now+delay));
        List<MatchGuide.Fixture> selected=MatchGuide.schedule(games,"全部",false,Collections.emptyList(),now);
        assertEquals(2,selected.size());
        assertEquals(now+60000,selected.get(0).start);
        assertEquals(now+week,selected.get(1).start);
    }

    @Test public void scheduleFiltersByFollowedAndSport() {
        List<MatchGuide.Fixture> games=Arrays.asList(
            new MatchGuide.Fixture("足球","西甲","皇家马德里","巴塞罗那",1000),
            new MatchGuide.Fixture("篮球","CBA","辽宁","北京",2000));
        assertEquals(1,MatchGuide.schedule(games,"全部",true,Collections.singleton("皇马"),100).size());
        assertTrue(MatchGuide.schedule(games,"篮球",true,Collections.singleton("皇马"),100).isEmpty());
        assertTrue(MatchGuide.schedule(games,"全部",true,Collections.emptyList(),100).isEmpty());
        assertEquals(1,MatchGuide.schedule(games,"篮球",false,Collections.emptyList(),100).size());
    }

    @Test public void disabledSubscriptionsDoNotCount() throws Exception {
        VodShelf shelf=new VodShelf("[]");
        Film film=new Film(DEFAULTS.get(0),new JSONObject().put("vod_name","样片").put("type_name","国产剧"));
        shelf.put(film,"",0);
        shelf.entries.get(film.key()).put("updated",true);
        assertEquals(0,shelf.updateCount(Collections.singletonList(DEFAULTS.get(1))));
        assertEquals(1,shelf.updateCount(DEFAULTS));
        shelf.entries.get(film.key()).remove("updated");
        assertEquals(0,shelf.updateCount(DEFAULTS));
    }

    @Test public void progressIsBoundedAndSupportsOldRecords() throws Exception {
        assertEquals(0,VodShelf.progress(null));
        JSONObject record=new JSONObject().put("ms",3000);
        assertEquals(0,VodShelf.progress(record));
        assertEquals(25,VodShelf.progress(record.put("duration",12000)));
        assertEquals(100,VodShelf.progress(record.put("duration",100)));
        assertEquals(0,VodShelf.progress(record.put("ms",-1)));
    }

    @Test public void cacheClearLeavesOtherFilesAlone() throws Exception {
        File dir=temp.newFolder("vod-posters");
        File keep=new File(dir,"other.dat");
        assertTrue(keep.createNewFile());
        File poster=new File(dir,"test.jpg");
        try (FileOutputStream stream=new FileOutputStream(poster)) { stream.write(new byte[128]); }
        assertEquals(128,VodPosters.storage(temp.getRoot(),false));
        assertEquals(0,VodPosters.storage(temp.getRoot(),true));
        assertFalse(poster.exists());
        assertTrue(keep.exists());
    }
}
