package local.footballroom.tv;

import java.util.*;
import static local.footballroom.tv.VodCatalog.Film;

final class DiscoveryRows {
    static boolean mismatch(long expected,long actual){
        return expected>0&&actual>0&&Math.abs(expected-actual)>Math.max(30000,Math.min(180000,expected/6));
    }
    static boolean isChart(String name){
        return name.equals("今日热门")||name.equals("近期高分")||name.equals("新上线");
    }
    private static final java.util.regex.Pattern DATE=java.util.regex.Pattern.compile(
            "(?<![0-9])((?:19|20)[0-9]{2})[-./年]([0-9]{1,2})[-./月]([0-9]{1,2})(?![0-9])");
    static int date(String raw){
        if(raw.length()<8)return 0;
        try{
            java.util.regex.Matcher m=DATE.matcher(raw);
            Calendar c=Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
            if(m.find()){
                c.clear();c.setLenient(false);
                c.set(Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2))-1,Integer.parseInt(m.group(3)));
            }else if(raw.matches("[0-9]{10}|[0-9]{13}")){
                c.setTimeInMillis(Long.parseLong(raw)*(raw.length()==10?1000L:1L));
            }else return 0;
            return day(c);
        }catch(IllegalArgumentException ignored){return 0;}
    }
    private static int day(Calendar c){
        return c.get(Calendar.YEAR)*10000+(c.get(Calendar.MONTH)+1)*100+c.get(Calendar.DAY_OF_MONTH);
    }
    static int release(Film film,int today){
        int premiere=date(film.premiere);
        if(premiere>today)return 0;
        if(premiere>0)return premiere;
        int year=film.year.matches("[0-9]{4}")?Integer.parseInt(film.year):0;
        if(year>today/10000||year==0)return 0;
        int added=date(film.added);
        if(added/10000==year&&added<=today)return added;
        int update=date(film.updated);
        return update/10000==year&&update<=today?update:year*10000;
    }
    static List<Film> all(String name,List<Film> films){
        Map<String,List<Film>> rows=new LinkedHashMap<>();
        collect(rows,films);
        return rows.getOrDefault(name,Collections.emptyList());
    }
    static void add(Map<String,List<Film>> groups,List<Film> films){
        Map<String,List<Film>> charts=new LinkedHashMap<>();
        collect(charts,films);
        for(Map.Entry<String,List<Film>> chart:charts.entrySet())put(groups,chart.getKey(),chart.getValue());
    }
    private static void collect(Map<String,List<Film>> groups,List<Film> films){
        List<Film> day=new ArrayList<>(),rated=new ArrayList<>(),fresh=new ArrayList<>();
        int today=day(Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")));
        int year=today/10000;
        Map<Film,Integer> dates=new HashMap<>();
        for(Film film:films){
            if(film.daily>0)day.add(film);
            int released=release(film,today);
            if((film.source==VodHeat.CHART||released/10000>=year-2)&&!film.score.isEmpty()
                    &&Double.parseDouble(film.score)>=7)rated.add(film);
            if(released/10000>=year-1){fresh.add(film);dates.put(film,released);}
        }
        day.sort((a,b)->Long.compare(b.daily,a.daily));
        rated.sort((a,b)->Double.compare(Double.parseDouble(b.score),Double.parseDouble(a.score)));
        fresh.sort((a,b)->Integer.compare(dates.get(b),dates.get(a)));
        groups.put("今日热门",day);
        groups.put("近期高分",rated);
        groups.put("新上线",fresh);
    }
    private static void put(Map<String,List<Film>> groups,String name,List<Film> films){
        if(films.size()>1)groups.put(name,new ArrayList<>(films.subList(0,Math.min(14,films.size()))));
    }
}
