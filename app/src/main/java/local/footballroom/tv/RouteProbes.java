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
        LineQuality.sortByNetworkSpeed(candidates, speeds);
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
        for (int index : routes.order(candidates,found,System.currentTimeMillis())) {
            LiveSource.Stream stream = candidates.get(index);
            if (found.containsKey(stream) || !LineQuality.canProbe(stream)) continue;
            pending.add(probes.submit(() -> new java.util.AbstractMap.SimpleImmutableEntry<>(stream, readLineQuality(stream))));
            if (pending.size() == 5) break;
        }
        try {
            long stop = SystemClock.elapsedRealtime() + (found.isEmpty() ? 950 : 400);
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
