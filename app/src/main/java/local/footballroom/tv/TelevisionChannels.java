package local.footballroom.tv;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TelevisionChannels {
    static final String CCTV_ORIGIN = "http://ottrrs.hl.chinamobile.com/";
    private static final String PUBLIC_PLAYLIST = "https://iptv-org.github.io/iptv/countries/cn.m3u";
    private static final int MAX_CHARS = 256 * 1024;
    private static final int MAX_CHANNELS = 150;
    private static final Pattern CCTV_NAME = Pattern.compile("^cctv[ -]?(\\d{1,2})(?!\\d)\\s*(\\+?)");

    static final class Channel {
        final String name, address;
        final String catalogId;
        String logo="";

        Channel(String name, String address) {
            this(name, address, "");
        }

        Channel(String name, String address, String catalogId) {
            this.name = name;
            this.address = address;
            this.catalogId = catalogId;
        }
    }

    static final class Station {
        final String key, name;
        String logo="";
        final LinkedHashSet<String> addresses = new LinkedHashSet<>();

        Station(String key, String name) {
            this.key = key;
            this.name = name;
        }
    }

    static List<Station> groupStations(List<Channel> channels) {
        LinkedHashMap<String, Station> stations = new LinkedHashMap<>();
        LinkedHashSet<String> addresses = new LinkedHashSet<>();
        for (Channel channel : channels) {
            if (!addresses.add(channel.address)) continue;
            String name = Normalizer.normalize(channel.name, Normalizer.Form.NFKC)
                    .trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
            Matcher cctv = CCTV_NAME.matcher(name);
            String key = cctv.find() ? "cctv-" + Integer.parseInt(cctv.group(1)) + cctv.group(2)
                    : name.replaceFirst(" \\((?:\\d{3,4}p|[48]k)\\)$", "");
            if ("cctv-4".equals(key)) {
                if (name.contains("欧洲") || name.contains("europe")) key += "-europe";
                if (name.contains("美洲") || name.contains("america")) key += "-america";
            }
            Station station = stations.get(key);
            if (station == null) {
                station = new Station(key, channel.name);
                stations.put(key, station);
            }
            if(station.logo.isEmpty())station.logo=channel.logo;
            station.addresses.add(channel.address);
        }
        return new ArrayList<>(stations.values());
    }

    static boolean isCablePlaylist(String address) {
        return address != null && address.matches("http://120\\.76\\.248\\.139/live/bfgd/[0-9]{10}\\.m3u8");
    }

    static boolean isCableSegment(URL url) {
        return "httplive.slave.bfgd.com.cn".equalsIgnoreCase(url.getHost())
                && url.getPort() == 14311 && "/playurl".equals(url.getPath()) && url.getUserInfo() == null;
    }

    static List<Channel> cctv() {
        String[][] channels = {
                {"CCTV-1 综合","3221226016"},
                {"CCTV-2 财经","3221226540"},
                {"CCTV-3 综艺","3221226021"},
                {"CCTV-4 中文国际","3221226428"},
                {"CCTV-5 体育","3221226019"},
                {"CCTV-5+ 体育赛事","3221225603"},
                {"CCTV-6 电影","3221226010"},
                {"CCTV-7 国防军事","3221225733"},
                {"CCTV-8 电视剧","3221226008"},
                {"CCTV-9 纪录","3221225734"},
                {"CCTV-10 科教","3221225730"},
                {"CCTV-12 社会与法","3221225731"},
                {"CCTV-13 新闻","3221226537"},
                {"CCTV-14 少儿","3221225732"},
                {"CCTV-15 音乐","3221225601"},
                {"CCTV-16 奥林匹克","3221226100"},
                {"CCTV-17 农业农村","3221225765"}
        };
        List<Channel> result = new ArrayList<>();
        for (String[] channel : channels) {
            for (String group : new String[]{"224", "8"}) {
                result.add(new Channel(channel[0], CCTV_ORIGIN + "PLTV/88888888/" + group
                        + "/" + channel[1] + "/index.m3u8"));
            }
        }
        return result;
    }

    static List<Channel> carrierSatellites(){
        List<Channel> result=new ArrayList<>();
        String[][] entries={
            {"东南卫视","3221226341"},
            {"东方卫视","3221225735"},
            {"东方卫视","3221226345"},
            {"北京卫视","3221225728"},
            {"北京卫视","3221226450"},
            {"吉林卫视","3221226397"},
            {"四川卫视","3221226338"},
            {"天津卫视","3221225740"},
            {"天津卫视","3221226459"},
            {"安徽卫视","3221226391"},
            {"山东卫视","3221226456"},
            {"广东卫视","3221226248"},
            {"江苏卫视","3221225613"},
            {"江苏卫视","3221226310"},
            {"江西卫视","3221226344"},
            {"河北卫视","3221226406"},
            {"河南卫视","3221226480"},
            {"浙江卫视","3221225612"},
            {"浙江卫视","3221226339"},
            {"海南卫视","3221226465"},
            {"深圳卫视","3221226313"},
            {"湖北卫视","3221225627"},
            {"湖北卫视","3221226477"},
            {"湖南卫视","3221225610"},
            {"湖南卫视","3221226307"},
            {"贵州卫视","3221226474"},
            {"重庆卫视","3221226409"}
        };
        for(String[] row:entries)result.add(new Channel(row[0],CCTV_ORIGIN+"PLTV/88888888/224/"+row[1]+"/index.m3u8"));
        return result;
    }

    static String read(InputStream input) throws IOException {
        return read(input, MAX_CHARS);
    }

    static String read(InputStream input, int maxChars) throws IOException {
        if (input == null) throw new IOException();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            StringBuilder content = new StringBuilder();
            char[] buffer = new char[4096];
            int length;
            while ((length = reader.read(buffer)) != -1) {
                if (content.length() + length > maxChars) throw new IOException("频道列表太大。");
                content.append(buffer, 0, length);
            }
            return content.toString();
        }
    }

    static List<Channel> parse(String text) {
        return parse(text, false);
    }

    static List<Channel> parsePublic(String text) {
        return parse(text, true);
    }

    static String fetchPublicPlaylist() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(PUBLIC_PLAYLIST).openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("频道列表不可用");
            return read(connection.getInputStream());
        } finally {
            connection.disconnect();
        }
    }

    private static boolean isBroadcasterStream(String address) {
        URI uri = URI.create(address);
        if (uri.getPort() != -1 && uri.getPort() != 443) return false;
        if (!uri.getPath().toLowerCase(Locale.ROOT).endsWith(".m3u8")) return false;
        // Skip expiring signed URLs in the public list.
        if (uri.getRawQuery() != null) return false;
        switch (uri.getHost().toLowerCase(Locale.ROOT)) {
            case "event.pull.hebtv.com":
            case "stream.hrbtv.net":
            case "liveplus.lzr.com.cn":
            case "liveplay.ycrmt.cn":
            case "stream2.jlntv.cn":
            case "live.vtibet.cn":
            case "srs.iybtv.cn":
            case "ali-m-l.cztv.com":
                return true;
            default:
                return false;
        }
    }

    private static String publicName(String name) {
        switch (name) {
            case "Harbin Movie Channel": return "哈尔滨影视";
            case "Hebei TV (2160p)": return "河北卫视";
            case "Lanzhou Comprehensive News Channel": return "兰州新闻综合";
            case "Lanzhou Culture & Tourism Channel": return "兰州文旅";
            case "Yichang Sanxia General Channel": return "宜昌三峡综合";
            case "Yichang Sanxia Travel & Life Channel": return "宜昌三峡旅游生活";
            case "Baicheng TV [Geo-blocked]": return "白城电视台";
            case "Xizang TV Tibetan": return "西藏藏语卫视";
            case "Yanbian Cinese Comprehensive Channel [Not 24/7]": return "延边汉语综合";
            case "Zhejiang International Channel": return "浙江国际";
            default: return name;
        }
    }

    private static List<Channel> parse(String text, boolean publicPlaylist) {
        LinkedHashMap<String, Channel> channels = new LinkedHashMap<>();
        String name = "";
        String catalogId = "",logo="";
        for (String raw : text.split("\\r\\n|\\n|\\r")) {
            String line = raw.replace("\uFEFF", "").trim();
            if (line.startsWith("#EXT-X-")) return new ArrayList<>();
            if (line.startsWith("#EXTINF:")) {
                name = channelName(line);
                catalogId = catalogId(line);
                logo=ChannelFeeds.attr(line,"tvg-logo");
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                if (isMedia(line) && (!publicPlaylist || isBroadcasterStream(line)) && !channels.containsKey(line)) {
                    String title = name.isEmpty() ? "频道 " + (channels.size() + 1) : name;
                    channels.put(line, new Channel(publicPlaylist ? publicName(title) : title, line, catalogId));
                    if(ChannelFeeds.https(logo))channels.get(line).logo=logo;
                    if (channels.size() >= MAX_CHANNELS) break;
                }
                name = "";
                catalogId = "";logo="";
            }
        }
        return new ArrayList<>(channels.values());
    }

    static String catalogId(String line) {
        String attribute = "tvg-id=\"";
        int start = line.indexOf(attribute);
        if (start < 0) return "";
        start += attribute.length();
        int end = line.indexOf('"', start);
        return end < 0 ? "" : line.substring(start, end);
    }

    static String channelName(String line) {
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
            if (isCablePlaylist(address)) return true;
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) return false;
            String path = uri.getPath().toLowerCase(Locale.ROOT);
            return path.endsWith(".m3u8") || path.endsWith(".flv") || path.endsWith(".mp4")
                    || isSatellitePlaylist(address);
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    static boolean isSatellitePlaylist(String address) {
        return address != null && address.matches("https://live\\.yormb\\.cn/\\?id=[a-z0-9]{2,12}");
    }
}
