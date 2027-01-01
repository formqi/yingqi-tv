package local.footballroom.tv;

import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;

/** Old room numbers and the redesigned site's anchor UIDs are different namespaces. */
final class HaixingPortal {
    static final String ENTRY="https://hx.live";
    static final String LEGACY="https://hxty4.com";
    static final String FALLBACK="https://sban.top";
    static final class UnsupportedStream extends IOException {
        UnsupportedStream(){super("当前房间仅提供 WebRTC，暂不支持原生播放。请换个直播间。");}
    }
    private static final String API="https://api.xzss.tv/api/";
    private static volatile String site=FALLBACK;
    private static volatile long checked;
    private static final Set<String> known=Collections.synchronizedSet(new LinkedHashSet<>());
    static {known.add(ENTRY);known.add(FALLBACK);known.add("https://m.xiaozhen9.tv");}
    static String canonical(String value){
        if(value==null||!value.startsWith("https://"))return value;
        try{
            URI u=new URI(value);
            if(u.getHost()==null||u.getUserInfo()!=null||u.getPort()!=-1||!u.getRawPath().matches("/live/[0-9]{1,15}/?"))return value;
            String host="https://"+u.getHost().toLowerCase(Locale.ROOT).replaceFirst("^www\\.","");
            String id=u.getPath().substring(6).replace("/","").replaceFirst("^0+(?!$)","");
            if(host.equals(LEGACY)||host.equals(LiveSource.HOME))return LEGACY+"/live/"+id;
            if(known.contains(host)||known.contains("https://"+u.getHost()))return ENTRY+"/live/"+id;
        }catch(Exception ignored){}
        return value;
    }
    static boolean modern(String url){return url!=null&&canonical(url).matches("https://hx\\.live/live/[0-9]{1,15}");}
    static boolean room(String url){return url!=null&&canonical(url).matches("https://(?:hx\\.live|hxty4\\.com)/live/[0-9]{1,15}");}
    static String id(String url){String key=canonical(url);return key.substring(key.lastIndexOf('/')+1);}
    static String origin(String value)throws Exception{
        URI uri=new URI(value);
        String host=uri.getHost();
        if(!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||uri.getPort()!=-1||host==null||
                !host.matches("(?i)[a-z0-9.-]+\\.[a-z]{2,24}")||host.endsWith(".local")||host.endsWith(".internal"))
            throw new IOException("无效入口");
        return "https://"+host.toLowerCase(Locale.ROOT);
    }
    private static HttpURLConnection open(String address)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(4500);c.setReadTimeout(6500);
        c.setRequestProperty("User-Agent",LiveSource.DESKTOP_AGENT);
        return c;
    }
    static synchronized String discover(boolean force){
        long now=android.os.SystemClock.elapsedRealtime();
        if(!force&&checked!=0&&now-checked<600000L)return site;
        String url=ENTRY+"/live";
        try{
            for(int i=0;i<4;i++){
                String base=origin(url);
                for(InetAddress addr:InetAddress.getAllByName(new URI(base).getHost()))
                    if(addr.isAnyLocalAddress()||addr.isLoopbackAddress()||addr.isLinkLocalAddress()||
                            addr.isSiteLocalAddress()||addr.isMulticastAddress()||(addr.getAddress()[0]&0xfe)==0xfc)
                        throw new IOException();
                HttpURLConnection c=open(url);
                try{
                    int status=c.getResponseCode();
                    if(status>=300&&status<400){
                        String next=c.getHeaderField("Location");
                        if(next==null)break;
                        url=new URI(url).resolve(next).toString();
                        continue;
                    }
                    if(status!=200)break;
                    String html=VodCatalog.read(c.getInputStream());
                    if(!html.contains("海星体育")||(!html.contains("/brand/haixing/")&&!html.contains("__NEXT_DATA__")))break;
                    known.add(base);
                    site=base;checked=now;
                    android.util.Log.i("YingqiTV","海星入口 "+base);
                    return base;
                }finally{c.disconnect();}
            }
        }catch(Exception ignored){}
        checked=now-540000L;
        return site;
    }
    private static JSONObject data(String path)throws Exception{
        return response(path).getJSONObject("data");
    }
    static JSONArray messages(String anchor,String broadcast)throws Exception{
        if(!anchor.matches("[1-9][0-9]{0,14}")||!broadcast.matches("[1-9][0-9]{0,18}"))
            throw new IOException("直播间标识无效");
        return response("live_barrage/liveMsgList?anchor_id="+anchor+"&live_id="+broadcast).getJSONArray("data");
    }
    private static JSONObject response(String path)throws Exception{
        HttpURLConnection c=open(API+path);
        try{
            c.setRequestProperty("Referer",site+"/");
            if(c.getResponseCode()!=200)throw new IOException("海星接口不可用");
            JSONObject json=new JSONObject(VodCatalog.read(c.getInputStream()));
            if(json.optInt("code",-1)!=0)throw new IOException("未返回公开数据");
            return json;
        }finally{c.disconnect();}
    }
    static List<LiveSource.Room> rooms()throws Exception{
        return pages(page->data("live_streaming/getLiveList?playback_platform=2&page="+page));
    }
    interface Fetch {JSONObject page(int page)throws Exception;}
    static List<LiveSource.Room> pages(Fetch fetch)throws Exception{
        Map<String,LiveSource.Room> out=new LinkedHashMap<>();
        int end=1;
        for(int page=1;page<=end;page++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            try{
                JSONObject data=fetch.page(page);
                if(data.getInt("current_page")!=page)throw new IOException("分页错位");
                end=Math.min(100,data.getInt("last_page"));
                JSONArray rows=data.getJSONArray("data");
                if(rows.length()==0)break;
                for(int i=0;i<rows.length();i++){
                    JSONObject row=rows.getJSONObject(i);
                    String id=row.optString("uid"),sport=sport(row);
                    if(!id.matches("[1-9][0-9]{0,14}")||!live(row)||sport.isEmpty()||out.containsKey(id))continue;
                    if(onlyRtc(row)&&standard(row).isEmpty())continue;
                    String title=SportsCatalog.str(row,"title","match_name");
                    if(title.isEmpty()||title.matches(".*(回放|录播|重播|投注|竞猜|集锦).*"))continue;
                    String cover=SportsCatalog.str(row,"thumb","avatar");
                    out.put(id,new LiveSource.Room(title,row.optString("user_nickname"),ENTRY+"/live/"+id,sport,
                        cover.startsWith("https://")?cover:""));
                }
            }catch(Exception e){if(out.isEmpty())throw e;break;}
        }
        return new ArrayList<>(out.values());
    }
    static boolean live(JSONObject info){
        // Active streams can also have is_playback=1. The directory filters explicit replay titles.
        return info.optInt("islive")==1&&info.optInt("deletetime")==0;
    }
    static String sport(JSONObject info){
        String kind=info.optString("typeName");
        if(kind.equals("篮球")||kind.equals("足球")||kind.equals("电竞"))return kind;
        switch(info.optInt("type",-1)){case 0:return "足球";case 1:return "篮球";default:return "";}
    }
    private static JSONObject detail(String key)throws Exception{
        String uid=id(key);
        if(!uid.matches("[1-9][0-9]{0,14}"))throw new IOException("无效房间号");
        JSONObject response=data("Live_streaming/getRoomInfo?is_web=1&playback_platform=2&uid="+uid);
        JSONObject info=response.getJSONObject("info");
        JSONObject user=response.optJSONObject("userData");
        if(user!=null&&uid.equals(user.optString("uid")))info.put("user_nickname",user.optString("user_nickname"));
        if(info.has("uid")&&!uid.equals(info.optString("uid")))throw new IOException("房间不符");
        return info;
    }
    static String label(String key)throws Exception{
        JSONObject info=detail(key);
        String nick=info.optString("user_nickname").trim(),sport=sport(info);
        return nick.isEmpty()?"":(sport.isEmpty()?"":sport+" · ")+"海星体育 · "+nick;
    }
    // Preserve distinct regular and quick endpoints without counting aliases twice.
    static Map<String,String> offered(JSONObject info){
        Map<String,String> result=new LinkedHashMap<>();
        for(String suffix:new String[]{"","_quick"}){
            String original=info.optString("pull"+suffix+"_original");
            if(!original.isEmpty())result.putIfAbsent(original,"ori");
        }
        for(String quality:new String[]{"ori","ud","hd","sd","ld","smooth","auto"}){
            for(String suffix:new String[]{"","_quick"}){
                JSONObject group=info.optJSONObject("clarity"+suffix);
                if(group==null)continue;
                String address=group.optString(quality);
                if(!address.isEmpty())result.putIfAbsent(address,quality);
            }
        }
        for(String field:new String[]{"pull","pull_quick"}){
            String address=info.optString(field);
            if(!address.isEmpty())result.putIfAbsent(address,"海星");
        }
        return result;
    }
    // Read explicit public renditions only. Quick links may point to the same
    // adaptive path for every label, so use the ordinary fixed rendition first.
    static Map<String,String> renditions(JSONObject info,java.util.function.Predicate<String> supported){
        Map<String,String> result=new LinkedHashMap<>();
        for(String quality:new String[]{"ud","hd","sd","smooth"}){
            JSONObject group=info.optJSONObject("clarity");
            String url=group==null?"":group.optString(quality);
            if(!supported.test(url)){
                if(!quality.equals("smooth"))continue;
                JSONObject quick=info.optJSONObject("clarity_quick");
                url=quick==null?"":quick.optString(quality);
                if(!supported.test(url))continue;
            }
            result.putIfAbsent(url,quality.equals("smooth")?"ld":quality);
        }
        return result;
    }
    // Fixed renditions follow TCPlayer's standard live protocol fallback.
    // Preserve the original path and signed query byte for byte. Never synthesize ABR or 4K.
    static Map<String,String> standard(JSONObject info){
        Map<String,String> candidates=new LinkedHashMap<>();
        candidates.put(info.optString("pull_original"),"ori");
        candidates.putAll(renditions(info,HaixingPortal::fixed));
        Map<String,String> result=new LinkedHashMap<>();
        for(Map.Entry<String,String> e:candidates.entrySet()){
            String source=e.getKey();
            if(!fixed(source))continue;
            int pos=source.indexOf('?');
            String base="https"+source.substring(6,pos<0?source.length():pos);
            String query=pos<0?"":source.substring(pos);
            for(String ext:new String[]{".flv",".m3u8"})result.putIfAbsent(base+ext+query,e.getValue());
        }
        return result;
    }
    static boolean fixed(String value){
        if(value==null||value.length()>8192||!value.startsWith("webrtc://pull.xzss.tv/"))return false;
        try{
            URI u=new URI(value);
            String query=u.getRawQuery();
            return u.getRawFragment()==null&&u.getRawPath().matches("/[A-Za-z0-9_-]+/[A-Za-z0-9_.-]+")
                && !u.getRawPath().endsWith("/..")&&!u.getRawPath().endsWith("/.")
                &&(query==null||!query.toLowerCase(Locale.ROOT).contains("tabr_"));
        }catch(URISyntaxException e){return false;}
    }
    static boolean onlyRtc(JSONObject row){
        if(row.optJSONObject("clarity")==null || row.optJSONObject("clarity").length()==0)return false;
        Set<String> urls=offered(row).keySet();
        if(urls.isEmpty())return false;
        for(String address:urls)if(!address.startsWith("webrtc://"))return false;
        return true;
    }
    static List<LiveSource.Stream> streams(String key)throws Exception{
        JSONObject info=detail(key);
        if(!live(info)||!id(key).equals(info.optString("uid")))throw new IOException("主播未开播，可以稍后刷新。");
        return nativeStreams(info,site+"/live/"+id(key));
    }
    static List<LiveSource.Stream> nativeStreams(JSONObject info,String url)throws IOException{
        List<LiveSource.Stream> result=new ArrayList<>();
        String id=info.optString("id","");
        if(!id.matches("[1-9][0-9]{0,18}"))id="";
        Map<String,String> addresses=standard(info);
        offered(info).forEach(addresses::putIfAbsent);
        boolean rtc=false;
        for(String address:addresses.keySet()){
            if(address.startsWith("webrtc://"))rtc=true;
            if(!address.startsWith("https://"))continue;
            String mime;
            try{
                URI uri=new URI(address);
                if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getPath()==null)continue;
                String path=uri.getPath().toLowerCase(Locale.ROOT);
                mime=path.endsWith(".m3u8")?androidx.media3.common.MimeTypes.APPLICATION_M3U8:path.endsWith(".flv")?androidx.media3.common.MimeTypes.VIDEO_FLV:path.endsWith(".mp4")?androidx.media3.common.MimeTypes.VIDEO_MP4:null;
            }catch(URISyntaxException bad){continue;}
            if(mime!=null)result.add(new LiveSource.Stream(addresses.get(address),address,mime,url,id));
        }
        if(result.isEmpty())for(Map.Entry<String,String> entry:renditions(info,LebSource::supports).entrySet()){
            result.add(new LiveSource.Stream(entry.getValue(),entry.getKey(),androidx.media3.common.MimeTypes.VIDEO_FLV,url));
        }
        if(result.isEmpty()&&rtc)throw new UnsupportedStream();
        if(result.isEmpty())throw new IOException("当前房间没有公开可播放的直播。");
        return result;
    }
}
