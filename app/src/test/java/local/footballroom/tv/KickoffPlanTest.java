package local.footballroom.tv;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class KickoffPlanTest {
    private final long now = 1000000;
    private MatchGuide.Fixture game(long minutes) {
        return new MatchGuide.Fixture("足球","西甲","皇马","巴塞罗那",now+minutes*60000);
    }

    @Test public void notifyOnceAndScheduleNextEvenIfUnsorted() {
        List<MatchGuide.Fixture> list = Arrays.asList(game(24),game(5),game(-1),game(5),game(10));
        Set<String> keep = new HashSet<>();
        List<String> received = new ArrayList<>();
        long next = MatchGuide.plan(list,now,Collections.emptySet(),keep,f -> received.add(f.key));
        assertEquals(now+300000,next);
        assertEquals(Collections.singletonList(game(5).key),received);
        Set<String> again = new HashSet<>();
        MatchGuide.plan(list,now+1000,keep,again,f -> received.add(f.key));
        assertEquals(1,received.size());
        assertEquals(keep,again);
    }

    @Test public void failedNotificationCanRetryButNeverAfterKickoff() {
        List<MatchGuide.Fixture> list = Collections.singletonList(game(2));
        Set<String> keep = new HashSet<>();
        assertEquals(Long.MAX_VALUE,MatchGuide.plan(list,now,Collections.emptySet(),keep,f -> false));
        assertTrue(keep.isEmpty());
        MatchGuide.plan(list,now+1000,Collections.emptySet(),keep,f -> true);
        assertEquals(1,keep.size());
        Set<String> expired = new HashSet<>();
        MatchGuide.plan(list,now+120000,keep,expired,f -> true);
        assertTrue(expired.isEmpty());
    }
}
