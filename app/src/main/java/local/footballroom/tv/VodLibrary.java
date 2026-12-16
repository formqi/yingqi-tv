package local.footballroom.tv;

import java.util.*;
import static local.footballroom.tv.VodCatalog.*;

final class VodLibrary {
    String year="",area="",type="";
    int minScore,order;
    boolean needsDetails(){ return !year.isEmpty()||!area.isEmpty()||!type.isEmpty()||order==2; }
    boolean active(){return needsDetails()||minScore!=0||order!=0;}
    boolean accepts(Film f) {
        return (year.isEmpty()||year.equals(f.year)) && (area.isEmpty()||area.equals(f.region))
            && (type.isEmpty()||type.equals(f.type)) && score(f)>=minScore;
    }
    static double score(Film f){return f.score.isEmpty()?0:Double.parseDouble(f.score);}
    void apply(List<Film> list) {
        list.removeIf(f->!accepts(f));
        if (order==1) Collections.sort(list,(a,b)->Double.compare(score(b),score(a)));
        if (order==2) Collections.sort(list,(a,b)->b.year.compareTo(a.year));
        if (order==3) Collections.sort(list,(a,b)->a.title.compareTo(b.title));
    }
    static long retryAfter(int failures){
        return failures<2?0:Math.min(3600000L,60000L<<Math.min(6,failures-2));
    }
}
