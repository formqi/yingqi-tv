package local.footballroom.tv;

import android.app.*;
import android.os.SystemClock;
import android.widget.TextView;
import androidx.media3.common.Format;
import androidx.media3.exoplayer.ExoPlayer;
import java.util.Locale;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PlaybackInfo implements Runnable {
    private final TextView view;
    private final LiveMonitor monitor;
    private final ExoPlayer player;
    private final RoomLoadingView.LineTransfer transfer;
    private long last,bytes,windowAt,windowBytes,mediaAt;
    private String measured="采样中";
    private int frames;
    private YingqiDialog dialog;

    PlaybackInfo(Activity host,ExoPlayer player,RoomLoadingView.LineTransfer transfer,LiveMonitor monitor) {
        this.monitor=monitor;
        this.player=player;
        this.transfer=transfer;
        view=TvDesign.text(host,"",17,TvDesign.TEXT);
        int pad=TvDesign.dp(host,24);
        view.setPadding(pad,pad/2,pad,pad);
        view.setLineSpacing(pad/3,1);
        dialog=new YingqiDialog.Builder(host).setTitle("播放信息").setView(view).setPositiveButton("关闭",null).show();
        dialog.setOnDismissListener(d->view.removeCallbacks(this));
        run();
    }

    void close() { dialog.dismiss(); }

    @Override public void run() {
        Format format=player.getVideoFormat();
        long now=SystemClock.elapsedRealtime(), total=transfer.bytes();
        long elapsed=now-last;
        androidx.media3.exoplayer.DecoderCounters counters=player.getVideoDecoderCounters();
        if(counters!=null) counters.ensureUpdated();
        int rendered=counters==null?0:counters.renderedOutputBufferCount;
        String fps=last==0 || counters==null || rendered<frames || elapsed<=0 ? "—" :
                String.format(Locale.ROOT,"%.1f fps",1000.0*(rendered-frames)/elapsed);
        String speed=last==0 || elapsed<=0?"—":String.format(Locale.ROOT,"%.0f KB/s",(total-bytes)*1000.0/elapsed/1024);
        long edge=player.getCurrentPosition()+player.getTotalBufferedDuration();
        if(windowAt==0||edge<mediaAt||total<windowBytes){
            windowAt=now;mediaAt=edge;windowBytes=total;
        }else if(now-windowAt>=5000&&edge-mediaAt>1000&&total>windowBytes){
            measured=String.format(Locale.ROOT,"%.2f Mbps",.008*(total-windowBytes)/(edge-mediaAt));
            windowAt=now;mediaAt=edge;windowBytes=total;
        }
        String size=format!=null && format.width>0 && format.height>0 ? format.width+" × "+format.height : "—";
        String bitrate=format!=null && format.bitrate>0?String.format(Locale.ROOT,"%.2f Mbps",format.bitrate/1e6):"来源未提供";
        String codec=format==null?"—":format.codecs!=null?format.codecs:String.valueOf(format.sampleMimeType);
        long delay=player.getCurrentLiveOffset();
        boolean estimate=delay<0;
        if(estimate)delay=monitor.estimateDelay();
        String latency=delay<0?"未知":String.format(Locale.ROOT,estimate?"约 %.1f 秒（分片估算）":"%.1f 秒",delay/1000.0);
        String hdr="—";
        if(format!=null&&format.colorInfo!=null){
            int t=format.colorInfo.colorTransfer;
            hdr=t==androidx.media3.common.C.COLOR_TRANSFER_ST2084?"HDR · PQ":
                    t==androidx.media3.common.C.COLOR_TRANSFER_HLG?"HDR · HLG":t<=0?"—":"SDR";
        }
        String nominal=format==null||format.frameRate<=0?"—":String.format(Locale.ROOT,"%.2f fps",format.frameRate);
        view.setText("动态范围    "+hdr+"    ·    视频帧率 "+nominal+
                "\n播放模式    "+(player.isTunnelingEnabled()?"硬件隧道":"常规")+"    ·    屏幕 "+
                (view.getDisplay()==null?"—":String.format(Locale.ROOT,"%.1f Hz",view.getDisplay().getRefreshRate()))+"\n解码器    "+monitor.decoder+"\n首帧    "+(monitor.firstMs==0?"等待中":monitor.firstMs+" ms")+"    ·    缓冲 "+monitor.stalls+" 次\n视频编码    "+codec+"\n分辨率    "+size+"\n渲染帧率    "+fps+"\n视频标称码率    "+bitrate+
                "\n音视频码率估算    "+measured+"    ·    接收 "+speed+"\n已缓冲    "+String.format(Locale.ROOT,"%.1f 秒",player.getTotalBufferedDuration()/1000.0)+(player.isCurrentMediaItemLive()||latency.startsWith("约")?"\n直播延迟    "+latency:"")+
                "\n累计丢帧    "+(counters==null?"—":counters.droppedBufferCount));
        last=now; bytes=total; frames=rendered;
        view.postDelayed(this,1000);
    }
}
