package local.footballroom.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.Arrays;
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

    @Test public void publicFeedFiltersBeforeApplyingTheChannelLimit() {
        StringBuilder playlist = new StringBuilder("#EXTM3U\n");
        for (int i = 0; i < 175; i++) {
            playlist.append("#EXTINF:-1,第三方\nhttps://stream.hrbtv.net.example.com/")
                    .append(i).append(".m3u8\n");
        }
        playlist.append("#EXTINF:-1,会过期的线路\nhttps://stream.hrbtv.net/signed.m3u8?_upt=1\n")
                .append("#EXTINF:-1,Hebei TV (2160p)\nhttps://event.pull.hebtv.com/live/live101.m3u8\n")
                .append("#EXTINF:-1,重复\nhttps://event.pull.hebtv.com/live/live101.m3u8\n");
        List<TelevisionChannels.Channel> channels = TelevisionChannels.parsePublic(playlist.toString());
        assertEquals(1, channels.size());
        assertEquals("河北卫视", channels.get(0).name);
    }

    @Test public void groupsTheSameStationButKeepsDistinctAddressesAndChannels() {
        List<TelevisionChannels.Station> stations = TelevisionChannels.groupStations(Arrays.asList(
                new TelevisionChannels.Channel("CCTV-5 体育", "https://a.test/5.m3u8"),
                new TelevisionChannels.Channel("CCTV5 (1080p)", "https://b.test/5.m3u8"),
                new TelevisionChannels.Channel("旧标题", "https://a.test/5.m3u8"),
                new TelevisionChannels.Channel("CCTV ５ +", "https://a.test/5plus.m3u8"),
                new TelevisionChannels.Channel("CCTV-4 国际", "https://a.test/4.m3u8"),
                new TelevisionChannels.Channel("CCTV-4 国际（欧洲）", "https://a.test/4e.m3u8")));
        assertEquals(4, stations.size());
        assertEquals("CCTV-5 体育", stations.get(0).name);
        assertEquals(2, stations.get(0).addresses.size());
        assertEquals("cctv-5+", stations.get(1).key);
        assertEquals("cctv-4-europe", stations.get(3).key);
    }

    @Test public void acceptsTheNamedSatellitePlaylistWithoutAMediaSuffix() {
        String playlist = "#EXTM3U\n#EXTINF:-1,安徽卫视\nhttps://live.yormb.cn/?id=ahws\n"
                + "#EXTINF:-1,其他\nhttps://example.com/?id=ahws\n";
        assertEquals(1, TelevisionChannels.parse(playlist).size());
    }

    @Test public void vbskycnMatchesReviewedStationPathsBeforeTheChannelLimit() throws Exception {
        org.json.JSONArray rules = new org.json.JSONArray("[[\"东方卫视4K\",\"东方卫视\",\"https://broadcast.test/148/3/\"]]");
        StringBuilder playlist = new StringBuilder("#EXTM3U\n");
        for (int i = 0; i < 160; i++) {
            playlist.append("#EXTINF:-1,其他\nhttps://unknown.test/").append(i).append(".m3u8\n");
        }
        playlist.append("#EXTINF:-1,东方卫视4K\nhttps://broadcast.test/148/3/replay.mp4\n")
                .append("#EXTINF:-1,东方卫视4K\nhttps://broadcast.test/148/3/../wrong.m3u8\n")
                .append("#EXTINF:-1,东方卫视4K\nhttps://broadcast.test.example.com/148/3/wrong.m3u8\n")
                .append("#EXTINF:-1,东方卫视4K\nhttp://broadcast.test/148/3/live.m3u8\n");
        List<TelevisionChannels.Channel> result = TelevisionChannels.parse(
                VbskycnDirectory.matchingPlaylist(playlist.toString(), rules));
        assertEquals(1, result.size());
        assertEquals("东方卫视", result.get(0).name);
        assertEquals("https://broadcast.test/148/3/live.m3u8", result.get(0).address);
    }

    @Test public void gansuRefreshUsesOnlyMatchingLiveChannels() throws Exception {
        String json = "{\"code\":\"200\",\"data\":["
                + "{\"id\":\"1\",\"type\":1,\"shelfStatus\":1,\"liveTitle\":\"甘肃卫视\","
                + "\"liveUrl\":\"https://live.gstv.com.cn/live/new.m3u8\"},"
                + "{\"id\":\"2\",\"type\":1,\"shelfStatus\":1,\"liveTitle\":\"文化影视\","
                + "\"liveUrl\":\"https://live.gstv.com.cn.example.com/live/invalid.m3u8\"},"
                + "{\"id\":\"4\",\"type\":1,\"shelfStatus\":0,\"liveTitle\":\"少儿频道\","
                + "\"liveUrl\":\"https://live.gstv.com.cn/live/offline.m3u8\"}]}";
        List<TelevisionChannels.Channel> channels = TelevisionChannels.parse(GansuTelevision.playlist(json));
        assertEquals(1, channels.size());
        assertEquals("甘肃卫视", channels.get(0).name);
        assertEquals("https://live.gstv.com.cn/live/new.m3u8", channels.get(0).address);
    }

    @Test public void internationalRefreshMatchesBothStationAndPublisher() {
        List<TelevisionChannels.Channel> seeds = TelevisionChannels.parse("#EXTM3U\n"
                + "#EXTINF:-1 tvg-id=\"News.gb@SD\",英国 · News\nhttps://official.example/news.m3u8\n");
        String index = "#EXTM3U\n#EXTINF:-1 tvg-id=\"News.gb@SD\",News\nhttps://official.example/new.m3u8\n"
                + "#EXTINF:-1 tvg-id=\"News.gb@SD\",News\nhttps://mirror.example/new.m3u8\n"
                + "#EXTINF:-1 tvg-id=\"Other.gb@SD\",Other\nhttps://official.example/other.m3u8\n";
        List<TelevisionChannels.Channel> result = TelevisionChannels.parse(IptvShowcase.matchingPlaylist(index, seeds));
        assertEquals(1, result.size());
        assertEquals("英国 · News", result.get(0).name);
        assertEquals("https://official.example/new.m3u8", result.get(0).address);
    }
}
