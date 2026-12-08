package local.footballroom.tv;

import android.net.Uri;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONObject;
import org.json.JSONTokener;

import static local.footballroom.tv.SportsCatalog.*;

final class EsportsCatalog {
    static final String BILI = "B站赛事", HUYA = "虎牙";
    private static final String BILI_WEB = "https://live.bilibili.com/6";
    private static final String BILI_API = "https://api.live.bilibili.com/room/v1/Room/";
    private static final String HUYA_WEB = "https://www.huya.com/";
    private static final Pattern NON_MATCH = Pattern.compile("预告|回放|重播|录播|集锦|排位|教学|竞猜|抽签");
    private static final Pattern DUEL = Pattern.compile("(?i)\\bvs\\b|对阵|对战");

    static boolean handles(String source) {
        return source.equals(BILI) || source.equals(HUYA);
    }

    static List<Event> load(String source) throws Exception {
        if (BILI.equals(source)) return bili();
        if (HUYA.equals(source)) return huya();
        throw new IOException("未知电竞来源");
    }

    private static Event event(String source, String title, String detail, String id, Playback playback) {
        Event event = new Event(source,"电竞",title,detail,id,"","",playback);
        event.competition = Competition.name("电竞",detail,title);
        return event;
    }

    private static boolean actualMatch(String title) {
        return !title.isEmpty() && DUEL.matcher(title).find() && !NON_MATCH.matcher(title).find();
    }

    private static JSONObject biliInfo() throws Exception {
        return child(get(BILI_API + "get_info?room_id=6",BILI_WEB),"data");
    }

    private static List<Event> bili() throws Exception {
        JSONObject info = biliInfo();
        String title = str(info,"title");
        if (info.optInt("live_status") != 1 || !actualMatch(title)) return Collections.emptyList();
        return Collections.singletonList(event(BILI,title,"英雄联盟赛事","6",() -> {
            List<LiveSource.Stream> streams = new ArrayList<>();
            JSONObject fresh = biliInfo();
            if (fresh.optInt("live_status") != 1 || !title.equals(str(fresh,"title"))) return streams;
            JSONObject video = child(get(BILI_API + "playUrl?cid=6&quality=0&platform=web",BILI_WEB),"data");
            for (JSONObject line : rows(video.opt("durl"))) {
                String url = str(line,"url");
                if (under(url,"bilivideo.com")) stream(streams,"B站赛事",url,BILI_WEB);
            }
            return streams;
        }));
    }

    private static List<Event> huya() throws Exception {
        List<Event> events = new ArrayList<>();
        Exception failure = null;
        int connected = 0;
        String[][] rooms = {{"lpl","英雄联盟赛事"},{"kpl","王者荣耀赛事"},{"csgo","CS2 赛事"}};
        for (String[] room : rooms) {
            String url = HUYA_WEB + room[0];
            try {
                String html = request(url,url,null,Collections.emptyMap());
                JSONObject info = object(value(html,"TT_ROOM_DATA",'='));
                connected++;
                String title = str(info,"introduction");
                if (!huyaLive(info) || !actualMatch(title)) continue;
                events.add(event(HUYA,title,room[1],room[0],() -> {
                    List<LiveSource.Stream> streams = new ArrayList<>();
                    String latest = request(url,url,null,Collections.emptyMap());
                    JSONObject current = object(value(latest,"TT_ROOM_DATA",'='));
                    if (!huyaLive(current) || !str(info,"liveId").equals(str(current,"liveId"))
                            || !title.equals(str(current,"introduction"))) return streams;
                    List<JSONObject> lines = rows(value(latest,"\"gameStreamInfoList\"",':'));
                    for (String protocol : new String[]{"Hls","Flv"}) {
                        for (JSONObject line : lines) {
                            String base = str(line,"s"+protocol+"Url").replaceFirst("^http://","https://");
                            String name = str(line,"sStreamName");
                            String suffix = str(line,"s"+protocol+"UrlSuffix");
                            String query = str(line,"s"+protocol+"AntiCode").replace("&amp;","&");
                            if (!under(base,"huya.com") || !name.matches("[A-Za-z0-9_-]{1,180}")
                                    || !suffix.matches("m3u8|flv") || query.isEmpty()) continue;
                            stream(streams,str(line,"sCdnType"),base.replaceFirst("/$","") + "/" + name + "." + suffix + "?" + query,url);
                        }
                    }
                    return streams;
                }));
            } catch (Exception ex) { failure = ex; }
        }
        if (connected == 0 && failure != null) throw failure;
        return events;
    }

    private static boolean huyaLive(JSONObject data) {
        return "MATCH".equals(str(data,"type")) && data.optBoolean("isOn") && !data.optBoolean("isReplay")
                && data.optInt("isSecret") == 0 && data.optInt("isPayRoom") == 0 && str(data,"roomPayPassword").isEmpty();
    }

    private static Object value(String text, String marker, char separator) throws Exception {
        int at = text.indexOf(marker);
        if (at < 0) throw new IOException("网页未提供赛事数据");
        int pos = at + marker.length();
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
        if (pos >= text.length() || text.charAt(pos) != separator) throw new IOException("赛事页面格式变化");
        return new JSONTokener(text.substring(pos+1)).nextValue();
    }

    private static boolean under(String url,String domain) {
        String host = Uri.parse(url).getHost();
        return host != null && (host.equals(domain) || host.toLowerCase(Locale.ROOT).endsWith("." + domain));
    }
}
