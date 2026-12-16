package local.footballroom.tv;

import fi.iki.elonen.NanoHTTPD;
import java.util.*;

final class VodInput extends NanoHTTPD {
    interface Receiver { void accept(String value); }
    private final String path="/"+UUID.randomUUID();
    private final long expires=android.os.SystemClock.elapsedRealtime()+300000;
    private final Receiver receiver;
    private final String title;

    VodInput(String ip,String title,Receiver receiver) {
        super(ip,0);
        this.title=title;
        this.receiver=receiver;
    }

    String address(String ip) { return "http://"+ip+":"+getListeningPort()+path; }

    @Override public Response serve(IHTTPSession session) {
        if (!path.equals(session.getUri()) || android.os.SystemClock.elapsedRealtime()>=expires)
            return newFixedLengthResponse(Response.Status.NOT_FOUND,MIME_PLAINTEXT,"二维码已失效");
        if (session.getMethod()==Method.GET)
            return newFixedLengthResponse("<meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
                    +"<style>body{background:#18141d;color:#e1b8ff;padding:6vw}input,button{display:block;padding:14px;border:0;border-radius:12px;font-size:17px;margin:18px 0;width:100%}button{background:#e1b8ff}</style>"
                    +"<h2>映栖台 · "+title+"</h2><form method=post><input name=value required maxlength=2048>"
                    +"<button>发送到电视</button></form>仅在可信局域网使用。发送后请在电视上确认。");
        try {
            int size=Integer.parseInt(session.getHeaders().get("content-length"));
            if (session.getMethod()==Method.POST && size>0 && size<=20000) {
                session.parseBody(new HashMap<>());
                String value=session.getParms().get("value");
                if (value!=null && value.length()<=2048) {
                    receiver.accept(value.trim());
                    return newFixedLengthResponse("<meta charset=utf-8>请在电视上确认。");
                }
            }
        } catch (Exception ignored) {}
        return newFixedLengthResponse(Response.Status.BAD_REQUEST,MIME_PLAINTEXT,"输入有误");
    }
}
