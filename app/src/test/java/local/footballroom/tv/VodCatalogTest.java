package local.footballroom.tv;

import org.junit.Test;
import java.util.*;
import java.io.*;
import static org.junit.Assert.*;
import static local.footballroom.tv.VodCatalog.*;

public class VodCatalogTest {
    @Test public void compatibleSources() throws Exception {
        List<Source> entries=sources("{sources:[{name:'甲',url:'https://a.test/vod'},"
            +"{url:'http://b.test'}, {url:'https://c.test',enabled:false}],"
            +"liveSources:[{url:'https://z.test/list.m3u'}],"
            +"api_site:{a:{api:'https://a.test/vod'},b:{api:'https://b.test/vod'}}}");
        assertEquals(2,entries.size());
        assertEquals("甲",entries.get(0).name);
        assertEquals("b",sources(serialize(entries)).get(1).name);
    }

    @Test public void preservesQueryAndIds() throws Exception {
        Source s=new Source("","https://a.test/api?key=1");
        assertEquals("https://a.test/api?key=1&ac=detail&wd=A%26B",query(s,"wd","A&B"));
        List<Film> hits=films(s,"{list:[{vod_name:'甲',vod_id:9},{vod_name:'乙'}]}");
        assertEquals(1,hits.size());
        assertEquals("9",hits.get(0).id);
    }

    @Test public void episodeOrderAndLineAlignment() throws Exception {
        List<Line> result=lines("{list:[{vod_id:1},{vod_id:2,vod_play_from:'web$$$hd$$$mp4',"
            +"vod_play_url:'网页$https://a.test/watch$$$1$https://a.test/a.m3u8?k=$1#2$https://a.test/b.M3U8$$$https://a.test/c.mp4'}]}","2");
        assertEquals(2,result.size());
        assertEquals("hd",result.get(0).name);
        assertEquals(Arrays.asList("1","2"),result.get(0).labels);
        assertEquals("https://a.test/a.m3u8?k=$1",result.get(0).urls.get(0));
        assertEquals("mp4",result.get(1).name);
    }

    @Test public void rejectBadLinks() throws Exception {
        assertFalse(secure("file:///tmp/test.mp4"));
        assertFalse(secure("https://x@y.test/a.mp4"));
        assertTrue(lines("{list:[{vod_id:7,vod_play_url:'广告$javascript:alert(1)#http://a.test/1.mp4'}]}","7").isEmpty());
    }

    @Test(expected=IOException.class) public void boundedInput() throws Exception {
        read(new ByteArrayInputStream(new byte[4*1024*1024+1]));
    }

    @Test public void builtinsAreIndependentOfImportedSources() {
        assertEquals(4,active(Collections.emptyList(),Collections.emptySet()).size());
        for (Source s:DEFAULTS) assertTrue(secure(s.url));
        Source one=DEFAULTS.get(0);
        List<Source> enabled=active(Arrays.asList(new Source("duplicate",one.url),
                new Source("custom","https://user.test/vod")),Collections.singleton(one.url));
        assertEquals(4,enabled.size());
        for (Source s:enabled) assertNotEquals(one.url,s.url);
        assertEquals("custom",enabled.get(3).name);
    }

    @Test public void optionalSitesAndFiltering() {
        Set<String> urls=new HashSet<>();
        for (Source s:BUILTINS) { assertTrue(secure(s.url)); assertTrue(urls.add(s.url)); }
        assertEquals(23,urls.size());
        assertEquals(23,active(Collections.emptyList(),Collections.emptySet(),urls).size());
        assertTrue(restricted("伦理片"));
        assertFalse(restricted("剧情片"));
    }

    @Test public void skipOnlyPairedCuesOnMatchingTimeline() {
        String m="#EXTM3U\n#EXTINF:10,\na.ts\n#EXT-X-CUE-OUT:5\n#EXTINF:5,\nb.ts\n#EXT-X-CUE-IN\n#EXTINF:8,\nc.ts\n#EXT-X-ENDLIST";
        assertArrayEquals(new long[]{10000,15000},VodBreaks.parse(m,23000).get(0));
        assertTrue(VodBreaks.parse(m.replace("#EXT-X-CUE-IN","#EXT-X-DISCONTINUITY"),23000).isEmpty());
        assertTrue(VodBreaks.parse(m,38000).isEmpty());
    }
}
