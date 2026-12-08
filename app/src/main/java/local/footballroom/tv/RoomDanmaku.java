package local.footballroom.tv;

import android.os.Handler;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class RoomDanmaku {
    interface Feed {
        List<KqtDanmaku.Message> recent() throws Exception;
    }

    private final ExoPlayer player;
    private final DanmakuView view;
    private final Handler main;
    private final ExecutorService network;
    private final Feed feed;
    private final DanmakuTimeline clock = new DanmakuTimeline();
    private final Timeline.Window window = new Timeline.Window();
    private boolean enabled;
    private Future<?> fetch;
    private int generation;

    RoomDanmaku(ExoPlayer player, DanmakuView view, Handler main,
                ExecutorService network, Feed feed) {
        this.player = player;
        this.view = view;
        this.main = main;
        this.network = network;
        this.feed = feed;
    }

    void enable() {
        if (enabled) return;
        enabled = true;
        update.run();
        poll.run();
    }

    void disable() {
        enabled = false;
        generation++;
        main.removeCallbacks(update);
        main.removeCallbacks(poll);
        if (fetch != null) fetch.cancel(true);
        fetch = null;
        view.clear();
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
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
                    if (!enabled || request != generation) return;
                    if (result != null) view.submit(result, System.currentTimeMillis());
                    main.postDelayed(this, result == null ? 5500 : 2400);
                });
            });
        }
    };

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
                if (player.getPlaybackState() != Player.STATE_READY) {
                    view.updateTime(DanmakuTimeline.UNKNOWN);
                } else if (player.isPlaying()) {
                    long time = clock.frameTime(absoluteTime ? window.windowStartTimeMs : DanmakuTimeline.UNKNOWN,
                            start, player.getCurrentPosition(), now);
                    view.updateTime(time);
                }
            }
            main.postDelayed(this, 50);
        }
    };
}
