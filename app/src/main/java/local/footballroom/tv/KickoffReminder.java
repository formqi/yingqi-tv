package local.footballroom.tv;

import android.app.*;
import android.content.*;
import android.os.Build;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.*;

public final class KickoffReminder extends BroadcastReceiver {
    private static final String CHANNEL = "kickoff";
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("kickoff",Context.MODE_PRIVATE);
    }

    static List<MatchGuide.Fixture> all(Context c) {
        Map<String,MatchGuide.Fixture> byTime = new LinkedHashMap<>();
        for (String source : new String[]{SportsCatalog.DAMI,SportsCatalog.LIVE178,SportsCatalog.COFFEE,SportsCatalog.XIXI,SportsCatalog.ZBB,SportsCatalog.KAN}) {
            try {
                JSONArray rows = new JSONArray(prefs(c).getString(source,"[]"));
                for (int i=0;i<rows.length();i++) {
                    JSONArray row = rows.getJSONArray(i);
                    MatchGuide.Fixture f = new MatchGuide.Fixture(row.getString(0),row.getString(1),
                            row.getString(2),row.getString(3),row.getLong(4));
                    if (f.start > System.currentTimeMillis()) byTime.put(f.key,f);
                }
            } catch (JSONException ignored) {}
        }
        List<MatchGuide.Fixture> list = new ArrayList<>(byTime.values());
        Collections.sort(list,(a,b) -> Long.compare(a.start,b.start));
        return list;
    }

    static List<MatchGuide.Fixture> upcoming(Context c,Collection<String> teams) {
        List<MatchGuide.Fixture> selected = new ArrayList<>();
        if (!teams.isEmpty()) {
            for (MatchGuide.Fixture f : all(c))
                if (MatchGuide.follows(teams,f.title)) selected.add(f);
        }
        return selected;
    }

    static void replace(Context c,String source,List<MatchGuide.Fixture> fixtures) {
        JSONArray rows = new JSONArray();
        for (MatchGuide.Fixture f : fixtures)
            rows.put(new JSONArray().put(f.sport).put(f.league).put(f.home).put(f.away).put(f.start));
        prefs(c).edit().putString(source,rows.toString()).apply();
    }

    static long sync(Context c,boolean foreground) {
        SharedPreferences p = prefs(c);
        PendingIntent alarm = PendingIntent.getBroadcast(c,0,new Intent(c,KickoffReminder.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager manager = (AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
        long now = System.currentTimeMillis(), next = Long.MAX_VALUE;
        Set<String> sent = p.getStringSet("sent", Collections.emptySet());
        Set<String> keep = new HashSet<>();
        if (p.getBoolean("enabled",false)) {
            next = MatchGuide.plan(upcoming(c,p.getStringSet("teams",Collections.emptySet())),now,sent,keep,f -> {
                if (!foreground) return notifyMatch(c,f);
                UiFeedback.show(c,"即将开赛 · " + f.description(),4200);
                return true;
            });
        }
        p.edit().putStringSet("sent",keep).apply();
        // Foreground uses the activity's handler so a system notification cannot race the toast.
        if (foreground || next == Long.MAX_VALUE) manager.cancel(alarm);
        else if (Build.VERSION.SDK_INT >= 23) manager.setAndAllowWhileIdle(AlarmManager.RTC,next,alarm);
        else manager.set(AlarmManager.RTC,next,alarm);
        return next;
    }

    private static boolean notifyMatch(Context c, MatchGuide.Fixture f) {
        NotificationManager nm = (NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 24 && !nm.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"开赛提醒",NotificationManager.IMPORTANCE_HIGH));
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ?
                new Notification.Builder(c,CHANNEL) : new Notification.Builder(c);
        PendingIntent open = PendingIntent.getActivity(c,f.key.hashCode(),new Intent(c,MainActivity.class)
                .setAction("local.footballroom.OPEN_MATCH").putExtra("home",f.home).putExtra("away",f.away).putExtra("sport",f.sport)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        if (Build.VERSION.SDK_INT >= 26) builder.setTimeoutAfter(Math.max(1,f.start-System.currentTimeMillis()));
        try {
            nm.notify(f.key,1,builder.setSmallIcon(R.drawable.yingqi_mark).setContentTitle("即将开赛 · " + f.title)
                    .setContentText(f.description()).setAutoCancel(true).setContentIntent(open).build());
            return true;
        } catch (SecurityException denied) { return false; }
    }

    @Override public void onReceive(Context c, Intent intent) { sync(c,false); }
}
