package local.footballroom.tv;

import android.net.Uri;
import androidx.media3.common.MimeTypes;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LiveSource {
    static final String DESKTOP_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    static final String HOME = "https://11254shop.top";
    static final List<String> DOMAINS = Arrays.asList(HOME, "https://hxty4.com");
    private static final int PAGE_LIMIT = 100;

    interface PageLoader {
        JSONObject load(String address) throws Exception;
    }

    interface DirectoryReport {
        void complete(String origin, int pages, Exception failure);
    }
    private static final Pattern DATA = Pattern.compile("<script\\b[^>]*\\bid=[\"']__NEXT_DATA__[\"'][^>]*>(.*?)</script>", Pattern.DOTALL);

    static final class Room {
        final String title, anchor, url, sport, cover;
        final List<String> endpoints = new ArrayList<>();

        Room(String title, String anchor, String url, String sport, String cover) {
            this.title = title;
            this.anchor = anchor;
            this.url = url;
            this.sport = sport;
            this.cover = cover;
            endpoints.add(url);
        }

        List<Stream> open() throws Exception {
            if(HaixingPortal.modern(url))return streams(url);
            Exception first=null;
            for(String endpoint:endpoints){
                try{return streams(endpoint);}
                catch(Exception error){
                    if(Thread.currentThread().isInterrupted())throw error;
                    if(first==null)first=error;
                }
            }
            if(first!=null)throw first;
            return streams(url);
        }
    }

    static final class Stream {
        final String label, url, mimeType, referer;
        final String broadcastId;
        Stream(String label, String url, String mimeType, String referer) {
            this(label,url,mimeType,referer,"");
        }
        Stream(String label, String url, String mimeType, String referer,String broadcastId) {
            this.broadcastId=broadcastId;
            this.label = label;
            this.url = url;
            this.mimeType = mimeType;
            this.referer = referer;
        }
    }

    static boolean valid(String value) {
        if (value == null || value.length() > 2048 || value.matches("(?s).*\\s.*")) return false;
        try {
            URL url = new URL(value);
            return "https".equals(url.getProtocol()) && !url.getHost().isEmpty()
                    && url.getUserInfo() == null && (isRoom(value) || mime(value) != null);
        } catch (Exception ex) {
            return false;
        }
    }

    static boolean isRoom(String value) {
        Uri uri = Uri.parse(value);
        return uri.getPath() != null && uri.getPath().matches("/live/[0-9]+/?");
    }

    static boolean isDirectoryRoom(String value) {
        if (value == null) return false;
        for (String domain : DOMAINS) {
            if (value.startsWith(domain + "/") && isRoom(value)) return true;
        }
        return false;
    }

    static String mime(String value) {
        if (TelevisionChannels.isSatellitePlaylist(value)) return MimeTypes.APPLICATION_M3U8;
        String path = Uri.parse(value).getPath();
        if (path == null) return null;
        path = path.toLowerCase(java.util.Locale.ROOT);
        if (path.endsWith(".m3u8")) return MimeTypes.APPLICATION_M3U8;
        if (path.endsWith(".flv")) return MimeTypes.VIDEO_FLV;
        if (path.endsWith(".mp4")) return MimeTypes.VIDEO_MP4;
        return null;
    }

    static List<Room> directory() throws Exception {
        return directory(DOMAINS, LiveSource::props, (origin, pages, failure) -> {
            String status = android.net.Uri.parse(origin).getHost() + ": " + pages + " pages";
            if (failure == null) android.util.Log.i("YingqiTV", "Haixing " + status);
            else android.util.Log.w("YingqiTV", "Haixing " + status + "; listing interrupted", failure);
        });
    }

    static List<Room> directory(List<String> origins, PageLoader loader, DirectoryReport report)
            throws Exception {
        Map<String, Room> rooms = new LinkedHashMap<>();
        Exception firstFailure = null;
        boolean loaded = false;
        for (String origin : origins) {
            int completed = 0;
            Exception interrupted = null;
            try {
                int lastPage = 1;
                for (int page = 1; page <= lastPage; page++) {
                    if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
                    JSONObject data = loader.load(origin + "/live?pageNum=" + page);
                    JSONObject listing = data.getJSONObject("liveAnchorList");
                    int current = listing.optInt("current", data.optInt("livePageNum", -1));
                    if (current != page) throw new IOException("海星未返回请求的第 " + page + " 页");
                    mergePage(rooms, origin, listing.getJSONArray("records"));
                    completed++;
                    loaded = true;
                    int advertisedPages = listing.getInt("pages");
                    if (advertisedPages > PAGE_LIMIT) throw new IOException("海星赛事目录页数异常");
                    lastPage = advertisedPages;
                }
            } catch (Exception failure) {
                interrupted = failure;
                if (firstFailure == null) firstFailure = failure;
            }
            report.complete(origin, completed, interrupted);
        }
        if (!loaded && firstFailure != null) throw firstFailure;
        return new ArrayList<>(rooms.values());
    }

    private static void mergePage(Map<String, Room> rooms, String origin, JSONArray records) {
        for (int i = 0; i < records.length(); i++) {
            JSONObject row = records.optJSONObject(i);
            if (row == null || row.optInt("status") != 1 || row.optInt("isHide") != 0) continue;
            String sport = row.optString("liveTypeName");
            if (!"足球".equals(sport) && !"篮球".equals(sport)) continue;
            String id = row.optString("roomId");
            if (!id.matches("[0-9]+")) continue;
            id = id.replaceFirst("^0+", "");
            if (id.isEmpty()) continue;
            String url = origin + "/live/" + id;
            Room existing = rooms.get(id);
            if (existing == null) {
                rooms.put(id, new Room(row.optString("title", sport + "直播"), row.optString("nickname"), url, sport,
                        SportsCatalog.str(row, "screenShotUrl", "liveImage", "roomImg")));
            } else if (!existing.endpoints.contains(url)) {
                existing.endpoints.add(url);
            }
        }
    }

    static String favoriteLabel(String url) throws Exception {
        if(HaixingPortal.modern(url))return HaixingPortal.label(url);
        return favoriteLabel(resolveRoom(url,LiveSource::props).data.getJSONObject("liveDetailProp"));
    }

    static String favoriteLabel(JSONObject room) {
        String nickname = SportsCatalog.str(room,"nickname","nickName","anchorName");
        if (nickname.isEmpty()) return "";
        String sport = SportsCatalog.sport(SportsCatalog.str(room,"liveTypeName","sportId","matchType"), "");
        return (sport.isEmpty() ? "" : sport + " · ") + SportsCatalog.HAIXING + " · " + nickname;
    }

    static final class RoomPage {
        final String url;
        final JSONObject data;
        RoomPage(String url,JSONObject data){this.url=url;this.data=data;}
    }
    static RoomPage resolveRoom(String url,PageLoader loader)throws Exception{
        try{
            JSONObject data=loader.load(url);
            if(data.optJSONObject("liveDetailProp")==null)throw new IOException("未读到房间资料");
            return new RoomPage(url,data);
        }catch(IOException|org.json.JSONException unavailable){
            if(Thread.currentThread().isInterrupted())throw unavailable;
            for(String origin:DOMAINS){
                if(!url.startsWith(origin+"/live/"))continue;
                String path=new URL(url).getPath();
                if(!path.matches("/live/[0-9]+/?"))throw unavailable;
                String alternate=DOMAINS.get(1-DOMAINS.indexOf(origin))+path;
                JSONObject data=loader.load(alternate);
                String id=path.substring(6).replace("/","");
                if(!id.equals(data.getJSONObject("liveDetailProp").optString("roomId")))
                    throw new IOException("备用页面房间号不一致");
                return new RoomPage(alternate,data);
            }
            throw unavailable;
        }
    }

    static List<Stream> streams(String value) throws Exception {
        List<Stream> streams = new ArrayList<>();
        if (!isRoom(value)) {
            streams.add(new Stream("直链", value, mime(value), null));
            return streams;
        }
        if(HaixingPortal.modern(value))return HaixingPortal.streams(value);
        RoomPage resolved=resolveRoom(value,LiveSource::props);
        value=resolved.url;
        JSONObject data = resolved.data;
        JSONObject room = data.getJSONObject("liveDetailProp");
        if (room.optInt("status") != 1) throw new IOException("主播未开播，可以稍后刷新。");
        if (!data.optBoolean("canPlay") || data.optBoolean("playBack")) {
            throw new IOException("当前房间没有公开可播放的直播。");
        }
        JSONObject addresses = room.optJSONObject("playAddr");
        if (addresses != null) {
            for (String quality : new String[]{"sd", "ori", "ud", "ld", "hd"}) {
                for (String format : new String[]{"hls", "m3u8", "flv"}) {
                    String key = quality + "_" + format;
                    String address = addresses.optString(key);
                    String contentType = mime(address);
                    if (!address.startsWith("https://") || contentType == null) continue;
                    boolean duplicate = false;
                    for (Stream stream : streams) {
                        if (stream.url.equals(address)) duplicate = true;
                    }
                    if (!duplicate) streams.add(new Stream(key, address, contentType, value));
                }
            }
        }
        if (streams.isEmpty()) throw new IOException("开播了，但页面没有提供可播放线路。");
        return streams;
    }

    static JSONObject props(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("User-Agent", DESKTOP_AGENT);
        connection.setRequestProperty("Accept", "text/html");
        try (InputStream input = connection.getInputStream();
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                if (bytes.size() + count > 2_000_000) throw new IOException("直播页面太大。");
                bytes.write(buffer, 0, count);
            }
            Matcher matcher = DATA.matcher(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            if (!matcher.find()) throw new IOException("没有读到海星直播数据。");
            return new JSONObject(matcher.group(1)).getJSONObject("props").getJSONObject("pageProps");
        } finally {
            connection.disconnect();
        }
    }
}
