package local.footballroom.tv;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;
import java.util.regex.Pattern;
import static local.footballroom.tv.TvDesign.*;

final class MatchCard extends FrameLayout {
    private static final Pattern TEAMS=Pattern.compile("(?i)\\s+vs\\.?\\s+|\\s*(?:对阵|对战)\\s*|(?<=[一-龥])vs(?=[一-龥])");
    private static final Pattern START=Pattern.compile("(?<![0-9])(?:[01]?[0-9]|2[0-3])[:：][0-5][0-9](?![0-9])");
    private final MatchArtwork image;
    private final PosterCache posters;
    private final java.util.List<Runnable> deferred=new java.util.ArrayList<>();
    private void defer(String url,PosterCache.Target view){
        if(!url.isEmpty())deferred.add(()->posters.load(url,view));
    }
    private boolean requestedPreview;
    void loadArt(boolean lite){
        if(lite&&!hasFocus()){
            if(!requestedPreview&&!deferred.isEmpty())deferred.remove(0).run();
            requestedPreview=true;
            return;
        }
        for(Runnable load:deferred)load.run();
        deferred.clear();
    }
    private final TextView dot;
    private Runnable refreshArt;
    void artReady(){if(hasFocus()&&refreshArt!=null)refreshArt.run();}
    void onArtwork(Runnable callback){refreshArt=callback;}
    android.graphics.Bitmap artwork(){return image.poster();}
    private int teamTone;
    int tone(){return teamTone==0?image.tone():teamTone;}
    private void sample(android.graphics.Bitmap crest){
        if(teamTone!=0)return;
        float[] hsv=new float[3];
        int[] bins=new int[24];
        int peak=0;
        for(int y=0;y<crest.getHeight();y+=Math.max(1,crest.getHeight()/12))
            for(int x=0;x<crest.getWidth();x+=Math.max(1,crest.getWidth()/12)){
                int pixel=crest.getPixel(x,y);
                if(android.graphics.Color.alpha(pixel)<180)continue;
                android.graphics.Color.colorToHSV(pixel,hsv);
                if(hsv[1]<.38f||hsv[2]<.3f)continue;
                int bin=(int)(hsv[0]/15)%24;
                if(++bins[bin]>peak){
                    peak=bins[bin];
                    teamTone=android.graphics.Color.HSVToColor(new float[]{bin*15+7,.58f,.72f});
                }
            }
        if(teamTone!=0)artReady();
    }
    private String points="";
    private final List<TextView> numbers=new ArrayList<>();
    private TextView live;
    private android.view.TextureView preview;
    private View shade;
    String score(){return points;}
    void updateScore(SportsCatalog.Event e){
        String next=e.homeScore+"|"+e.awayScore+"|";
        if(numbers.size()!=2||next.equals(points))return;
        points=next;
        numbers.get(0).setText(e.homeScore);numbers.get(1).setText(e.awayScore);
        setContentDescription(e.title+" "+e.homeScore+" "+e.awayScore+" "+e.detail);
        flashScore();
    }
    void flashScore(){for(TextView number:numbers)TvDesign.pulse(number);}
    android.view.TextureView attachPreview(){
        preview=new android.view.TextureView(getContext());
        preview.setAlpha(0f);
        addView(preview,1,new FrameLayout.LayoutParams(-1,-1));
        shade=new View(getContext());
        shade.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xea101116,0x55101116}));
        shade.setVisibility(INVISIBLE);
        addView(shade,2,new FrameLayout.LayoutParams(-1,-1));
        return preview;
    }
    void showPreview(){
        if(preview==null)return;
        shade.setVisibility(VISIBLE);
        preview.animate().alpha(1f).setDuration(180).start();
        live.setText("预览");
    }
    void removePreview(){
        if(preview==null)return;
        removeView(preview);removeView(shade);
        preview=null;shade=null;live.setText("直播");
    }
    MatchCard(Context c,List<SportsCatalog.Event> events,PosterCache posters,boolean followed){
        super(c);
        this.posters=posters;
        SportsCatalog.Event first=events.get(0),score=first;
        String cover="";
        Set<String> providers=new LinkedHashSet<>();
        for(SportsCatalog.Event event:events){
            providers.add(event.source);
            if(cover.isEmpty())cover=event.cover;
            if(score.homeScore.isEmpty()&&!event.homeScore.isEmpty())score=event;
        }
        String sources=TextUtils.join(" · ",providers);
        setTag(first.source+"/"+(first.group.isEmpty()?first.id:first.group));
        setContentDescription(first.title+" "+score.homeScore+" "+score.awayScore+" "+sources+" "+first.detail);
        setFocusable(true);
        setClickable(true);
        setBackground(surface(c,PANEL,0,19,0));
        setClipToOutline(true);
        StateListDrawable rim=new StateListDrawable();
        rim.addState(new int[]{android.R.attr.state_focused},surface(c,0x0fffffff,WHITE,19,3));
        rim.addState(new int[]{android.R.attr.state_pressed},surface(c,0x26ffffff,WHITE,19,2));
        rim.addState(new int[]{},surface(c,0,0x22ffffff,19,1));
        setForeground(rim);
        image=new MatchArtwork(c,first.sport,first.title.hashCode());
        addView(image,-1,-1);
        defer(cover,image);
        LinearLayout stack=new LinearLayout(c);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(d(16),d(12),d(16),d(12));
        addView(stack,-1,-1);
        LinearLayout top=new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        String league=first.detail.isEmpty()?first.sport:first.detail;
        String clockText=StreamHealth.time(score.kickoff,System.currentTimeMillis(),score.phase);
        String clock=!clockText.isEmpty()?clockText:score.kickoff>0?
                android.text.format.DateFormat.format("HH:mm",score.kickoff).toString():"";
        String matchTitle=first.title;
        java.util.regex.Matcher start=START.matcher(matchTitle);
        if(start.find()){
            if(clock.isEmpty())clock=start.group();
            matchTitle=start.replaceFirst(" ").trim();
        }
        if(!first.leagueBadge.isEmpty()){
            Badge leagueIcon=new Badge(c,"");
            LinearLayout.LayoutParams icon=new LinearLayout.LayoutParams(d(18),d(18));
            icon.rightMargin=d(5);top.addView(leagueIcon,icon);
            defer(first.leagueBadge,leagueIcon);
        }
        top.addView(compactLabel(c,(followed?"★  ":"")+league,12,0xffced1db,true),new LinearLayout.LayoutParams(0,-2,1));
        if(!clock.isEmpty()){
            TextView time=compactLabel(c,clock,12,WHITE,true);
            time.setMaxWidth(d(106));
            final SportsCatalog.Event timed=score;
            if(timed.kickoff>0)clockUpdate=new Runnable(){
                public void run(){
                    String label=StreamHealth.time(timed.kickoff,System.currentTimeMillis(),timed.phase);
                    if(!label.isEmpty())time.setText(label);
                    if(preview==null)live.setText(timed.kickoff>System.currentTimeMillis()?"待开赛":"直播");
                    postDelayed(this,30000);
                }
            };
            time.setPadding(0,0,d(10),0);
            top.addView(time);
        }
        dot=compactLabel(c,"●",12,0xffff5168,true);
        top.addView(dot,d(14),-2);
        live=compactLabel(c,"直播",11,WHITE,true);
        top.addView(live);
        stack.addView(top);
        LinearLayout body=new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_VERTICAL);
        String[] teams=TEAMS.split(matchTitle,2);
        if(teams.length==2){
            String cleaned=teams[0].trim().replaceFirst("^(?:沙特联|印超|越南联|英超|欧冠|西甲|意甲|法甲|德甲|中超|CBA|NBA) +","");
            if(!cleaned.isEmpty())teams[0]=cleaned;
        }
        if(teams.length==2){
            String home="",away="";
            for(SportsCatalog.Event event:events){
                if(home.isEmpty())home=event.homeBadge;
                if(away.isEmpty())away=event.awayBadge;
            }
            body.addView(team(teams[0],score.homeScore,home),-1,d(32));
            body.addView(team(teams[1],score.awayScore,away),-1,d(32));
        }else{
            TextView title=text(c,matchTitle.isEmpty()?first.title:matchTitle,18,WHITE);
            title.setMaxLines(2);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setShadowLayer(d(3),0,1,0x88000000);
            body.addView(title);
        }
        stack.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        stack.addView(compactLabel(c,sources,12,0xffc9cad8,false));
    }
    private final class Badge extends TextView implements PosterCache.Target {
        Badge(Context c,String name){
            super(c);
            String key=name.trim();
            setText(key.isEmpty()?"·":key.substring(0,key.offsetByCodePoints(0,1)));
            setTextSize(11);setGravity(Gravity.CENTER);setTextColor(WHITE);
            int tone=android.graphics.Color.HSVToColor(new float[]{Math.abs(name.hashCode()%360),.51f,.60f});
            setBackground(surface(c,tone,0,14,0));
            setClipToOutline(true);
        }
        public void show(android.graphics.Bitmap bitmap){
            if(getText().length()>0 && !getText().toString().equals("·"))sample(bitmap);
            setText("");
            android.graphics.drawable.BitmapDrawable crest=new android.graphics.drawable.BitmapDrawable(getResources(),bitmap);
            crest.setFilterBitmap(true);
            setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    surface(getContext(),WHITE,0,14,0),crest}));
        }
    }
    private View team(String name,String score,String url){
        LinearLayout row=new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        Badge badge=new Badge(getContext(),name);
        row.addView(badge,d(26),d(26));
        if(!url.isEmpty())defer(url,badge);
        TextView team=compactLabel(getContext(),name.trim(),getResources().getConfiguration().screenWidthDp<820?15:17,WHITE,true);
        team.setPadding(d(8),0,0,0);
        team.setShadowLayer(d(4),0,1,0xaa000000);
        row.addView(team,new LinearLayout.LayoutParams(0,-2,1));
        if(!score.isEmpty()){
            TextView n=compactLabel(getContext(),score,19,WHITE,true);
            n.setGravity(Gravity.CENTER);
            n.setShadowLayer(d(4),0,1,0xdd000000);
            points+=score+"|";numbers.add(n);
            row.addView(n,d(44),-2);
        }
        return row;
    }
    @Override protected void onFocusChanged(boolean focus,int direction,android.graphics.Rect previous){
        super.onFocusChanged(focus,direction,previous);
        dot.animate().cancel();
        dot.setAlpha(1f);
        if(!TvDesign.motion(getContext()))return;
        if(focus)pulseDot();
        if(android.os.Build.VERSION.SDK_INT>=28){
            setOutlineSpotShadowColor(ACCENT);
            setOutlineAmbientShadowColor(ACCENT);
        }
        setElevation(focus?d(7):0);
        float scale=focus?1.025f:1;
        animate().scaleX(scale).scaleY(scale).setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(.9f)).start();
    }
    private void pulseDot(){
        if(!hasFocus()||!isAttachedToWindow())return;
        dot.animate().alpha(dot.getAlpha()>.7f?.38f:1f).setDuration(850).withEndAction(this::pulseDot).start();
    }
    private Runnable clockUpdate;
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(clockUpdate!=null)post(clockUpdate);
    }
    @Override protected void onDetachedFromWindow(){
        if(clockUpdate!=null)removeCallbacks(clockUpdate);
        dot.animate().cancel();
        super.onDetachedFromWindow();
    }
    private int d(int px){return dp(getContext(),px);}
}
