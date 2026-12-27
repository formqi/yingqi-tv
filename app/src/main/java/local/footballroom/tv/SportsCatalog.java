package local.footballroom.tv;

import android.net.Uri;
import android.util.Base64;
import androidx.media3.common.MimeTypes;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SportsCatalog {
    static final String ALL = "全部来源";
    static final String HAIXING = "海星体育";
    static final String COFFEE = "咖啡", DAMI = "大米";
    static final String KQT = "看球通", SOMI = "So米", LIVE178 = "178直播";
    static final String BALL74 = "74体育/球吧", BALL88 = "88看球", RAIN = "雨燕/7Live", JR = "JRKAN";
    static final String TIANTIAN = "天天看球";
    static final String XIXI="西西直播",ZBB="直播吧",KAN="看球吧";
    static final String[] SOURCES = {
            HAIXING, LIVE178, KQT, BALL74, DAMI, COFFEE, SOMI, BALL88, RAIN, JR, TIANTIAN,
            EsportsCatalog.BILI, EsportsCatalog.HUYA, XIXI, ZBB, KAN
    };
    private static final String COFFEE_ORIGIN = "https://kafeizhibo.cc";
    private static final String RAIN_API = "https://json.ncctrials.com", RAIN_ORIGIN = "https://857zb2.com";
    private static final String BALL74_ORIGIN = "https://www.qiuba002.vip";
    private static final Pattern PUBLIC_MEDIA = Pattern.compile(
            "(?i)https://[^\\s\"'<>]+?\\.(?:m3u8|flv|mp4)(?:\\?[^\\s\"'<>]*)?");
    private static final Pattern EXCLUDED = Pattern.compile("回放|录播|重播|集锦|竞猜|跟单|投注|棋牌|电竞");

    interface Playback { List<LiveSource.Stream> load() throws Exception; }

    static final class Event {
        final String source, sport, title, detail, id, group;
        final String favoriteUrl;
        final Playback playback;
        long kickoff;
        String phase="",anchor="";
        String cover = "", homeScore = "", awayScore = "", competition;

        String homeBadge="",awayBadge="",leagueBadge="";
        void badges(JSONObject row,String base){
            leagueBadge=badge(row,base,"league","competition");
            homeBadge=badge(row,base,"home","host");
            awayBadge=badge(row,base,"away","guest");
        }
        private String badge(JSONObject row,String base,String side,String alias){
            String url=str(row,side+"_team_logo",side+"_logo",side+"Logo",alias+"Logo",alias+"TeamLogo",alias+"_logo");
            if(url.isEmpty())url=str(child(row,side+"_team"),"logo","logo_url","icon");
            if(base.isEmpty())return url.startsWith("https://")?url:url.startsWith("//")?"https:"+url:"";
            return absolute(base,url);
        }
        void timing(JSONObject row,long start){
            badges(row,"");
            kickoff=start;
            phase=str(row,"match_status_name","status_name","match_time_str","period_name");
            if(phase.length()>24)phase="";
        }

        Event presentation(String image, String home, String away) {
            cover = image;
            if (home.matches("[0-9]{1,3}") && away.matches("[0-9]{1,3}")) {
                homeScore = home;
                awayScore = away;
            }
            return this;
        }

        Event(String source, String sport, String title, String detail, String id, String group,
              String favoriteUrl, Playback playback) {
            this.source = source;
            this.sport = sport;
            this.title = title;
            this.detail = detail;
            this.id = id;
            this.group = group;
            this.favoriteUrl = favoriteUrl;
            this.playback = playback;
            competition = Competition.name(sport, "", title);
        }

        static Event room(LiveSource.Room room) {
            return new Event(HAIXING, room.sport, room.title, room.anchor, HaixingPortal.canonical(room.url), "",
                    HaixingPortal.canonical(room.url), room::open).presentation(room.cover, "", "");
        }
    }

    static List<Event> load(String source) throws Exception {
        return load(source, null);
    }

    static List<Event> load(String source,List<MatchGuide.Fixture> schedule) throws Exception {
        if (EsportsCatalog.handles(source)) return EsportsCatalog.load(source);
        switch (source) {
            case HAIXING:
                List<Event> rooms = new ArrayList<>();
                for (LiveSource.Room room : LiveSource.directory()) rooms.add(Event.room(room));
                return rooms;
            case XIXI: case ZBB: case KAN: return SportsExtra.load(source,schedule);
            case COFFEE: return coffee(schedule);
            case DAMI: return dami(schedule);
            case BALL74: return ball74();
            case BALL88: return ball88();
            case LIVE178: return live178(schedule,null);
            case RAIN: return rain();
            case KQT: return partner(KQT, "https://www.kqt600.com", "https://aapi20.xbncs.com");
            case SOMI: return partner(SOMI, "https://www.smzb138.com", "https://aapinew2.smzb666.com");
            case JR: return jrkan();
            case TIANTIAN: return SportsRooms.daily();
            default: throw new IOException("未知来源");
        }
    }

    static String sport(String value, String title) {
        String key = value.toLowerCase(Locale.ROOT).trim();
        if(key.matches("电竞|esports?") || title.matches("(?i).*(电竞|英雄联盟|无畏契约|DOTA ?2|CS2|王者荣耀).*"))return "电竞";
        if (key.matches("1|soccer|football|足球|zuqiu")) return "足球";
        if (key.matches("2|basketball|篮球|lanqiu|nba")) return "篮球";
        String t = title.toLowerCase(Locale.ROOT);
        if (t.matches(".*(nba|cba|ncaa|nbl|篮球|男篮|女篮|篮联|篮甲|篮超).*")) return "篮球";
        if (t.matches(".*(足球|英超|西甲|意甲|德甲|法甲|中超|欧冠|欧联|欧青|世界杯|足总杯|亚冠|国足|女足|英冠).*")) return "足球";
        return "";
    }

    static Event event(String source, String type, String title, String league, String home, String away,
                       String id, Playback playback) {
        String teams = home.isEmpty() || away.isEmpty() ? "" : home + " vs " + away;
        String label = teams.isEmpty() ? title : teams;
        String sport = sport(type, league + " " + label);
        if (sport.isEmpty() || label.trim().isEmpty() || id.isEmpty() || EXCLUDED.matcher(label).find()) return null;
        String group = teams.isEmpty() ? "" : sport + "/" + canonical(home) + "/" + canonical(away);
        Event event = new Event(source, sport, label, league, id, group, "", playback);
        event.competition = Competition.name(sport, league, title);
        return event;
    }

    private static String canonical(String team) {
        return team.toLowerCase(Locale.ROOT).replaceAll("[\\p{Punct}\\s]+", "");
    }

    static void put(Map<String, Event> events, Event event, String cover, String home, String away) {
        if (event != null) put(events,event.presentation(cover,home,away));
    }

    static void put(Map<String, Event> events, Event event) {
        if (event != null && !events.containsKey(event.id)) events.put(event.id, event);
    }

    static List<JSONObject> rows(Object data) {
        if (data instanceof JSONObject) {
            JSONObject item = (JSONObject) data;
            for (String k : new String[]{"items", "list", "records", "sources", "data"}) {
                if (item.optJSONArray(k) != null) return rows(item.optJSONArray(k));
            }
        }
        List<JSONObject> result = new ArrayList<>();
        if (data instanceof JSONArray) {
            JSONArray array = (JSONArray) data;
            for (int i=0; i<array.length(); i++) {
                if (array.optJSONObject(i) != null) result.add(array.optJSONObject(i));
            }
        }
        return result;
    }

    static String str(JSONObject value, String... fields) {
        if (value != null) for (String field : fields) {
            Object item = value.opt(field);
            if (item instanceof String || item instanceof Number) {
                String text = item.toString().trim();
                if (!text.isEmpty()) return text;
            }
        }
        return "";
    }

    static JSONObject child(JSONObject value, String key) {
        JSONObject result = value == null ? null : value.optJSONObject(key);
        return result == null ? new JSONObject() : result;
    }

    static Object json(String address, String origin) throws Exception {
        String body = request(address, origin, null, Collections.emptyMap()).trim();
        if (!body.startsWith("{") && !body.startsWith("[")) {
            Matcher data = Pattern.compile("^[A-Za-z_$][\\w$]*\\s*\\((.*)\\)\\s*;?$", Pattern.DOTALL).matcher(body);
            if (!data.matches()) throw new IOException("来源没有返回赛事数据");
            body = data.group(1);
        }
        return new JSONTokener(body).nextValue();
    }

    static JSONObject get(String address, String origin) throws Exception {
        return object(json(address, origin));
    }

    static JSONObject object(Object value) throws IOException {
        if (!(value instanceof JSONObject)) throw new IOException("来源数据格式变化");
        JSONObject result = (JSONObject) value;
        if (result.has("code") && result.optInt("code") != 0 && result.optInt("code") != 200
                || result.has("success") && !result.optBoolean("success")) throw new IOException("来源接口不可用");
        return result;
    }

    static String request(String address, String origin, String body, Map<String,String> headers) throws Exception {
        URL target = new URL(address);
        if (!"https".equals(target.getProtocol()) || target.getUserInfo() != null) throw new IOException("来源地址无效");
        HttpURLConnection connection = (HttpURLConnection) target.openConnection();
        connection.setConnectTimeout(5500);
        connection.setReadTimeout(5500);
        connection.setRequestProperty("User-Agent", LiveSource.DESKTOP_AGENT);
        connection.setRequestProperty("Referer", origin);
        for (Map.Entry<String,String> header : headers.entrySet()) {
            connection.setRequestProperty(header.getKey(), header.getValue());
        }
        if (body != null) {
            connection.setRequestMethod("POST");
            if (!headers.containsKey("Content-Type")) connection.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) { output.write(bytes); }
        }
        try (InputStream input = connection.getInputStream();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] bytes = new byte[8192];
            int count;
            while ((count = input.read(bytes)) != -1) {
                if (output.size() + count > 4_200_000) throw new IOException("来源响应太大");
                output.write(bytes, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    static String absolute(String base, String address) {
        if (address.isEmpty()) return "";
        try {
            URL url = new URL(new URL(base), address);
            return "https".equals(url.getProtocol()) && url.getUserInfo() == null ? url.toString() : "";
        } catch (Exception error) { return ""; }
    }

    static boolean safeRoom(JSONObject room) {
        return room.optInt("isForceLogin") == 0 && room.optInt("ticket") == 0 && room.optInt("price") == 0
                && room.optInt("animation") == 0 && room.optInt("isvideo") == 0
                && room.optInt("reply_video") == 0 && room.optInt("room_type") == 0
                && str(room, "password").isEmpty();
    }

    static void stream(List<LiveSource.Stream> output, String name, String address, String referer) {
        if (!address.startsWith("https://") || address.matches("(?s).*\\s.*")) return;
        Uri uri = Uri.parse(address);
        String path = uri.getPath();
        if (uri.getHost() == null || uri.getUserInfo() != null || path == null) return;
        String lowercase = path.toLowerCase(Locale.ROOT);
        String type = lowercase.endsWith(".m3u8") ? MimeTypes.APPLICATION_M3U8
                : lowercase.endsWith(".flv") ? MimeTypes.VIDEO_FLV
                : lowercase.endsWith(".mp4") ? MimeTypes.VIDEO_MP4 : "";
        if (type.isEmpty()) return;
        for (LiveSource.Stream existing : output) if (existing.url.equals(address)) return;
        output.add(new LiveSource.Stream(name.isEmpty() ? "线路 " + (output.size() + 1) : name, address, type, referer));
    }

    private static List<Event> coffee(List<MatchGuide.Fixture> schedule) throws Exception {
        JSONObject feed = get(COFFEE_ORIGIN + "/api/v1/archor?type=all", COFFEE_ORIGIN);
        Map<String,Event> result = new LinkedHashMap<>();
        for (JSONObject row : rows(feed.opt("data"))) {
            String room = str(row, "room_id");
            if (room.isEmpty()) {
                List<JSONObject> anchors = rows(row.opt("archors"));
                if (!anchors.isEmpty()) room = str(anchors.get(0), "room_id");
            }
            if (room.isEmpty()) continue;
            JSONObject match = child(row, "match_info");
            String type = str(row, "type");
            MatchGuide.collect(schedule,sport(type.isEmpty()?str(match,"type"):type,str(row,"league_name")),
                    str(row,"league_name"),str(row,"home_team"),str(row,"away_team"),match.optLong("start_time_int")*1000L);
            String roomId = room;
            put(result, event(COFFEE, type.isEmpty() ? str(match, "type") : type, str(row, "title"),
                    str(row,"league_name"), str(row, "home_team"), str(row, "away_team"), room, () -> {
                JSONObject detail = child(get(COFFEE_ORIGIN + "/api/v1/room/" + Uri.encode(roomId), COFFEE_ORIGIN), "data");
                List<LiveSource.Stream> streams = new ArrayList<>();
                if (safeRoom(detail)) for (JSONObject signal : rows(detail.opt("signals"))) {
                    if (safeRoom(signal)) stream(streams, str(signal,"name","title"), absolute(COFFEE_ORIGIN, str(signal,"stream_url","url")), COFFEE_ORIGIN);
                }
                return streams;
            }), absolute(COFFEE_ORIGIN, str(row,"screenshot","cover_image")), str(row,"home_score"), str(row,"away_score"));
            Event item=result.get(room);
            if(item!=null){
                item.timing(match,match.optLong("start_time_int")*1000L);
                item.anchor=str(row,"nickname","nick_name","anchor_name");
                for(JSONObject a:rows(row.opt("archors")))if(roomId.equals(str(a,"room_id")))
                    item.anchor=str(a,"nickname","nick_name","anchor_name","name");
            }
        }
        return new ArrayList<>(result.values());
    }

    private static final String[] DAMI_SITES={"https://damizhibo.com","https://www.damizhibo.com","https://oneball.live"};
    private static List<Event> dami(List<MatchGuide.Fixture> schedule) throws Exception {
        Exception failure = null;
        for (String site : DAMI_SITES) {
            try {
                Object feed = json(site + "/list.json", site);
                if (!(feed instanceof JSONArray)) throw new IOException("赛事目录格式变化");
                List<MatchGuide.Fixture> local=new ArrayList<>();
                Map<String,String> types = new LinkedHashMap<>();
                try{for (Element card : Jsoup.parse(request(site + "/?lang=zh-CN", site, null, Collections.emptyMap()))
                        .select(".match-card[data-match-id]")) {
                    types.put(card.attr("data-match-id"), card.attr("data-match-type"));
                }}catch(Exception ignored){ /* JSON still identifies many leagues. */ }
                Map<String,Event> result = new LinkedHashMap<>();
                for (JSONObject row : rows(feed)) {
                    String id = str(row,"nami_id");
                    String kind = str(row,"match_type","sport","type");
                    String leagueName = str(row,"league","league_name","competition");
                    MatchGuide.collect(local,sport(kind.isEmpty() && types.containsKey(id) ? types.get(id) : kind,leagueName),
                            leagueName,str(row,"home_team"),str(row,"away_team"),MatchGuide.chinaTime(str(row,"match_time")));
                    if (rows(row.opt("signals")).isEmpty() || !recentlyStarted(str(row,"match_time"))) continue;
                    String type = str(row, "match_type","sport","type");
                    put(result, event(DAMI, type.isEmpty() ? (types.containsKey(id) ? types.get(id) : "") : type, str(row,"title"),
                            str(row,"league","league_name","competition"), str(row,"home_team"), str(row,"away_team"), id, () -> {
                        List<LiveSource.Stream> streams = new ArrayList<>();
                        List<String> hosts=new ArrayList<>(java.util.Arrays.asList(DAMI_SITES));
                        hosts.remove(site);hosts.add(0,site);
                        for(String host:hosts){
                            try{
                                for(JSONObject fresh:rows(json(host+"/list.json",host))){
                                    if(!id.equals(str(fresh,"nami_id"))||!str(row,"home_team").equals(str(fresh,"home_team"))
                                            ||!str(row,"away_team").equals(str(fresh,"away_team")))continue;
                                    for(JSONObject signal:rows(fresh.opt("signals")))if(safeRoom(signal))
                                        stream(streams,str(signal,"label"),str(signal,"url"),host+"/live/"+id+".html");
                                }
                                if(!streams.isEmpty())break;
                            }catch(Exception ignored){}
                        }
                        return streams;
                    }));
                    Event item=result.get(id);
                    if(item!=null)item.timing(row,MatchGuide.chinaTime(str(row,"match_time")));
                }
                if(result.isEmpty()&&!site.equals(DAMI_SITES[DAMI_SITES.length-1]))continue;
                if(schedule!=null)schedule.addAll(local);
                return new ArrayList<>(result.values());
            } catch (Exception ex) { failure = ex; }
        }
        throw failure;
    }

    private static List<Event> partner(String source, String site, String api) throws Exception {
        String query = "&channelId=3&platform=1";
        JSONObject root = child(get(api + "/api/room/hotAppRoom?size=100" + query, site), "data");
        Map<String,Event> result = new LinkedHashMap<>();
        for (JSONObject row : rows(root.opt("list"))) {
            String id = str(row, "roomId");
            if (row.optInt("state") != 1 || !safeRoom(row)) continue;
            put(result, event(source, str(row,"matchType"), str(row,"title"), str(row,"leagueName","navName"),
                    "", "", id, () -> {
                JSONObject detail = child(get(api + "/api/room/detail?roomId=" + Uri.encode(id) + query, site),"data");
                List<LiveSource.Stream> streams = new ArrayList<>();
                if (detail.optInt("state") == 1 && safeRoom(detail)) {
                    stream(streams, str(detail,"nickName"), str(detail,"pullUrl"), site + "/live/room/" + id);
                }
                return streams;
            }), absolute(site, str(row,"cover")), "", "");
            Event item=result.get(id);
            if(item!=null)item.anchor=str(row,"nickName","anchorName","nickname");
        }
        return new ArrayList<>(result.values());
    }

    static List<Event> scoreboard(Event current)throws Exception{
        return LIVE178.equals(current.source)?live178(null,current.id):load(current.source);
    }

    private static List<Event> live178(List<MatchGuide.Fixture> schedule,String observed) throws Exception {
        Exception error = null;
        for (String site : new String[]{"https://olympics.178vj2.com","https://supercopa.178zj9.com"}) {
            try {
                JSONObject root = child(get(site + "/api/v2/index", site),"data");
                Map<String,Event> events = new LinkedHashMap<>();
                for (String sport : new String[]{"football","basketball"}) {
                    for (JSONObject row : rows(root.opt(sport))) {
                        String id = str(row,"tournament_id");
                        String type = str(row,"type","tournament_type");
                        if (!str(row,"match_status_name","status_name").matches(".*(取消|延期|推迟|完场|结束|中断).*")) {
                            MatchGuide.collect(schedule,sport(sport,""),str(row,"league_name_zh"),str(row,"home_team_zh"),
                                    str(row,"away_team_zh"),row.optLong("start_time_int") * 1000L);
                        }
                        if(observed!=null && !observed.equals(type+"/"+id))continue;
                        if (id.isEmpty() || type.isEmpty() || row.optLong("start_time_int") > System.currentTimeMillis()/1000
                                || (observed==null && str(row,"match_status_name","status_name").matches(".*(完场|结束|已完赛|未开赛).*"))) continue;
                        put(events, event(LIVE178, sport, "", str(row,"league_name_zh"), str(row,"home_team_zh"),
                                str(row,"away_team_zh"), type + "/" + id, () -> {
                            JSONObject anchors = child(get(site + "/api/get_public_anchor?tournament_id=" + Uri.encode(id)
                                    + "&type=" + Uri.encode(type), site),"data");
                            List<JSONObject> candidates = new ArrayList<>();
                            if (anchors.optJSONObject("data") != null) candidates.add(anchors.optJSONObject("data"));
                            candidates.addAll(rows(anchors.opt("more")));
                            List<LiveSource.Stream> streams = new ArrayList<>();
                            for (JSONObject candidate : candidates.subList(0, Math.min(4,candidates.size()))) {
                                String member = str(candidate,"member_id");
                                if (member.isEmpty() || !safeRoom(candidate)) continue;
                                try {
                                    String detailPath = "/detail/" + Uri.encode(type) + "/" + Uri.encode(id) + "/" + Uri.encode(member);
                                    JSONObject data = child(object(new JSONTokener(request(site + "/api/web_match/" + Uri.encode(type)
                                            + "/detail/" + Uri.encode(id), site + detailPath,
                                            new JSONObject().put("member_id",member).toString(), Collections.emptyMap())).nextValue()),"data");
                                    JSONObject detail = child(data,"detail");
                                    if (safeRoom(detail)) stream(streams,str(candidate,"nickname","username"),str(detail,"stream","screen_url_m3u8","url"),site);
                                } catch (Exception ignored) { }
                            }
                            return streams;
                        }), absolute(site, str(row,"cover")), str(row,"home_score"), str(row,"away_score"));
                        Event item=events.get(type+"/"+id);
                        if(item!=null)item.timing(row,row.optLong("start_time_int")*1000L);
                    }
                }
                return new ArrayList<>(events.values());
            } catch (Exception ex) { error = ex; }
        }
        throw error;
    }

    private static List<Event> rain() throws Exception {
        JSONObject root = child(get(RAIN_API + "/match_recommend.json?v=" + System.currentTimeMillis()/20_000,RAIN_ORIGIN),"data");
        Map<String,Event> events = new LinkedHashMap<>();
        for (JSONObject row : rows(root.opt("matches"))) {
            List<JSONObject> anchors = rows(row.opt("anchors"));
            if (row.optInt("status") != 1 || anchors.isEmpty()) continue;
            put(events,event(RAIN,str(row,"categoryId"),"",str(row,"subCateName"),str(row,"hostName"),
                    str(row,"guestName"),str(row,"scheduleId"), () -> {
                List<LiveSource.Stream> streams = new ArrayList<>();
                for (JSONObject anchor:anchors.subList(0,Math.min(4,anchors.size()))) {
                    String room = str(child(anchor,"anchor"),"roomNum");
                    if (room.isEmpty()) continue;
                    try {
                        JSONObject detail = child(get(RAIN_API + "/room/" + Uri.encode(room) + "/detail.json?v=" + System.currentTimeMillis()/20_000,RAIN_ORIGIN),"data");
                        if (!safeRoom(detail)) continue;
                        JSONObject media = child(detail,"stream");
                        for (String key:new String[]{"m3u8","hdM3u8"}) stream(streams,str(anchor,"nickName"),str(media,key),RAIN_ORIGIN);
                    } catch (Exception ignored) { }
                }
                return streams;
            }), absolute(RAIN_ORIGIN, str(row,"cover","screenshot","coverUrl")), str(row,"hostScore"), str(row,"guestScore"));
            Event item=events.get(str(row,"scheduleId"));
            if(item!=null){
                item.badges(row,RAIN_ORIGIN);
                if(anchors.size()==1)item.anchor=str(anchors.get(0),"nickName","nickname");
            }
        }
        return new ArrayList<>(events.values());
    }

    private static List<Event> ball74() throws Exception {
        java.util.Set<String> seen=new java.util.HashSet<>();
        Map<String,Event> events = new LinkedHashMap<>();
        for (int page=1;page<=100;page++) {
          if(Thread.currentThread().isInterrupted())throw new InterruptedException();
          List<JSONObject> batch;
          try{batch=rows(json(BALL74_ORIGIN + "/api/matches?page="+page+"&page_size=40&status=live", BALL74_ORIGIN));}
          catch(Exception error){if(events.isEmpty())throw error;break;}
          int before=seen.size();
          for (JSONObject row : batch) {
            if(!seen.add(str(row,"id")))continue;
            String id = str(row,"id");
            put(events,event(BALL74,str(child(row,"category"),"key"),str(row,"title"),str(child(row,"competition"),"name"),
                    str(child(row,"home_team"),"name"),str(child(row,"away_team"),"name"),id,() -> {
                Object options = json(BALL74_ORIGIN + "/api/matches/" + Uri.encode(id) + "/signals",BALL74_ORIGIN);
                List<LiveSource.Stream> streams = new ArrayList<>();
                for (JSONObject signal : rows(options)) {
                    if (!safeRoom(signal) || signal.optInt("enabled",1) != 1 || "iframe".equals(str(signal,"type"))) continue;
                    String key = str(signal,"source_id");
                    if (key.isEmpty()) continue;
                    try {
                        JSONObject response = object(new JSONTokener(request(BALL74_ORIGIN + "/api/play/session", BALL74_ORIGIN,
                                new JSONObject().put("source_id",key).toString(),Collections.emptyMap())).nextValue());
                        if (!safeRoom(response)) continue;
                        String url = str(response,"real_url","play_url","url");
                        String wrapped = str(response,"real_url_encrypted");
                        if (wrapped.startsWith("crawler_b64:")) url = b64(wrapped.substring("crawler_b64:".length()));
                        stream(streams,str(signal,"custom_display_name","display_name","quality"),url,BALL74_ORIGIN);
                    } catch (Exception ignored) { }
                    if (streams.size() >= 5) break;
                }
                return streams;
            }), absolute(BALL74_ORIGIN, str(row,"thumbnail","cover")), str(row,"home_score"), str(row,"away_score"));
            Event item=events.get(id);
            if(item!=null)item.badges(row,BALL74_ORIGIN);
          }
          if(batch.size()<40||seen.size()==before)break;
        }
        return new ArrayList<>(events.values());
    }

    static String b64(String value) {
        return new String(Base64.decode(value,Base64.DEFAULT),StandardCharsets.UTF_8);
    }

    private static List<Event> ball88() throws Exception {
        Exception error = null;
        for (String site : new String[]{"https://www.88kanqiu.la","https://www.88kanqiu.tw","https://www.88zhibo.me"}) {
            try {
                Element page = Jsoup.parse(request(site + "/",site,null,Collections.emptyMap()));
                if (page.select("li.list-group-item").isEmpty()) throw new IOException("赛事页面格式变化");
                Map<String,Event> events = new LinkedHashMap<>();
                for (Element row : page.select("li.list-group-item")) {
                    Element link = row.selectFirst("a[href~=/live/\\d+/play]");
                    if (link == null || !link.text().contains("直播中")) continue;
                    String href = link.attr("href");
                    String league = row.select(".game-type, .col-xs-4.text-center .center-block").text();
                    List<Element> teams = row.select(".team-name");
                    put(events,event(BALL88,"",link.text(),league,teams.size()>1?teams.get(0).text():"",
                            teams.size()>1?teams.get(1).text():"",href,() -> {
                        Object encoded = get(absolute(site,href.replace("/play","/source")),site).opt("data");
                        JSONObject data;
                        if (encoded instanceof JSONObject) data = (JSONObject) encoded;
                        else {
                            String block = String.valueOf(encoded);
                            int start = block.indexOf("eyJ");
                            if (start < 0) throw new IOException("来源数据格式变化");
                            data = new JSONObject(b64(block.substring(start)));
                        }
                        List<LiveSource.Stream> streams = new ArrayList<>();
                        for (JSONObject line : rows(data.opt("links"))) {
                            if (line.optInt("shareLock") != 0 || !safeRoom(line)) continue;
                            publicPage(streams,str(line,"name"),absolute(site,str(line,"url")),site);
                        }
                        return streams;
                    }));
                }
                return new ArrayList<>(events.values());
            } catch (Exception ex) { error = ex; }
        }
        throw error;
    }

    private static void publicPage(List<LiveSource.Stream> streams, String title, String address, String ref) throws Exception {
        if (address.isEmpty()) return;
        int before = streams.size();
        stream(streams,title,address,ref);
        if (streams.size() > before) return;
        Uri uri = Uri.parse(address);
        for (String key : new String[]{"url","src","play","stream"}) {
            String nested = uri.getQueryParameter(key);
            if (nested != null) stream(streams,title,nested,ref);
        }
        if (streams.size() > before) return;
        String html = request(address,ref,null,Collections.emptyMap()).replace("\\/","/");
        for (Element link : Jsoup.parse(html,address).select("video[src], source[src], a[data-play]")) {
            stream(streams,title,absolute(address,link.hasAttr("src")?link.attr("src"):link.attr("data-play")),address);
        }
        Matcher match = PUBLIC_MEDIA.matcher(html);
        while (match.find() && streams.size() < 8) stream(streams,title,match.group(),address);
    }

    private static List<Event> jrkan() throws Exception {
        String site = "https://www.jrkan.com";
        String html = request(site + "/",site,null,Collections.emptyMap());
        Map<String,String> hosts = new LinkedHashMap<>();
        Matcher definitions = Pattern.compile("(line[123])\\s*:\\s*atob\\(\"([^\"]+)\"\\)").matcher(html);
        while (definitions.find()) hosts.put(definitions.group(1),b64(definitions.group(2)));
        Element script = Jsoup.parse(html,site).selectFirst("script[src*=/index.js]");
        String asset = script == null ? "https://im-imgs-bucket.oss-accelerate.aliyuncs.com/index.js?t_5" : script.absUrl("src");
        String javascript = request(asset,site,null,Collections.emptyMap());
        Matcher references = Pattern.compile("'\\s*\\+\\s*getPlayUrl\\(\"(line[123])\",\\s*\"(\\d+)\"\\)\\s*\\+\\s*'").matcher(javascript);
        StringBuffer markup = new StringBuffer();
        while(references.find()) {
            String host = (hosts.containsKey(references.group(1)) ? hosts.get(references.group(1)) : "");
            String url = host.isEmpty() ? "" : host.replaceFirst("^http://","https://") + "/play/steam" + references.group(2) + ".html";
            references.appendReplacement(markup,Matcher.quoteReplacement(url));
        }
        references.appendTail(markup);
        StringBuilder body = new StringBuilder();
        Matcher writes = Pattern.compile("document\\.write\\('((?:\\\\.|[^'\\\\])*)'\\);",Pattern.DOTALL).matcher(markup);
        while (writes.find()) body.append(writes.group(1).replace("\\'","'").replace("\\/","/"));
        Map<String,Event> events = new LinkedHashMap<>();
        for (Element row : Jsoup.parse(body.toString(),site).select("ul.item[data-lid]")) {
            String[] id = row.attr("data-lid").split(",");
            List<Element> links = row.select(".lab_channel a[href]");
            if(links.isEmpty() || !jrRecentlyStarted(row.select(".lab_time").text())) continue;
            put(events,event(JR,id.length>1?id[1]:"","",row.select(".lab_events .name").text(),
                    row.select(".lab_team_home .name").text(),row.select(".lab_team_away .name").text(),id[0],() -> {
                List<LiveSource.Stream> streams = new ArrayList<>();
                for (Element link:links.subList(0,Math.min(4,links.size()))) {
                    try {
                        String page = absolute(site,link.attr("href"));
                        if (!page.isEmpty()) publicPage(streams,link.text(),page,site);
                    } catch(Exception ignored) { }
                }
                return streams;
            }));
        }
        return new ArrayList<>(events.values());
    }

    private static boolean jrRecentlyStarted(String time) {
        int year = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Shanghai")).get(java.util.Calendar.YEAR);
        return recentlyStarted(year + "-" + time.trim());
    }

    private static boolean recentlyStarted(String time) {
        java.util.TimeZone zone = java.util.TimeZone.getTimeZone("Asia/Shanghai");
        java.text.SimpleDateFormat parser = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.CHINA);
        parser.setTimeZone(zone);
        try {
            long elapsed = System.currentTimeMillis() - parser.parse(time.trim()).getTime();
            return elapsed >= 0 && elapsed < 5 * 3_600_000L;
        } catch (Exception ex) { return false; }
    }
}
