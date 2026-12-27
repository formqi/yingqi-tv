package local.footballroom.tv;

import static local.footballroom.tv.SportsCatalog.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.json.*;
import java.util.*;
import java.util.regex.*;
import java.text.SimpleDateFormat;
import java.net.URLEncoder;

final class SportsExtra {
    static final String Z="https://www.zhibo8.com", K="https://www.jiuxicat.com";
    static final List<String> mirrors=Arrays.asList("https://www.xixizb.com","https://xixizb.com");
    private static volatile String last=mirrors.get(0);

    static boolean handles(String source){
        return XIXI.equals(source)||KAN.equals(source)||ZBB.equals(source);
    }
    private static final Map<String,SportsRotation> rotations=new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String,String> status=new java.util.concurrent.ConcurrentHashMap<>();
    static String status(String source){return status.getOrDefault(source,"暂无直播");}
    static void failed(Event event){
        if(event==null)return;
        SportsRotation rotation=rotations.get(event.source);
        if(rotation!=null)rotation.failed(event.id);
    }
    static String problem(Throwable error){
        for(Throwable t=error;t!=null;t=t.getCause()){
            if(t instanceof java.net.SocketTimeoutException)return "网络超时";
            if(t instanceof java.net.UnknownHostException)return "域名解析失败";
            if(t instanceof LoginRequired)return "需要登录";
            if(t instanceof java.io.InterruptedIOException)return "连接中断";
        }
        return "请求失败";
    }
    private static final class LoginRequired extends java.io.IOException {}
    static List<Event> verified(String source,List<Event> candidates){
        SportsRotation rotation=rotations.computeIfAbsent(source,k->new SportsRotation());
        Map<String,Event> items=new LinkedHashMap<>();
        for(Event item:candidates)items.put(item.id,item);
        String issue="";
        long end=System.nanoTime()+10000000000L;
        for(String id:rotation.order(new ArrayList<>(items.keySet()))){
            if(Thread.currentThread().isInterrupted()||System.nanoTime()>=end)break;
            if(rotation.valid(id,android.os.SystemClock.elapsedRealtime()))continue;
            rotation.checked(id);
            try{
                for(LiveSource.Stream signal:items.get(id).playback.load()){
                    if(Thread.currentThread().isInterrupted())break;
                    try{
                        if(LineQuality.probeNetworkSpeed(signal)>0){
                            rotation.success(id,android.os.SystemClock.elapsedRealtime());
                            break;
                        }
                    }catch(Exception error){issue=problem(error);}
                }
            }catch(Exception error){
                issue=problem(error);
                if(error instanceof LoginRequired)break;
            }
        }
        List<Event> ready=new ArrayList<>();
        for(Event item:candidates)if(rotation.valid(item.id,android.os.SystemClock.elapsedRealtime()))ready.add(item);
        status.put(source,!ready.isEmpty()?"正常":!issue.isEmpty()?issue:"仅赛程");
        return ready;
    }

