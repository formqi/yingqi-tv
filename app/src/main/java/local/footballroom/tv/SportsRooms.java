package local.footballroom.tv;

import android.util.Base64;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;
import org.json.JSONTokener;

import static local.footballroom.tv.SportsCatalog.*;

final class SportsRooms {
    private static final String DAILY_WEB = "https://www.ttkq0dajy010.xyz";
    private static final String DAILY_CONFIG = "https://tt-cfg-01.aptt8bnhq403.xyz/1ftmbzp6s06i8uag9tavp.s";
    private static volatile JSONObject dailyConfig;

    static List<Event> daily() throws Exception {
        List<JSONObject> rooms = dailyRooms();
        Map<String,Event> events = new LinkedHashMap<>();
        for (JSONObject room : rooms) {
            JSONObject association = child(room,"joinMap");
            JSONObject schedule = child(association,"schedule");
            String type = str(child(association,"cls"),"name");
            String id = str(room,"uid"), title = str(room,"title");
            if (!dailyRoomIsLive(room) || id.isEmpty()) continue;
            put(events,event(TIANTIAN,type,title,str(child(association,"match"),"nameAbbr"),str(schedule,"teamNamea"),
                    str(schedule,"teamNameb"),id,() -> {
                List<LiveSource.Stream> streams = new ArrayList<>();
                for (JSONObject current:dailyRooms()) {
                    if (id.equals(str(current,"uid")) && title.equals(str(current,"title")) && dailyRoomIsLive(current)) {
                        stream(streams,str(child(child(current,"joinMap"),"room"),"name"),str(current,"pull"),DAILY_WEB);
                    }
                }
                return streams;
            }));
        }
        return new ArrayList<>(events.values());
    }

    private static boolean dailyRoomIsLive(JSONObject room) {
        return safeRoom(room) && room.optInt("islive") == 1 && room.optInt("hide") == 0
                && room.optInt("type") == 0 && str(room,"typeVal").isEmpty();
    }

    private static List<JSONObject> dailyRooms() throws Exception {
        JSONObject config = dailyConfig;
        if (config == null) {
            String text = request(DAILY_CONFIG,DAILY_WEB,null,Collections.emptyMap()).trim();
            if (text.length() > 524288 || !text.matches("[0-9a-fA-F]+") || text.length()%32 != 0) {
                throw new IOException("天天看球配置不可用");
            }
            byte[] encrypted = new byte[text.length()/2];
            for (int i=0; i<encrypted.length; i++) encrypted[i] = (byte) Integer.parseInt(text.substring(i*2,i*2+2),16);
            byte[] key = {80,(byte)150,34,102,112,121,96,102,49,112,104,(byte)128,51,24,40,102};
            String decoded = decryptDailyConfig(key,encrypted);
            config = new JSONObject(decoded.substring(0,decoded.lastIndexOf('}')+1));
            dailyConfig = config;
        }
        long time = System.currentTimeMillis()/1000;
        String path = "/api?method=listUsersLive&random=" + Math.random();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(bytes("uinapveppygeotoyqmtrcdhuzdfukvsx"),"HmacSHA256"));
        String signature = Base64.encodeToString(mac.doFinal(bytes(path + time)),Base64.NO_WRAP);
        String header = "tt,3,1000000,tt-pc,," + time;
        Map<String,String> headers = new LinkedHashMap<>();
        headers.put("Content-Type","application/x-www-form-urlencoded");
        headers.put("aghash",header + "," + digest("SHA-256",header + "526dc69734aaacba8481c479f3cb2cd7"));
        String url = config.getString("host") + path + "&verify=" + time + "-" + URLEncoder.encode(signature,"UTF-8");
        JSONObject result = object(new JSONTokener(request(url,DAILY_WEB,"",headers)).nextValue());
        return rows(result.opt("data"));
    }

    private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }

    private static String decryptDailyConfig(byte[] key, byte[] encrypted) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/ECB/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"));
        return new String(cipher.doFinal(encrypted),StandardCharsets.UTF_8);
    }

    private static String digest(String algorithm, String text) throws Exception {
        StringBuilder value = new StringBuilder();
        for (byte item : MessageDigest.getInstance(algorithm).digest(bytes(text))) {
            value.append(Character.forDigit((item & 255) >>> 4,16)).append(Character.forDigit(item & 15,16));
        }
        return value.toString();
    }
}
