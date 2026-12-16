package local.footballroom.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class VodBreaks {
    static List<long[]> parse(String playlist,long expectedMs) {
        if (!playlist.contains("#EXT-X-ENDLIST") || expectedMs<=0) return Collections.emptyList();
        List<long[]> spans=new ArrayList<>();
        double seconds=0;
        long start=-1;
        for (String raw:playlist.split("\n")) {
            String row=raw.trim();
            if (row.equals("#EXT-X-CUE-OUT")||row.startsWith("#EXT-X-CUE-OUT:")) {
                if (start!=-1) return Collections.emptyList();
                start=Math.round(seconds*1000);
            } else if (row.startsWith("#EXTINF:")) {
                double duration;
                try { duration=Double.parseDouble(row.substring(8).split(",",-1)[0]); }
                catch (NumberFormatException e) { return Collections.emptyList(); }
                if (!(duration>=0 && duration<86400)) return Collections.emptyList();
                seconds+=duration;
            } else if (row.equals("#EXT-X-CUE-IN") && start>=0) {
                long end=Math.round(seconds*1000);
                if (end>start && end-start<=300000 && end<expectedMs) spans.add(new long[]{start,end});
                start=-1;
            }
        }
        return Math.abs(expectedMs-seconds*1000)<500?spans:Collections.emptyList();
    }
}
