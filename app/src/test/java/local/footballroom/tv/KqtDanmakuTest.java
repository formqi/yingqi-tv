package local.footballroom.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class KqtDanmakuTest {
    @Test public void supportsOnlyKnownLookBallAndSomiRoomAddresses() {
        assertTrue(KqtDanmaku.supports("https://www.kqt600.com/live/room/917"));
        assertTrue(KqtDanmaku.supports("https://www.smzb138.com/live/room/917"));
        assertFalse(KqtDanmaku.supports("https://www.smzb138.com.example/live/room/917"));
    }
    @Test public void acceptsOnlyRecentViewerComments() throws Exception {
        long now = 1796737200000L;
        JSONArray list = new JSONArray()
                .put(new JSONObject().put("id", "8").put("msgType", "M01").put("content", "好球").put("sendTime", now - 900))
                .put(new JSONObject().put("id", "9").put("msgType", "L01").put("content", "进入直播间").put("sendTime", now))
                .put(new JSONObject().put("id", "10").put("msgType", "M01").put("content", "老消息").put("sendTime", now - 120001));
        java.util.List<KqtDanmaku.Message> result = KqtDanmaku.messages(new JSONObject().put("list", list), now);
        assertEquals(1, result.size());
        assertEquals("好球", result.get(0).text);
        assertEquals(now - 900, result.get(0).sentAt);
    }
}
