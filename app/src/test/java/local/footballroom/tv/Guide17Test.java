package local.footballroom.tv;
import static org.junit.Assert.*;
import org.junit.Test;
import java.util.*;
import java.io.*;


public class Guide17Test {
    @Test public void xmlFiltersChannelAndHonorsZone()throws Exception{
        String raw="<tv><programme channel='other' start='20260421150100 +0000' stop='20260421161100 +0000'><title>不要</title></programme>"+
            "<programme channel='sports' start='20260421150100 +0000' stop='20260421161100 +0000'><title>体育</title></programme></tv>";
        long day=ProgramDay.time("20260422000000 +0800");
        assertTrue(day>0);
        List<ProgramDay.Show> rows=ProgramDay.xml(new ByteArrayInputStream(raw.getBytes("UTF-8")),"sports",day);
        assertEquals(1,rows.size());
        assertEquals("体育",rows.get(0).title);
        assertEquals("23:01",ProgramDay.format(rows.get(0).start,"HH:mm"));
        assertEquals(0,ProgramDay.xml(new ByteArrayInputStream(raw.getBytes("UTF-8")),"sports",day+ProgramDay.DAY).size());
    }
    @Test public void catchupOnlyInWindow(){
        String template="https://example.org/s.m3u8?utc={utc}&duration={duration}";
        ProgramDay.Show show=new ProgramDay.Show(100000L,160000L,"回看");
        assertEquals("https://example.org/s.m3u8?utc=100&duration=60",ProgramDay.catchup(template,show,200000,1));
        assertEquals("",ProgramDay.catchup(template,show,110000,1));
        assertEquals("",ProgramDay.catchup(template,show,ProgramDay.DAY+200000,1));
        assertEquals("",ProgramDay.catchup("http://test/a.m3u8?t={utc}",show,200000,1));
    }
    @Test public void metadata(){
        String raw="#EXTM3U url-tvg=\"https://example.org/t.xml.gz\"\n";
        assertEquals("https://example.org/t.xml.gz",ChannelFeeds.epg(raw));
        ChannelFeeds.Meta m=new ChannelFeeds.Meta("#EXTINF:-1 tvg-id=\"x\" catchup=\"append\" catchup-days=\"3\" catchup-source=\"?start={utc}\",节目","https://example.org/live.m3u8","");
        assertEquals("x",m.id);
        assertEquals(3,m.days);
        assertEquals("https://example.org/live.m3u8?start={utc}",m.pattern);
    }
    @Test public void rejectPartialOrInvalidFeed(){
        String one="#EXTINF:-1,一\nhttps://a.com/a.m3u8\n",old=one+"#EXTINF:-1,二\nhttps://a.com/b.m3u8\n#EXTINF:-1,三\nhttps://a.com/c.m3u8";
        assertEquals("",ChannelFeeds.check(old,one));
        assertEquals("",ChannelFeeds.check(old,"<html>failure</html>"));
        assertEquals("新增 2 · 减少 0",ChannelFeeds.check(one,old));
    }
    @Test public void reuseOnlyOnceAndOnlySameUrl(){
        byte[] bytes=new byte[512];bytes[0]=bytes[188]=71;
        NeighborData.save("x?q=1",bytes,20);
        assertNull(NeighborData.take("x?q=2",30));
        assertArrayEquals(bytes,NeighborData.take("x?q=1",31));
        assertNull(NeighborData.take("x?q=1",32));
        NeighborData.save("x",bytes,40);
        assertNull(NeighborData.take("x",14040));
    }
    @Test public void additionalRoutesDoNotCreateDuplicateCctv10()throws Exception{
        int count=0;
        for(TelevisionChannels.Station station:TelevisionChannels.groupStations(TelevisionChannels.cctv()))
            if(station.key.equals("cctv-10")){count++;assertEquals(2,station.addresses.size());}
        assertEquals(1,count);
        assertEquals(27,TelevisionChannels.carrierSatellites().size());
        assertEquals(20,TelevisionChannels.groupStations(TelevisionChannels.carrierSatellites()).size());
    }
    @Test public void bufferPolicy(){
        for(boolean lite:new boolean[]{true,false})for(boolean fragile:new boolean[]{true,false})
            for(boolean low:new boolean[]{true,false}){
                int[] ms=PlaybackEngine.buffer(lite,fragile,low);
                assertTrue(ms[2]<=ms[0]&&ms[3]<=ms[0]&&ms[0]<=ms[1]);
                if(lite)assertTrue(ms[1]<=22000);
            }
    }
}
