package local.footballroom.tv;

import java.util.*;
import java.net.*;
import java.io.*;
import java.text.SimpleDateFormat;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;
import org.json.*;

final class ProgramDay {
    static final long DAY=86400000L;
    static final class Show {
        final long start,end;
        final String title;
        Show(long a,long b,String t){start=a;end=b;title=t;}
        String label(long now){
            return format(start,"HH:mm")+"   "+(start<=now&&now<end?"正在播 · ":"")+title;
        }
    }
    static String format(long time,String pattern){
        SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return f.format(new Date(time));
    }
    static long time(String value){
        try{
            String stamp=value.trim().replace(" ","");
            if(stamp.matches("[0-9]{12}([+-][0-9]{4})?"))stamp=stamp.substring(0,12)+"00"+stamp.substring(12);
            if(stamp.length()==14)stamp+="+0800";
            if(!stamp.matches("[0-9]{14}[+-][0-9]{4}"))return -1;
            SimpleDateFormat df=new SimpleDateFormat("yyyyMMddHHmmssZ",Locale.ROOT);
            df.setLenient(false);
            return df.parse(stamp).getTime();
        }catch(Exception e){return -1;}
    }
    static long midnight(long t){return time(format(t,"yyyyMMdd")+"000000");}
    static List<Show> xml(InputStream input,String id,long day)throws Exception{
        List<Show> result=new ArrayList<>();
        SAXParserFactory factory=SAXParserFactory.newInstance();
        factory.setNamespaceAware(false);
        XMLReader reader=factory.newSAXParser().getXMLReader();
        reader.setEntityResolver((a,b)->new InputSource(new StringReader("")));
        reader.setContentHandler(new DefaultHandler(){
            boolean keep,title;
            long start,end;
            StringBuilder text=new StringBuilder();
            public void startElement(String ns,String local,String name,Attributes attrs)throws SAXException{
                if(Thread.currentThread().isInterrupted())throw new SAXException("cancelled");
                if("programme".equals(name)){
                    keep=id.equals(attrs.getValue("channel"));
                    text.setLength(0);
                    if(keep){
                        start=time(attrs.getValue("start"));end=time(attrs.getValue("stop"));
                        keep=start>0&&start<day+DAY&&end>day&&end>start;
                    }
                }
                title=keep&&"title".equals(name)&&text.length()==0;
            }
            public void characters(char[] c,int offset,int len){
                if(title&&text.length()<160)text.append(c,offset,Math.min(len,160-text.length()));
            }
            public void endElement(String ns,String local,String name){
                title=false;
                if("programme".equals(name)&&keep){
                    String t=text.toString().trim();
                    if(!t.isEmpty()&&result.size()<500)result.add(new Show(start,end,t));
                    keep=false;
                }
            }
        });
        reader.parse(new InputSource(input));
        result.sort(Comparator.comparingLong(v->v.start));
        return result;
    }
    static List<Show> load(String id,String xml,long day)throws Exception{
        if(!xml.isEmpty()){
            try(InputStream in=ChannelFeeds.guide(xml)){
                return xml(in,id,day);
            }
        }
        List<Show> list=new ArrayList<>();
        if(id.isEmpty())return list;
        if(id.startsWith("CCTV")&&day==midnight(System.currentTimeMillis()))try{
            String code=id.toLowerCase(Locale.ROOT).replace("+","plus");
            JSONArray rows=SportsCatalog.get("https://api.cntv.cn/epg/epginfo?serviceId=tvcctv&c="+code,"https://tv.cctv.com/").getJSONObject(code).getJSONArray("program");
            for(int i=0;i<rows.length();i++){
                JSONObject r=rows.getJSONObject(i);
                long a=r.optLong("st")*1000,b=r.optLong("et")*1000;
                if(a<day+DAY&&b>day&&a>0&&b>a)list.add(new Show(a,b,r.getString("t")));
            }
            if(!list.isEmpty())return list;
        }catch(Exception ignored){list.clear();}
        String date=format(day,"yyyy-MM-dd");
        JSONObject data=new JSONObject(ChannelFeeds.read("https://epg.112114.xyz/?ch="+URLEncoder.encode(id,"UTF-8")+"&date="+date));
        if(!date.equals(data.optString("date")))return list;
        JSONArray rows=data.getJSONArray("epg_data");
        String prefix=date.replace("-","");
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.getJSONObject(i);
            long a=time(prefix+r.optString("start").replace(":",""));
            String stop=r.optString("end");
            long b="24:00".equals(stop)?day+DAY:time(prefix+stop.replace(":",""));
            if(a<0||b<0||a==b)continue;
            list.add(new Show(a,b<a?b+DAY:b,r.optString("title")));
        }
        return list;
    }
    static String catchup(String pattern,Show show,long now,int days){
        if(pattern.isEmpty()||show.end>now||show.start>=show.end||now-show.start>days*DAY)return "";
        String result=pattern.replace("${(b)yyyyMMddHHmmss}",format(show.start,"yyyyMMddHHmmss"))
            .replace("${(e)yyyyMMddHHmmss}",format(show.end,"yyyyMMddHHmmss"))
            .replace("${start}","{start}").replace("${end}","{end}").replace("${duration}","{duration}")
            .replace("{utc}","{start}").replace("{utcend}","{end}")
            .replace("{start}",String.valueOf(show.start/1000)).replace("{end}",String.valueOf(show.end/1000))
            .replace("{duration}",String.valueOf((show.end-show.start)/1000)).replace("{lutc}",String.valueOf(now/1000));
        return !result.equals(pattern)&&result.startsWith("https://")&&TelevisionChannels.isMedia(result)?result:"";
    }
}
