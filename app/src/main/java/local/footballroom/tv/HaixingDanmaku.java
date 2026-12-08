package local.footballroom.tv;

import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.util.Log;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class HaixingDanmaku implements RoomDanmaku.Source {
    private static final Pattern WEBVIEW_VERSION = Pattern.compile("Chrome/([0-9]+)");
    private final FrameLayout stage;
    private final Handler main;
    private final ExecutorService network;
    private final Uri room;
    private final String roomPath;
    private WebView web;
    private String script;
    private Consumer<List<KqtDanmaku.Message>> receiver;
    private Future<?> load;
    private boolean reported;
    private final Runnable poll = this::read;

    HaixingDanmaku(FrameLayout stage, Handler main, ExecutorService network, String address) {
        this.stage = stage;
        this.main = main;
        this.network = network;
        Uri link = Uri.parse(address);
        roomPath = link.getPath().replaceFirst("/$", "");
        room = new Uri.Builder().scheme("https").authority(link.getHost()).path(roomPath).build();
    }

    @Override public void start(Consumer<List<KqtDanmaku.Message>> receiver) {
        try {
            try (InputStream input = stage.getContext().getAssets().open("haixing-chat.js");
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[2048];
                int size;
                while ((size = input.read(buffer)) >= 0) output.write(buffer, 0, size);
                script = new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
            WebView view = new WebView(stage.getContext());
            web = view;
            this.receiver = receiver;
            reported = false;
            Matcher version = WEBVIEW_VERSION.matcher(view.getSettings().getUserAgentString());
            boolean legacy = version.find() ? Integer.parseInt(version.group(1)) < 90 : Build.VERSION.SDK_INT <= 25;
            view.getSettings().setJavaScriptEnabled(true);
            view.getSettings().setDomStorageEnabled(true);
            view.getSettings().setMediaPlaybackRequiresUserGesture(true);
            view.getSettings().setAllowFileAccess(false);
            view.getSettings().setAllowContentAccess(false);
            view.getSettings().setBlockNetworkImage(true);
            view.getSettings().setBlockNetworkLoads(false);
            view.getSettings().setUserAgentString(LiveSource.DESKTOP_AGENT);
            view.setFocusable(false);
            view.setAlpha(0);
            view.setImportantForAccessibility(WebView.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            view.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView ignored, String target) {
                    return !sameRoom(target);
                }

                @Override public boolean shouldOverrideUrlLoading(WebView ignored, WebResourceRequest request) {
                    return request.isForMainFrame() && !sameRoom(request.getUrl().toString());
                }

                @Override public boolean onRenderProcessGone(WebView crashed, RenderProcessGoneDetail detail) {
                    if (web == crashed) {
                        main.removeCallbacks(poll);
                        stage.removeView(crashed);
                        web = null;
                        crashed.destroy();
                        Log.w("YingqiTV", "Haixing chat: web renderer stopped");
                    }
                    return true;
                }

                @Override public WebResourceResponse shouldInterceptRequest(WebView ignored, WebResourceRequest request) {
                    String path = request.getUrl().getPath();
                    if (path != null && path.toLowerCase(Locale.ROOT).matches(".*\\.(m3u8|flv|mp4|m4s|ts|aac|mp3|webm)$")) {
                        return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                    }
                    if (legacy && "GET".equals(request.getMethod())) {
                        return fetchGuestResource(request);
                    }
                    return null;
                }
            });
            view.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onConsoleMessage(ConsoleMessage message) {
                    if (message.message().contains("SyntaxError")) Log.w("YingqiTV", "Haixing chat: webpage syntax error");
                    return true;
                }
            });
            stage.addView(view, 0, new FrameLayout.LayoutParams(1, 1));
            load = network.submit(() -> {
                String address = room.toString();
                try {
                    String html = SportsCatalog.request(address, address, null, Collections.emptyMap());
                    String policies = "<meta http-equiv=\"Content-Security-Policy\" content=\"frame-src 'none'; media-src 'none'; object-src 'none'\">";
                    String polyfill = legacy ? "<script>if(typeof globalThis==='undefined')window.globalThis=window;</script>" : "";
                    String document = html.replaceFirst("(?i)(<head\\b[^>]*>)", "$1" + policies + polyfill);
                    main.post(() -> {
                        if (web != view) return;
                        view.loadDataWithBaseURL(address, document, "text/html", "UTF-8", address);
                        main.postDelayed(poll, 2500);
                    });
                } catch (Exception error) {
                    Log.w("YingqiTV", "Haixing chat: the room page could not be loaded");
                }
            });
        } catch (Exception | LinkageError error) {
            stop();
            Log.w("YingqiTV", "Haixing chat unavailable: " + error.getClass().getSimpleName());
        }
    }

    @Override public void stop() {
        main.removeCallbacks(poll);
        if (load != null) load.cancel(true);
        load = null;
        receiver = null;
        if (web == null) return;
        WebView view = web;
        web = null;
        stage.removeView(view);
        view.stopLoading();
        view.destroy();
    }

    private boolean sameRoom(String address) {
        if (!LiveSource.isDirectoryRoom(address)) return false;
        Uri target = Uri.parse(address);
        return roomPath.equals(target.getPath().replaceFirst("/$", ""));
    }

    private WebResourceResponse fetchGuestResource(WebResourceRequest request) {
        Uri uri = request.getUrl();
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null || host == null
                || !(host.equals(room.getHost()) || host.endsWith(".cn.rongcfg.com"))) return null;
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(uri.toString()).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5500);
            connection.setReadTimeout(5500);
            connection.setRequestProperty("User-Agent", LiveSource.DESKTOP_AGENT);
            for (Map.Entry<String, String> header : request.getRequestHeaders().entrySet()) {
                String name = header.getKey();
                if (!name.equalsIgnoreCase("Accept-Encoding") && !name.equalsIgnoreCase("Connection")
                        && !name.equalsIgnoreCase("Host")) connection.setRequestProperty(name, header.getValue());
            }
            if (connection.getResponseCode() != 200) {
                connection.disconnect();
                return null;
            }
            Map<String, String> headers = new LinkedHashMap<>();
            for (Map.Entry<String, List<String>> entry : connection.getHeaderFields().entrySet()) {
                if (entry.getKey() != null && !entry.getValue().isEmpty()) headers.put(entry.getKey(), entry.getValue().get(0));
            }
            String contentType = connection.getContentType();
            String mime = contentType == null ? "application/octet-stream" : contentType.split(";", 2)[0].trim();
            if ("/_next/static/chunks/pages/_app-c23d0ca0292cf902.js".equals(uri.getPath())) {
                try (InputStream input = connection.getInputStream(); ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
                    byte[] bytes = new byte[8192];
                    int size;
                    while ((size = input.read(bytes)) != -1) {
                        if (buffer.size() + size > 2_000_000) return null;
                        buffer.write(bytes, 0, size);
                    }
                    return new WebResourceResponse(mime, "UTF-8", new ByteArrayInputStream(legacyCache(buffer.toByteArray())));
                } finally {
                    connection.disconnect();
                }
            }
            HttpURLConnection current = connection;
            InputStream body = new FilterInputStream(connection.getInputStream()) {
                @Override public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        current.disconnect();
                    }
                }
            };
            return new WebResourceResponse(mime, "UTF-8", 200, "OK", headers, body);
        } catch (Exception failure) {
            if (connection != null) connection.disconnect();
            return null;
        }
    }

    private byte[] legacyCache(byte[] bytes) throws Exception {
        // The app bundle uses only get/set on its in-memory TTL cache. Replace that one module
        // in the known bundle for WebViews that cannot parse modern private class fields.
        String expected = "e61195c3ea1e2822ce7f721200596c3b965c813654182659d1e435943716c18a";
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder actual = new StringBuilder();
        for (byte value : digest) actual.append(Character.forDigit((value >> 4) & 15, 16)).append(Character.forDigit(value & 15, 16));
        if (!expected.contentEquals(actual)) return bytes;
        String bundle = new String(bytes, StandardCharsets.UTF_8);
        int start = bundle.indexOf("35806:function(");
        int end = bundle.indexOf(",22970:function(", start);
        if (start < 0 || end < start) return bytes;
        String module = "35806:function(module,exports,webpack){webpack.d(exports,{z:function(){return Cache}});"
                + "function Cache(options){this.items=new Map();this.max=options.max;this.ttl=options.ttl;}"
                + "Cache.prototype.get=function(key){var item=this.items.get(key);if(!item)return;"
                + "this.items.delete(key);if(item.expires<=Date.now())return;this.items.set(key,item);return item.value;};"
                + "Cache.prototype.set=function(key,value){this.items.delete(key);this.items.set(key,{value:value,expires:Date.now()+this.ttl});"
                + "if(this.items.size>this.max)this.items.delete(this.items.keys().next().value);return this;};}";
        return (bundle.substring(0, start) + module + bundle.substring(end)).getBytes(StandardCharsets.UTF_8);
    }

    private void read() {
        WebView view = web;
        if (view == null) return;
        if (!sameRoom(view.getUrl())) {
            main.postDelayed(poll, 1500);
            return;
        }
        view.evaluateJavascript(script, json -> {
            if (view != web) return;
            List<KqtDanmaku.Message> messages = parse(json, System.currentTimeMillis());
            if (!reported && !messages.isEmpty()) {
                reported = true;
                Log.i("YingqiTV", "Haixing chat: received " + messages.size() + " recent messages");
            }
            if (!messages.isEmpty()) receiver.accept(messages);
            main.postDelayed(poll, 1300);
        });
    }

    static List<KqtDanmaku.Message> parse(String json, long now) {
        List<KqtDanmaku.Message> result = new ArrayList<>();
        if (json == null || json.length() > 35000) return result;
        try {
            JSONArray list = new JSONArray(json);
            for (int i = 0; i < list.length() && i < 60; i++) {
                JSONObject row = list.optJSONObject(i);
                if (row == null) continue;
                String id = row.optString("id");
                String text = row.optString("text").replaceAll("[\\p{Cc}\\p{Cf}]+", " ").trim();
                long sentAt = row.optLong("sentAt");
                if (id.isEmpty() || id.length() > 100 || text.isEmpty() || sentAt < now - 120000 || sentAt > now + 5000) continue;
                if (text.codePointCount(0, text.length()) > 72) text = text.substring(0, text.offsetByCodePoints(0, 72)) + "…";
                result.add(new KqtDanmaku.Message(id, text, sentAt));
            }
        } catch (JSONException ignored) {
            // The room may still be loading or the site's rendering may have changed.
        }
        return result;
    }
}