    static String read(String url)throws Exception{
        return request(url,url,null,Collections.emptyMap());
    }
    static List<Event> load(String source,List<MatchGuide.Fixture> schedule)throws Exception{
        if(!source.equals(XIXI)){
            String root=source.equals(ZBB)?Z:K;
            return verified(source,parse(source,root,read(root+"/"),System.currentTimeMillis(),schedule));
        }
        List<String> sites=new ArrayList<>(mirrors);
        Collections.swap(sites,0,sites.indexOf(last));
        Exception failure=null;
        for(String site:sites)try{
            String page=read(site+"/");
            if(!page.contains("fixture-row"))continue;
            List<Event> events=parse(source,site,page,System.currentTimeMillis(),schedule);
            last=site;
            return verified(source,events);
        }catch(Exception ex){failure=ex;}
        throw new java.io.IOException("西西赛程不可用",failure);
    }
    static List<Event> parse(String source,String root,String html,long now,List<MatchGuide.Fixture> schedule){
        boolean xi=XIXI.equals(source),zb=ZBB.equals(source);
        Map<String,Event> result=new LinkedHashMap<>();
        for(Element row:Jsoup.parse(html).select(xi?"li.fixture-row":zb?"li[data-time]":"dd[data-rowdate]")){
            String kind=row.attr("data-type");
            String league=row.select(xi?".fixture-league":zb?"._league":".once-event").text();
            String home,away;
            long start;
            if(xi){
                kind=row.hasClass("match--bb")?"2":"1";
                String iso=row.select("time").attr("datetime");
                if(!iso.endsWith("Z")||row.hasClass("is-ft"))continue;
                start=MatchGuide.chinaTime(iso.substring(0,iso.length()-1).replace("T"," "))+28800000L;
                home=row.select(".team--home .team__name").text();
                away=row.select(".team--away .team__name").text();
            }else{
                start=MatchGuide.chinaTime(row.attr(zb?"data-time":"data-rowdate"));
                String[] teams=row.select(zb?"._teams":".chan-team").text().split("(?i)\\s+(?:vs|-)\\s+",2);
                if(teams.length!=2)continue;
                home=teams[0];away=teams[1];
            }
            if(!kind.matches("1|2|football|basketball")||home.isEmpty()||away.isEmpty())continue;
            if(!xi||!row.hasClass("is-live"))MatchGuide.collect(schedule,sport(kind,league),league,home,away,start);
            if((xi?!row.hasClass("is-live"):start>now)||start<now-3*3600000L)continue;
            Element a=row.selectFirst(xi?"a[href^=/matches/]":zb?"a[href^=/zhibo/]":".video-link a[href]");
            if(a==null||zb&&!a.text().matches(".*(免费直播|直播吧|免费高清|视频直播).*"))continue;
            String path=a.attr("href");
            if(!path.matches("/[a-zA-Z0-9_./-]+")||path.contains("..")||path.startsWith("//"))continue;
            String id=path.substring(path.lastIndexOf('/')+1).split("\\.")[0];
            String page=root+path;
            Event event=event(source,kind,"",league,home,away,id,()->resolve(source,page));
            if(event==null)continue;
            event.kickoff=start;
            if(xi){
                event.homeBadge=absolute(root,row.select(".team--home img").attr("src"));
                event.awayBadge=absolute(root,row.select(".team--away img").attr("src"));
            }
            put(result,event);
        }
        return new ArrayList<>(result.values());
    }

