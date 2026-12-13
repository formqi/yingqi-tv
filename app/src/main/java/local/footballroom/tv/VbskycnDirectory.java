package local.footballroom.tv;

import android.util.Base64;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

final class VbskycnDirectory {
    static String fetch(JSONObject config) throws IOException {
        try {
            String playlist = matchingPlaylist(download(config.getString("playlist")), config.getJSONArray("channels"));
            if (!TelevisionChannels.parse(playlist).isEmpty()) return playlist;
        } catch (IOException | org.json.JSONException ignored) {
            // The GitHub copy is available independently of the project's CDN.
        }
        try {
            JSONObject file = new JSONObject(download(config.getString("backup")));
            if (!"base64".equals(file.optString("encoding"))) throw new IOException("Unexpected playlist encoding");
            String raw = new String(Base64.decode(file.getString("content"), Base64.DEFAULT), StandardCharsets.UTF_8);
            return matchingPlaylist(raw, config.getJSONArray("channels"));
        } catch (org.json.JSONException | IllegalArgumentException error) {
            throw new IOException("Could not read the backup playlist", error);
        }
    }

    private static String download(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("Playlist unavailable");
            return TelevisionChannels.read(connection.getInputStream(), 512 * 1024);
        } finally {
            connection.disconnect();
        }
    }

    static String matchingPlaylist(String source, JSONArray rules) {
        StringBuilder result = new StringBuilder("#EXTM3U\n");
        String name = "";
        for (String raw : source.split("\\R")) {
            String line = raw.trim();
            if (line.startsWith("#EXTINF:")) {
                name = TelevisionChannels.channelName(line);
            } else if (!line.isEmpty() && !line.startsWith("#") && !name.isEmpty()) {
                for (String address : line.split("#")) appendMatch(result, name, address.trim(), rules);
                name = "";
            }
        }
        return result.toString();
    }

    private static void appendMatch(StringBuilder result, String name, String address, JSONArray rules) {
        if (address.startsWith("http://") && !TelevisionChannels.isCablePlaylist(address)) address = "https://" + address.substring(7);
        if (!TelevisionChannels.isMedia(address)) return;
        URI uri = URI.create(address);
        // Keep only live playlists on the broadcaster's reviewed paths. Ignore tokens and path traversal.
        if (uri.getRawQuery() != null || !uri.getRawPath().equals(uri.getPath())
                || !uri.normalize().equals(uri) || !uri.getPath().toLowerCase(Locale.ROOT).endsWith(".m3u8")) return;
        for (int i = 0; i < rules.length(); i++) {
            JSONArray rule = rules.optJSONArray(i);
            if (rule != null && name.equals(rule.optString(0)) && address.startsWith(rule.optString(2, " "))) {
                result.append("#EXTINF:-1,").append(rule.optString(1, name)).append('\n').append(address).append('\n');
                return;
            }
        }
    }
}
