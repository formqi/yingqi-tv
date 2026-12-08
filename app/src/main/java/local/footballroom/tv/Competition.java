package local.footballroom.tv;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class Competition {
    static final String ALL = "全部赛事";

    private static final class Rule {
        final String sport, label;
        final Pattern aliases;
        Rule(String sport, String label, String aliases) {
            this.sport = sport;
            this.label = label;
            this.aliases = Pattern.compile(aliases, Pattern.CASE_INSENSITIVE);
        }
    }

    private static final Rule[] RULES = {
            new Rule("足球","欧冠","欧冠|欧洲冠军联赛|欧洲冠军杯|uefa\\s+champions\\s+league|(?<![a-z0-9])ucl(?![a-z0-9])"),
            new Rule("足球","欧联杯","欧联|欧洲联赛|uefa\\s+europa\\s+league"),
            new Rule("足球","亚冠","亚冠|亚洲冠军联赛|afc\\s+champions\\s+league"),
            new Rule("足球","英超","英超|英格兰超级联赛|english\\s+premier\\s+league|^premier\\s+league$"),
            new Rule("足球","西甲","西甲|西班牙甲级联赛|(?<![a-z0-9])la\\s*liga(?![a-z0-9])"),
            new Rule("足球","意甲","意甲|意大利甲级联赛|(?<![a-z0-9])serie\\s+a(?![a-z0-9])"),
            new Rule("足球","德甲","德甲|德国甲级联赛|(?<![a-z0-9])bundesliga(?![a-z0-9])"),
            new Rule("足球","法甲","法甲|法国甲级联赛|(?<![a-z0-9])ligue\\s+1(?![a-z0-9])"),
            new Rule("足球","中超","中超|中国足球超级联赛|chinese\\s+super\\s+league"),
            new Rule("篮球","NBA","(?<![a-z0-9])nba(?![a-z0-9])|美国职业篮球联赛"),
            new Rule("篮球","CBA","(?<![a-z0-9])cba(?![a-z0-9])|中国男子篮球职业联赛|中国男篮职业联赛"),
            new Rule("篮球","WCBA","(?<![a-z0-9])wcba(?![a-z0-9])|中国女子篮球联赛|中国女子篮球职业联赛"),
            new Rule("篮球","WNBA","(?<![a-z0-9])wnba(?![a-z0-9])|美国女子职业篮球联赛"),
            new Rule("篮球","NBL","(?<![a-z0-9])nbl(?![a-z0-9])"),
            new Rule("篮球","欧篮联","欧篮联|欧洲篮球联赛|euroleague")
    };
    private static final Pattern GENERIC = Pattern.compile("^(?:足球|篮球|电竞|其他|比赛|直播|热门|体育|主播|football|basketball|sports)$",
            Pattern.CASE_INSENSITIVE);

    static String name(String sport, String metadata, String title) {
        String labeled = metadata.trim();
        for (Rule rule : RULES) {
            if (rule.sport.equals(sport) && rule.aliases.matcher(labeled).find()) return rule.label;
        }
        for (Rule rule : RULES) {
            if (rule.sport.equals(sport) && rule.aliases.matcher(title).find()) return rule.label;
        }
        return labeled.length() <= 30 && !GENERIC.matcher(labeled).matches() ? labeled : "";
    }

    static List<String> featured(String sport) {
        List<String> featured = new ArrayList<>();
        for (Rule rule : RULES) if ("全部".equals(sport) || rule.sport.equals(sport)) {
            featured.add(rule.label);
        }
        return featured;
    }
}
