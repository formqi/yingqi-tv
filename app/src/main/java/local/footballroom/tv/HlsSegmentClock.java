package local.footballroom.tv;

import androidx.media3.common.util.UriUtil;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class HlsSegmentClock implements TransferListener {
    private final Map<String, Long> published = new LinkedHashMap<>();

    @Override public void onTransferInitializing(DataSource source, DataSpec data, boolean network) {}
    @Override public void onBytesTransferred(DataSource source, DataSpec data, boolean network, int bytes) {}
    @Override public void onTransferEnd(DataSource source, DataSpec data, boolean network) {}

    @Override public synchronized void onTransferStart(DataSource source, DataSpec data, boolean network) {
        String path = data.uri.getPath();
        if (!network || path == null || !path.endsWith(".ts")) return;
        for (Map.Entry<String, List<String>> header : source.getResponseHeaders().entrySet()) {
            if (!"Last-Modified".equalsIgnoreCase(header.getKey()) || header.getValue().isEmpty()) continue;
            try {
                long timestamp = ZonedDateTime.parse(header.getValue().get(0), DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant().toEpochMilli();
                long age = System.currentTimeMillis() - timestamp;
                if (age < -3000 || age > 120000) return;
                published.put(data.uri.toString(), timestamp);
                if (published.size() > 24) published.remove(published.keySet().iterator().next());
            } catch (DateTimeParseException ignored) {
                // Use playlist observations when the CDN does not provide a usable timestamp.
            }
            return;
        }
    }

    synchronized long offset(HlsMediaPlaylist playlist, long now) {
        for (int i = playlist.segments.size() - 1; i >= 0; i--) {
            HlsMediaPlaylist.Segment segment = playlist.segments.get(i);
            Long timestamp = published.get(UriUtil.resolve(playlist.baseUri, segment.url));
            if (timestamp == null || now - timestamp > 15000) continue;
            long end = (playlist.startTimeUs + segment.relativeStartTimeUs + segment.durationUs) / 1000;
            return timestamp - end;
        }
        return DanmakuTimeline.UNKNOWN;
    }
}
