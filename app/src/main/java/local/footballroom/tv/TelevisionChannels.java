package local.footballroom.tv;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

final class TelevisionChannels {
    private static final int MAX_CHARS = 256 * 1024;
    private static final int MAX_CHANNELS = 150;

    static final class Channel {
        final String name, address;

        Channel(String name, String address) {
            this.name = name;
            this.address = address;
        }
    }

    static List<Channel> official() {
        String[] names = {"综合","财经","综艺","中文国际","体育","电影","国防军事","电视剧","纪录",
                "科教","戏曲","社会与法","新闻","少儿","音乐","奥林匹克","农业农村"};
        List<Channel> channels = new ArrayList<>();
        for (int i = 1; i <= names.length; i++) {
            String path = i == 9 ? "cctvjilu" : i == 14 ? "cctvchild" : "cctv" + i;
            channels.add(new Channel("CCTV-" + i + " " + names[i-1], "https://tv.cctv.com/live/" + path + "/"));
            if (i == 5) channels.add(new Channel("CCTV-5+ 体育赛事", "https://tv.cctv.com/live/cctv5plus/"));
        }
        return channels;
    }

    static List<Channel> localBroadcasters() {
        List<Channel> channels = new ArrayList<>();
        channels.add(new Channel("东方卫视及上海频道", "https://m.kankanews.com/live"));
        return channels;
    }

    static String read(InputStream input) throws IOException {
        if (input == null) throw new IOException();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            StringBuilder content = new StringBuilder();
            char[] buffer = new char[4096];
            int length;
            while ((length = reader.read(buffer)) != -1) {
                if (content.length() + length > MAX_CHARS) throw new IOException("频道列表太大。");
                content.append(buffer, 0, length);
            }
            return content.toString();
        }
    }

    static List<Channel> parse(String text) {
        LinkedHashMap<String, Channel> channels = new LinkedHashMap<>();
        String name = "";
        for (String raw : text.split("\\r\\n|\\n|\\r")) {
            String line = raw.replace("\uFEFF", "").trim();
            if (line.startsWith("#EXT-X-")) return new ArrayList<>();
            if (line.startsWith("#EXTINF:")) {
                name = channelName(line);
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                if (isMedia(line) && !channels.containsKey(line)) {
                    String title = name.isEmpty() ? "频道 " + (channels.size() + 1) : name;
                    channels.put(line, new Channel(title, line));
                    if (channels.size() >= MAX_CHANNELS) break;
                }
                name = "";
            }
        }
        return new ArrayList<>(channels.values());
    }

    private static String channelName(String line) {
        boolean quoted = false;
        for (int i = "#EXTINF:".length(); i < line.length(); i++) {
            if (line.charAt(i) == '"') quoted = !quoted;
            else if (line.charAt(i) == ',' && !quoted) return line.substring(i + 1).trim();
        }
        return "";
    }

    static boolean isMedia(String address) {
        try {
            URI uri = URI.create(address);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) return false;
            String path = uri.getPath().toLowerCase(Locale.ROOT);
            return path.endsWith(".m3u8") || path.endsWith(".flv") || path.endsWith(".mp4");
        } catch (IllegalArgumentException error) {
            return false;
        }
    }
}
