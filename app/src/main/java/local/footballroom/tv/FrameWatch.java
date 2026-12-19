package local.footballroom.tv;

import android.os.Handler;
import android.os.Looper;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.DecoderCounters;

// Only count stalled frames while the playback clock advances.
final class FrameWatch implements Runnable {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private Runnable recover;
    private long position;
    private int frames,misses;
    void start(ExoPlayer session,Runnable action){
        stop();
        player=session;
        recover=action;
        handler.postDelayed(this,2000);
    }
    void stop(){
        handler.removeCallbacks(this);
        player=null;
        recover=null;
        misses=frames=0;
        position=-1;
    }
    public void run(){
        DecoderCounters counters=player.getVideoDecoderCounters();
        if(counters!=null)counters.ensureUpdated();
        int count=counters==null?0:counters.renderedOutputBufferCount;
        long now=player.getCurrentPosition();
        if(player.isPlaying() && player.getVideoFormat()!=null && count>0 && count==frames && now>position)
            misses++;
        else misses=0;
        frames=count;
        position=now;
        handler.postDelayed(this,2000);
        if(misses>=4){misses=0;recover.run();}
    }
}
