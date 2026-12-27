package local.footballroom.tv;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.media3.common.PlaybackException;
import java.util.Locale;

/** Stores only fixed labels, error numbers and timing. Never log URLs, searches or titles. */
final class PlaybackJournal {
    static String category(int code){
        if(code==2001||code==2002||code==1003)return "网络异常";
        if(code==2004||code==2005)return "地址失效或不可用";
        if(code>=4000&&code<6000)return "音视频解码或输出异常";
        if(code>=3000&&code<4000)return "媒体格式异常";
        if(code>=6000&&code<7000)return "播放授权异常";
        return "播放异常";
    }
    static String describe(PlaybackException e){return category(e.errorCode)+" · "+e.errorCode;}
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("playbackDiagnostics",0);}
    static void record(Context c,String message){
        SharedPreferences p=prefs(c);
        String stamp=new java.text.SimpleDateFormat("MM-dd HH:mm",Locale.ROOT).format(new java.util.Date());
        String[] last=p.getString("events","").split("\n");
        StringBuilder b=new StringBuilder(stamp).append("  ").append(message);
        for(int i=0;i<Math.min(last.length,19);i++)if(!last[i].isEmpty())b.append('\n').append(last[i]);
        p.edit().putString("events",b.toString()).apply();
    }
}
