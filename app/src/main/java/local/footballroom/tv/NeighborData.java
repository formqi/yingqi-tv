package local.footballroom.tv;

import android.net.Uri;
import androidx.media3.datasource.*;
import androidx.media3.common.C;
import java.util.*;
import java.io.IOException;

/** Reuse only a probed TS prefix. Never reuse a manifest, key or a different signed URL. */
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class NeighborData implements DataSource {
    static final class Prefix {
        final byte[] data;
        final long expires;
        Prefix(byte[] bytes,long now){data=bytes;expires=now+14000;}
    }
    static final Map<String,Prefix> recent=new LinkedHashMap<>();
    static synchronized void save(String url,byte[] bytes,long now){
        if(bytes.length<376||bytes.length>131072||bytes[0]!=71||bytes[188]!=71)return;
        recent.put(url,new Prefix(bytes,now));
        while(recent.size()>4)recent.remove(recent.keySet().iterator().next());
    }
    static synchronized byte[] take(String url,long now){
        Prefix p=recent.remove(url);
        return p==null||now>=p.expires?null:p.data;
    }
    private final DataSource source;
    private DataSpec request;
    private byte[] prefix;
    private int pos;
    private boolean opened;
    NeighborData(DataSource source){this.source=source;}
    public void addTransferListener(TransferListener l){source.addTransferListener(l);}
    public long open(DataSpec spec)throws IOException{
        request=spec;pos=0;
        if(spec.position==0&&spec.length==C.LENGTH_UNSET&&spec.httpMethod==DataSpec.HTTP_METHOD_GET)
            prefix=take(spec.uri.toString(),android.os.SystemClock.elapsedRealtime());
        if(prefix!=null)return C.LENGTH_UNSET;
        opened=true;
        return source.open(spec);
    }
    public int read(byte[] dest,int offset,int length)throws IOException{
        if(length==0)return 0;
        if(!opened){
            int size=Math.min(length,prefix.length-pos);
            if(size>0){System.arraycopy(prefix,pos,dest,offset,size);pos+=size;return size;}
            opened=true;
            source.open(request.subrange(pos));
        }
        return source.read(dest,offset,length);
    }
    public Uri getUri(){return opened?source.getUri():request==null?null:request.uri;}
    public Map<String,List<String>> getResponseHeaders(){return opened?source.getResponseHeaders():Collections.emptyMap();}
    public void close()throws IOException{
        prefix=null;request=null;
        if(opened){opened=false;source.close();}
    }
}
