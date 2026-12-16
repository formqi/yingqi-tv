package local.footballroom.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.util.*;

final class VodPosters {
    private static final long LIMIT=48L*1024*1024;
    private static final long WEEK=7L*86400000;

    static synchronized long storage(File root,boolean clear) {
        File[] files=new File(root,"vod-posters").listFiles();
        long bytes=0;
        if (files!=null) for (File f:files) {
            if (!f.getName().endsWith(".jpg")) continue;
            if (!clear || !f.delete()) bytes+=f.length();
        }
        return bytes;
    }

    static Bitmap load(File root,String url) {
        File dir=new File(root,"vod-posters");
        File file=new File(dir,UUID.nameUUIDFromBytes(url.getBytes(java.nio.charset.StandardCharsets.UTF_8))+".jpg");
        if (file.isFile() && System.currentTimeMillis()-file.lastModified()<WEEK) {
            Bitmap image=BitmapFactory.decodeFile(file.getPath());
            if (image!=null) return image;
        }
        Bitmap image=PosterCache.fetch(url);
        if (image==null) return file.isFile()?BitmapFactory.decodeFile(file.getPath()):null;
        synchronized (VodPosters.class) {
            dir.mkdirs();
            File tmp=new File(dir,"pending");
            try {
                try (OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))) {
                    if (!image.compress(Bitmap.CompressFormat.JPEG,87,out)) return image;
                }
                if (tmp.renameTo(file)) trim(dir.listFiles());
            } catch (IOException ignored) {
            } finally { tmp.delete(); }
        }
        return image;
    }

    private static void trim(File[] files) {
        if (files==null) return;
        long bytes=0;
        Map<File,Long> times=new HashMap<>();
        for (File f:files) bytes+=f.length();
        if (bytes<=LIMIT) return;
        for (File f:files) times.put(f,f.lastModified());
        Arrays.sort(files,(a,b)->Long.compare(times.get(a),times.get(b)));
        for (File f:files) {
            long size=f.length();
            if (f.delete()) bytes-=size;
            if (bytes<LIMIT*9/10) break;
        }
    }
}
