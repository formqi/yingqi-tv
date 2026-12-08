package local.footballroom.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;
import org.json.JSONTokener;

final class KqtDanmaku {
    private static final String SITE = "https://www.kqt600.com";
    private static final Pattern ROOM = Pattern.compile("(https://www\\.(?:kqt600|smzb138)\\.com)/live/room/([0-9]{1,12})");

    static final class Message {
        final String id, text;
        final long sentAt;

        Message(String id, String text, long sentAt) {
            this.id = id;
            this.text = text;
            this.sentAt = sentAt;
        }
    }

    static boolean supports(String address) {
        return address != null && ROOM.matcher(address).matches();
    }

    static List<Message> recent(String address) throws Exception {
        Matcher room = ROOM.matcher(address);
        if (!room.matches()) return Collections.emptyList();
        String site = room.group(1);
        String api = SITE.equals(site) ? "https://aapi20.xbncs.com" : "https://aapinew2.smzb666.com";
        JSONObject query = new JSONObject().put("roomId", Long.parseLong(room.group(2))).put("id", 0);
        JSONObject response = SportsCatalog.object(new JSONTokener(SportsCatalog.request(
                api + "/api/chat/page", address, query.toString(),
                Collections.singletonMap("Origin", site))).nextValue());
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
