package local.footballroom.tv;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class IptvShowcase {
    private static final String INDEX = "https://iptv-org.github.io/iptv/index.m3u";

    static String fetch(List<TelevisionChannels.Channel> seeds) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(INDEX).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("国际频道列表不可用");
            return matchingPlaylist(TelevisionChannels.read(connection.getInputStream(), 6 * 1024 * 1024), seeds);
        } finally {
            connection.disconnect();
        }
    }

    static String matchingPlaylist(String index, List<TelevisionChannels.Channel> seeds) {
        Map<String, Map<String, String>> approved = new LinkedHashMap<>();
        for (TelevisionChannels.Channel seed : seeds) {
            if (seed.catalogId.isEmpty()) continue;
            String host = URI.create(seed.address).getAuthority();
            Map<String, String> publishers = approved.get(seed.catalogId);
            if (publishers == null) {
                publishers = new LinkedHashMap<>();
                approved.put(seed.catalogId, publishers);
            }
            publishers.put(host, seed.name);
        }
        StringBuilder result = new StringBuilder("#EXTM3U\n");
        String id = "";
        for (String raw : index.split("\\n")) {
            String line = raw.trim();
            if (line.startsWith("#EXTINF:")) {
                id = TelevisionChannels.catalogId(line);
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                Map<String, String> publishers = approved.get(id);
                if (publishers != null && TelevisionChannels.isMedia(line)) {
                    String name = publishers.get(URI.create(line).getAuthority());
                    if (name != null) result.append("#EXTINF:-1,").append(name).append('\n').append(line).append('\n');
                }
                id = "";
            }
        }
        return result.toString();
    }
}
