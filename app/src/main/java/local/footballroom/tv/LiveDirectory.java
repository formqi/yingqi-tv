package local.footballroom.tv;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** A partial directory is immutable from the point of view of the UI. */
final class LiveDirectory {
    static List<SportsCatalog.Event> load(ExecutorService workers,Consumer<List<SportsCatalog.Event>> partial) throws Exception {
        CompletionService<List<LiveSource.Room>> done=new ExecutorCompletionService<>(workers);
        List<Future<?>> jobs=new ArrayList<>();
        jobs.add(done.submit(HaixingPortal::rooms));
        for(String domain:LiveSource.DOMAINS) jobs.add(done.submit(()->LiveSource.directory(
                Collections.singletonList(domain),LiveSource::props,(host,n,error)->{
                    if(error!=null)android.util.Log.w("YingqiTV",host+" 目录已读 "+n+" 页 · "+error.getClass().getSimpleName());
                })));
        Map<String,LiveSource.Room> rooms=new LinkedHashMap<>();
        boolean success=false,published=false;
        try {
            for(int i=0;i<jobs.size();i++){
                try {
                    for(LiveSource.Room r:done.take().get()) add(rooms,r);
                    success=true;
                    if(!published&&!rooms.isEmpty()){published=true;partial.accept(snapshot(rooms));}
                }catch(ExecutionException e){
                    if(i==jobs.size()-1&&!success)throw e;
                }
            }
            return snapshot(rooms);
        }finally{for(Future<?> f:jobs)f.cancel(true);}
    }
    static void add(Map<String,LiveSource.Room> rooms,LiveSource.Room r){
        String id=(HaixingPortal.modern(r.url)?"uid:":"")+r.url.substring(r.url.lastIndexOf('/')+1);
        LiveSource.Room old=rooms.get(id);
        if(old==null){rooms.put(id,r);return;}
        for(String url:r.endpoints)if(!old.endpoints.contains(url))old.endpoints.add(url);
    }
    private static List<SportsCatalog.Event> snapshot(Map<String,LiveSource.Room> rooms){
        List<SportsCatalog.Event> result=new ArrayList<>();
        for(LiveSource.Room r:rooms.values()){
            LiveSource.Room copy=new LiveSource.Room(r.title,r.anchor,r.url,r.sport,r.cover);
            copy.endpoints.clear();
            copy.endpoints.addAll(r.endpoints);
            result.add(SportsCatalog.Event.room(copy));
        }
        return result;
    }
}
