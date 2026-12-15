package local.footballroom.tv;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

import static local.footballroom.tv.TvDesign.*;

final class MatchCard extends LinearLayout {
    private static final Pattern TEAMS = Pattern.compile(
            "(?i)(?:\\s+vs\\.?\\s+|\\s*(?:对阵|对战)\\s*|(?<=[一-龥])\\s*vs\\.?\\s*(?=[一-龥]))");

    MatchCard(Context context, List<SportsCatalog.Event> events, PosterCache posters, boolean followed) {
        super(context);
        SportsCatalog.Event first = events.get(0);
        SportsCatalog.Event score = first;
        String cover = "";
        LinkedHashSet<String> providers = new LinkedHashSet<>();
        for (SportsCatalog.Event event : events) {
            providers.add(event.source);
            if (cover.isEmpty() && !event.cover.isEmpty()) cover = event.cover;
            if (score.homeScore.isEmpty() && !event.homeScore.isEmpty()) score = event;
        }
        String sources = TextUtils.join(" · ",providers);
        setTag(first.group.isEmpty() ? first.source + "/" + first.id : first.group);
        setContentDescription(first.title + "；" + sources + (first.detail.isEmpty() ? "" : " · " + first.detail));
        setOrientation(VERTICAL);
        setFocusable(true);
        setClickable(true);
        setBackground(selectable(context,15));
        setPadding(dp(11),dp(9),dp(11),dp(8));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        String league = first.detail.isEmpty() ? first.sport : first.detail;
        header.addView(compactLabel(context,followed ? "★ " + league : league,11,ACCENT,true),new LayoutParams(0,-2,1));
        TextView live = compactLabel(context,"直播",10,LIVE,true);
        live.setPadding(dp(7),dp(3),dp(7),dp(3));
        live.setBackground(surface(context,0xff473028,0,7,0));
        header.addView(live);
        addView(header,new LayoutParams(-1,-2));

        LinearLayout body = new LinearLayout(context);
        body.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout lines = new LinearLayout(context);
        lines.setOrientation(VERTICAL);
        lines.setGravity(Gravity.CENTER_VERTICAL);
        String[] matchup = TEAMS.split(first.title,2);
        if (matchup.length == 2) {
            lines.addView(teamLine(matchup[0],score.homeScore),new LayoutParams(-1,dp(24)));
            lines.addView(teamLine(matchup[1],score.awayScore),new LayoutParams(-1,dp(24)));
        } else {
            TextView headline = text(context,first.title,15,TEXT);
            headline.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
            headline.setMaxLines(2);
            headline.setEllipsize(TextUtils.TruncateAt.END);
            lines.addView(headline);
        }
        body.addView(lines,new LayoutParams(0,-1,1));
        MatchArtwork artwork = new MatchArtwork(context,first.sport);
        artwork.setBackground(surface(context,0xff352841,0,8,0));
        artwork.setClipToOutline(true);
        LayoutParams artSpace = new LayoutParams(dp(65),dp(46));
        artSpace.leftMargin = dp(8);
        body.addView(artwork,artSpace);
        posters.load(cover,artwork);
        addView(body,new LayoutParams(-1,0,1));

        View rule = new View(context);
        rule.setBackgroundColor(BORDER);
        LayoutParams ruleSpace = new LayoutParams(-1,dp(1));
        ruleSpace.bottomMargin = dp(6);
        addView(rule,ruleSpace);
        addView(compactLabel(context,sources,11,MUTED,false));
    }

    private LinearLayout teamLine(String name, String score) {
        Context context = getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(compactLabel(context,name.trim(),15,TEXT,true),new LayoutParams(0,-2,1));
        if (!score.isEmpty()) {
            TextView number = compactLabel(context,score,16,LIVE,true);
            number.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
            number.setPadding(dp(5),0,0,0);
            row.addView(number);
        }
        return row;
    }

    private int dp(int value) { return TvDesign.dp(getContext(),value); }
}
