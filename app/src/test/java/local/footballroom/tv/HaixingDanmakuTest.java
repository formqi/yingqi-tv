package local.footballroom.tv;

import static org.junit.Assert.assertEquals;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class HaixingDanmakuTest {
    @Test public void keepsTheSendTimeAndSkipsStaleOrIncompleteMessages() throws Exception {
        long now = 1796746366271L;
        JSONArray rows = new JSONArray()
                .put(message("first", "好球\n！", now - 1800))
                .put(message("old", "历史消息", now - 120001))
                .put(message("future", "未来消息", now + 5001))
                .put(message("", "缺少标识", now))
                .put(message("empty", " ", now));
        List<KqtDanmaku.Message> result = HaixingDanmaku.parse(rows.toString(), now);
        assertEquals(1, result.size());
        assertEquals("first", result.get(0).id);
        assertEquals("好球 ！", result.get(0).text);
        assertEquals(now - 1800, result.get(0).sentAt);
    }

    private static JSONObject message(String id, String text, long sentAt) throws Exception {
        return new JSONObject().put("id", id).put("text", text).put("sentAt", sentAt);
    }
}
