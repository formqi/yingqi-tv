package local.footballroom.tv;

import java.util.*;

final class StreamHealth {
    private int misses;
    boolean frozen(boolean moving,int rendered,int previous) {
        if(!moving || rendered!=previous) misses=0;
        else if(++misses>=4){misses=0;return true;}
        return false;
    }
    static List<String> words(String raw) {
        Set<String> words=new LinkedHashSet<>();
        for(String part:raw.toLowerCase(Locale.ROOT).split("[,，、\\s]+")){
            if(!part.isEmpty()) words.add(part);
            if(words.size()>=40)break;
        }
        return new ArrayList<>(words);
    }
    static boolean hidden(String text,List<String> words){
        if(words.isEmpty())return false;
        String line=text.toLowerCase(Locale.ROOT);
        for(String word:words)if(line.contains(word))return true;
        return false;
    }
    static long delay(long now,long frame){
        if(frame<0 || frame>now || now-frame>120000)return -1;
        return now-frame;
    }
    static String time(long start,long now,String phase){
        if(start>now && start-now<=3600000)
            return "还有"+((start-now+59999)/60000)+"分钟";
        if(!phase.isEmpty())return phase;
        if(start>0 && now>=start && now-start<3*3600000)
            return "已开赛"+(now-start)/60000+"分";
        return "";
    }
}
