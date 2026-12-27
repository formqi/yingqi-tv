package local.footballroom.tv;

import org.junit.Test;
import java.util.*;
import java.net.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;
import static local.footballroom.tv.VodCatalog.*;
import static local.footballroom.tv.SportsCatalog.Event;
import org.json.JSONObject;

public class Release18Test {
    private Event fixture(String id,String title){
        Event event=new Event("测试","足球",title,"",id,"","",Collections::emptyList);
        event.competition="英超";
        return event;
    }
    @Test public void fallbackNeverLoopsOrMergesOtherMatches(){
        Event a=fixture("1","曼城 vs 阿森纳"),b=fixture("2","英超 曼城VS阿森纳"),
            c=fixture("3","曼城 vs 阿森纳"),d=fixture("4","曼城 vs 阿森纳");
        assertFalse(MatchRecovery.same(a,fixture("5","曼城 vs 曼联")));
        assertFalse(MatchRecovery.same(a,fixture("6","阿森纳 vs 曼城")));
        assertFalse(MatchRecovery.same(a,fixture("7","真实足球")));
        a.kickoff=10000;c.kickoff=6000000;
        assertFalse(MatchRecovery.same(a,c));
        c.kickoff=a.kickoff;
        MatchRecovery plan=new MatchRecovery();
        List<List<Event>> feeds=Collections.singletonList(Arrays.asList(a,b,c,d));
        assertSame(b,plan.next(a,feeds));
        assertSame(c,plan.next(b,feeds));
        assertNull(plan.next(c,feeds));
        assertEquals(4,feeds.get(0).size());
    }
    @Test public void mirrorsKeepBothEndpoints(){
        Map<String,LiveSource.Room> m=new LinkedHashMap<>();
        for(String host:Arrays.asList("a","b","a"))
            LiveDirectory.add(m,new LiveSource.Room("比赛","主播","https://"+host+"/live/9","足球",""));
        assertEquals(1,m.size());assertEquals(2,m.get("9").endpoints.size());
    }
    @Test public void exactSearchWinsOverPopularity(){
        assertEquals(0,relevance("ＡＢＣ： ２","abc2"));
        assertEquals(1,relevance("流浪地球2","流浪地球"));
        assertEquals(2,relevance("电影流浪地球","流浪地球"));
    }
    @Test public void cancellationClosesConnectionAndRefusesLateArrivals()throws Exception{
        SearchBatch batch=new SearchBatch();
        boolean[] closed={false};
        HttpURLConnection c=new HttpURLConnection(new URL("https://example.org/")){
            public void connect(){}
            public boolean usingProxy(){return false;}
            public void disconnect(){closed[0]=true;}
        };
        batch.track(c);batch.cancel(Runnable::run);
        assertTrue(closed[0]);
        try{batch.track(c);fail();}catch(java.io.InterruptedIOException expected){}
    }
    @Test public void safeStationLogos(){
        List<TelevisionChannels.Channel> channels=TelevisionChannels.parse(
            "#EXTM3U\n#EXTINF:-1 tvg-logo=\"https://example.org/logo.png\",测试\nhttps://example.org/a.m3u8\n"+
            "#EXTINF:-1 tvg-logo=\"file:///logo\",其他\nhttps://example.org/b.m3u8");
        assertEquals("https://example.org/logo.png",TelevisionChannels.groupStations(channels).get(0).logo);
        assertTrue(channels.get(1).logo.isEmpty());
    }
    @Test public void routePerformanceAndHistory()throws Exception{
        Film f=new Film(DEFAULTS.get(0),new JSONObject().put("vod_name","测试").put("type_name","国产剧"));
        Line a=new Line("1"),b=new Line("2");
        a.labels.add("01");a.urls.add("a");b.labels.add("01");b.urls.add("b");
        VodChoice slow=new VodChoice(f,Arrays.asList(a,b),0,90),fast=new VodChoice(f,Arrays.asList(a,b),1,50);
        slow.height=2160;slow.stalls=3;fast.height=1080;
        List<VodChoice> options=Arrays.asList(slow,fast);
        assertSame(fast,VodChoice.best(options,f,"01",Collections.emptySet()));
        slow.remembered=true;
        assertSame(slow,VodChoice.best(options,f,"01",Collections.emptySet()));
        assertSame(fast,VodChoice.best(options,f,"01",Collections.singleton("a")));
    }
    @Test public void failuresAreDistinct(){
        assertNotEquals(PlaybackJournal.category(2002),PlaybackJournal.category(2004));
        assertNotEquals(PlaybackJournal.category(2004),PlaybackJournal.category(4001));
    }
    @Test public void mirrorKeepsRoomNumberButNotQueryParameters()throws Exception{
        String original="https://11254shop.top/live/9?ref=private";
        LiveSource.RoomPage result=LiveSource.resolveRoom(original,url->{
            if(url.equals(original))throw new java.io.IOException();
            assertEquals("https://hxty4.com/live/9",url);
            return new JSONObject().put("liveDetailProp",new JSONObject().put("roomId",9));
        });
        assertFalse(result.url.contains("?"));
        assertThrows(java.io.IOException.class,()->LiveSource.resolveRoom(original,url->{
            if(url.equals(original))throw new java.io.IOException();
            return new JSONObject().put("liveDetailProp",new JSONObject().put("roomId",5));
        }));
    }
    @Test public void offlineStatusIsRespected()throws Exception{
        int[] called={0};
        LiveSource.resolveRoom("https://11254shop.top/live/9",url->{
            called[0]++;
            return new JSONObject().put("liveDetailProp",new JSONObject().put("status",0));
        });
        assertEquals(1,called[0]);
    }
    @Test public void onlySportsInContinueRow(){
        String game="event:"+SportsCatalog.LIVE178+":123",room="https://11254shop.top/live/9";
        List<String> mixed=Arrays.asList("tv:cctv-1","tv-import:节目","film:影视",game,"https://example.org/live.m3u8",room);
        assertEquals(Arrays.asList(game,room),SportsHistory.row(mixed));
        assertEquals(6,mixed.size());
        assertTrue(SportsHistory.row(Arrays.asList("tv:cctv-1","film:电影")).isEmpty());
    }
}
