package local.footballroom.tv;

import android.content.SharedPreferences;
import java.util.*;
import static local.footballroom.tv.VodCatalog.*;

final class ReplayGuide {
    static String[] teams(String title){
        String[] pair=title.split("(?i)\\s*vs\\.?\\s*|对阵|对战",2);
        return pair.length==2&&!pair[0].trim().isEmpty()&&!pair[1].trim().isEmpty()?pair:new String[0];
    }
    static boolean accepts(String title,Film film){
        String[] pair=teams(title);
        String text=MatchGuide.normalize(film.title);
        return pair.length==2 && !restricted(film.type)
            && text.contains(MatchGuide.normalize(pair[0])) && text.contains(MatchGuide.normalize(pair[1]))
            && (film.title+film.type).matches(".*(回放|录像|全场|集锦|赛事|体育|比赛).*");
    }
    static List<Source> enabled(SharedPreferences p){
        List<Source> extra=new ArrayList<>();
        try{extra.addAll(sources(p.getString("sources","{}")));}catch(Exception ignored){}
        return active(extra,p.getStringSet("disabled",Collections.emptySet()),p.getStringSet("extraSites",Collections.emptySet()));
    }
    static boolean sameRoom(String saved,String key){
        if(saved.equals(key))return true;
        if(HaixingPortal.room(saved)||HaixingPortal.room(key))return HaixingPortal.canonical(saved).equals(HaixingPortal.canonical(key));
        if(!LiveSource.isDirectoryRoom(saved)||!LiveSource.isDirectoryRoom(key))return false;
        return saved.substring(saved.indexOf("/live/")).replace("/","")
                .equals(key.substring(key.indexOf("/live/")).replace("/",""));
    }
}
