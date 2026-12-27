package local.footballroom.tv;

import android.net.Uri;
import android.os.SystemClock;
import androidx.media3.common.C;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;
import java.io.*;
import java.net.URI;

/** The local trial includes the optional native transport. Regular APKs omit it. */
final class LebSource extends BaseDataSource {
    private static final String PREFIX="webrtc://pull.xzss.tv/";
    private static native long connect(String address);
    private static native byte[] next(long handle,long[] metadata);
    private static native void disconnect(long handle);
    private static final class Library {
        static final boolean available=load();
        static boolean load(){
            try{
                System.loadLibrary("c++_shared");
                System.loadLibrary("LebConnection");
                System.loadLibrary("yingqileb");
                return true;
            }catch(LinkageError|SecurityException e){return false;}
        }
    }
    static boolean supports(String url){
        if(url==null||url.length()>8192||!url.startsWith(PREFIX))return false;
        try{
            URI u=URI.create(url);
            return u.getRawFragment()==null&&u.getRawPath().length()>1&&Library.available;
        }catch(IllegalArgumentException e){return false;}
    }
    static boolean isRtc(LiveSource.Stream stream){return stream.url.startsWith(PREFIX);}
    private final String address;
    private long handle;
    private final long[] metadata=new long[3];
    private LebFlv mux;
    private byte[] pending;
    private int pos;
    private Uri uri;
    LebSource(String address){super(true);this.address=address;}
    @Override public Uri getUri(){return uri;}
    @Override public long open(DataSpec spec)throws IOException{
        if(spec.position!=0||!supports(address))throw new IOException("快直播线路不支持续传");
        transferInitializing(spec);
        handle=connect(address);
        if(handle==0)throw new IOException("快直播连接初始化失败");
        uri=spec.uri;pending=LebFlv.HEADER;pos=0;mux=new LebFlv();
        transferStarted(spec);
        return C.LENGTH_UNSET;
    }
    @Override public int read(byte[] buffer,int off,int len)throws IOException{
        if(len==0)return 0;
        long begin=SystemClock.elapsedRealtime();
        while(pos>=pending.length){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(SystemClock.elapsedRealtime()-begin>11000)throw new IOException("快直播超时");
            byte[] payload=next(handle,metadata);
            if(metadata[0]<0){
                android.util.Log.w("YingqiTV","快直播错误 "+(-metadata[0]));
                throw new IOException("快直播暂不可用");
            }
            if(payload==null){
                try{Thread.sleep(8);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
                continue;
            }
            pending=mux.frame((int)metadata[0],metadata[1],metadata[2],payload);pos=0;
        }
        int n=Math.min(len,pending.length-pos);System.arraycopy(pending,pos,buffer,off,n);
        pos+=n;bytesTransferred(n);return n;
    }
    @Override public void close(){
        if(handle==0)return;
        long h=handle;handle=0;disconnect(h);uri=null;pending=null;mux=null;transferEnded();
    }
}
