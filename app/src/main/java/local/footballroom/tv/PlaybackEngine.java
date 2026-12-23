package local.footballroom.tv;

import android.content.Context;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.audio.*;
import androidx.media3.common.C;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class PlaybackEngine extends DefaultRenderersFactory {
    private final int delay;
    PlaybackEngine(Context c,int ms){
        super(c);
        delay=Math.max(-500,Math.min(500,ms));
        setEnableDecoderFallback(true);
    }
    @Override protected AudioSink buildAudioSink(Context c,boolean floating,boolean params){
        AudioSink sink=super.buildAudioSink(c,floating,params);
        if(delay==0||sink==null)return sink;
        // The video renderer follows the audio clock. Positive values advance video.
        return new ForwardingAudioSink(sink){
            @Override public long getCurrentPositionUs(boolean ended){
                long value=super.getCurrentPositionUs(ended);
                return value==AudioSink.CURRENT_POSITION_NOT_SET?value:Math.max(0,value+1000L*delay);
            }
        };
    }
    static final class Elastic extends DefaultLoadControl {
        private final int normal,limit;
        private long boostUntil;
        Elastic(int[] values,boolean lite){
            super(new androidx.media3.exoplayer.upstream.DefaultAllocator(true,C.DEFAULT_BUFFER_SEGMENT_SIZE),
                values[0],lite?22000:42000,values[2],values[3],C.LENGTH_UNSET,true,0,false);
            normal=values[1];limit=lite?22000:42000;
        }
        @Override public boolean shouldStartPlayback(androidx.media3.common.Timeline timeline,
                androidx.media3.exoplayer.source.MediaSource.MediaPeriodId period,long buffered,float speed,
                boolean rebuffering,long target){
            if(rebuffering)boostUntil=android.os.SystemClock.elapsedRealtime()+45000;
            return super.shouldStartPlayback(timeline,period,buffered,speed,rebuffering,target);
        }
        @Override public boolean shouldContinueLoading(long pos,long buffered,float speed){
            int ceiling=android.os.SystemClock.elapsedRealtime()<boostUntil?limit:normal;
            return buffered<ceiling*1000L&&super.shouldContinueLoading(pos,buffered,speed);
        }
    }
    static int[] buffer(boolean lite,boolean fragile,boolean fast){
        if(fragile)return new int[]{15000,lite?22000:42000,2300,5500};
        if(fast)return new int[]{6000,lite?12000:20000,950,2300};
        return new int[]{lite?8000:15000,lite?16000:32000,1400,3500};
    }
}
