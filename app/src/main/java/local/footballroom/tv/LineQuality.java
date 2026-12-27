package local.footballroom.tv;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.common.DataReader;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.common.util.UriUtil;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser;
import androidx.media3.extractor.DefaultExtractorInput;
import androidx.media3.extractor.DummyTrackOutput;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.flv.FlvExtractor;
import androidx.media3.extractor.ts.TsExtractor;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class LineQuality {
    private static final Pattern HEIGHT = Pattern.compile("(?i)(\\d{3,4})\\s*p|\\d{3,4}\\s*[x×]\\s*(\\d{3,4})");
    final int width, height;
    final boolean adaptive;

    LineQuality(int width, int height, boolean adaptive) {
        this.width = width;
        this.height = height;
        this.adaptive = adaptive;
    }

    String display() {
        return (adaptive ? "最高 " : "") + width + "×" + height;
    }

    static List<Integer> preferred(List<LiveSource.Stream> streams, Map<LiveSource.Stream, LineQuality> known) {
        return preferred(streams,known,Collections.emptyMap());
    }

    static List<Integer> preferred(List<LiveSource.Stream> streams, Map<LiveSource.Stream, LineQuality> known,
                                   Map<LiveSource.Stream,Integer> ratings) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < streams.size(); i++) order.add(i);
        Map<LiveSource.Stream,LineQuality> ranked=new java.util.HashMap<>(known);
        // The paired HLS and FLV URLs describe the same video. Share the
        // measurement only for ranking, without labelling an untested line as tested.
        for(LiveSource.Stream s:streams){
            if(s.broadcastId.isEmpty()||known.containsKey(s))continue;
            for(LiveSource.Stream other:streams){
                if(s.broadcastId.equals(other.broadcastId)&&known.get(other)!=null
                        &&s.label.equals(other.label)&&sameRendition(s.url,other.url)){
                    ranked.put(s,known.get(other));break;
                }
            }
        }
        Collections.sort(order, (left, right) -> {
            LiveSource.Stream a = streams.get(left), b = streams.get(right);
            int quality = Integer.compare(height(b, ranked), height(a, ranked));
            if (quality != 0) return quality;
            int original=Boolean.compare(!b.broadcastId.isEmpty()&&"ori".equals(b.label),!a.broadcastId.isEmpty()&&"ori".equals(a.label));
            if(original!=0)return original;
            int stability = Integer.compare(ratings.getOrDefault(b,0),ratings.getOrDefault(a,0));
            if (stability != 0) return stability;
            int flv=Boolean.compare(!b.broadcastId.isEmpty()&&MimeTypes.VIDEO_FLV.equals(b.mimeType),!a.broadcastId.isEmpty()&&MimeTypes.VIDEO_FLV.equals(a.mimeType));
            if(flv!=0)return flv;
            int hls = Boolean.compare(MimeTypes.APPLICATION_M3U8.equals(b.mimeType),
                    MimeTypes.APPLICATION_M3U8.equals(a.mimeType));
            return hls != 0 ? hls : Boolean.compare(known.get(a) == null, known.get(b) == null);
        });
        return order;
    }

    private static boolean sameRendition(String a,String b){
        String suffix="https://pull.xzss.tv/";
        if(!a.startsWith(suffix)||!b.startsWith(suffix))return false;
        return a.replaceFirst("[.](flv|m3u8)(?=\\?|$)","").equals(b.replaceFirst("[.](flv|m3u8)(?=\\?|$)",""));
    }

    static void sortByNetworkSpeed(List<LiveSource.Stream> streams, Map<LiveSource.Stream, Long> speeds) {
        Collections.sort(streams, (a, b) -> Long.compare(
                speeds.containsKey(b) ? speeds.get(b) : 0L, speeds.containsKey(a) ? speeds.get(a) : 0L));
    }

    private static int height(LiveSource.Stream stream, Map<LiveSource.Stream, LineQuality> known) {
        LineQuality quality = known.get(stream);
        if (quality != null) return quality.height;
        String label = tier(stream.label);
        Matcher height = HEIGHT.matcher(label);
        if (height.find()) return Integer.parseInt(height.group(1) == null ? height.group(2) : height.group(1));
        if (label.toLowerCase(Locale.ROOT).contains("4k")) return 2160;
        if (label.contains("原画") || label.contains("超清")) return 1080;
        if (label.contains("高清")) return 720;
        if (label.contains("标清")) return 480;
        if (label.contains("流畅")) return 360;
        return 0;
    }

    static String tier(String name) {
        switch (name.split("_", 2)[0]) {
            case "ori": return "原画";
            case "ud": return "超清";
            case "hd": return "高清";
            case "sd": return "标清";
            case "ld": return "流畅";
            default: return name;
        }
    }

    static String advertised(LiveSource.Stream stream){
        if(!LebSource.isRtc(stream)&&!HaixingPortal.modern(stream.referer))return "分辨率待识别";
        switch(stream.label){
            case "ud":return "标称 1080P";
            case "hd":return "标称 720P";
            case "sd":return "标称 480P";
            case "ld":return "标称 360P";
            default:return "分辨率待识别";
        }
    }

    static String protocol(LiveSource.Stream stream) {
        if(LebSource.isRtc(stream))return "WebRTC";
        if (MimeTypes.APPLICATION_M3U8.equals(stream.mimeType)) return "HLS";
        if (MimeTypes.VIDEO_FLV.equals(stream.mimeType)) return "FLV";
        return "MP4";
    }

    static boolean canProbe(LiveSource.Stream stream) {
        return !LebSource.isRtc(stream)&&!MimeTypes.VIDEO_MP4.equals(stream.mimeType);
    }

    static LineQuality probe(LiveSource.Stream stream) throws IOException {
        if(LebSource.isRtc(stream))return null;
        if (MimeTypes.VIDEO_FLV.equals(stream.mimeType)) {
            return extract(stream.url, stream.referer, new FlvExtractor());
        }
        if (!MimeTypes.APPLICATION_M3U8.equals(stream.mimeType)) return null;
        HlsPlaylist first = playlist(stream.url, stream.referer);
        if (first instanceof HlsMultivariantPlaylist) {
            List<HlsMultivariantPlaylist.Variant> variants = ((HlsMultivariantPlaylist) first).variants;
            Format best = null;
            for (HlsMultivariantPlaylist.Variant variant : variants) {
                Format format = variant.format;
                if (format.width > 0 && format.height > 0 && (best == null || format.height > best.height)) {
                    best = format;
                }
            }
            if (best != null) return new LineQuality(best.width, best.height, variants.size() > 1);
            if (variants.size() != 1) return null;
            first = playlist(variants.get(0).url.toString(), stream.referer);
        }
        if (!(first instanceof HlsMediaPlaylist)) return null;
        List<HlsMediaPlaylist.Segment> segments = ((HlsMediaPlaylist) first).segments;
        if (segments.isEmpty()) return null;
        HlsMediaPlaylist.Segment segment = segments.get(segments.size() - 1);
        if (segment.hasGapTag || segment.fullSegmentEncryptionKeyUri != null || segment.drmInitData != null
                || segment.initializationSegment != null || segment.byteRangeLength != C.LENGTH_UNSET) return null;
        return extract(UriUtil.resolve(first.baseUri, segment.url), stream.referer, new TsExtractor(TsExtractor.MODE_HLS));
    }

    static long probeNetworkSpeed(LiveSource.Stream stream) throws IOException {
        return probeNetworkSpeed(stream,false);
    }
    static long probeNetworkSpeed(LiveSource.Stream stream,boolean warm) throws IOException {
        if(LebSource.isRtc(stream))return 0;
        final int limit = 128 * 1024;
        final long started = System.nanoTime();
        boolean carrier = stream.url.startsWith(TelevisionChannels.CCTV_ORIGIN) || TelevisionChannels.isCablePlaylist(stream.url);
        boolean reusable=false;
        String media = stream.url;
        long offset = 0;
        int length = limit;
        if (MimeTypes.APPLICATION_M3U8.equals(stream.mimeType)) {
            HlsPlaylist playlist = playlist(media, stream.referer, carrier);
            if (playlist instanceof HlsMultivariantPlaylist) {
                List<HlsMultivariantPlaylist.Variant> variants = ((HlsMultivariantPlaylist) playlist).variants;
                if (variants.isEmpty()) return 0;
                playlist = playlist(variants.get(0).url.toString(), stream.referer, carrier);
            }
            if (!(playlist instanceof HlsMediaPlaylist)) return 0;
            List<HlsMediaPlaylist.Segment> segments = ((HlsMediaPlaylist) playlist).segments;
            if (segments.isEmpty()) return 0;
            // The penultimate segment is less likely to still be publishing at a CDN edge.
            HlsMediaPlaylist.Segment segment = segments.get(Math.max(0, segments.size() - 2));
            if (segment.hasGapTag) return 0;
            reusable=warm&&segment.byteRangeLength==C.LENGTH_UNSET&&segment.fullSegmentEncryptionKeyUri==null&&segment.drmInitData==null;
            media = UriUtil.resolve(playlist.baseUri, segment.url);
            if (segment.byteRangeLength != C.LENGTH_UNSET) {
                length = (int) Math.min(limit, segment.byteRangeLength);
                offset = segment.byteRangeOffset;
            }
        }
        if (Thread.currentThread().isInterrupted() || length < 32 * 1024) return 0;
        HttpURLConnection connection = open(media, stream.referer, carrier);
        connection.setRequestProperty("Range", "bytes=" + offset + "-" + (offset + length - 1));
        try (InputStream input = connection.getInputStream()) {
            String type = connection.getContentType();
            if (type != null) {
                type = type.toLowerCase(Locale.ROOT);
                if (type.startsWith("text/html") || type.contains("json")) return 0;
            }
            byte[] buffer = new byte[length];
            int total = 0;
            while (total < length && !Thread.currentThread().isInterrupted()) {
                int read = input.read(buffer,total,length-total);
                if (read == -1) break;
                total += read;
            }
            if (total < 32 * 1024 || Thread.currentThread().isInterrupted()) return 0;
            if(reusable&&total==limit&&connection.getResponseCode()==206){
                String range=connection.getHeaderField("Content-Range");
                if(range!=null&&range.startsWith("bytes 0-131071/"))try{
                    if(Long.parseLong(range.substring(range.indexOf('/')+1))>total)
                        NeighborData.save(media,buffer,android.os.SystemClock.elapsedRealtime());
                }catch(NumberFormatException ignored){}
            }
            return total * 1_000_000_000L / Math.max(1L, System.nanoTime() - started);
        } finally {
            connection.disconnect();
        }
    }

    private static HlsPlaylist playlist(String address, String referer) throws IOException {
        return playlist(address, referer, false);
    }

    private static HlsPlaylist playlist(String address, String referer, boolean carrier) throws IOException {
        HttpURLConnection connection = open(address, referer, carrier);
        try (InputStream in = connection.getInputStream(); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] bytes = new byte[4096];
            int count;
            while ((count = in.read(bytes)) != -1) {
                if (buffer.size() + count > 128 * 1024 || Thread.currentThread().isInterrupted()) throw new IOException();
                buffer.write(bytes, 0, count);
            }
            return new HlsPlaylistParser().parse(Uri.parse(connection.getURL().toString()),
                    new ByteArrayInputStream(buffer.toByteArray()));
        } finally {
            connection.disconnect();
        }
    }

    private static LineQuality extract(String address, String referer, Extractor extractor) throws IOException {
        HttpURLConnection connection = open(address, referer);
        connection.setRequestProperty("Range", "bytes=0-163839");
        try (InputStream in = connection.getInputStream()) {
            DataReader limited = new DataReader() {
                int remaining = 160 * 1024;
                @Override public int read(byte[] target, int offset, int length) throws IOException {
                    if (length == 0) return 0;
                    if (remaining == 0 || Thread.currentThread().isInterrupted()) return C.RESULT_END_OF_INPUT;
                    int read = in.read(target, offset, Math.min(length, remaining));
                    if (read > 0) remaining -= read;
                    return read;
                }
            };
            VideoFormat video = new VideoFormat();
            extractor.init(video);
            DefaultExtractorInput input = new DefaultExtractorInput(limited, 0, C.LENGTH_UNSET);
            if (!extractor.sniff(input)) return null;
            input.resetPeekPosition();
            PositionHolder position = new PositionHolder();
            while (video.quality == null && extractor.read(input, position) == Extractor.RESULT_CONTINUE) { }
            return video.quality;
        } finally {
            extractor.release();
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(String address, String referer) throws IOException {
        return open(address, referer, false);
    }

    private static HttpURLConnection open(String address, String referer, boolean carrier) throws IOException {
        URL target = new URL(address);
        boolean carrierHttp = carrier && "http".equals(target.getProtocol())
                && (address.startsWith(TelevisionChannels.CCTV_ORIGIN)
                || TelevisionChannels.isCablePlaylist(address) || TelevisionChannels.isCableSegment(target)
                || target.getHost().matches("39\\.135\\.133\\.\\d{1,3}"));
        if ((!carrierHttp && !"https".equals(target.getProtocol())) || target.getUserInfo() != null) throw new IOException();
        HttpURLConnection connection = (HttpURLConnection) target.openConnection();
        connection.setConnectTimeout(2000);
        connection.setReadTimeout(2000);
        connection.setRequestProperty("User-Agent", LiveSource.DESKTOP_AGENT);
        if (referer != null) connection.setRequestProperty("Referer", referer);
        return connection;
    }

    private static final class VideoFormat implements ExtractorOutput, TrackOutput {
        private final TrackOutput discard = new DummyTrackOutput();
        private LineQuality quality;

        @Override public TrackOutput track(int id, int type) { return type == C.TRACK_TYPE_VIDEO ? this : discard; }
        @Override public void endTracks() {}
        @Override public void seekMap(SeekMap map) {}

        @Override public void format(Format format) {
            if (format.width > 0 && format.height > 0) quality = new LineQuality(format.width, format.height, false);
        }
        @Override public int sampleData(DataReader data, int length, boolean allowEnd, int part) throws IOException {
            return discard.sampleData(data, length, allowEnd, part);
        }
        @Override public void sampleData(ParsableByteArray data, int length, int part) {
            discard.sampleData(data, length, part);
        }
        @Override public void sampleMetadata(long time, int flags, int size, int offset, CryptoData crypto) {}
    }
}
