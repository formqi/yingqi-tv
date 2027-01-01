package local.footballroom.tv;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.Locale;
import java.util.regex.*;

/** A partial file belongs to exactly one release digest, even if a tag is reused. */
final class UpdateTransfer {
    static final long MAX=100L*1024*1024;
    private static final Pattern RANGE=Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");
    interface Open { HttpURLConnection open(URL url) throws IOException; }
    private final Open open;
    final long size;
    volatile long bytes;
    volatile String status="正在连接";
    volatile boolean paused;
    UpdateTransfer(long size,Open open) {
        this.size=size;
        this.open=open;
    }
    private volatile HttpURLConnection active;
    void pause(){
        paused=true;
        HttpURLConnection connection=active;
        if(connection!=null)new Thread(connection::disconnect,"update-pause").start();
    }
    private void check() throws InterruptedIOException {
        if(paused || Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    private static final class Invalid extends IOException {}
    private static void discard(File file)throws IOException{
        if(file.exists()&&!file.delete())throw new IOException();
    }
    File download(File dir,String address,String hash)throws IOException{
        if(!hash.matches("sha256:[0-9a-f]{64}")||size<=0||size>MAX)throw new IOException();
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
        String key=hash.substring(7);
        File part=new File(dir,key+".part");
        File[] previous=dir.listFiles();
        if(previous!=null)for(File old:previous)
            if(!old.equals(part)&&old.getName().matches("[0-9a-f]{64}\\.part"))old.delete();
        for(int attempt=0;;attempt++){
            check();
            try{
                if(part.length()>size)discard(part);
                bytes=part.length();
                if(bytes<size)request(part,new URL(address));
                check();
                status="正在校验";
                if(!matches(part,key))throw new Invalid();
                check();
                File apk=new File(dir,"yingqi.apk");
                if(!part.renameTo(apk))throw new IOException();
                return apk;
            }catch(IOException e){
                if(e instanceof Invalid){discard(part);bytes=0;}
                check();
                if(attempt>=3)throw e;
                status="等待重试 · "+(attempt+1)+"/3";
                for(int i=0;i<(10<<attempt);i++){
                    check();
                    try{Thread.sleep(100);}
                    catch(InterruptedException stop){Thread.currentThread().interrupt();throw new InterruptedIOException();}
                }
            }
        }
    }
    private void request(File part,URL url)throws IOException{
        status=bytes>0?"正在续传":"正在连接";
        for(int hop=0;hop<6;hop++){
            check();
            if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null)throw new IOException();
            HttpURLConnection c=open.open(url);
            active=c;
            try{
                check();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(12000);c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent","Yingqi-Android");
                c.setRequestProperty("Accept-Encoding","identity");
                if(bytes>0)c.setRequestProperty("Range","bytes="+bytes+"-");
                int code=c.getResponseCode();
                if(code==301||code==302||code==303||code==307||code==308){
                    String location=c.getHeaderField("Location");
                    if(location==null)throw new IOException();
                    url=new URL(url,location);
                    continue;
                }
                check();
                if(code==416)throw new Invalid();
                if(code!=200&&code!=206)throw new IOException();
                long end=size;
                if(code==206){
                    String range=c.getHeaderField("Content-Range");
                    Matcher m=RANGE.matcher(range==null?"":range);
                    if(!m.matches()||!m.group(1).equals(""+bytes)||!m.group(3).equals(""+size)
                            ||m.group(2).length()>9)throw new Invalid();
                    end=Long.parseLong(m.group(2))+1;
                    if(end<=bytes||end>size)throw new Invalid();
                }
                try(InputStream in=c.getInputStream(); FileOutputStream out=new FileOutputStream(part,code==206)){
                    if(code==200)bytes=0;
                    byte[] buffer=new byte[32768];
                    for(int n;(n=in.read(buffer))!=-1;){
                        check();
                        if(bytes+n>end)throw new Invalid();
                        out.write(buffer,0,n);
                        bytes+=n;
                        status="";
                    }
                }
                if(bytes!=size)throw new EOFException();
                return;
            }finally{active=null;c.disconnect();}
        }
        throw new IOException();
    }
    private boolean matches(File file,String key)throws IOException{
        MessageDigest sha;
        try{sha=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new IOException(e);}
        try(InputStream in=new FileInputStream(file)){
            byte[] buf=new byte[32768];
            for(int n;(n=in.read(buf))!=-1;){check();sha.update(buf,0,n);}
        }
        StringBuilder actual=new StringBuilder();
        for(byte b:sha.digest())actual.append(String.format(Locale.ROOT,"%02x",b&255));
        return file.length()==size && key.contentEquals(actual);
    }
}
