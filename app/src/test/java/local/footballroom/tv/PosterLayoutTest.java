package local.footballroom.tv;

import org.junit.Test;
import static org.junit.Assert.*;

public class PosterLayoutTest {
    @Test public void discoveryWithResumeRowFitsTitleAndRating(){
        for(float scale:new float[]{1f,1.5f,2f,2.625f}){
            int viewport=Math.round(218*scale), text=Math.round(58*scale);
            int height=PosterLayout.coverHeight(viewport,Math.round(162*scale),text,scale);
            assertTrue(height+text+Math.round(20*scale)<=viewport);
            assertTrue(height>=Math.round(130*scale));
        }
    }
    @Test public void twoRowsFitAfterHeaderCollapses(){
        int height=PosterLayout.coverHeight(396,162,64,1f);
        assertTrue(2*(height+64+11)+9+8<=396);
        assertTrue(height>=110);
    }
    @Test public void shortScreenStillHasCover(){
        assertEquals(48,PosterLayout.coverHeight(122,129,60,1f));
    }
}
