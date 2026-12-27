package local.footballroom.tv;

import java.util.*;
import static local.footballroom.tv.VodCatalog.*;

final class VodChoice {
    final Film film;
    final List<Line> lines;
    final int index;
    final long latency;
    int height,firstFrame,stalls;
    boolean remembered;
    static int penalty(int firstFrame,int stalls){
        return Math.min(8,stalls)*1500+Math.max(0,firstFrame-1800);
    }
    boolean failed;

    VodChoice(Film film,List<Line> lines,int index,long latency) {
        this.film=film;
        this.lines=lines;
        this.index=index;
        this.latency=latency;
    }

    Line route() { return lines.get(index); }

    private static String title(Film f) {
        return f.title.replace(" ","").replace("　","").replace("：",":").toLowerCase(Locale.ROOT);
    }

    static boolean matches(Film base,Film other) {
        if (!title(base).equals(title(other))||restricted(other.type)) return false;
        if (base.source!=VodHeat.CHART) return base.key().equals(other.key());
        String kind=category(other.type);
        return kind.equals(base.type) || (base.type.equals("电影")&&kind.equals("动漫")&&other.type.contains("动画片"));
    }

    static VodChoice best(List<VodChoice> options,Film base,String label,Set<String> tried) {
        VodChoice result=null;
        for (VodChoice pick:options) {
            if (!matches(base,pick.film)) continue;
            Line line=pick.route();
            int at=label.isEmpty()?0:VodShelf.match(line.labels,label);
            if (at<0 || tried.contains(line.urls.get(at))) continue;
            if (result==null || pick.compare(result)<0) result=pick;
        }
        return result;
    }

    private int compare(VodChoice other) {
        if (failed!=other.failed) return failed?1:-1;
        if(remembered!=other.remembered)return remembered?-1:1;
        int cost=Integer.compare(penalty(firstFrame,stalls)/1200,penalty(other.firstFrame,other.stalls)/1200);
        if(cost!=0)return cost;
        if (height!=other.height) return Integer.compare(other.height,height);
        return Long.compare(latency,other.latency);
    }
}
