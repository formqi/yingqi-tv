package local.footballroom.tv;

import android.os.Handler;
import android.util.Log;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.Consumer;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class RoomDanmaku {
    interface Feed {
        List<KqtDanmaku.Message> recent() throws Exception;
    }

    interface Source {
        void start(Consumer<List<KqtDanmaku.Message>> receiver);
        void stop();
    }

    private final ExoPlayer player;
    private final DanmakuView view;
    private final Handler main;
    private final Source source;
    private final HlsSegmentClock segments;
    private final DanmakuTimeline clock = new DanmakuTimeline();
    private final Timeline.Window window = new Timeline.Window();
    private boolean enabled;
    private boolean reportedClock;
    RoomDanmaku(ExoPlayer player, DanmakuView view, Handler main,
                Source source, HlsSegmentClock segments) {
        this.player = player;
        this.view = view;
        this.main = main;
        this.source = source;
        this.segments = segments;
    }

    void enable() {
        if (enabled) return;
        enabled = true;
        update.run();
        source.start(batch -> view.submit(batch, System.currentTimeMillis()));
    }

    void disable() {
        if(!enabled)return;
        enabled = false;
        main.removeCallbacks(update);
        source.stop();
        view.clear();
    }

    static Source polling(Handler main, ExecutorService network, Feed feed) {
        return new Source() {
            private Consumer<List<KqtDanmaku.Message>> receiver;
            private Future<?> fetch;
            private int generation;
            private final Runnable poll = this::fetch;

            @Override public void start(Consumer<List<KqtDanmaku.Message>> receiver) {
                this.receiver = receiver;
                fetch();
            }

            @Override public void stop() {
                generation++;
                main.removeCallbacks(poll);
                if (fetch != null) fetch.cancel(true);
                fetch = null;
                receiver = null;
            }

            private void fetch() {
                int request = generation;
                fetch = network.submit(() -> {
                    List<KqtDanmaku.Message> batch = null;
                    try {
                        batch = feed.recent();
                    } catch (Exception ignored) {
                        // A temporary chat failure must not interrupt video playback.
                    }
                    List<KqtDanmaku.Message> result = batch;
                    main.post(() -> {
                        if (request != generation) return;
                        if (result != null) receiver.accept(result);
                        main.postDelayed(poll, result == null ? 5500 : 2400);
                    });
                });
            }
        };
    }

    private final Runnable update = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            Object manifest = player.getCurrentManifest();
            Timeline timeline = player.getCurrentTimeline();
            if (manifest instanceof HlsManifest && !timeline.isEmpty()) {
                HlsMediaPlaylist playlist = ((HlsManifest) manifest).mediaPlaylist;
                long start = playlist.startTimeUs / 1000;
                timeline.getWindow(player.getCurrentMediaItemIndex(), window);
                boolean absoluteTime = playlist.hasProgramDateTime && window.windowStartTimeMs != C.TIME_UNSET;
                if (!absoluteTime && !playlist.hasEndTag) {
                    clock.observe(playlist.getEndTimeUs() / 1000, now);
                }
                if (player.getPlaybackState() != Player.STATE_READY || !player.isPlaying()) {
                    view.updateTime(DanmakuTimeline.UNKNOWN);
                } else {
                    long position = player.getCurrentPosition();
                    long offset = absoluteTime || segments == null ? DanmakuTimeline.UNKNOWN : segments.offset(playlist, now);
                    long time = offset == DanmakuTimeline.UNKNOWN
                            ? clock.frameTime(absoluteTime ? window.windowStartTimeMs : DanmakuTimeline.UNKNOWN, start, position, now)
                            : start + position + offset;
                    if (offset != DanmakuTimeline.UNKNOWN && !reportedClock) {
                        reportedClock = true;
                        Log.i("YingqiTV", "Haixing chat: segment clock ready, estimated video lag " + (now - time) + " ms");
                    }
                    view.updateTime(time);
                }
            } else if(player.isPlaying() && player.getPlaybackState()==Player.STATE_READY){
                // Progressive FLV lacks a playlist clock. Approximate the live edge by buffered time.
                view.updateTime(now-Math.min(30000L,Math.max(0L,player.getTotalBufferedDuration())));
            } else {
                view.updateTime(DanmakuTimeline.UNKNOWN);
            }
            main.postDelayed(this, 100);
        }
    };
}
