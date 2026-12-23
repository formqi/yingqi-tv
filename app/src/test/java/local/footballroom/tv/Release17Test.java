package local.footballroom.tv;
import java.util.*;
import org.json.JSONArray;
import org.junit.Test;
import static org.junit.Assert.*;

public class Release17Test {
    private final List<Integer> group=Arrays.asList(2,7,42);
    @Test public void rapidKeysOnlyTuneLastChannel(){
        ChannelDial d=new ChannelDial();
        assertEquals(42,d.step(group,2,-1));
        assertEquals(7,d.step(group,2,-1));
        assertEquals(7,d.take());
        assertFalse(d.pending());
        assertEquals(-1,d.step(Collections.emptyList(),2,1));
        assertEquals(2,d.step(group,88,1));
        d.clear();
        assertEquals(-1,d.take());
    }
    @Test public void numbersUseVisibleCategory(){
        ChannelDial d=new ChannelDial();
        d.digit(group,0);
        d.digit(group,3);
        assertEquals(42,d.take());
        d.digit(group,9);
        assertEquals(-1,d.take());
    }
    @Test public void scheduleProgressCrossesMidnight()throws Exception{
        JSONArray rows=new JSONArray("[{start:'23:30',end:'00:30',title:'比赛'}]");
        assertTrue(StationGuide.timeline(rows,"23:45").contains("25%"));
        assertEquals("",StationGuide.progress("",1,2,1));
        assertEquals("正在播",StationGuide.progress("正在播",2,2,2));
    }
    @Test public void fastFailingRouteDoesNotBeatStableRoute(){
        assertTrue(RouteProbes.weightedSpeed(2000,-3)<RouteProbes.weightedSpeed(1000,0));
        assertEquals(0,RouteProbes.weightedSpeed(0,3));
    }
}
