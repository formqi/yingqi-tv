package local.footballroom.tv;

import java.util.*;
import java.net.*;
import java.io.*;
import java.text.SimpleDateFormat;
import org.json.*;

final class StationGuide {
    static String channel(String name){
        String id=name.toUpperCase(Locale.ROOT).replace("-","").replace(" ","");
        if(id.matches("CCTV[0-9]{1,2}.*"))return id.replaceFirst("^(CCTV[0-9]{1,2}[+]?).*","$1");
        return id.matches("[一-龥]{2,8}卫视.*")?id.substring(0,id.indexOf("卫视")+2):"";
    }
    static String official(JSONObject station,long seconds){
        JSONArray rows=station.optJSONArray("program");
        String now="",next="";
        if(rows==null)return "";
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null)continue;
            long start=row.optLong("st"),end=row.optLong("et");
            if(end<=seconds||start<=0||row.optString("t").isEmpty())continue;
            String label=format("HH:mm",start*1000)+"   "+row.optString("t");
            if(start<=seconds)now="正在播   "+label;
            else if(start-seconds<6*3600){next="接下来   "+label;break;}
        }
        return (now+"\n\n"+next).trim();
    }
    static String load(String id)throws Exception{
        if(id.startsWith("CCTV"))try{
            String code=id.toLowerCase(Locale.ROOT).replace("+","plus");
            JSONObject guide=SportsCatalog.get("https://api.cntv.cn/epg/epginfo?serviceId=tvcctv&c="+code,"https://tv.cctv.com/");
            String shows=official(guide.getJSONObject(code),System.currentTimeMillis()/1000);
            if(!shows.isEmpty())return shows;
        }catch(Exception e){android.util.Log.d("YingqiTV","Schedule: "+e.getClass().getSimpleName());}
        if(Thread.currentThread().isInterrupted())return "";
        String date=format("yyyy-MM-dd",System.currentTimeMillis());
        URL url=new URL("https://epg.112114.xyz/?ch="+URLEncoder.encode(id,"UTF-8")+"&date="+date);
        HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        connection.setRequestProperty("User-Agent",LiveSource.DESKTOP_AGENT);
        connection.setConnectTimeout(3500);
        connection.setReadTimeout(4500);
        connection.setInstanceFollowRedirects(false);
        try(InputStream input=connection.getInputStream()){
            JSONObject data=new JSONObject(TelevisionChannels.read(input,256*1024));
            if(!date.equals(data.optString("date")))return "";
            return nowNext(data.getJSONArray("epg_data"),format("HH:mm",System.currentTimeMillis()));
        }finally{connection.disconnect();}
    }
    private static String format(String pattern,long time){
        SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return f.format(new Date(time));
    }
    static String nowNext(JSONArray rows,String clock){
        String now="",next="";
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.optJSONObject(i);
            if(item==null)continue;
            String start=item.optString("start"),end=item.optString("end"),title=item.optString("title").trim();
            if(title.isEmpty()||!start.matches("[0-2][0-9]:[0-5][0-9]")||end.isEmpty())continue;
            if(start.compareTo(clock)>0){next="接下来   "+start+"   "+title;break;}
            if(end.compareTo(clock)>0||end.compareTo(start)<0)now="正在播   "+start+"   "+title;
        }
        return (now+"\n\n"+next).trim();
    }
}
