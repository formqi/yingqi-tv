package local.footballroom.tv;

import android.os.Handler;
import android.os.SystemClock;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;

/** Lifetime belongs to one playback session, including recovery timers. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class LiveMonitor implements AnalyticsListener,Player.Listener {
    final ExoPlayer player;
    private final Handler main=new Handler(android.os.Looper.getMainLooper());
    private final long opened=SystemClock.elapsedRealtime();
    private final boolean adaptive;
    private boolean reduced;
    private long previous;
    int stalls;
    long firstMs;
    String decoder="等待视频";
    LiveMonitor(ExoPlayer p,boolean adapt){
        player=p;
        adaptive=adapt;
        p.addAnalyticsListener(this);
        p.addListener(this);
    }
    @Override public void onVideoDecoderInitialized(EventTime t,String name,long timestamp,long duration){
        decoder=name;
    }
    @Override public void onRenderedFirstFrame(){
        if(firstMs==0)firstMs=Math.max(1,SystemClock.elapsedRealtime()-opened);
    }
    @Override public void onPlaybackStateChanged(int state){
        if(!adaptive || state!=Player.STATE_READY)main.removeCallbacks(restore);
        if(state==Player.STATE_BUFFERING && firstMs>0 && player.getPlayWhenReady()){
            long now=SystemClock.elapsedRealtime();
            stalls++;
            Format format=player.getVideoFormat();
            if(adaptive && !reduced && previous>0 && now-previous<30000 && format!=null && format.height>480){
                boolean lower=false;
                int cap=format.height>720?720:480;
                for(Tracks.Group g:player.getCurrentTracks().getGroups()){
                    if(g.getType()!=C.TRACK_TYPE_VIDEO || !g.isAdaptiveSupported())continue;
                    for(int i=0;i<g.length;i++){
                        int h=g.getTrackFormat(i).height;
                        if(g.isTrackSupported(i)&&h>0&&h<=cap)lower=true;
                    }
                }
                if(lower){
                    reduced=true;
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                            .setMaxVideoSize(Integer.MAX_VALUE,cap).build());
                }
            }
            previous=now;
        }
        if(state==Player.STATE_READY && reduced)schedule();
    }
    @Override public void onIsPlayingChanged(boolean playing){
        if(playing&&reduced)schedule();else main.removeCallbacks(restore);
    }
    private void schedule(){
        main.removeCallbacks(restore);
        main.postDelayed(restore,45000);
    }
    private final Runnable restore=this::restoreQuality;
    private void restoreQuality(){
        if(!player.isPlaying())return;
        reduced=false;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearVideoSizeConstraints().build());
    }
    HlsSegmentClock segments;
    long estimateDelay(){
        Object manifest=player.getCurrentManifest();
        if(segments==null || !(manifest instanceof androidx.media3.exoplayer.hls.HlsManifest))return -1;
        androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist playlist=
                ((androidx.media3.exoplayer.hls.HlsManifest)manifest).mediaPlaylist;
        long now=System.currentTimeMillis();
        long offset=segments.offset(playlist,now);
        if(offset==DanmakuTimeline.UNKNOWN || playlist.hasEndTag)return -1;
        return StreamHealth.delay(now,playlist.startTimeUs/1000+player.getCurrentPosition()+offset);
    }
    void close(){
        main.removeCallbacks(restore);
        player.removeListener(this);
        player.removeAnalyticsListener(this);
    }
}
