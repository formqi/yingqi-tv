package local.footballroom.tv;

import fi.iki.elonen.NanoHTTPD;
import android.content.Context;
import android.os.SystemClock;
import java.io.*;
import java.util.*;

final class Companion extends NanoHTTPD {
    interface Listener { void receive(Companion source,String command,String arg); }
    private final String token="/"+UUID.randomUUID();
    private final String backup,html;
    private volatile String games="[]";
    void listings(String json){games=json;}
    private final Listener listener;
    private final long deadline;
    private long last;

    Companion(Context context,String ip,String snapshot,Listener listener) throws IOException {
        super(ip,0);
        this.listener=listener;
        backup=snapshot;
        deadline=SystemClock.elapsedRealtime()+(snapshot==null?1800000:300000);
        try(InputStream src=context.getAssets().open("companion.html")) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[4096];
            for(int n;(n=src.read(buf))>=0;) out.write(buf,0,n);
            html=PhonePage.render("映栖台",snapshot==null?"手机遥控":"备份与恢复",
                    out.toString("UTF-8").replace("MODE",snapshot==null?"remote":"backup"));
        }
    }

    String address(String ip) { return "http://"+ip+":"+getListeningPort()+token; }

    private Response reply(Response.Status status,String mime,String text) {
        Response r=newFixedLengthResponse(status,mime+"; charset=utf-8",text);
        r.addHeader("Cache-Control","no-store");
        r.addHeader("X-Frame-Options","DENY");
        r.addHeader("X-Content-Type-Options","nosniff");
        r.addHeader("Referrer-Policy","no-referrer");
        return r;
    }

    @Override public Response serve(IHTTPSession s) {
        if (!token.equals(s.getUri()) || SystemClock.elapsedRealtime()>=deadline)
            return reply(Response.Status.NOT_FOUND,"text/html",PhonePage.render("映栖台","连接已过期","请在电视上重新扫码。"));
        if (s.getMethod()==Method.GET) {
            if(backup==null && s.getParameters().containsKey("games"))
                return reply(Response.Status.OK,"application/json",games);
            if (backup!=null && s.getParameters().containsKey("file")) {
                Response file=reply(Response.Status.OK,"application/json",backup);
                file.addHeader("Content-Disposition","attachment; filename=yingqi.json");
                return file;
            }
            return reply(Response.Status.OK,"text/html",html);
        }
        try {
            int size=Integer.parseInt(s.getHeaders().get("content-length"));
            if(s.getMethod()!=Method.POST || size<=0 || size>(backup==null?1200:400000)
                    || !"application/x-www-form-urlencoded".equals(s.getHeaders().get("content-type"))) throw new IOException();
            synchronized(this) {
                long now=SystemClock.elapsedRealtime();
                if(now-last<100) throw new IOException();
                last=now;
            }
            s.parseBody(new HashMap<>());
            String cmd=s.getParameters().get("cmd").get(0);
            List<String> values=s.getParameters().get("arg");
            String arg=values==null?"":values.get(0);
            if(backup!=null ? !cmd.equals("restore") : !cmd.matches("playMatch|search|channels|previous|next|toggle|prevLine|nextLine|menu|stop|back|up|down|left|right|ok"))
                throw new IOException();
            if(backup==null && arg.length()>60) throw new IOException();
            listener.receive(this,cmd,arg);
            return reply(Response.Status.OK,"text/plain",backup!=null?"请在设备上确认":"已发送");
        } catch(Exception e) { return reply(Response.Status.BAD_REQUEST,"text/plain","请求无效"); }
    }
}
