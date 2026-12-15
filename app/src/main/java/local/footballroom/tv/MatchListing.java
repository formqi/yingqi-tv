package local.footballroom.tv;

import java.util.*;

final class MatchListing {
    static void append(Map<String,List<SportsCatalog.Event>> cards,List<SportsCatalog.Event> events,
                       String sport,String competition,String search,String provider) {
        for (SportsCatalog.Event event : events) {
            if (!"全部".equals(sport) && !sport.equals(event.sport)) continue;
            if (!Competition.ALL.equals(competition) && !competition.equals(event.competition)) continue;
            if (!(event.title + " " + event.detail + " " + event.competition + " " + provider).toLowerCase(java.util.Locale.ROOT).contains(search)) continue;
            String key = event.group.isEmpty() ? event.source + "/" + event.id : event.group;
            List<SportsCatalog.Event> group = cards.get(key);
            if (group == null) {
                group = new ArrayList<>();
                cards.put(key,group);
            }
            group.add(event);
        }
    }
}
