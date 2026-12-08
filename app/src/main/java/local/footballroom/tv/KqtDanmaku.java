package local.footballroom.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;
import org.json.JSONTokener;

final class KqtDanmaku {
    private static final String SITE = "https://www.kqt600.com";
    private static final String CHAT_PAGE = "https://aapi20.xbncs.com/api/chat/page";

    static final class Message {
        final String id, text;
        final long sentAt;

        Message(String id, String text, long sentAt) {
            this.id = id;
            this.text = text;
            this.sentAt = sentAt;
        }
    }

    static List<Message> recent(String room) throws Exception {
        if (!room.matches("[0-9]{1,12}")) return Collections.emptyList();
        JSONObject query = new JSONObject().put("roomId", Long.parseLong(room)).put("id", 0);
        JSONObject response = SportsCatalog.object(new JSONTokener(SportsCatalog.request(
                CHAT_PAGE, SITE + "/live/room/" + room, query.toString(),
                Collections.singletonMap("Origin", SITE))).nextValue());
        return messages(SportsCatalog.child(response,"data"), System.currentTimeMillis());
    }

    static List<Message> messages(JSONObject page, long now) {
        List<Message> result = new ArrayList<>();
        for (JSONObject row : SportsCatalog.rows(page.opt("list"))) {
            if (!"M01".equals(row.optString("msgType"))) continue;
            String id = row.optString("id");
            String text = row.optString("content").replaceAll("[\\p{Cc}\\p{Cf}]+", " ").trim();
            long sentAt = row.optLong("sendTime", 0);
            if (id.isEmpty() || text.isEmpty() || sentAt < now - 120000 || sentAt > now + 5000) continue;
            int visibleCharacters = text.codePointCount(0, text.length());
            if (visibleCharacters > 72) text = text.substring(0, text.offsetByCodePoints(0, 72)) + "…";
            result.add(new Message(id, text, sentAt));
        }
        return result;
    }
}
