package local.footballroom.tv;

import static org.junit.Assert.assertEquals;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class LineQualityTest {
    @Test public void usesMeasuredQualityAheadOfSourceLabels() {
        LiveSource.Stream original = stream("ori_m3u8","application/x-mpegURL");
        LiveSource.Stream high = stream("hd_m3u8","application/x-mpegURL");
        List<LiveSource.Stream> options = Arrays.asList(original, high);
        assertEquals(Arrays.asList(0,1),LineQuality.preferred(options,Collections.emptyMap()));
        assertEquals(Arrays.asList(1,0),LineQuality.preferred(options,
                Collections.singletonMap(original,new LineQuality(640,360,false))));
    }

    @Test public void prefersHlsAtEqualQuality() {
        LiveSource.Stream flv = stream("ori_flv","video/x-flv");
        LiveSource.Stream hls = stream("ori_m3u8","application/x-mpegURL");
        assertEquals(Arrays.asList(1,0),LineQuality.preferred(Arrays.asList(flv,hls),Collections.emptyMap()));
        assertEquals(Arrays.asList(1,0),LineQuality.preferred(Arrays.asList(flv,hls),
                Collections.singletonMap(flv,new LineQuality(1920,1080,false))));
    }

    @Test public void prefersFastMeasuredLineAndRetainsUnmeasuredBackups() {
        LiveSource.Stream slow = stream("1080p","application/x-mpegURL");
        LiveSource.Stream unknown = stream("720p","application/x-mpegURL");
        LiveSource.Stream fast = stream("480p","application/x-mpegURL");
        LiveSource.Stream backup = stream("备用","application/x-mpegURL");
        List<LiveSource.Stream> options = Arrays.asList(slow, unknown, fast, backup);
        Map<LiveSource.Stream,Long> speeds = new HashMap<>();
        speeds.put(slow, 200_000L);
        speeds.put(fast, 800_000L);
        LineQuality.sortByNetworkSpeed(options, speeds);
        assertEquals(Arrays.asList(fast, slow, unknown, backup), options);
    }

    private static LiveSource.Stream stream(String label,String protocol) {
        return new LiveSource.Stream(label,"https://example.test/live",protocol,null);
    }
}
