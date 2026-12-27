package local.footballroom.tv;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

final class SportsHistory {
    static boolean catalog(String key){
        if(key==null||!key.startsWith("event:"))return false;
        String[] parts=key.split(":",3);
        return parts.length==3&&!parts[2].isEmpty()&&Arrays.asList(SportsCatalog.SOURCES).contains(parts[1]);
    }

    static List<String> row(Iterable<String> keys){
        List<String> result=new ArrayList<>();
        for(String key:keys){
            if(key==null)continue;
            boolean room=HaixingPortal.room(key);
            for(String origin:LiveSource.DOMAINS){
                if(key.startsWith(origin+"/live/")&&key.substring(origin.length()).matches("/live/[0-9]+/?(?:[?#].*)?")){
                    room=true;break;
                }
            }
            if(!room&&!catalog(key))continue;
            result.add(key);
            if(result.size()==8)break;
        }
        return result;
    }
}
