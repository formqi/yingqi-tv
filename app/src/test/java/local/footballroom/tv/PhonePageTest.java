package local.footballroom.tv;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhonePageTest {
    @Test public void phonePagePreservesLocalFormAndHasNoExternalAssets(){
        String body="<form method=post><input name=value required><button>发送</button></form>";
        Document page=Jsoup.parse(PhonePage.render("映栖台","搜索片名",body));
        assertEquals("搜索片名",page.selectFirst("h1").text());
        assertEquals("映栖台",page.selectFirst("header").text());
        assertEquals(1,page.select("form[method=post] input[name=value][required]").size());
        assertTrue(page.select("[src],link,form[action]").isEmpty());
        assertEquals("no-referrer",page.selectFirst("meta[name=referrer]").attr("content"));
    }

    @Test public void copiedRoomLinksStillNormalize(){
        assertEquals("https://11254shop.top/live/9",PhoneLink.normalize("https://11254shop.top/live/9%20"));
        assertEquals("",PhoneLink.normalize("https://11254shop.top/live/9 https://11254shop.top/live/8"));
    }
}
