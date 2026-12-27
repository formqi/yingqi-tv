package local.footballroom.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.*;

final class VodCatalog {
    static class Source {
        final String name, url;
        Source(String name, String url) {
            this.name = name.trim().isEmpty() ? URI.create(url).getHost() : name.trim();
            this.url = url;
        }
    }

    static final List<Source> DEFAULTS=Collections.unmodifiableList(Arrays.asList(
            new Source("最大","https://api.zuidapi.com/api.php/provide/vod"),
            new Source("魔都","https://www.mdzyapi.com/api.php/provide/vod"),
            new Source("360","https://360zy.com/api.php/provide/vod"),
            new Source("百度云资源","https://api.apibdzy.com/api.php/provide/vod")
    ));

    static final List<Source> BUILTINS;
    static {
        List<Source> all=new ArrayList<>(DEFAULTS);
        all.addAll(Arrays.asList(
            new Source("电影天堂资源","https://caiji.dyttzyapi.com/api.php/provide/vod"),
            new Source("如意资源","https://cj.rycjapi.com/api.php/provide/vod"),
            new Source("暴风资源","https://bfzyapi.com/api.php/provide/vod"),
            new Source("天涯资源","https://tyyszy.com/api.php/provide/vod"),
            new Source("小猫咪资源","https://zy.xmm.hk/api.php/provide/vod"),
            new Source("非凡影视","https://ffzy5.tv/api.php/provide/vod"),
            new Source("黑木耳","https://json.heimuer.xyz/api.php/provide/vod"),
            new Source("iqiyi资源","https://www.iqiyizyapi.com/api.php/provide/vod"),
            new Source("卧龙资源","https://wolongzyw.com/api.php/provide/vod"),
            new Source("华为吧资源","https://cjhwba.com/api.php/provide/vod"),
            new Source("极速资源","https://jszyapi.com/api.php/provide/vod"),
            new Source("豆瓣资源","https://dbzy.tv/api.php/provide/vod"),
            new Source("魔爪资源","https://mozhuazy.com/api.php/provide/vod"),
            new Source("樱花资源","https://m3u8.apiyhzy.com/api.php/provide/vod"),
            new Source("无尽资源","https://api.wujinapi.me/api.php/provide/vod"),
            new Source("旺旺短剧","https://wwzy.tv/api.php/provide/vod"),
            new Source("iKun资源","https://ikunzyapi.com/api.php/provide/vod"),
            new Source("量子资源站","https://cj.lziapi.com/api.php/provide/vod/"),
            new Source("七七资源","https://www.qiqidys.com/api.php/provide/vod")
        ));
        BUILTINS=Collections.unmodifiableList(all);
    }

    static List<Source> active(List<Source> custom,Set<String> disabled) {
        return active(custom,disabled,Collections.emptySet());
    }

    static List<Source> active(List<Source> custom,Set<String> disabled,Set<String> extra) {
        List<Source> result=new ArrayList<>();
        Set<String> known=new HashSet<>();
        for (Source s:BUILTINS) {
            known.add(s.url);
            if (!disabled.contains(s.url) && (DEFAULTS.contains(s)||extra.contains(s.url))) result.add(s);
        }
        for (Source s:custom) if (known.add(s.url)) result.add(s);
        return result;
    }

    static boolean secure(String value) {
        try {
            URI u = URI.create(value);
            return "https".equalsIgnoreCase(u.getScheme()) && u.getHost()!=null
                    && u.getUserInfo()==null && u.getFragment()==null;
        } catch (Exception e) { return false; }
    }

    static List<Source> sources(String json) throws Exception {
        JSONObject config = new JSONObject(json);
        Map<String,Source> entries = new LinkedHashMap<>();
        JSONArray list = config.optJSONArray("sources");
        if (list!=null) for (int i=0;i<list.length();i++) {
            JSONObject item=list.optJSONObject(i);
            if (item!=null) add(entries,item,item.optString("url"),"");
        }
        JSONObject sites = config.optJSONObject("api_site");
        if (sites!=null) for (Iterator<String> it=sites.keys();it.hasNext();) {
            String key=it.next();
            JSONObject item=sites.optJSONObject(key);
            if (item!=null) add(entries,item,item.optString("api"),key);
        }
        return new ArrayList<>(entries.values());
    }

    private static void add(Map<String,Source> entries,JSONObject item,String url,String fallback) {
        url=url.trim();
        if (!secure(url) || item.optBoolean("disabled") || !item.optBoolean("enabled",true)
                || entries.containsKey(url) || entries.size()>=100) return;
        entries.put(url,new Source(item.optString("name",fallback),url));
    }

    static String serialize(List<Source> sources) throws Exception {
        JSONArray list=new JSONArray();
        for (Source s:sources) list.put(new JSONObject().put("url",s.url).put("name",s.name));
        return new JSONObject().put("sources",list).toString();
    }

    static String read(InputStream raw) throws IOException {
        try (InputStream in=raw; ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buf=new byte[8192];
            for (int n;(n=in.read(buf))!=-1;) {
                if (bytes.size()+n>4*1024*1024) throw new IOException("response too large");
                bytes.write(buf,0,n);
            }
            return bytes.toString("UTF-8");
        }
    }

    static String fetch(String url) throws IOException {return fetch(url,null);}
    static String fetch(String url,SearchBatch batch) throws IOException {
        if (!secure(url)) throw new IOException("HTTPS required");
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try {
            if(batch!=null)batch.track(c);
            c.setConnectTimeout(5000);
            c.setReadTimeout(12000);
            c.setInstanceFollowRedirects(false);
            if (c.getResponseCode()!=200) throw new IOException("API response");
            return read(c.getInputStream());
        } finally { if(batch!=null)batch.forget(c); c.disconnect(); }
    }

