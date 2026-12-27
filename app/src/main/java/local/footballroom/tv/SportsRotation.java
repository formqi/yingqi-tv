package local.footballroom.tv;
import java.util.*;

/** Oldest actual attempt first. The wall clock and refresh interval don't select the next room. */
final class SportsRotation {
    private final Map<String,Long> tried=new HashMap<>(),good=new HashMap<>();
    private long sequence;
    synchronized List<String> order(List<String> ids){
        Set<String> current=new HashSet<>(ids);
        tried.keySet().retainAll(current);
        good.keySet().retainAll(current);
        List<String> out=new ArrayList<>(ids);
        out.sort(Comparator.comparingLong(id->tried.getOrDefault(id,0L)));
        return out;
    }
    synchronized void checked(String id){tried.put(id,++sequence);}
    synchronized void success(String id,long now){good.put(id,now);}
    synchronized boolean valid(String id,long now){
        Long when=good.get(id);
        return when!=null&&now>=when&&now-when<120000;
    }
    synchronized void failed(String id){good.remove(id);}
}
