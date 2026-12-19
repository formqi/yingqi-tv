package local.footballroom.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.util.LruCache;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class PosterCache {
    interface Target { void show(Bitmap bitmap); }
    private static final int MAX_IMAGE_BYTES = 1_500_000;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(32));
    private final Map<String,List<WeakReference<Target>>> pending = new HashMap<>();
    private final LruCache<String,Bitmap> images = new LruCache<String,Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String key,Bitmap value) { return value.getByteCount(); }
    };
    private final LruCache<String,Long> misses = new LruCache<>(128);
    private final Handler main;

    PosterCache(Handler main) { this.main = main; }

    void load(String address, Target view) {
        if (!address.startsWith("https://")) return;
        Bitmap cached = images.get(address);
        if (cached != null) {
            view.show(cached);
            return;
        }
        Long failure = misses.get(address);
        if (failure != null && android.os.SystemClock.elapsedRealtime() - failure < 60_000) return;
        List<WeakReference<Target>> waiters = pending.get(address);
        if (waiters != null) {
            waiters.add(new WeakReference<>(view));
            return;
        }
        List<WeakReference<Target>> waiting = new ArrayList<>();
        waiting.add(new WeakReference<>(view));
        pending.put(address,waiting);
        try {
            worker.execute(() -> {
                Bitmap image = fetch(address);
                main.post(() -> {
                    List<WeakReference<Target>> targets = pending.remove(address);
                    if (targets == null) return;
                    if (image == null) {
                        misses.put(address,android.os.SystemClock.elapsedRealtime());
                        return;
                    }
                    images.put(address,image);
                    for (WeakReference<Target> item : targets) {
                        Target target = item.get();
                        if (target != null) target.show(image);
                    }
                });
            });
        } catch (RejectedExecutionException full) {
            pending.remove(address);
        }
    }

    void trim(){images.trimToSize(images.maxSize()/3);}
    void close() {
        worker.shutdownNow();
        pending.clear();
        images.evictAll();
        misses.evictAll();
    }

    static Bitmap fetch(String address) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(address);
            if (url.getUserInfo() != null) return null;
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(3500);
            connection.setReadTimeout(3500);
            connection.setRequestProperty("User-Agent",LiveSource.DESKTOP_AGENT);
            if (url.getHost().endsWith(".doubanio.com")) {
                connection.setRequestProperty("Referer","https://movie.douban.com/");
                connection.setReadTimeout(6500);
            }
            byte[] bytes;
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                for (int count; (count = in.read(buffer)) != -1;) {
                    if (out.size() + count > MAX_IMAGE_BYTES) return null;
                    out.write(buffer,0,count);
                }
                bytes = out.toByteArray();
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
            if (options.outWidth <= 0 || options.outHeight <= 0 || options.outWidth > 8192 || options.outHeight > 8192) return null;
            options.inSampleSize = 1;
            while (Math.max(options.outWidth,options.outHeight) / options.inSampleSize > 520) options.inSampleSize *= 2;
            options.inJustDecodeBounds = false;
            return BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        } catch (Exception ex) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
