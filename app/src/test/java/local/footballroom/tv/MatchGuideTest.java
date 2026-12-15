package local.footballroom.tv;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class MatchGuideTest {
    @Test public void handlesAliasesAndBothSides() {
        assertTrue(MatchGuide.follows(Arrays.asList("皇马"),"巴塞罗那 vs 皇家马德里"));
        assertTrue(MatchGuide.follows(Arrays.asList("巴萨"),"巴塞罗那 vs 马竞"));
        assertTrue(MatchGuide.follows(Arrays.asList("lakers"),"LA LAKERS vs Bulls"));
        assertFalse(MatchGuide.follows(Arrays.asList("湖人","  "),"马刺 vs 热火"));
    }

    @Test public void interpretsChinaTimesWithOrWithoutSeconds() {
        assertEquals(60000L,MatchGuide.chinaTime("1970-01-01 08:01"));
        assertEquals(61000L,MatchGuide.chinaTime("1970-01-01 08:01:01"));
        assertEquals(0,MatchGuide.chinaTime("2026-02-29 12:00:00"));
        assertEquals(0,MatchGuide.chinaTime("待定"));
    }

    @Test public void onlyScheduleUpcomingFixturesWithTwoTeams() {
        long now = System.currentTimeMillis();
        List<MatchGuide.Fixture> fixtures = new ArrayList<>();
        for (long offset : new long[]{-5000,600000,8*86400000L})
            MatchGuide.collect(fixtures,"足球","西甲","皇家马德里","巴塞罗那",now+offset);
        MatchGuide.collect(fixtures,"篮球","NBA","湖人","",now+600000);
        assertEquals(1,fixtures.size());
        assertEquals(now+300000,fixtures.get(0).start-MatchGuide.LEAD);
    }

    @Test public void boundsHistoryAndMovesRevisitedRoomToFront() {
        MatchGuide.Recent recent = new MatchGuide.Recent("invalid");
        for (int i=0;i<40;i++) recent.visit("event:"+i,"比赛"+i);
        recent = new MatchGuide.Recent(recent.visit("event:20","新标题"));
        assertEquals(30,recent.items.size());
        assertEquals("event:20",recent.items.keySet().iterator().next());
        assertEquals("新标题",recent.items.get("event:20"));
        assertFalse(recent.items.containsKey("event:9"));
        assertTrue(recent.items.containsKey("event:10"));
    }
}
