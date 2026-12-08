package local.footballroom.tv;

import fi.iki.elonen.NanoHTTPD;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

final class PhoneLink extends NanoHTTPD {
    interface Receiver { void save(String url, String name); }

    private final String token = "/" + UUID.randomUUID().toString();
    private final Receiver receiver;
    private final String pageTitle;
    private final long expires = android.os.SystemClock.elapsedRealtime() + 300_000;

    PhoneLink(String ip, String appName, Receiver receiver) {
        super(ip, 0);
        this.receiver = receiver;
        pageTitle = android.text.TextUtils.htmlEncode(appName);
    }

    String address(String ip) { return "http://" + ip + ":" + getListeningPort() + token; }

    @Override public Response serve(IHTTPSession session) {
        if (!token.equals(session.getUri()) || android.os.SystemClock.elapsedRealtime() >= expires) {
            return page(Response.Status.NOT_FOUND, "二维码已失效", "请在电视上重新打开「添加直播链接」。");
        }
        if (session.getMethod() == Method.GET) {
            return page(Response.Status.OK, "添加直播链接",
                    "<p>支持部分平台的直播间链接，以及 HTTPS 视频直链（M3U8、FLV、MP4）。其他平台的链接可能无法播放。</p>"
                    + "<form method='post'><label for='link'>直播链接</label>"
                    + "<input id='link' name='url' type='url' placeholder='https://…' maxlength='2048' required>"
                    + "<label for='name'>收藏名称（可选）</label>"
                    + "<input id='name' name='name' type='text' placeholder='留空时自动读取主播名' maxlength='80'>"
                    + "<button type='submit'>保存到电视</button></form>");
        }
        if (session.getMethod() != Method.POST) return page(Response.Status.METHOD_NOT_ALLOWED, "请求错误", "请重新扫码。");
        try {
            String length = session.getHeaders().get("content-length");
            String type = session.getHeaders().get("content-type");
            if (length == null || Integer.parseInt(length) > 7000 || type == null
                    || !type.startsWith("application/x-www-form-urlencoded")) {
                return page(Response.Status.BAD_REQUEST, "链接无效", "请粘贴一个有效的 HTTPS 链接。");
            }
            session.parseBody(new HashMap<>());
            List<String> values = session.getParameters().get("url");
            String url = values != null && values.size() == 1 ? values.get(0).trim() : "";
            if (!LiveSource.valid(url)) {
                return page(Response.Status.BAD_REQUEST, "链接格式不支持",
                        "请填写已适配平台的 HTTPS 直播间链接，或者 M3U8、FLV、MP4 视频直链。");
            }
            List<String> names = session.getParameters().get("name");
            String name = names == null || names.isEmpty() ? "" : names.get(0).trim();
            if ((names != null && names.size() > 1) || name.length() > 80 || name.indexOf('\n') >= 0
                    || name.indexOf('\r') >= 0) {
                return page(Response.Status.BAD_REQUEST, "收藏名称无效", "收藏名称请使用单行，不超过 80 个字符。");
            }
            receiver.save(url,name);
            return page(Response.Status.OK, "已保存到电视", "可以继续添加，也可以回到电视打开直播链接。");
        } catch (Exception ex) {
            return page(Response.Status.BAD_REQUEST, "无法添加", "请回到扫码页面重新填写。");
        }
    }

    private Response page(Response.Status status, String title, String body) {
        Response response = NanoHTTPD.newFixedLengthResponse(status, "text/html; charset=utf-8",
                "<!doctype html><html lang='zh-CN'><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>" + pageTitle + "</title><style>body{background:#18141d;color:#fbf4ff;font:16px system-ui,sans-serif;margin:0;padding:20px}"
                + "main{max-width:440px;margin:8vh auto;background:#27212f;border:1px solid #493e54;padding:24px;border-radius:20px}h1{margin-top:0}p{color:#c1b6cd;line-height:1.55}label{display:block;margin-bottom:8px}"
                + "input,button{font:inherit;box-sizing:border-box;width:100%;padding:14px;border-radius:10px;margin:0 0 14px}input{background:#18141d;border:1px solid #756486;color:#fbf4ff}"
                + "button{background:#e1b8ff;color:#2e1e38;border:0;font-weight:700}</style><main><h1>" + title
                + "</h1>" + body + "</main></html>");
        response.addHeader("Cache-Control", "no-store");
        response.addHeader("Referrer-Policy", "no-referrer");
        return response;
    }
}