    static List<LiveSource.Stream> resolve(String source,String page)throws Exception{
        List<LiveSource.Stream> lines=new ArrayList<>();
        String html=read(page);
        Element doc=Jsoup.parse(html);
        if(source.equals(ZBB)){
            Element video=doc.selectFirst("#video-content[live-stream]");
            if(video==null||"1".equals(video.attr("is_over")))return lines;
            JSONObject response=get("https://m.zhibo8.com/pindao/getStreamLive.php?callback=cb&url="+
                URLEncoder.encode(video.attr("live-stream"),"UTF-8"),page);
            if(response.optString("msg").contains("登录"))throw new LoginRequired();
            JSONObject data=response.optJSONObject("data");
            if(data!=null&&data.optInt("is_vip",-1)==0&&data.optInt("play_type",-1)==1){
                String url=new String(android.util.Base64.decode(data.optString("url"),0),"UTF-8");
                stream(lines,"免费直播",url,page);
            }
        }else if(source.equals(XIXI)){
            Matcher match=Pattern.compile("https://www[.]rtmpcdn[.]com/live/[A-Za-z0-9_-]+[.]m3u8(?:[?][^\"\\s]+)?")
                .matcher(html.replace("\\u002F","/").replace("\\/","/"));
            while(match.find())stream(lines,"高清 "+(lines.size()+1),match.group(),page);
        }else{
            nativeVideo(doc,page,lines);
            for(Element link:doc.select(".signal-lines a[href]")){
                String route=link.attr("href");
                if(!route.matches("/live\\w*/[12]/[A-Za-z0-9]+\\.html"))continue;
                nativeVideo(Jsoup.parse(read(K+route)),K+route,lines);
                if(!lines.isEmpty())break;
            }
        }
        return lines;
    }
    private static void nativeVideo(Element doc,String page,List<LiveSource.Stream> out){
        for(Element el:doc.select("video[src],video source[src],.signal-lines a[href]")){
            String url=el.attr(el.hasAttr("src")?"src":"href");
            stream(out,"高清",absolute(page,url),page);
        }
    }
    // The first request consumes the just-probed URLs. Every subsequent attempt
    // resolves the recording page again, since its CDN URLs expire.
    static final class ReplayLookup implements Playback {
        private List<LiveSource.Stream> seed;
        private final Playback lookup;
        ReplayLookup(List<LiveSource.Stream> seed,Playback lookup){
            this.seed=new ArrayList<>(seed);this.lookup=lookup;
        }
        @Override public List<LiveSource.Stream> load()throws Exception{
            synchronized(this){
                if(seed!=null){List<LiveSource.Stream> result=seed;seed=null;return result;}
            }
            return lookup.load();
        }
    }
    static final class Recording{
        final String date,league,title,path,sport;
        final long start;
        Recording(JSONObject row){
            start=row.optLong("start_time")*1000;
            date=row.optString("sdate");
            sport="football".equals(row.optString("type"))?"足球":"篮球";
            JSONObject competition=row.optJSONObject("league");
            league=competition==null?sport:competition.optString("name_cn",sport);
            title=row.optString("home_team")+" vs "+row.optString("visit_team");
            path=row.optString("luxiang_url");
        }
        boolean matches(String day,String competition,String team){
            return (day.isEmpty()||day.equals(date))&&(competition.isEmpty()||competition.equals(league))
                &&title.toLowerCase(Locale.ROOT).contains(team.trim().toLowerCase(Locale.ROOT));
        }
        List<LiveSource.Stream> play()throws Exception{
            List<LiveSource.Stream> result=new ArrayList<>();
            for(String url:media(read(Z+path)))stream(result,"录像 "+(result.size()+1),url,Z+path);
            return result;
        }
    }
    static Set<String> media(String html){
        Set<String> urls=new LinkedHashSet<>();
        for(Element a:Jsoup.parse(html).select("a[href],video[src],video source[src]")){
            String url=a.attr(a.hasAttr("src")?"src":"href").replaceFirst("^http:","https:");
            if(url.matches("https://[A-Za-z0-9.-]+\\.duoduocdn\\.com/[^\\s?#]+\\.(mp4|m3u8)(\\?\\S+)?"))urls.add(url);
        }
        return urls;
    }
    static void collect(JSONArray rows,long now,Map<String,Recording> result){
        if(rows==null)return;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null)continue;
            if(row.has("list"))collect(row.optJSONArray("list"),now,result);
            Recording r=new Recording(row);
            if(r.start<=now&&r.start>=now-72*3600000L&&r.date.length()==10
                    &&r.path.matches("/(zuqiu|nba)/[0-9]{4}/[0-9]{4}-match[0-9]+v-luxiang\\.htm")
                    &&!row.optString("home_team").isEmpty()&&!row.optString("visit_team").isEmpty())
                result.put(r.path,r);
        }
    }
    static List<Recording> recordings()throws Exception{
        SimpleDateFormat day=new SimpleDateFormat("yyyy-MM-dd",Locale.ROOT);
        day.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        long now=System.currentTimeMillis();
        Map<String,Recording> result=new LinkedHashMap<>();
        int ok=0;
        for(int i=0;i<4&&!Thread.currentThread().isInterrupted();i++){
            String url="https://m.zhibo8.com/json/record/"+day.format(new Date(now-i*86400000L))+".htm";
            try{collect(get(url,Z).optJSONArray("list"),now,result);ok++;}catch(Exception ignored){}
        }
        if(ok==0)throw new java.io.IOException("暂时无法读取录像");
        List<Recording> sorted=new ArrayList<>(result.values());
        sorted.sort((a,b)->Long.compare(b.start,a.start));
        return sorted;
    }
}
