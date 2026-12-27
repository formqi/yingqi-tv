package local.footballroom.tv;

import java.util.*;
import java.net.URI;

/** A bad edge is temporary. Never remove a route from the manual picker. */
final class SportsHealth {
    private final Map<String,Long> failures=new LinkedHashMap<>();
    private final Map<String,Long> suspect=new LinkedHashMap<>();
    static String host(String address){
        try{return Objects.toString(URI.create(address).getHost(),"").toLowerCase(Locale.ROOT);}
        catch(Exception ignored){return "";}
    }
    void failure(String address,long now){
        String key=host(address);
        if(key.isEmpty())return;
        Long previous=failures.get(key);
        failures.put(key,previous!=null&&(previous>now||now-previous<90000)?now+180000:now);
        trim(failures);
    }
    private void trim(Map<String,Long> map){
        if(map.size()>128)map.remove(map.keySet().iterator().next());
    }
    void staticPicture(String url,long now){
        suspect.put(path(url),now+300000);trim(suspect);
    }
    static String path(String url){int n=url.indexOf('?');return n<0?url:url.substring(0,n);}
    int penalty(String url,String label,long now){
        int score=failures.getOrDefault(host(url),0L)>now?1:0;
        if(suspect.getOrDefault(path(url),0L)>now||label.matches(".*(广告|推广|动画直播|文字直播|模拟赛况|画中画|比分板).*"))score+=2;
        return score;
    }
    // Require an extended sequence of nearly identical samples, ignoring black frames.
    private int[] previous;
    private int repeats,smallWindow,edgeMotion;
    private static int luma(int color){
        return (77*((color>>>16)&255)+150*((color>>>8)&255)+29*(color&255))>>8;
    }
    boolean unchanged(int[] rgb){
        if(previous!=null&&previous.length!=rgb.length)previous=null;
        long difference=0,light=0;
        int minX=32,minY=18,maxX=-1,maxY=-1,moving=0,center=0;
        for(int i=0;i<rgb.length;i++){
            int v=luma(rgb[i]);
            light+=v;
            if(previous==null)continue;
            int diff=Math.abs(v-luma(previous[i]));
            difference+=diff;
            if(diff>18){
                moving++;
                if(i%32>=4&&i%32<28&&i/32>=3&&i/32<15)center++;
                minX=Math.min(minX,i%32);maxX=Math.max(maxX,i%32);
                minY=Math.min(minY,i/32);maxY=Math.max(maxY,i/32);
            }
        }
        repeats=previous!=null&&light>rgb.length*12&&difference<rgb.length?repeats+1:0;
        // A small moving rectangle inside an otherwise fixed poster or scoreboard.
        boolean inset=rgb.length==576&&moving>10&&maxX-minX<16&&maxY-minY<10;
        smallWindow=inset?smallWindow+1:0;
        // Moving banners around an otherwise static board. Never interrupt the viewer.
        edgeMotion=rgb.length==576&&moving>32&&center<=2?edgeMotion+1:0;
        previous=rgb;
        return repeats>=5||smallWindow>=7||edgeMotion>=7;
    }
}
