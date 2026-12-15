package local.footballroom.tv;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class RouteMemoryTest {
    private LiveSource.Stream route(String path) {
        return new LiveSource.Stream("1080p","https://example.test/"+path,"application/x-mpegURL",null);
    }
    @Test public void qualityWinsThenStabilityAndExpiredScoresAreIgnored() {
        LiveSource.Stream a=route("a"), b=route("b");
        RouteMemory memory = new RouteMemory("[]",0);
        String raw = memory.record(route("b?signature=secret"),1,100);
        assertFalse(raw.contains("secret"));
        memory = new RouteMemory(raw,101);
        List<LiveSource.Stream> lines=Arrays.asList(a,b);
        assertEquals(Arrays.asList(1,0),memory.order(lines,Collections.emptyMap(),102));
        assertEquals(Arrays.asList(0,1),memory.order(lines,Collections.singletonMap(b,new LineQuality(1280,720,false)),102));
        assertEquals(Arrays.asList(0,1),memory.order(lines,Collections.emptyMap(),86400100));
        memory.record(b,-3,103);
        assertEquals(Arrays.asList(0,1),memory.order(lines,Collections.emptyMap(),104));
    }
    @Test public void reuseProbeOnlyForTwoMinutes() {
        RouteMemory memory = new RouteMemory("[]",0);
        LineQuality q=new LineQuality(1920,1080,false);
        memory.cache(route("a?token=1"),q,50);
        assertSame(q,memory.lookup(route("a?token=2"),60));
        assertNull(memory.lookup(route("b"),60));
        assertNull(memory.lookup(route("a"),120050));
    }
}
