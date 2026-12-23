package local.footballroom.tv;

import android.content.SharedPreferences;
import java.util.*;
import java.io.*;
import java.net.*;
import java.util.zip.GZIPInputStream;
import org.json.*;

final class ChannelFeeds {
    static String attr(String line,String name){
        int start=line.indexOf(name+"=\"");
        if(start<0)return "";
        start+=name.length()+2;
        int end=line.indexOf('"',start);
        return end<0?"":line.substring(start,end).trim();
    }
    static boolean https(String value){
        try{
            URI u=URI.create(value);
            return "https".equals(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null;
        }catch(Exception e){return false;}
    }
    static String epg(String raw){
        String header=raw.split("\n",2)[0];
        String value=attr(header,"url-tvg");
        if(value.isEmpty())value=attr(header,"x-tvg-url");
        return https(value)?value:"";
    }
    private static HttpURLConnection open(String address)throws IOException{
        if(!https(address))throw new IOException();
        HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();
        c.setConnectTimeout(5000);c.setReadTimeout(7000);c.setInstanceFollowRedirects(false);
        try{if(c.getResponseCode()!=200)throw new IOException();return c;}
        catch(IOException e){c.disconnect();throw e;}
    }
    static String read(String address)throws IOException{
        HttpURLConnection c=open(address);
        try{return TelevisionChannels.read(c.getInputStream());}finally{c.disconnect();}
    }
    private static byte[] guideBytes;
    private static String guideKey="";
    private static long expires;
    static synchronized InputStream guide(String address)throws Exception{
        if(address.equals(guideKey)&&expires>System.currentTimeMillis())return new ByteArrayInputStream(guideBytes);
        HttpURLConnection c=open(address);
        try(BufferedInputStream src=new BufferedInputStream(c.getInputStream())){
            src.mark(2);int magic=src.read();src.reset();
            InputStream in=magic==31?new GZIPInputStream(src):src;
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){
                if(out.size()+n>8*1024*1024||Thread.currentThread().isInterrupted())throw new IOException();
                out.write(buf,0,n);
            }
            byte[] bytes=out.toByteArray();
            if(new String(bytes,"ISO-8859-1").contains("<!ENTITY"))throw new IOException();
            guideBytes=bytes;guideKey=address;expires=System.currentTimeMillis()+1800000;
            return new ByteArrayInputStream(bytes);
        }finally{c.disconnect();}
    }
    static final class Meta {
        final String id,xml,pattern;
        final int days;
        Meta(String line,String url,String xml){
            id=attr(line,"tvg-id");this.xml=xml;
            String source=attr(line,"catchup-source");
            if("append".equals(attr(line,"catchup"))&&!source.isEmpty()&&(source.startsWith("?")||source.startsWith("&")))source=url+source;
            pattern=source.startsWith("https://")?source:"";
            int span=1;
            try{span=Integer.parseInt(attr(line,"catchup-days"));}catch(Exception ignored){}
            days=Math.max(0,Math.min(30,span));
        }
    }
    static Set<String> names(String raw){
        Set<String> names=new HashSet<>();
        for(TelevisionChannels.Channel c:TelevisionChannels.parse(raw))names.add(c.name);
        return names;
    }
    static String check(String old,String raw){
        Set<String> before=names(old),after=names(raw);
        if(after.isEmpty()||after.size()*2<before.size())return "";
        int a=after.size(),b=before.size();
        after.retainAll(before);
        return "新增 "+(a-after.size())+" · 减少 "+(b-after.size());
    }
    final SharedPreferences p;
    final Map<String,Meta> meta=new LinkedHashMap<>();
    ChannelFeeds(SharedPreferences p){this.p=p;}
    List<String> ids(){
        List<String> list=new ArrayList<>();
        for(String key:p.getString("feedIds","").split(","))if(!key.isEmpty())list.add(key);
        return list;
    }
    String get(String id,String field){return p.getString("feed."+id+"."+field,"");}
    void put(String id,String field,String value){p.edit().putString("feed."+id+"."+field,value).apply();}
    static String key(String id,String field){return "feed."+id+"."+field;}
    String save(String id,String address,String raw,boolean manual){
        String prev=get(id,"current");
        String status=check(prev,raw);
        if(status.isEmpty()||(!manual&&raw.equals(get(id,"bad")))){
            put(id,"status","更新异常 · 保留上次列表");
            return "列表异常，已保留原频道";
        }
        List<String> all=ids();
        if(!all.contains(id)){
            if(all.size()>=10)return "最多保存 10 个列表";
            all.add(id);
        }
        SharedPreferences.Editor edit=p.edit();
        if(!prev.isEmpty()&&!prev.equals(raw))edit.putString(key(id,"backup"),prev);
        if(manual)edit.remove(key(id,"bad"));
        edit.putString("feedIds",android.text.TextUtils.join(",",all))
            .putString(key(id,"url"),address).putString(key(id,"current"),raw)
            .putString(key(id,"status"),status).putLong(key(id,"time"),System.currentTimeMillis()).apply();
        return status;
    }
    boolean belongs(String id,Set<String> addresses){
        for(TelevisionChannels.Channel channel:TelevisionChannels.parse(get(id,"current")))
            if(addresses.contains(channel.address))return true;
        return false;
    }
    void rollback(String id){
        String old=get(id,"backup");
        if(old.isEmpty())return;
        p.edit().putString(key(id,"bad"),get(id,"current")).putString(key(id,"current"),old)
            .remove(key(id,"backup")).putString(key(id,"status"),"已回退").apply();
    }
    void remove(String id){
        List<String> all=ids();all.remove(id);
        SharedPreferences.Editor edit=p.edit().putString("feedIds",android.text.TextUtils.join(",",all));
        for(String field:new String[]{"url","current","backup","bad","time","xml","status"})edit.remove(key(id,field));
        edit.apply();
    }
    void append(List<TelevisionChannels.Channel> channels){
        meta.clear();
        for(String id:ids()){
            String raw=get(id,"current"),xml=get(id,"xml");
            channels.addAll(TelevisionChannels.parse(raw));
            String item="";
            for(String s:raw.split("\n")){
                String line=s.trim();
                if(line.startsWith("#EXTINF:"))item=line;
                else if(!item.isEmpty()&&!line.startsWith("#")&&!line.isEmpty()){
                    meta.put(line,new Meta(item,line,xml));item="";
                }
            }
        }
    }
}
