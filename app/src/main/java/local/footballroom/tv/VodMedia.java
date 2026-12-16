package local.footballroom.tv;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import java.util.Collections;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class VodMedia extends androidx.media3.exoplayer.DefaultLoadControl {
    // Let Media3 read across playlist boundaries without a second player or file cache.
    volatile boolean approachingNext;
    final int ceiling;
    VodMedia(boolean small){ ceiling=(small?20:48)*1024*1024; }
    @Override public boolean shouldContinueLoading(long position,long buffered,float speed){
        if(getAllocator().getTotalBytesAllocated()>=ceiling && buffered>5000000L)return false;
        if(approachingNext && buffered<60000000L)return true;
        return super.shouldContinueLoading(position,buffered,speed);
    }
    static Bitmap frame(String url,long ms){
        if(!VodCatalog.secure(url)) return null;
        MediaMetadataRetriever r=new MediaMetadataRetriever();
        try {
            r.setDataSource(url,Collections.emptyMap());
            if(android.os.Build.VERSION.SDK_INT>=27)
                return r.getScaledFrameAtTime(ms*1000,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,240,135);
            Bitmap raw=r.getFrameAtTime(ms*1000,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            return raw==null?null:Bitmap.createScaledBitmap(raw,240,135,true);
        }catch(Exception ignored){return null;}
        finally { try{r.release();}catch(Exception ignored){} }
    }
}
