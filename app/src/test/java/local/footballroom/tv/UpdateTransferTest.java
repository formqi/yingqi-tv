package local.footballroom.tv;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class UpdateTransferTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static final String KEY="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String URL_STR="https://example.org/app.apk";
    private static class Reply extends HttpURLConnection {
        final int code;
        final String data,range;
        Reply(int code,String data,String range)throws Exception{
            super(new URL(URL_STR));this.code=code;this.data=data;this.range=range;
        }
        public int getResponseCode(){return code;}
        public String getHeaderField(String name){return range;}
        public InputStream getInputStream(){return new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8));}
        public void connect(){}
        public void disconnect(){}
        public boolean usingProxy(){return false;}
    }
    private File part(){return new File(temp.getRoot(),KEY+".part");}
    private File runTask(UpdateTransfer task)throws Exception{
        return task.download(temp.getRoot(),URL_STR,"sha256:"+KEY);
    }
    private void expect(Reply... replies)throws Exception{
        Queue<Reply> queue=new ArrayDeque<>(Arrays.asList(replies));
        File result=runTask(new UpdateTransfer(3,u->queue.remove()));
        assertEquals("abc",new String(Files.readAllBytes(result.toPath()),StandardCharsets.UTF_8));
        assertTrue(queue.isEmpty());
        assertFalse(part().exists());
    }
    @Test public void interruptedResponseResumesThroughRedirect()throws Exception{
        Reply redirect=new Reply(302,"","https://example.org/new.apk");
        Reply rest=new Reply(206,"bc","bytes 1-2/3");
        expect(new Reply(200,"a",null),redirect,rest);
        assertEquals("bytes=1-",redirect.getRequestProperty("Range"));
        assertEquals("bytes=1-",rest.getRequestProperty("Range"));
    }
    @Test public void pauseKeepsDataAndNextSessionCanResume()throws Exception{
        Files.write(part().toPath(),new byte[]{97,98});
        UpdateTransfer task=new UpdateTransfer(3,u->{throw new AssertionError();});
        task.pause();
        assertThrows(InterruptedIOException.class,()->runTask(task));
        assertEquals(2,part().length());
        expect(new Reply(206,"c","bytes 2-2/3"));
    }
    @Test public void ignoredRangeTruncatesAndDifferentBuildIsDiscarded()throws Exception{
        Files.write(part().toPath(),new byte[]{97});
        File other=new File(temp.getRoot(),KEY.replace('a','0')+".part");
        Files.write(other.toPath(),new byte[]{120});
        expect(new Reply(200,"abc",null));
        assertFalse(other.exists());
    }
    @Test public void invalidRangeCannotBeAppended()throws Exception{
        Files.write(part().toPath(),new byte[]{97});
        Reply full=new Reply(200,"abc",null);
        expect(new Reply(206,"bc","bytes 0-1/3"),full);
        assertNull(full.getRequestProperty("Range"));
    }
    @Test public void badDigestForcesFreshTransfer()throws Exception{
        Reply full=new Reply(200,"abc",null);
        expect(new Reply(200,"xyz",null),full);
        assertNull(full.getRequestProperty("Range"));
    }
    @Test public void speedUnitsAndStalls(){
        assertEquals("35.0 KB/s",UpdateMeter.rate(35840,1000));
        assertEquals("1.50 MB/s",UpdateMeter.rate(3145728,2000));
        assertEquals("0 B/s",UpdateMeter.rate(0,1000));
    }
}
