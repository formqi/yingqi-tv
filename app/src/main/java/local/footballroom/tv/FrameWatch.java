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
    private int frames,stuck,missing;
    private StreamHealth health=new StreamHealth();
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
        stuck=missing=frames=0; health=new StreamHealth();
        position=-1;
    }
    public void run(){
        DecoderCounters counters=player.getVideoDecoderCounters();
        if(counters!=null)counters.ensureUpdated();
        int count=counters==null?0:counters.renderedOutputBufferCount;
        long now=player.getCurrentPosition();
        boolean frozen=health.frozen(player.isPlaying() && player.getVideoFormat()!=null
                && counters!=null && position>=0 && now>position,count,frames);
        boolean playing=player.isPlaying()&&!player.isTunnelingEnabled();
        stuck=playing&&position>=0&&now==position&&frames==count?stuck+1:0;
        missing=playing&&player.getVideoFormat()!=null&&count==0?missing+1:0;
        frozen=playing&&(frozen||stuck>=5||missing>=5);
        if(frozen)stuck=missing=0;
        frames=count;
        position=now;
        handler.postDelayed(this,2000);
        if(frozen)recover.run();
    }
}
