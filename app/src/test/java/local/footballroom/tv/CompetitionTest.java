package local.footballroom.tv;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CompetitionTest {
    @Test public void recognizesLeagueNamesFromDifferentSources() {
        assertEquals("欧冠",Competition.name("足球"," UEFA Champions League ","皇马 VS 曼城"));
        assertEquals("CBA",Competition.name("篮球","","CBA山东VS广厦"));
        assertEquals("欧冠",Competition.name("足球","","欧冠 皇马 vs 曼城"));
        assertEquals("英冠",Competition.name("足球","英冠","考文垂 vs 米尔沃尔"));
    }

    @Test public void distinguishesCompetitionsWithSimilarNames() {
        assertEquals("亚冠",Competition.name("足球","AFC Champions League","浦和红钻 vs 艾因"));
        assertEquals("WCBA",Competition.name("篮球","","WCBA 北京首钢园女篮 vs 山东"));
        assertEquals("WNBA",Competition.name("篮球","","WNBA 自由人 vs 王牌"));
        assertEquals("",Competition.name("足球","足球","山东 vs 广厦"));
        assertTrue(Competition.featured("足球").contains("欧冠"));
        assertFalse(Competition.featured("足球").contains("CBA"));
        assertTrue(Competition.featured("篮球").contains("CBA"));
    }
}
