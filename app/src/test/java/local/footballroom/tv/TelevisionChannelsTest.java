package local.footballroom.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.List;
import org.junit.Test;

public class TelevisionChannelsTest {
    @Test public void importsUniqueHttpsChannelsAndPreservesNames() {
        List<TelevisionChannels.Channel> channels = TelevisionChannels.parse("\uFEFF#EXTM3U\r\n"
                + "#EXTINF:-1 tvg-name=\"News, Sports\",新闻,体育\r\nhttps://example.com/live.m3u8?quality=hd\r\n"
                + "#EXTINF:-1,重复\r\nhttps://example.com/live.m3u8?quality=hd\r\n"
                + "#EXTINF:-1,无效\r\nhttp://example.com/no.m3u8\r\n"
                + "https://example.com/tv.flv\r\n");
        assertEquals(2, channels.size());
        assertEquals("新闻,体育", channels.get(0).name);
        assertEquals("频道 2", channels.get(1).name);
    }

    @Test public void doesNotImportAnHlsManifestAsAChannelList() {
        assertTrue(TelevisionChannels.parse("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000\n"
                + "https://example.com/playlist.m3u8\n").isEmpty());
    }
}
