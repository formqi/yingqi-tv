package local.footballroom.tv;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class DanmakuTimelineTest {
    @Test public void programTimeFollowsTheVideoPosition() {
        DanmakuTimeline clock = new DanmakuTimeline();
        long programStart = 1796737200000L;
        assertEquals(programStart + 4400, clock.frameTime(programStart, 0, 4400, programStart + 11000));
        assertEquals(programStart + 4400, clock.frameTime(programStart, 0, 4400, programStart + 23000));
    }

    @Test public void estimateFollowsTheSlidingWindowAndExpires() {
        DanmakuTimeline clock = new DanmakuTimeline();
        long epoch = 1796737200000L;
        clock.observe(4000, epoch + 4100);
        assertEquals(DanmakuTimeline.UNKNOWN, clock.frameTime(DanmakuTimeline.UNKNOWN, 0, 1000, epoch + 4100));
        clock.observe(6000, epoch + 6100);
        assertEquals(epoch + 3100, clock.frameTime(DanmakuTimeline.UNKNOWN, 2000, 1000, epoch + 6100));
        clock.observe(7000, epoch + 9500);
        assertEquals(epoch + 4100, clock.frameTime(DanmakuTimeline.UNKNOWN, 3000, 1000, epoch + 9500));
        clock.observe(7000, epoch + 20000);
        assertEquals(DanmakuTimeline.UNKNOWN, clock.frameTime(DanmakuTimeline.UNKNOWN, 2000, 1000, epoch + 24600));
    }

    @Test public void newRoomWaitsForItsOwnVideoClock() {
        DanmakuTimeline clock = new DanmakuTimeline();
        clock.observe(7000, 1796737205000L);
        clock.observe(9000, 1796737207000L);
        clock.observe(2000, 1796737207200L);
        assertEquals(DanmakuTimeline.UNKNOWN, clock.frameTime(DanmakuTimeline.UNKNOWN, 0, 500, 1796737207300L));
    }
}