    static String query(Source s,String key,String value) throws Exception {
        return s.url+(s.url.contains("?")?"&":"?")+"ac=detail&"+key+"="+URLEncoder.encode(value,"UTF-8");
    }

    private static String searchKey(String text) {
        return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replaceAll("[\\p{Z}\\p{P}\\s]+","");
    }

    static int relevance(String title,String term){
        String key=searchKey(term),value=searchKey(title);
        return value.equals(key)?0:value.startsWith(key)?1:2;
    }

    // Some providers ignore wd and return their latest uploads, even on later pages.
    static List<Film> searchResults(List<Film> items,String term) {
        if(term.isEmpty())return items;
        String key=searchKey(term);
        List<Film> matches=new ArrayList<>();
        for(Film item:items){
            if(key.isEmpty()?item.title.contains(term):searchKey(item.title).contains(key))
                matches.add(item);
        }
        return matches;
    }

    static boolean restricted(String type) {
        return type.contains("伦理")||type.contains("成人")||type.contains("情色")||type.contains("三级");
    }

    static String category(String type) {
        if (type.contains("短剧")) return "短剧";
        if (type.contains("综艺")) return "综艺";
        if (type.contains("动漫") || type.contains("动画")) return "动漫";
        if (type.contains("纪录") || type.contains("记录")) return "纪录";
        if (type.endsWith("剧") || type.contains("连续剧") || type.endsWith("剧集")) return "剧集";
        if (type.endsWith("片") || type.contains("电影")) return "电影";
        return "其他";
    }

    static String shorten(String value,int limit) {
        return value.substring(0,Math.min(limit,value.length())).trim();
    }

    static class Film {
        final String updated,premiere,added;
        final long daily;
        final Source source;
        final String title,id,meta,year,type,poster,banner,remark,cast,summary,region,score,director,photos;
        String key() { return title.replace(" ","")+"|"+year+"|"+category(type); }

        JSONObject snapshot() throws Exception {
            return new JSONObject().put("vod_name",title).put("vod_id",id).put("vod_year",year)
                    .put("type_name",type).put("vod_pic",poster).put("vod_pic_slide",banner).put("vod_remarks",remark)
                    .put("vod_actor",cast).put("vod_content",summary).put("vod_area",region)
                    .put("vod_director",director).put("vod_actor_pic",photos).put("vod_score",score).put("vod_pubdate",premiere).put("vod_time_add",added).put("vod_time",updated).put("vod_hits_day",daily).put("site",source.url);
        }
        Film(Source source,JSONObject obj) {
            this.source=source;
            updated=obj.optString("vod_time");
            premiere=obj.optString("vod_pubdate").trim();
            added=obj.optString("vod_time_add").trim();
            daily=obj.optLong("vod_hits_day",0);
            title=obj.optString("vod_name").trim();
            id=obj.optString("vod_id").trim();
            year=obj.optString("vod_year").trim();
            type=obj.optString("type_name").trim();
            remark=obj.optString("vod_remarks").trim();
            poster=obj.optString("vod_pic").trim().replaceFirst("^http:","https:");
            banner=obj.optString("vod_pic_slide").trim().replaceFirst("^http:","https:");
            region=obj.optString("vod_area").trim();
            director=shorten(obj.optString("vod_director"),90);
            photos=shorten(obj.optString("vod_actor_pic",obj.optString("actor_pic")),3000);
            cast=shorten(obj.optString("vod_actor"),180);
            summary=shorten(org.jsoup.Jsoup.parse(obj.optString("vod_content",obj.optString("vod_blurb"))).text(),600);
            String rating=obj.optString("vod_score");
            score=rating.matches("[1-9](?:[.][0-9])?|10(?:[.]0)?")?rating:"";
            meta=(year+"   "+region+"   "+type).trim();
        }
    }

    static List<Film> films(Source s,String json) throws Exception {
        JSONArray list=new JSONObject(json).getJSONArray("list");
        List<Film> films=new ArrayList<>();
        for (int i=0;i<list.length() && films.size()<40;i++) {
            JSONObject obj=list.optJSONObject(i);
            if (obj==null) continue;
            Film film=new Film(s,obj);
            if (!film.title.isEmpty() && !film.id.isEmpty()) films.add(film);
        }
        return films;
    }

    static class Line {
        final String name;
        final List<String> labels=new ArrayList<>(), urls=new ArrayList<>();
        Line(String name) { this.name=name; }
    }

    static List<Line> lines(String json,String id) throws Exception {
        JSONArray list=new JSONObject(json).getJSONArray("list");
        List<Line> result=new ArrayList<>();
        for (int i=0;i<list.length();i++) {
            JSONObject row=list.getJSONObject(i);
            if (!id.equals(row.optString("vod_id"))) continue;
            String[] names=row.optString("vod_play_from").split(java.util.regex.Pattern.quote("$$$"),-1);
            String[] groups=row.optString("vod_play_url").split(java.util.regex.Pattern.quote("$$$"),-1);
            for (int j=0;j<groups.length;j++) {
                Line line=new Line(j<names.length && !names[j].isEmpty()?names[j]:"线路 "+(j+1));
                for (String entry:groups[j].split("#")) {
                    int p=entry.startsWith("https://")?-1:entry.indexOf('$');
                    String url=entry.substring(p+1).trim();
                    if (!secure(url)) continue;
                    String path=URI.create(url).getPath().toLowerCase(Locale.ROOT);
                    if (!path.endsWith(".m3u8") && !path.endsWith(".mp4")) continue;
                    line.labels.add(p>0?entry.substring(0,p):"第 "+(line.urls.size()+1)+" 集");
                    line.urls.add(url);
                }
                if (!line.urls.isEmpty()) result.add(line);
            }
            break;
        }
        return result;
    }
}
