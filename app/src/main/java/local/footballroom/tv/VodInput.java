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
            return page(Response.Status.NOT_FOUND,"二维码已失效","请在电视上重新打开手机输入。");
        if (session.getMethod()==Method.GET)
            return page(Response.Status.OK,android.text.TextUtils.htmlEncode(title),
                    "<form method='post'><label for='value'>输入内容</label>"
                    +"<input id='value' name='value' required maxlength='2048' placeholder='输入或粘贴内容' autocomplete='off'>"
                    +"<button>发送到电视</button></form><p>发送后请在电视上确认。仅在可信局域网使用。</p>");
        try {
            int size=Integer.parseInt(session.getHeaders().get("content-length"));
            if (session.getMethod()==Method.POST && size>0 && size<=20000) {
                session.parseBody(new HashMap<>());
                String value=session.getParms().get("value");
                if (value!=null && !value.trim().isEmpty() && value.length()<=2048) {
                    receiver.accept(value.trim());
                    return page(Response.Status.OK,"已发送","请在电视上确认。");
                }
            }
        } catch (Exception ignored) {}
        return page(Response.Status.BAD_REQUEST,"输入有误","请返回后重新输入。");
    }
    private Response page(Response.Status status,String heading,String body){
        Response r=newFixedLengthResponse(status,"text/html; charset=utf-8",PhonePage.render("映栖台",heading,body));
        r.addHeader("Cache-Control","no-store");
        r.addHeader("Referrer-Policy","no-referrer");
        return r;
    }
}
