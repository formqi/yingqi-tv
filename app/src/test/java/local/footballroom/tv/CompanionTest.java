package local.footballroom.tv;

import static org.junit.Assert.*;
import org.junit.Test;
import org.json.*;

public class CompanionTest {
    @Test public void versionsCompareNumerically() {
        assertTrue(AppUpdates.newer("1.10","1.2"));
        assertTrue(AppUpdates.newer("1.2.1","1.2"));
        assertFalse(AppUpdates.newer("1.2","1.2.0"));
        assertFalse(AppUpdates.newer("1.1","1.2"));
        assertFalse(AppUpdates.newer("1.2-beta","1.2"));
    }
    @Test public void backupPreservesNamesTeamsAndSettings() throws Exception {
        ProfileBackup p=new ProfileBackup();
        p.links.put("event:海星体育:9","我喜欢的球赛");
        p.teams.add("湖人"); p.theme=2; p.color=3; p.area=1; p.reminders=true;
        ProfileBackup out=ProfileBackup.parse(p.json());
        assertEquals(p.links,out.links);
        assertEquals(p.teams,out.teams);
        assertTrue(out.reminders);
        assertEquals(2,out.theme);
        assertEquals(1,out.area);
        assertEquals(3,out.color);
    }
    @Test public void backupPreservesDefaultAndLegacyThemes() throws Exception {
        for(int theme=0;theme<=TvDesign.DEFAULT_THEME;theme++){
            ProfileBackup p=new ProfileBackup();
            p.theme=theme;
            assertEquals(theme,ProfileBackup.parse(p.json()).theme);
        }
    }
    @Test(expected=JSONException.class) public void invalidSettingsRejected() throws Exception {
        ProfileBackup p=new ProfileBackup(); p.theme=8;
        ProfileBackup.parse(p.json());
    }
    @Test public void noSystemControls() {
        assertEquals(0,RemoteKeys.code("power"));
        assertEquals(0,RemoteKeys.code("home"));
        assertEquals(23,RemoteKeys.code("ok"));
    }
}
