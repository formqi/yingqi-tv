package local.footballroom.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class DanmakuLanesTest {
    private final DanmakuLanes lanes = new DanmakuLanes();

    @Test public void newerMessagesAndClockCorrectionsDoNotMoveAnExistingLane() {
        lanes.submit(Collections.singletonList(new KqtDanmaku.Message("1", "第一条", 1000)), 1000);
        advance(1000, 0);
        DanmakuLanes.Item first = lanes.active().get(0);
        lanes.submit(Collections.singletonList(new KqtDanmaku.Message("2", "第二条", 1200)), 1200);
        advance(1200, 200);
        assertSame(first, lanes.active().get(0));
        assertEquals(0, first.lane);
        assertEquals(1, lanes.active().get(1).lane);
        advance(1100, 300);
        assertSame(first, lanes.active().get(0));
        assertEquals(0, first.started);
    }

    @Test public void laterMessagesReuseALaneOnlyAfterLeavingEnoughSpace() {
        lanes.submit(Arrays.asList(new KqtDanmaku.Message("1", "第一条", 1000),
                new KqtDanmaku.Message("2", "第二条", 1100),
                new KqtDanmaku.Message("3", "第三条", 1200)), 1200);
        advance(1200, 0);
        assertEquals(2, lanes.active().size());
        advance(1400, 200);
        assertEquals(2, lanes.active().size());
        advance(1600, 400);
        assertEquals(3, lanes.active().size());
        assertEquals(0, lanes.active().get(2).lane);
        assertEquals(400, lanes.active().get(2).started);
    }

    private void advance(long videoTime, long motionTime) {
        lanes.advance(videoTime, motionTime, 1, 2, 40, text -> 240);
    }
}
