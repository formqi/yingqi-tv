package local.footballroom.tv;

import java.util.*;
import local.footballroom.tv.SportsCatalog.Event;

/** Fail over only on an unambiguous pair; never combine catalogue entries. */
final class MatchRecovery {
    private final Set<String> tried=new HashSet<>();
    private int changes;
    static String key(Event e){
        return e.favoriteUrl.isEmpty()?"event:"+e.source+":"+e.id:e.favoriteUrl;
    }
    static String pair(Event e){
        String[] names=e.title.toLowerCase(Locale.ROOT).split("(?i)\\s*(?:\\bvs\\b|vs|对阵)\\s*",-1);
        if(names.length!=2)return "";
        for(int i=0;i<2;i++){
            if(!e.competition.isEmpty())names[i]=names[i].replace(e.competition.toLowerCase(Locale.ROOT),"");
            names[i]=names[i].replaceAll("[\\p{P}\\s]+","");
            if(names[i].length()<2)return "";
        }
        return names[0]+"|"+names[1];
    }
    static boolean same(Event a,Event b){
        if(!a.sport.equals(b.sport)||key(a).equals(key(b)))return false;
        if(a.kickoff>0&&b.kickoff>0&&Math.abs(a.kickoff-b.kickoff)>1800000L)return false;
        if(!a.competition.isEmpty()&&!b.competition.isEmpty()&&!a.competition.equals(b.competition))return false;
        String teams=pair(a);
        return !teams.isEmpty()&&teams.equals(pair(b));
    }
    Event next(Event now,Collection<List<Event>> feeds){
        if(now==null||changes>=2)return null;
        tried.add(key(now));
        for(List<Event> feed:feeds)for(Event candidate:feed){
            if(same(now,candidate)&&tried.add(key(candidate))){changes++;return candidate;}
        }
        return null;
    }
}
