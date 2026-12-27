package local.footballroom.tv;

import java.util.*;
import java.util.concurrent.*;
import android.os.SystemClock;

final class RouteProbes {
    private final ExecutorService qualityWork;
    private final RouteMemory routes;
    RouteProbes(ExecutorService work,RouteMemory routes) {
        qualityWork=work;
        this.routes=routes;
    }
    private final Map<String,Long> checked=new ConcurrentHashMap<>();
    void failed(LiveSource.Stream stream){checked.remove(stream.url);}
    boolean prepared(List<LiveSource.Stream> candidates){
        long now=SystemClock.elapsedRealtime();
        long wall=System.currentTimeMillis();
        candidates.sort((a,b)->Integer.compare(routes.reliability(b,wall),routes.reliability(a,wall)));
        candidates.sort((a,b)->Boolean.compare(checked.getOrDefault(b.url,0L)>now&&routes.reliability(b,wall)>=0,
                checked.getOrDefault(a.url,0L)>now&&routes.reliability(a,wall)>=0));
        return !candidates.isEmpty()&&routes.reliability(candidates.get(0),wall)>=0&&now<checked.getOrDefault(candidates.get(0).url,0L);
    }
    void warmStation(TelevisionChannels.Station station){
        for(String address:station.addresses){
            if(Thread.currentThread().isInterrupted())return;
            try{
                for(LiveSource.Stream stream:LiveSource.streams(address)){
                    if(Thread.currentThread().isInterrupted())return;
                    if(checked.getOrDefault(stream.url,0L)>SystemClock.elapsedRealtime())return;
                    if(LineQuality.probeNetworkSpeed(stream,true)>0){
                        long now=SystemClock.elapsedRealtime();
                        checked.entrySet().removeIf(e->e.getValue()<now);
                        checked.put(stream.url,now+45000);
                        return;
                    }
                }
            }catch(Exception ignored){}
        }
    }
    Map<LiveSource.Stream,LineQuality> known(List<LiveSource.Stream> streams){
        Map<LiveSource.Stream,LineQuality> found=new LinkedHashMap<>();
        for(LiveSource.Stream stream:streams){
            LineQuality q=routes.lookup(stream,SystemClock.elapsedRealtime());
            if(q!=null)found.put(stream,q);
        }
        return found;
    }

    void orderTelevisionLines(List<LiveSource.Stream> candidates) throws Exception {
        if (candidates.size() < 2) return;
        ExecutorCompletionService<Map.Entry<LiveSource.Stream, Long>> probes =
                new ExecutorCompletionService<>(qualityWork);
        List<Future<Map.Entry<LiveSource.Stream, Long>>> pending = new ArrayList<>();
        for (LiveSource.Stream stream : candidates) {
            pending.add(probes.submit(() -> {
                long speed = 0;
                try {
                    speed = LineQuality.probeNetworkSpeed(stream);
                } catch (Exception | LinkageError ignored) {
                    // A timed-out probe leaves the line available as a backup.
                }
                return new java.util.AbstractMap.SimpleImmutableEntry<>(stream, speed);
            }));
            if (pending.size() == 4) break;
        }
        Map<LiveSource.Stream, Long> speeds = new LinkedHashMap<>();
        long deadline = SystemClock.elapsedRealtime() + 2000;
        try {
            for (int i = 0; i < pending.size(); i++) {
                Future<Map.Entry<LiveSource.Stream, Long>> next = probes.poll(
                        Math.max(0, deadline - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS);
                if (next == null) break;
                Map.Entry<LiveSource.Stream, Long> sample = next.get();
                speeds.put(sample.getKey(), sample.getValue());
            }
        } finally {
            for (Future<?> probe : pending) probe.cancel(true);
        }
        long wall=System.currentTimeMillis();
        speeds.replaceAll((stream,speed)->weightedSpeed(speed,routes.reliability(stream,wall)));
        LineQuality.sortByNetworkSpeed(candidates, speeds);
    }

    static long weightedSpeed(long speed,int rating){
        if(speed<=0)return 0;
        return Math.max(1,Math.round(speed*(rating<0?1.0/(1-rating):1+rating*0.12)));
    }

    Map<LiveSource.Stream, LineQuality> probeInitialQualities(List<LiveSource.Stream> candidates) throws Exception {
        Map<LiveSource.Stream, LineQuality> found = new LinkedHashMap<>();
        if (candidates.size() < 2) return found;
        ExecutorCompletionService<Map.Entry<LiveSource.Stream, LineQuality>> probes =
                new ExecutorCompletionService<>(qualityWork);
        List<Future<Map.Entry<LiveSource.Stream, LineQuality>>> pending = new ArrayList<>();
        for (LiveSource.Stream candidate : candidates) {
            LineQuality cached = routes.lookup(candidate,SystemClock.elapsedRealtime());
            if (cached != null) found.put(candidate,cached);
        }
        boolean sea=HaixingPortal.modern(candidates.get(0).referer);
        for (int index : routes.order(candidates,found,System.currentTimeMillis())) {
            LiveSource.Stream stream = candidates.get(index);
            if (found.containsKey(stream) || !LineQuality.canProbe(stream)) continue;
            if(sea&&(!androidx.media3.common.MimeTypes.VIDEO_FLV.equals(stream.mimeType)
                || (!"ori".equals(stream.label)&&!"ud".equals(stream.label))))continue;
            pending.add(probes.submit(() -> new java.util.AbstractMap.SimpleImmutableEntry<>(stream, readLineQuality(stream))));
            if (pending.size() == 5) break;
        }
        try {
            long stop = SystemClock.elapsedRealtime() + (sea ? 1250 : found.isEmpty() ? 950 : 400);
            for (int i = 0; i < pending.size(); i++) {
                Future<Map.Entry<LiveSource.Stream, LineQuality>> next = probes.poll(
                        Math.max(0, stop - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS);
                if (next == null) break;
                Map.Entry<LiveSource.Stream, LineQuality> result = next.get();
                if (result.getValue() != null) found.put(result.getKey(), result.getValue());
            }
        } finally {
            for (Future<?> probe : pending) probe.cancel(true);
        }
        return found;
    }

    LineQuality readLineQuality(LiveSource.Stream stream) {
        try {
            LineQuality result = LineQuality.probe(stream);
            routes.cache(stream,result,SystemClock.elapsedRealtime());
            return result;
        } catch (Exception | LinkageError failure) {
            return null;
        }
    }

}
