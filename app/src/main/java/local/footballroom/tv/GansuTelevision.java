package local.footballroom.tv;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class GansuTelevision {
    private static final String CATALOG =
            "https://app-api.gstv.com.cn/gs/liveRoomConfig/getTvBroadcastLiveList";
    private static final String[] TITLES = {"甘肃卫视", "文化影视", "移动电视", "少儿频道", "科教频道", "公共应急"};
    private static final String[] NAMES = {"甘肃卫视", "甘肃文化影视", "甘肃移动电视", "甘肃少儿", "甘肃科教", "甘肃公共应急"};

    static String fetch() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(CATALOG).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Origin", "https://www.gstv.com.cn");
        connection.setRequestProperty("Referer", "https://www.gstv.com.cn/");
        try {
            try (OutputStream request = connection.getOutputStream()) {
                request.write("{\"type\":1}".getBytes(StandardCharsets.UTF_8));
            }
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("Gansu catalog unavailable");
            return playlist(TelevisionChannels.read(connection.getInputStream()));
        } catch (JSONException error) {
            throw new IOException("Invalid Gansu catalog", error);
        } finally {
            connection.disconnect();
        }
    }

    static String playlist(String json) throws JSONException {
        JSONObject response = new JSONObject(json);
        StringBuilder result = new StringBuilder("#EXTM3U\n");
        JSONArray rows = response.optJSONArray("data");
        if (!"200".equals(response.optString("code")) || rows == null) return result.toString();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null || row.optInt("type") != 1 || row.optInt("shelfStatus") != 1) continue;
            int index = row.optInt("id") - 1;
            if (index < 0 || index >= NAMES.length || !TITLES[index].equals(row.optString("liveTitle"))) continue;
            String url = row.optString("liveUrl");
            if (url.matches("https://live\\.gstv\\.com\\.cn/live/[a-zA-Z0-9_-]+\\.m3u8")) {
                result.append("#EXTINF:-1,").append(NAMES[index]).append('\n').append(url).append('\n');
            }
        }
        return result.toString();
    }
}
