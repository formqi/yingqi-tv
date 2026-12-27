package local.footballroom.tv;

import java.net.HttpURLConnection;
import java.util.*;
import java.util.concurrent.*;

/** Invalidate callbacks immediately. Disconnect old sockets off the UI thread. */
final class SearchBatch {
    private final Set<HttpURLConnection> active=Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final List<Future<?>> jobs=new ArrayList<>();
    private volatile boolean cancelled;
    void submit(ExecutorService pool,Runnable r){jobs.add(pool.submit(r));}
    void track(HttpURLConnection c)throws java.io.IOException{
        active.add(c);
        if(cancelled){active.remove(c);throw new java.io.InterruptedIOException();}
    }
    void forget(HttpURLConnection c){active.remove(c);}
    void cancel(Executor executor){
        cancelled=true;
        for(Future<?> job:jobs)job.cancel(true);
        jobs.clear();
        if(!active.isEmpty())executor.execute(()->{
            for(HttpURLConnection connection:active)connection.disconnect();
        });
    }
}
