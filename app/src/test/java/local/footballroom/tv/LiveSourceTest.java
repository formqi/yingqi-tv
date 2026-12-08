package local.footballroom.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class LiveSourceTest {
    private static final String FIRST = "https://11254shop.top", SECOND = "https://hxty4.com";
    private static final List<String> ORIGINS = Arrays.asList(FIRST, SECOND);

    @Test public void readsEveryPageAndKeepsOneRoomPerId() throws Exception {
        List<String> requests = new ArrayList<>();
        List<LiveSource.Room> rooms = LiveSource.directory(ORIGINS, address -> {
            requests.add(address);
            if (address.equals(FIRST + "/live?pageNum=1")) return page(1, 2, "9", "10");
            if (address.equals(FIRST + "/live?pageNum=2")) return page(2, 2, "10", "11");
            if (address.equals(SECOND + "/live?pageNum=1")) return page(1, 2, "009", "12");
            if (address.equals(SECOND + "/live?pageNum=2")) return page(2, 2, "12", "13");
            throw new AssertionError(address);
        }, (origin, pages, failure) -> assertEquals(2, pages));
        assertEquals(4, requests.size());
        assertEquals(5, rooms.size());
        assertEquals(FIRST + "/live/9", rooms.get(0).url);
        assertEquals(Arrays.asList(FIRST + "/live/9", SECOND + "/live/9"), rooms.get(0).endpoints);
        assertEquals(SECOND + "/live/13", rooms.get(4).url);
    }

    @Test public void retainsGoodPagesWhenOtherOriginOrPageFails() throws Exception {
        List<LiveSource.Room> rooms = LiveSource.directory(ORIGINS, address -> {
            if (address.equals(FIRST + "/live?pageNum=1")) return page(1, 2, "9");
            if (address.equals(FIRST + "/live?pageNum=2")) return page(1, 2, "99");
            if (address.equals(SECOND + "/live?pageNum=1")) return page(1, 1, "12");
            throw new AssertionError(address);
        }, (origin, pages, failure) -> assertEquals(1, pages));
        assertEquals(2, rooms.size());
        assertEquals(SECOND + "/live/12", rooms.get(1).url);
    }

    @Test public void signalsTwoFailedOriginsInsteadOfShowingEmptyDirectory() {
        assertThrows(IOException.class, () -> LiveSource.directory(ORIGINS, address -> {
            throw new IOException("offline");
        }, (origin, pages, failure) -> assertEquals(0, pages)));
    }

    @Test public void usesAnchorNameEvenWhenRoomIsOffline() throws Exception {
        JSONObject room = new JSONObject().put("sportId",1).put("nickname","真实足球").put("status",0)
                .put("liveTitle","一场比赛");
        assertEquals("足球 · 海星体育 · 真实足球",LiveSource.favoriteLabel(room));
        assertEquals("",LiveSource.favoriteLabel(new JSONObject().put("liveTitle","没有主播名的比赛")));
    }

    private static JSONObject page(int current, int pages, String... ids) throws org.json.JSONException {
        JSONArray records = new JSONArray();
        for (String id : ids) {
            records.put(new JSONObject().put("roomId", id).put("status", 1)
                    .put("title", id).put("liveTypeName", "足球"));
        }
        return new JSONObject().put("liveAnchorList",
                new JSONObject().put("current", current).put("pages", pages).put("records", records));
    }
}
