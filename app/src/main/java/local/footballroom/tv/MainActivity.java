package local.footballroom.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.text.InputType;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import java.net.Inet4Address;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

import static local.footballroom.tv.TvDesign.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class MainActivity extends Activity {
    private static final int PAGE_CARDS = 20;
    private static final int IMPORT_CHANNELS = 13;
    private static final long PLAYBACK_MENU_TIMEOUT_MS = 3000;
    private static final long SLOW_START_MS = 16000;
    private static final long LONG_STALL_MS = 10000;
    private static final long REPEATED_STALL_MS = 4000;
    private static final long STALL_WINDOW_MS = 30000;
    private static final String[] TV_GROUPS = {"全部","央视","卫视","地方台","国际频道","我的频道","频道收藏"};
    private static final String TV_VBSKY_PLAYLIST = "vbskycnTelevisionPlaylist";
    private static final String TV_VBSKY_UPDATED = "vbskycnTelevisionUpdatedAt";
    private static final long TV_RETRY_INTERVAL_MS = TimeUnit.MINUTES.toMillis(2);
    private static final String TV_PLAYLIST = "publicTelevisionPlaylist";
    private static final String TV_PLAYLIST_UPDATED = "publicTelevisionCatalogUpdatedAt";
    private static final String TV_GANSU_PLAYLIST = "gansuTelevisionPlaylist";
    private static final String TV_INTERNATIONAL_PLAYLIST = "publicInternationalPlaylist";
    private static final String[] DANMAKU_COLOR_NAMES = {"白色","紫色","青色","黄色"};
    private static final int[] DANMAKU_COLORS = {Color.WHITE,0xffd5bcff,0xff82efcd,0xffffdf72};
    private static final String[] DANMAKU_AREA_NAMES = {"上方 1/3","上半屏","全屏"};
    private static final float[] DANMAKU_AREAS = {1f / 3,0.5f,1f};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final PosterCache posters = new PosterCache(handler);
    private final Runnable renderCatalog = this::renderIfLive;
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private final LinkedHashSet<String> saved = new LinkedHashSet<>();
    private final Map<String,String> customNames = new LinkedHashMap<>();
    private final Map<String,String> automaticNames = new LinkedHashMap<>();
    private final LinkedHashSet<String> requestedNames = new LinkedHashSet<>();
    private final ExecutorService chatWork = Executors.newSingleThreadExecutor();
    private final ExecutorService mirrorWork=Executors.newFixedThreadPool(2);
    private final ExecutorService neighborPool=Executors.newSingleThreadExecutor();
    private final ExecutorService qualityWork = Executors.newFixedThreadPool(4);
    private final ExecutorService favoriteWork = Executors.newSingleThreadExecutor();
    private final ExecutorService catalogWork = Executors.newFixedThreadPool(5);
    private final Map<String, List<SportsCatalog.Event>> directory = new LinkedHashMap<>();
    private final Map<String, String> feedErrors = new LinkedHashMap<>();
    private final LinkedHashSet<String> loading = new LinkedHashSet<>();
    private final Map<String, Button> tabs = new LinkedHashMap<>();
    private final Map<String, Button> televisionTabs = new LinkedHashMap<>();
    private String sport = "足球", source = SportsCatalog.ALL, query = "", competition = Competition.ALL;
    private int visibleCards = PAGE_CARDS;
    private Button liveNavigation, savedNavigation, searchButton, sourcesButton, competitionButton, refreshButton, manageFavoritesButton;
    private Button televisionNavigation, importChannelsButton;
    private static final int CONTENT_LEFT = 32;
    private static final int CONTENT_RIGHT = 32;
    private ScrollView cardScroll;
    private Object returnFocusTag;
    private int returnScrollOffset;
    private LinearLayout sportsFilters;
    private View televisionFilters;
    private String televisionFilter = TV_GROUPS[0];
    private int playbackTelevisionGroup;
    private int satelliteStart, regionalStart, internationalStart;
    private String listingSummary="";
    private TextView summary;
    private boolean showSaved;
    private boolean showTelevision;
    private boolean refreshingTelevision, refreshingVbsky;
    private long televisionRefreshInterval, vbskyRetryAt;
    private JSONObject vbskyConfig;
    private List<TelevisionChannels.Channel> vbskyChannels;
    private long televisionRetryAt;
    private List<TelevisionChannels.Channel> publicChannels;
    private List<TelevisionChannels.Channel> regionalChannels, gansuUpdates;
    private List<TelevisionChannels.Channel> internationalSeeds;
    private List<TelevisionChannels.Channel> internationalUpdates;
    private final List<TelevisionChannels.Channel> cctvChannels = TelevisionChannels.cctv();
    private final List<TelevisionChannels.Channel> importedChannels = new ArrayList<>();
    private final List<TelevisionChannels.Station> televisionStations = new ArrayList<>();
    private int importedStationStart;
    private int televisionStationIndex = -1;
    private Dialog televisionStationDialog;
    private List<LiveSource.Stream> streams = new ArrayList<>();
    private final Map<LiveSource.Stream, LineQuality> lineQuality = new LinkedHashMap<>();
    private final Map<LiveSource.Stream, LineQuality> decodedQuality = new LinkedHashMap<>();
    private final LinkedHashSet<Integer> attemptedLines = new LinkedHashSet<>();
    private YingqiDialog lineDialog;
    private ArrayAdapter<String> lineAdapter;
    private Future<?> lineDetails;
    private Future<?> roomLoad;
    private LinearLayout page, list;
    private TextView notice;
    private PhoneLink phone;
    private ExoPlayer player;
    private PlayerView playerView;
    private RoomLoadingView roomLoading;
    private FrameLayout playbackStage;
    private LinearLayout playbackDock;
    private Button playbackBack, playbackButton;
    private View lastPlaybackFocus;
    private final Runnable hidePlaybackMenu = this::hidePlaybackMenu;
    private Runnable checkPlaybackStall;
    private DanmakuView danmakuView;
    private RoomDanmaku roomDanmaku;
    private boolean danmakuEnabled;
    private int danmakuColor, danmakuArea;
    private volatile int roomRequest;
    private int line;
    private boolean watching;
    private boolean televisionPlayback;
    private boolean searchedForStation;
    private ExoPlayer waitingForRoutes;
    private final Runnable routeTimeout = () -> finishRouteSearch(true);
    private boolean mobile;

    private String restoredRoom="";
    @Override protected void onSaveInstanceState(Bundle state){
        if(watching&&!sportsReplay&&!catchupMode&&player!=null&&player.getPlayWhenReady()){
            String key=televisionPlayback&&televisionStationIndex>=0?televisionStationTag(televisionStationIndex):activeRoom;
            if(recent.items.containsKey(key))state.putString("watching18",key);
        }
        super.onSaveInstanceState(state);
    }
    @Override public void onCreate(Bundle state) {
        if(state!=null)restoredRoom=state.getString("watching18","");
        super.onCreate(state);
        android.app.ActivityManager manager=(android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo memory=new android.app.ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        if(!guidePrefs().contains("lite")&&(manager.isLowRamDevice()||
                (memory.totalMem>0&&memory.totalMem<=1100L*1024*1024)))
            guidePrefs().edit().putBoolean("lite",true).apply();
        LinearLayout splash=column();
        splash.setGravity(Gravity.CENTER);
        TvDesign.apply(guidePrefs().getInt("theme",DEFAULT_THEME));
        TvDesign.backdrop(splash);
        ImageView icon=new ImageView(this);
        icon.setImageResource(R.drawable.yingqi_mark);
        splash.addView(icon,dp(76),dp(76));
        TextView brand=text(getString(R.string.app_name),24,TEXT);
        brand.setPadding(0,dp(12),0,0);
        brand.setGravity(Gravity.CENTER);
        splash.addView(brand,LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT);
        setContentView(splash);
        icon.animate().alpha(0.7f).setDuration(520).start();
        splash.postOnAnimation(()->handler.post(()->{
            if (!isFinishing()&&!isDestroyed()) initializeHome();
        }));
    }

    private boolean tvLoaded;
    private void prepareTelevision(){
        if (tvLoaded) return;
        feeds=new ChannelFeeds(guidePrefs());
        loadTelevisionChannels(getPreferences(MODE_PRIVATE));
        loadPublicChannels(getPreferences(MODE_PRIVATE));
        tvLoaded=true;
    }

    private void initializeHome() {
        mobile = getResources().getBoolean(R.bool.mobile_app);
        try {
            TlsSupport.installForLegacyAndroid(this);
        } catch (Exception ex) {
            android.util.Log.w("YingqiTV", "Could not update legacy TLS trust", ex);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try {
            JSONArray links = new JSONArray(getPreferences(MODE_PRIVATE).getString("links", "[]"));
            for (int i = 0; i < links.length(); i++) {
                String url = links.optString(i);
                if (LiveSource.valid(url) || isCatalogFavorite(url)) saved.add(url);
            }
        } catch (org.json.JSONException ex) {
            android.util.Log.w("YingqiTV", "Could not read local favorites", ex);
        }
        readFavoriteNames("favoriteCustomNames",customNames);
        readFavoriteNames("favoriteAutomaticNames",automaticNames);
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        normalizeFavorites();
        io.execute(()->HaixingPortal.discover(false));
        routes = new RouteMemory(guidePrefs().getString("routes","[]"),System.currentTimeMillis());
        probes=new RouteProbes(qualityWork,routes);
        updates=new AppUpdates(this,io,mobile);
        TvDesign.apply(guidePrefs().getInt("theme",DEFAULT_THEME));
        handler.postDelayed(()->{ if(foreground && !watching) updates.check(false); },5000);
        recent = new MatchGuide.Recent(guidePrefs().getString("recent","[]"));
        subscriptions.addAll(guidePrefs().getStringSet("follows18",Collections.emptySet()));
        teams.addAll(guidePrefs().getStringSet("teams",Collections.emptySet()));

        danmakuEnabled = preferences.getBoolean("danmakuEnabled",true);
        danmakuColor = readOption(preferences,"danmakuColor",DANMAKU_COLORS.length);
        danmakuArea = readOption(preferences,"danmakuArea",DANMAKU_AREAS.length);
        refresh();
        showHome();
        boolean fromMatch=jumpToMatch(getIntent());
        android.os.Looper.myQueue().addIdleHandler(()->{
            if(!isDestroyed()){
                prepareTelevision();
                if(!fromMatch&&foreground&&!watching&&!showSaved&&!showTelevision&&recent.items.containsKey(restoredRoom)){
                    if(restoredRoom.startsWith("tv:")||restoredRoom.startsWith("tv-import:"))reopenStation(restoredRoom);
                    else openRoom(restoredRoom,recent.items.get(restoredRoom));
                }else if(!fromMatch&&foreground&&!watching&&!showSaved&&!showTelevision&&guidePrefs().getBoolean("resumeStation",false)){
                    String savedStation=guidePrefs().getString("lastStation","");
                    if(!savedStation.isEmpty())reopenStation(savedStation);
                }
            }
            return false;
        });
    }

    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(page==null)setIntent(intent);else jumpToMatch(intent);
    }
    private boolean jumpToMatch(Intent intent){
        if(intent==null || !"local.footballroom.OPEN_MATCH".equals(intent.getAction()))return false;
        String home=intent.getStringExtra("home"),away=intent.getStringExtra("away");
        if(home==null||away==null||home.length()>100||away.length()>100)return false;
        String kind=intent.getStringExtra("sport");
        if(!"足球".equals(kind)&&!"篮球".equals(kind)&&!"电竞".equals(kind))return false;
        setIntent(new Intent());
        if(watching)showHome();
        showSaved=showTelevision=onlyFollowed=false;
        source=SportsCatalog.ALL;competition=Competition.ALL;sport=kind;
        query=home+" vs "+away;
        resetListing();
        if(loading.isEmpty())refresh();
        UiFeedback.show(this,"已定位 "+query+" · 未开播时请稍后刷新",3800);
        return true;
    }
    private final LinkedHashSet<String> teams = new LinkedHashSet<>();
    private MatchGuide.Recent recent;
    private String historyKey, historyTitle;
    private boolean foreground,resumeLive;
    private final FrameWatch liveWatch=new FrameWatch();
    private long scoreInterval(){
        if(scoreEvent==null || scoreEvent.kickoff>System.currentTimeMillis())return 90000;
        return scoreEvent.homeScore.isEmpty()?30000:20000;
    }
    private final Runnable reminderTick = this::syncReminders;

    private SharedPreferences guidePrefs() { return getSharedPreferences("kickoff",MODE_PRIVATE); }

    private void syncReminders() {
        handler.removeCallbacks(reminderTick);
        long next = KickoffReminder.sync(this,foreground);
        if (foreground && next != Long.MAX_VALUE)
            handler.postDelayed(reminderTick,Math.max(100,next-System.currentTimeMillis()));
    }

    private boolean homeLight;
    private final Runnable themeTick=new Runnable(){
        public void run(){
            handler.removeCallbacks(this);
            if(!foreground||isDestroyed())return;
            if(!watching&&page!=null&&hasWindowFocus()&&guidePrefs().getInt("theme",DEFAULT_THEME)==5&&homeLight!=TvDesign.day()){
                View focused=getCurrentFocus();
                if(focused!=null&&list!=null&&focused.getTag()!=null&&list.findViewWithTag(focused.getTag())==focused)
                    rememberListingPosition(focused.getTag());
                TvDesign.apply(5);
                showHome();
            }
            handler.postDelayed(this,60020-System.currentTimeMillis()%60000);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        if(resumePicker!=null&&!watching){
            ReplayPicker picker=resumePicker;resumePicker=null;
            picker.show();
        }
        handler.post(themeTick);
        if(roomDanmaku!=null && danmakuEnabled)roomDanmaku.enable();
        if(resumeRecovery&&watching){resumeRecovery=false;reloaded=false;recoverLive();}
        if(resumeLive && player!=null){resumeLive=false;player.play();}
        if(watching&&scoreCard!=null)handler.postDelayed(updateScore,scoreInterval());
        if (dirtyFeeds && page!=null) renderIfLive();
        checkRefresh();
        syncReminders();
    }

    @Override protected void onPause() {
        foreground = false;
        saveReplay(false);
        if(replayWait!=null&&replayWait.isShowing()){
            resumePicker=checkingPicker;
            replayWait.dismiss();
        }
        cancelStage();
        handler.removeCallbacks(themeTick);
        handler.removeCallbacks(refreshTick);
        handler.removeCallbacks(renderCatalog);
        handler.removeCallbacks(updateScore);
        cancelWarm();
        syncReminders();
        super.onPause();
    }

    private final LinkedHashSet<String> subscriptions=new LinkedHashSet<>();
    private boolean noFollows(){return teams.isEmpty()&&subscriptions.isEmpty();}
    private void manageFollows(){
        java.util.Set<String> choices=new java.util.TreeSet<>(subscriptions);
        for(List<SportsCatalog.Event> events:directory.values())for(SportsCatalog.Event event:events){
            if(!event.competition.isEmpty())choices.add("联赛 · "+event.competition);
            String voice=commentator(event);
            if(!voice.isEmpty())choices.add("主播 · "+voice);
        }
        if(choices.isEmpty()){UiFeedback.show(this,"暂无可关注的联赛或主播",1800);return;}
        String[] keys=choices.toArray(new String[0]),titles=keys.clone();
        for(int i=0;i<keys.length;i++)titles[i]=(subscriptions.contains(keys[i])?"★  ":"＋  ")+keys[i];
        new YingqiDialog.Builder(this).setTitle("联赛和主播 · 再选取消关注").setItems(titles,(d,i)->{
            if(!subscriptions.remove(keys[i]))subscriptions.add(keys[i]);
            guidePrefs().edit().putStringSet("follows18",new LinkedHashSet<>(subscriptions)).apply();
            if(noFollows())onlyFollowed=false;
            resetListing();
            UiFeedback.show(this,subscriptions.contains(keys[i])?"已关注":"已取消关注",1600);
        }).setNegativeButton("关闭",null).show();
    }
    private boolean followed(List<SportsCatalog.Event> group) {
        for (SportsCatalog.Event item : group) if (MatchGuide.follows(teams,item.title)
                ||subscriptions.contains("联赛 · "+item.competition)||subscriptions.contains("主播 · "+commentator(item)))return true;
        return false;
    }

    private View sportsRow;
    private Button followedButton;
    private boolean onlyFollowed,dirtyFeeds;
    private long lastRefresh;
    private String updatedAt="";
    private final Map<String,Long> feedMs=new LinkedHashMap<>();
    private final Runnable refreshTick=this::checkRefresh;

    private void checkRefresh() {
        handler.removeCallbacks(refreshTick);
        if (!foreground || page==null || isDestroyed()) return;
        int minutes=guidePrefs().getInt("refreshMinutes",5);
        if (minutes<=0) return;
        long delay=minutes*60000L-(SystemClock.elapsedRealtime()-lastRefresh);
        if (delay<=0 && !watching && !showSaved && !showTelevision && loading.isEmpty()) {
            refresh();
            return;
        }
        handler.postDelayed(refreshTick,delay<=0?15000:delay);
    }

    private void setRefreshInterval() {
        int[] minutes={0,2,5,10,15};
        new YingqiDialog.Builder(this).setTitle("体育首页自动刷新")
                .setItems(new String[]{"仅手动刷新","每 2 分钟","每 5 分钟","每 10 分钟","每 15 分钟"},(d,i)->{
                    guidePrefs().edit().putInt("refreshMinutes",minutes[i]).apply();
                    checkRefresh();
                }).show();
    }

    private void resetFilters() {
        sport="全部";
        source=SportsCatalog.ALL;
        competition=Competition.ALL;
        query="";
        onlyFollowed=false;
        resetListing();
    }

    private void schedule(String kind,boolean mine) {
        List<MatchGuide.Fixture> games=MatchGuide.schedule(KickoffReminder.all(this),kind,mine,teams,System.currentTimeMillis());
        List<String> labels=new ArrayList<>();
        labels.add("项目  ·  "+kind+"     切换");
        labels.add(mine?"仅看关注  ·  已开启":"仅看关注  ·  已关闭");
        for (MatchGuide.Fixture game:games)
            labels.add((MatchGuide.follows(teams,game.title)?"★  ":"")+game.description());
        if (games.isEmpty()) labels.add("暂无已公布场次，返回首页刷新");
        new YingqiDialog.Builder(this).setTitle("七天赛程 · 本地时间 · "+games.size()+" 场")
                .setItems(labels.toArray(new String[0]),(d,i)->{
                    if (i==0) {
                        String[] kinds={"全部","足球","篮球"};
                        new YingqiDialog.Builder(this).setTitle("选择项目").setItems(kinds,(dialog,n)->schedule(kinds[n],mine)).show();
                    } else if (i==1) schedule(kind,!mine);
                    else if (!games.isEmpty()) {
                        MatchGuide.Fixture game=games.get(i-2);
                        String[] sides={game.home.trim(),game.away.trim()};
                        String[] actions=new String[3];
                        for (int n=0;n<2;n++) actions[n]=(teams.contains(sides[n])?"取消关注  ":"关注  ")+sides[n];
                        actions[2]="开赛提醒设置";
                        new YingqiDialog.Builder(this).setTitle(game.description()).setItems(actions,(dialog,n)->{
                            if (n==2) { editTeams(); return; }
                            if (!teams.remove(sides[n])) teams.add(sides[n]);
                            persistTeams();
                            schedule(kind,mine);
                        }).setNegativeButton("返回",(dialog,n)->schedule(kind,mine)).show();
                    }
                }).setNegativeButton("关闭",null).show();
    }

    private void editTeams() {
        boolean enabled = guidePrefs().getBoolean("enabled",false);
        List<String> labels = new ArrayList<>();
        labels.add("＋  关注球队");
        labels.add("开赛前 5 分钟提醒     " + (enabled ? "已开启" : "已关闭"));
        List<MatchGuide.Fixture> upcoming = KickoffReminder.upcoming(this,teams);
        labels.add("近期赛程     " + upcoming.size() + " 场");
        List<String> names = new ArrayList<>(teams);
        Collections.sort(names);
        for (String name : names) labels.add("★  " + name + "     取消关注");
        new YingqiDialog.Builder(this).setTitle("球队关注").setItems(labels.toArray(new String[0]),(dialog,index) -> {
            if (index == 0) chooseTeam();
            else if (index == 1) {
                guidePrefs().edit().putBoolean("enabled",!enabled).apply();
                if (!enabled && android.os.Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},72);
                syncReminders();
                UiFeedback.show(this,enabled ? "已关闭提醒" : "已开启提醒，仅限已获取赛程",2600);
            } else if (index == 2) {
                List<String> descriptions = new ArrayList<>();
                for (MatchGuide.Fixture f : upcoming) descriptions.add(f.description());
                YingqiDialog.Builder view = new YingqiDialog.Builder(this).setTitle("关注的赛程 · 本地时间");
                if (descriptions.isEmpty()) view.setMessage("暂无匹配赛程。关注球队后，在首页刷新获取未来七天内的已公布场次。");
                else view.setItems(descriptions.toArray(new String[0]),null);
                view.setPositiveButton("返回",(d,w) -> editTeams()).show();
            } else {
                teams.remove(names.get(index-3));
                saveTeams();
            }
        }).setNegativeButton("关闭",null).show();
    }

    private void saveTeams() {
        persistTeams();
        editTeams();
    }

    private void persistTeams() {
        if (noFollows()) onlyFollowed=false;
        guidePrefs().edit().putStringSet("teams",new LinkedHashSet<>(teams)).apply();
        syncReminders();
        resetListing();
    }

    private void myTeams(){
        if(teams.isEmpty()){editTeams();return;}
        LinearLayout panel=column();
        YingqiDialog dialog=new YingqiDialog.Builder(this).setTitle("我的主队")
            .setView(panel).setNegativeButton("关闭",null).create();
        SettingsRows.action(panel,"管理球队与提醒",teams.size()+" 支",()->{dialog.dismiss();editTeams();});
        int games=0;
        for(String provider:SportsCatalog.SOURCES){
            List<SportsCatalog.Event> feed=directory.get(provider);
            if(feed==null)continue;
            for(SportsCatalog.Event e:feed)if(MatchGuide.follows(teams,e.title)){
                if(games++==0)SettingsRows.section(panel,"正在直播");
                String score=e.homeScore.isEmpty()?"":e.homeScore+" : "+e.awayScore;
                SettingsRows.action(panel,e.title,score+"  "+e.source,()->{dialog.dismiss();openEvent(e);});
                if(games>=24)break;
            }
            if(games>=24)break;
        }
        SettingsRows.section(panel,"即将开赛");
        List<MatchGuide.Fixture> upcoming=KickoffReminder.upcoming(this,teams);
        if(upcoming.isEmpty())panel.addView(text("暂无已公布的赛程",15,MUTED));
        for(int i=0;i<Math.min(upcoming.size(),15);i++)panel.addView(text(upcoming.get(i).description(),15,TEXT));
        dialog.show();
    }
    private void chooseTeam() {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        for (List<SportsCatalog.Event> feed : directory.values()) {
            for (SportsCatalog.Event item : feed) {
                if (item.group.isEmpty()) continue;
                String[] sides = item.title.split(" vs ",2);
                if (sides.length == 2) Collections.addAll(candidates,sides);
            }
        }
        for (MatchGuide.Fixture f : KickoffReminder.all(this)) {
            candidates.add(f.home);
            candidates.add(f.away);
        }
        List<String> labels = new ArrayList<>();
        labels.add("手动输入球队名");
        for (String name : candidates) {
            if (!name.trim().isEmpty() && !MatchGuide.follows(teams,name)) labels.add(name);
        }
        if (labels.size()==1) { addTeam(); return; }
        new YingqiDialog.Builder(this).setTitle("从直播和赛程中选队")
                .setItems(labels.toArray(new String[0]),(d,index) -> {
                    if (index == 0) addTeam();
                    else { teams.add(labels.get(index)); saveTeams(); }
                }).setNegativeButton("返回",(d,w) -> editTeams()).show();
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(code,permissions,grants);
        if (code == 72 && (grants.length==0 || grants[0] != android.content.pm.PackageManager.PERMISSION_GRANTED))
            UiFeedback.show(this,"未允许通知，开赛提醒仅在应用内显示",4200);
    }

    private void addTeam() {
        EditText input = new EditText(this);
        input.setHint("输入球队名，如皇马、湖人");
        input.setSingleLine(true);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(36)});
        LinearLayout field = column();
        field.setPadding(dp(22),0,dp(22),0);
        field.addView(input);
        YingqiDialog dialog = new YingqiDialog.Builder(this).setTitle("关注后，相关比赛会置顶")
                .setView(field).setPositiveButton("关注",null).setNegativeButton("取消",null).show();
        dialog.getButton(YingqiDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            String key = MatchGuide.normalize(name);
            if (key.isEmpty()) { input.setError("请输入球队名"); return; }
            for (String existing : teams) if (MatchGuide.normalize(existing).equals(key)) {
                input.setError("已关注 " + existing); return;
            }
            teams.add(name);
            dialog.dismiss();
            saveTeams();
        });
    }

    private void showRecent() {
        List<String> keys = new ArrayList<>(recent.items.keySet());
        YingqiDialog.Builder dialog = new YingqiDialog.Builder(this).setTitle("最近观看").setNegativeButton("关闭",null);
        if (keys.isEmpty()) dialog.setMessage("成功播放后，最近的 30 条记录会保存在本机。");
        else {
            List<String> labels = new ArrayList<>();
            for (String key : keys) {
                String source = key.startsWith("tv:") || key.startsWith("tv-import:") ? "电视" :
                        isCatalogFavorite(key) ? favoriteSource(key) : "直播";
                labels.add(source + "  ·  " + recent.items.get(key));
            }
            dialog.setItems(labels.toArray(new String[0]),(d,index) -> {
                String key = keys.get(index);
                if (key.startsWith("tv:") || key.startsWith("tv-import:")) {
                    showSaved = false;
                    showTelevision = true;
                    resetListing();
                    for (int i=0;i<televisionStations.size();i++) {
                        if (key.equals(televisionStationTag(i))) { openTelevisionStation(i); return; }
                    }
                    UiFeedback.show(this,"频道已不在列表中",2600);
                } else if (isCatalogFavorite(key) || LiveSource.valid(key)) openRoom(key,recent.items.get(key));
            });
            dialog.setNeutralButton("清空记录",(d,w) -> new YingqiDialog.Builder(this)
                    .setMessage("清空本机观看记录？收藏会保留。").setNegativeButton("取消",null)
                    .setPositiveButton("清空",(confirm,which) -> {
                        recent.items.clear();
                        guidePrefs().edit().remove("recent").apply();populate();
                    }).show());
        }
        dialog.show();
    }

    private void showHome() {
        ReplayPicker back=sportsReplay?activePicker:null;
        saveReplay(false);
        activePicker=null;
        cancelRoomCheck();returnRoom="";
        cancelDial();
        TvDesign.apply(guidePrefs().getInt("theme",DEFAULT_THEME));
        homeLight=TvDesign.light;
        handler.removeCallbacks(updateScore);
        scoreEvent=null;scoreCard=null;
        watching = false;
        sportsReplay=false;
        if (televisionStationIndex >= 0 && !televisionFilter.equals(TV_GROUPS[6]) && !includesTelevisionGroup(TV_GROUPS[televisionGroup(televisionStationIndex)])) {
            televisionFilter = televisionStationIndex >= importedStationStart
                    ? TV_GROUPS[0] : TV_GROUPS[televisionGroup(televisionStationIndex)];
        }
        televisionStationIndex = -1;
        if (televisionStationDialog != null) televisionStationDialog.dismiss();
        roomRequest++;
        cancelRoomLoad();
        closeLineChooser();
        releasePlayer();
        getWindow().getDecorView().setSystemUiVisibility(5894);
        page = column();
        TvDesign.backdrop(page);
        int margin = mobile ? 12 : CONTENT_LEFT;
        page.setPadding(dp(margin),dp(10),dp(mobile ? 12 : CONTENT_RIGHT),dp(7));
        setContentView(page);
        TvDesign.enter(page);
        LinearLayout nav = homeNavigation();
        HorizontalScrollView rail=horizontalScroller(nav);
        rail.setFillViewport(true);
        page.addView(rail,new LinearLayout.LayoutParams(-1,dp(55)));

        LinearLayout header = mobile ? column() : row();
        header.setGravity(mobile ? Gravity.START : Gravity.CENTER_VERTICAL);
        LinearLayout actions = mobile ? row() : header;
        LinearLayout heading = column();
        summary = text("",mobile?25:31,TEXT);
        summary.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        summary.setIncludeFontPadding(false);
        summary.setSingleLine(true);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.addView(summary,new LinearLayout.LayoutParams(-1,mobile?-2:dp(42)));
        notice = text("",12,MUTED);
        notice.setSingleLine(!mobile);
        notice.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.addView(notice,new LinearLayout.LayoutParams(-1,mobile?-2:dp(19)));
        header.addView(heading,mobile ? new LinearLayout.LayoutParams(-1,-2) : new LinearLayout.LayoutParams(0,-2,1));
        if (mobile) {
            LinearLayout.LayoutParams actionSpace = new LinearLayout.LayoutParams(-1,-2);
            actionSpace.topMargin = dp(8);
            header.addView(actions,actionSpace);
        }
        searchButton = button("搜索",this::showSearch);
        TvDesign.pill(searchButton,true);
        TvDesign.icon(searchButton,R.drawable.nav_search);
        actions.addView(searchButton,chipSpace(dp(42)));
        sourcesButton = button("信号源",this::selectSource);
        TvDesign.pill(sourcesButton,true);
        TvDesign.icon(sourcesButton,R.drawable.ctrl_source);
        actions.addView(sourcesButton,chipSpace(dp(42)));
        refreshButton = button("刷新",() -> {
            if (showTelevision) refreshTelevision(true);
            else refresh();
        });
        TvDesign.icon(refreshButton,R.drawable.nav_refresh);
        if(!mobile&&android.os.Build.VERSION.SDK_INT>=23){
            refreshButton.setContentDescription("刷新");
            refreshButton.setText("");
            refreshButton.setCompoundDrawablePadding(0);
            refreshButton.setMinWidth(dp(42));
            refreshButton.setMinimumWidth(dp(42));
        }
        actions.addView(refreshButton,chipSpace(dp(42)));
        manageFavoritesButton = button("管理收藏",this::manageFavorites);
        actions.addView(manageFavoritesButton,chipSpace(dp(42)));
        importChannelsButton = button("频道管理",this::chooseTelevisionImport);
        actions.addView(importChannelsButton,chipSpace(dp(42)));
        LinearLayout.LayoutParams headerSpace = new LinearLayout.LayoutParams(-1,-2);
        headerSpace.setMargins(dp(6),dp(8),0,dp(8));
        page.addView(header,headerSpace);

        LinearLayout televisionFilterRow = row();
        televisionTabs.clear();
        for (String name : TV_GROUPS) {
            Button tab = button(name, () -> {
                televisionFilter = name;
                resetListing();
            });
            TvDesign.pill(tab,true);
            televisionTabs.put(name, tab);
            televisionFilterRow.addView(tab, chipSpace(dp(39)));
        }
        televisionFilters = mobile ? horizontalScroller(televisionFilterRow) : televisionFilterRow;
        page.addView(televisionFilters, new LinearLayout.LayoutParams(-1, dp(mobile?50:43)));

        sportsFilters = row();
        sportsFilters.setPadding(dp(4),0,0,dp(3));
        tabs.clear();
        for (String name : new String[]{"全部","足球","篮球","电竞"}) {
            Button tab = button(name,() -> {
                if (!sport.equals(name)) competition = Competition.ALL;
                sport = name;
                showSaved = false;
                source = SportsCatalog.ALL;
                resetListing();
            });
            TvDesign.pill(tab,true);
            tabs.put(name,tab);
            sportsFilters.addView(tab,chipSpace(dp(39)));
        }
        competitionButton = button("赛事筛选",this::selectCompetition);
        TvDesign.icon(competitionButton,R.drawable.nav_filter);
        sportsFilters.addView(competitionButton,chipSpace(dp(39)));
        followedButton=button("只看关注",()->{
            if (noFollows()) { editTeams(); return; }
            onlyFollowed=!onlyFollowed;
            resetListing();
        });
        sportsFilters.addView(followedButton,chipSpace(dp(39)));
        sportsFilters.addView(button("我的主队",this::myTeams),chipSpace(dp(39)));
        sportsFilters.addView(button("联赛和主播",this::manageFollows),chipSpace(dp(39)));
        sportsFilters.addView(button("七天赛程",()->schedule(sport.equals("电竞")?"全部":sport,onlyFollowed)),chipSpace(dp(39)));
        sportsFilters.addView(button("赛事回放",this::recordings),chipSpace(dp(39)));
        sportsRow=horizontalScroller(sportsFilters);
        page.addView(sportsRow,new LinearLayout.LayoutParams(-1,dp(mobile?50:44)));
        cardScroll = new ScrollView(this);
        cardScroll.setFillViewport(true);
        cardScroll.getViewTreeObserver().addOnScrollChangedListener(this::queueArtwork);
        list = column();cardShape="";
        list.setPadding(0,dp(7),0,dp(13));
        cardScroll.addView(list);
        page.addView(cardScroll,new LinearLayout.LayoutParams(-1,0,1));
        populate();
        if(back!=null)handler.post(()->{
            if(!watching&&foreground&&!isDestroyed())back.show();
        });
        if (showTelevision) televisionNavigation.requestFocus();
        else if (showSaved) savedNavigation.requestFocus();
        else tabs.get(sport).requestFocus();
        if (returnFocusTag != null || returnScrollOffset > 0) {
            ScrollView scroll = cardScroll;
            Object tag = returnFocusTag;
            int offset = returnScrollOffset;
            returnFocusTag = null;
            returnScrollOffset = 0;
            scroll.post(() -> {
                if (watching || cardScroll != scroll) return;
                scroll.scrollTo(0,offset);
                View restored = tag == null ? null : list.findViewWithTag(tag);
                if (!mobile && restored != null) restored.requestFocusFromTouch();
            });
        }
    }

    private LinearLayout homeNavigation() {
        LinearLayout navigation = row();
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.yingqi_mark);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        navigation.addView(mark,new LinearLayout.LayoutParams(dp(34),dp(34)));
        TextView brand = text(getString(R.string.app_name),17,TEXT);
        brand.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        brand.setPadding(dp(9),0,dp(mobile ? 9 : 26),0);
        navigation.addView(brand);
        liveNavigation = button(getString(R.string.nav_channels),() -> { showTelevision = false; showSaved = false; resetListing(); });
        televisionNavigation = button("电视直播",() -> {
            showTelevision = true;
            showSaved = false;
            resetListing();
            refreshTelevision(false);
        });
        savedNavigation = button("收藏",() -> { showTelevision = false; showSaved = true; resetListing(); });
        navigation.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        LinearLayout island=row();
        TvDesign.island(island);
        island.addView(liveNavigation,new LinearLayout.LayoutParams(-2,dp(37)));
        island.addView(televisionNavigation,new LinearLayout.LayoutParams(-2,dp(37)));
        island.addView(button("影视",() -> startActivity(new Intent(this,VodActivity.class))),new LinearLayout.LayoutParams(-2,dp(37)));
        island.addView(savedNavigation,new LinearLayout.LayoutParams(-2,dp(37)));
        island.addView(button("球队关注",this::editTeams),new LinearLayout.LayoutParams(-2,dp(37)));
        island.addView(button("最近观看",this::showRecent),new LinearLayout.LayoutParams(-2,dp(37)));
        for(int i=0;i<island.getChildCount();i++){
            Button item=(Button)island.getChildAt(i);
            TvDesign.pill(item,true);
        }
        navigation.addView(island);
        navigation.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        Button addLink = button(mobile ? "添加链接" : getString(R.string.add_live_link),
                mobile ? this::showMobileLink : this::showPairing);
        addLink.setContentDescription(getString(R.string.add_live_link));
        addLink.setText("添加");
        TvDesign.icon(addLink,R.drawable.nav_add);
        navigation.addView(addLink,chipSpace(dp(37)));
        Button settings=button("设置",this::options);
        TvDesign.icon(settings,R.drawable.nav_settings);
        navigation.addView(settings,chipSpace(dp(37)));
        return navigation;
    }

    private LinearLayout.LayoutParams chipSpace(int height) {
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-2,mobile?Math.max(height,dp(44)):height);
        space.setMarginEnd(dp(TvDesign.CONTROL_GAP));
        return space;
    }

    private void resetListing() {
        TvDesign.enter(cardScroll);
        visibleCards = PAGE_CARDS;
        cardScroll.scrollTo(0,0);
        populate();
    }

    private boolean supportsSport(String provider) {
        if("电竞".equals(sport) && directory.containsKey(provider)){
            for(SportsCatalog.Event e:directory.get(provider))if("电竞".equals(e.sport))return true;
        }
        return "全部".equals(sport) || "电竞".equals(sport) == EsportsCatalog.handles(provider);
    }

    private void spotlight(MatchCard card,SportsCatalog.Event event){
        if(!card.hasFocus()||!card.isAttachedToWindow()||watching||showSaved||showTelevision)return;
        Bitmap art=card.artwork();
        if(art!=null&&TvDesign.motion(this))art=Bitmap.createScaledBitmap(art,18,12,true);
        TvDesign.atmosphere(page,art,card.tone());
        if(!mobile){
            summary.setText(event.title);
            notice.setText((event.detail.isEmpty()?event.sport:event.detail)+"    ·    "+listingSummary);
        }
    }

    private void showSearch() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("球队、联赛或主播");
        input.setText(query);
        input.setSelectAllOnFocus(true);
        LinearLayout field = column();
        TvDesign.searchField(input);
        field.addView(input);
        YingqiDialog dialog = new YingqiDialog.Builder(this).setTitle("搜索直播")
                .setView(field)
                .setNeutralButton("清除",(d,w) -> { query = ""; resetListing(); })
                .setNegativeButton("取消",null)
                .setPositiveButton("搜索",(d,w) -> applySearch(input)).create();
        input.setOnEditorActionListener((view,action,event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
            dialog.dismiss();
            applySearch(input);
            return true;
        });
        dialog.show();
        input.requestFocus();
    }

    private void applySearch(EditText input) {
        query = input.getText().toString().trim();
        showSaved = false;
        resetListing();
    }

    private void renderIfLive() {
        if (foreground && !isDestroyed() && !watching && !showSaved && !showTelevision) populate();
    }

    private final List<List<SportsCatalog.Event>> cardGroups=new ArrayList<>();
    private final List<MatchCard> activeCards=new ArrayList<>();
    private String cardShape="";
    private void continueRow(){
        LinearLayout track=row();
        for(String key:SportsHistory.row(recent.items.keySet())){
            Button b=button(recent.items.get(key),()->openRoom(key,recent.items.get(key)));
            b.setMaxWidth(dp(210));
            b.setTag("continue:"+key);
            track.addView(b,chipSpace(dp(38)));
        }
        if(track.getChildCount()==0)return;
        track.addView(text("  继续观看    ",14,MUTED),0);
        track.setPadding(dp(4),0,dp(6),0);
        track.setGravity(Gravity.CENTER_VERTICAL);
        list.addView(horizontalScroller(track),new LinearLayout.LayoutParams(-1,dp(48)));
    }
    private final Runnable artworkPass=()->{
        if(showSaved||showTelevision||watching||isDestroyed())return;
        boolean lite=guidePrefs().getBoolean("lite",false);
        android.graphics.Rect bounds=new android.graphics.Rect();
        for(int pass=0;pass<3;pass++){
            for(int i=0;i<activeCards.size();i++){
                MatchCard card=activeCards.get(i);
                if(!card.isAttachedToWindow())continue;
                List<SportsCatalog.Event> items=cardGroups.get(i);
                boolean popular=followed(items)||items.get(0).competition.matches(".*(英超|欧冠|西甲|NBA|CBA|世界杯).*");
                int priority=card.hasFocus()?0:card.getGlobalVisibleRect(bounds)?1:popular&&!lite?2:3;
                if(priority==pass)card.loadArt(lite);
            }
        }
    };
    private void queueArtwork(){
        handler.removeCallbacks(artworkPass);
        handler.postDelayed(artworkPass,75);
    }
    private void clearCards(){
        cancelWarm();
        list.removeAllViews();
        cardGroups.clear();activeCards.clear();cardShape="";
    }
    private boolean patchCards(List<List<SportsCatalog.Event>> groups){
        if(activeCards.size()!=Math.min(groups.size(),visibleCards))return false;
        List<Integer> changed=new ArrayList<>();
        for(int i=0;i<activeCards.size();i++){
            List<SportsCatalog.Event> old=cardGroups.get(i),fresh=groups.get(i);
            if(old.size()!=fresh.size()){changed.add(i);continue;}
            for(int j=0;j<old.size();j++){
                SportsCatalog.Event a=old.get(j),b=fresh.get(j);
                if(!a.id.equals(b.id)||!a.source.equals(b.source)||!a.title.equals(b.title)
                    ||!a.detail.equals(b.detail)||!a.favoriteUrl.equals(b.favoriteUrl)
                    ||!a.homeBadge.equals(b.homeBadge)||!a.awayBadge.equals(b.awayBadge)
                    ||!a.leagueBadge.equals(b.leagueBadge)||!a.phase.equals(b.phase)||a.kickoff!=b.kickoff
                    ||!a.cover.equals(b.cover)||!a.competition.equals(b.competition)
                    ||a.homeScore.isEmpty()!=b.homeScore.isEmpty()||a.awayScore.isEmpty()!=b.awayScore.isEmpty()){
                    changed.add(i);break;
                }
            }
        }
        for(int i=0;i<activeCards.size();i++){
            if(changed.contains(i)){
                MatchCard old=activeCards.get(i);
                LinearLayout parent=(LinearLayout)old.getParent();
                int slot=parent.indexOfChild(old);
                if(old.hasFocus())cancelWarm();
                parent.removeViewAt(slot);
                addCardAt(parent,groups.get(i),i,slot);
                continue;
            }
            List<SportsCatalog.Event> row=cardGroups.get(i);
            row.clear();row.addAll(groups.get(i));
            MatchCard card=activeCards.get(i);
            for(SportsCatalog.Event e:row)if(!e.homeScore.isEmpty()){
                card.updateScore(e);lastScores.put(String.valueOf(card.getTag()),card.score());break;
            }
        }
        return true;
    }
    private void populate() {
        View focused = getCurrentFocus();
        Object focusTag = focused == null ? null : focused.getTag();
        int scrollOffset = cardScroll.getScrollY();
        if(showTelevision||showSaved)clearCards();
        liveNavigation.setSelected(!showSaved && !showTelevision);
        televisionNavigation.setSelected(showTelevision);
        savedNavigation.setSelected(showSaved);
        for (Map.Entry<String,Button> tab : tabs.entrySet()) {
            tab.getValue().setSelected(tab.getKey().equals(sport));
        }
        summary.setText(showTelevision ? "电视直播" : showSaved ? "我的收藏" : getString(R.string.on_air));
        searchButton.setText(query.isEmpty() ? "搜索" : "搜索中");
        searchButton.setContentDescription(query.isEmpty() ? "搜索" : "搜索：" + query);
        int sportsVisibility = showSaved || showTelevision ? View.GONE : View.VISIBLE;
        searchButton.setVisibility(sportsVisibility);
        sourcesButton.setVisibility(sportsVisibility);
        refreshButton.setVisibility(showSaved ? View.GONE : View.VISIBLE);
        refreshButton.setEnabled(!showTelevision || !(refreshingTelevision || refreshingVbsky));
        manageFavoritesButton.setVisibility(showSaved && !saved.isEmpty() ? View.VISIBLE : View.GONE);
        importChannelsButton.setVisibility(showTelevision ? View.VISIBLE : View.GONE);
        televisionFilters.setVisibility(showTelevision ? View.VISIBLE : View.GONE);
        for (Map.Entry<String, Button> tab : televisionTabs.entrySet()) {
            tab.getValue().setSelected(tab.getKey().equals(televisionFilter));
        }
        competitionButton.setText(Competition.ALL.equals(competition) ? "赛事筛选" : "赛事 · " + competition);
        competitionButton.setSelected(!Competition.ALL.equals(competition));
        sportsRow.setVisibility(sportsVisibility);
        followedButton.setSelected(onlyFollowed);
        followedButton.setText(onlyFollowed?"★ 只看关注":"只看关注");
        followedButton.setVisibility(noFollows()?View.GONE:View.VISIBLE);
        sourcesButton.setText(SportsCatalog.ALL.equals(source)?"信号源":source);
        sourcesButton.setSelected(!SportsCatalog.ALL.equals(source));
        if(showSaved||showTelevision)TvDesign.backdrop(page);
        if (showTelevision) {
            renderTelevisionChannels();
        } else if (showSaved) {
            notice.setText(saved.size() + " 个房间或直播链接");
            if (saved.isEmpty()) list.addView(text("还没有收藏。可以用「添加直播链接」保存房间或直播链接。",16,MUTED));
            for (String url : saved) {
                addFavorite(url);
                lookupFavoriteName(url);
            }
        } else {
            dirtyFeeds=false;
            Map<String,List<SportsCatalog.Event>> cards = new LinkedHashMap<>();
            int connected = 0, pending = 0, unavailable = 0;
            String search = query.toLowerCase(java.util.Locale.ROOT);
            for (String provider : SportsCatalog.SOURCES) {
                if (!supportsSport(provider)) continue;
                if (!SportsCatalog.ALL.equals(source) && !source.equals(provider)) continue;
                if (loading.contains(provider)) pending++;
                else if (feedErrors.containsKey(provider)) unavailable++;
                else if (directory.containsKey(provider)&&!directory.get(provider).isEmpty()) connected++;
                List<SportsCatalog.Event> events = directory.get(provider);
                if (events == null) continue;
                MatchListing.append(cards,events,sport,competition,search,provider);
            }
            if (onlyFollowed) {
                java.util.Iterator<List<SportsCatalog.Event>> iterator=cards.values().iterator();
                while (iterator.hasNext()) if (!followed(iterator.next())) iterator.remove();
            }
            listingSummary=cards.size()+" 场赛事    ·    "+connected+" 个来源在线"
                    +(pending>0?"    ·    正在更新":updatedAt.isEmpty()?"":"    ·    "+updatedAt+" 更新");
            notice.setText(listingSummary);
            int contentWidth = getResources().getConfiguration().screenWidthDp
                    - (mobile ? 24 : CONTENT_LEFT + CONTENT_RIGHT);
            int columns = contentWidth >= 1130 ? 4 : contentWidth >= 780 ? 3
                    : mobile && contentWidth < 450 ? 1 : 2;
            LinearLayout line = null;
            int i = 0;
            List<List<SportsCatalog.Event>> ordered = new ArrayList<>();
            List<List<SportsCatalog.Event>> rest = new ArrayList<>();
            for (List<SportsCatalog.Event> group : cards.values()) {
                if (followed(group)) ordered.add(group);
                else rest.add(group);
            }
            if(!guidePrefs().getString("voice","").isEmpty()){
                java.util.Comparator<List<SportsCatalog.Event>> fav=(a,b)->Boolean.compare(preferredVoice(b),preferredVoice(a));
                ordered.sort(fav);rest.sort(fav);
            }
            if(guidePrefs().getBoolean("voiceRank",true)){
                promoteVoices(ordered);promoteVoices(rest);
            }
            int priorityCount=ordered.size();
            ordered.addAll(rest);
            if(priorityCount>0&&!onlyFollowed)followedButton.setText("★ 只看关注 · "+priorityCount);
            String shape=columns+"|"+visibleCards+"|"+Math.min(visibleCards+1,ordered.size())+"|"+sport+"|"+competition+"|"+source+"|"+query+"|"+onlyFollowed+"|"+teams+"|"+subscriptions+"|"+SportsHistory.row(recent.items.keySet());
            if(!ordered.isEmpty()&&shape.equals(cardShape)&&patchCards(ordered)){
                if(focusTag!=null){
                    View restored=list.findViewWithTag(focusTag);
                    if(restored!=null&&!restored.hasFocus())restored.requestFocus();
                }
                queueArtwork();
                return;
            }
            clearCards();
            cardShape=shape;
            queueArtwork();
            if(!onlyFollowed&&query.isEmpty()&&(sport.equals("全部")||sport.equals("足球"))&&source.equals(SportsCatalog.ALL)&&competition.equals(Competition.ALL))continueRow();
            for (List<SportsCatalog.Event> group : ordered) {
                if (i >= visibleCards) break;
                if (i % columns == 0) {
                    line = row();
                    list.addView(line);
                }
                addCard(line,group);
                i++;
            }
            if (line != null) for (int j = i % columns; j > 0 && j < columns; j++) {
                LinearLayout.LayoutParams spacer = new LinearLayout.LayoutParams(0,1,1);
                spacer.setMargins(dp(6),0,dp(6),0);
                line.addView(new View(this),spacer);
            }
            if (cards.size() > i) {
                Button more = button("加载更多赛事",() -> {
                    visibleCards += PAGE_CARDS;
                    int previous = cardScroll.getScrollY();
                    populate();
                    cardScroll.post(() -> cardScroll.scrollTo(0,previous));
                });
                more.setTag("more");
                list.addView(more,chipSpace(dp(40)));
            }
            if (cards.isEmpty() && pending==0 && (onlyFollowed || !query.isEmpty() || !sport.equals("全部")
                    || !source.equals(SportsCatalog.ALL) || !Competition.ALL.equals(competition)))
                list.addView(button("清除筛选，查看全部直播",this::resetFilters),chipSpace(dp(40)));
            if (cards.isEmpty() && pending>0) {
                LinearLayout waiting=row();
                waiting.setGravity(Gravity.CENTER);
                UiFeedback.Spinner spinner=new UiFeedback.Spinner(this);
                waiting.addView(spinner,dp(26),dp(26));
                waiting.addView(text("   正在读取赛事…",16,MUTED));
                list.addView(waiting,new LinearLayout.LayoutParams(-1,dp(62)));
                if(!guidePrefs().getBoolean("lite",false)){
                    for(int y=0;y<2;y++){
                        LinearLayout skeleton=row();
                        for(int x=0;x<columns;x++){
                            LinearLayout tile=column();
                            tile.setBackground(surface(this,TvDesign.light?0x0c335588:0x10ffffff,0,19,0));
                            tile.setPadding(dp(18),dp(17),dp(18),dp(17));
                            for(int w:new int[]{84,143,120}){
                                View bar=new View(this);
                                bar.setBackground(surface(this,TvDesign.light?0x18406380:0x15ffffff,0,6,0));
                                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(dp(w),dp(12));
                                size.topMargin=dp(12);
                                tile.addView(bar,size);
                            }
                            LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(0,dp(126),1);
                            slot.setMargins(dp(6),dp(6),dp(6),dp(6));
                            skeleton.addView(tile,slot);
                        }
                        list.addView(skeleton);
                    }
                }
            } else if (cards.isEmpty()) list.addView(text(
                    unavailable > 0 && connected == 0 ? "来源暂不可用，可以刷新重试。"
                            : onlyFollowed ? "关注的球队暂无符合条件的直播。"
                            : !Competition.ALL.equals(competition) ? "当前没有符合筛选条件的 " + competition + " 直播。"
                            : query.isEmpty() ? "当前没有符合条件的直播。" : "没有找到匹配的赛事。",17,MUTED));
        }
        if (focusTag != null) {
            View restored = list.findViewWithTag(focusTag);
            if (restored != null) restored.requestFocus();
        } else if (scrollOffset > 0) {
            cardScroll.post(() -> cardScroll.scrollTo(0,scrollOffset));
        }
    }

    private void addCard(LinearLayout line, List<SportsCatalog.Event> group) {
        addCardAt(line,group,-1,-1);
    }
    private void addCardAt(LinearLayout line,List<SportsCatalog.Event> group,int index,int slot){
        MatchCard card=new MatchCard(this,group,posters,followed(group));
        if(index<0){cardGroups.add(group);activeCards.add(card);}
        else{cardGroups.set(index,group);activeCards.set(index,card);}
        String key=String.valueOf(card.getTag());
        String score=card.score();
        if(!score.isEmpty()){
            String old=lastScores.put(key,score);
            if(old!=null&&!score.equals(old))card.flashScore();
        }
        card.onArtwork(()->spotlight(card,group.get(0)));
        if (!mobile) card.setOnFocusChangeListener((view,focused) -> {
            if(!focused){
                cancelWarm();
                if(!showSaved&&!showTelevision&&!watching){
                    summary.setText(getString(R.string.on_air));
                    notice.setText(listingSummary);
                }
                return;
            }
            card.loadArt(false);
            handler.postDelayed(()->spotlight(card,group.get(0)),105);
            handler.removeCallbacks(pendingWarm);
            pendingWarm=()->warmCard(card,group.get(0));
            handler.postDelayed(pendingWarm,1250);
        });
        card.setOnClickListener(view -> chooseRoom(group, view.getTag()));
        card.setOnLongClickListener(ignored -> {
            matchSheet(group,card.getTag());
            return true;
        });
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(0,dp(mobile?145:getResources().getConfiguration().screenWidthDp>=1250?169:157),1);
        position.setMargins(dp(6),dp(6),dp(6),dp(6));
        line.addView(card,slot,position);
    }

    private void followRow(LinearLayout panel,YingqiDialog dialog,String kind,String value){
        if(value.isEmpty())return;
        String key=kind+" · "+value;
        SettingsRows.action(panel,key,subscriptions.contains(key)?"取消关注":"关注",()->{
            dialog.dismiss();
            if(!subscriptions.remove(key))subscriptions.add(key);
            guidePrefs().edit().putStringSet("follows18",new LinkedHashSet<>(subscriptions)).apply();
            if(noFollows())onlyFollowed=false;
            resetListing();
        });
    }
    private void matchSheet(List<SportsCatalog.Event> group,Object tag){
        SportsCatalog.Event item=group.get(0);
        LinearLayout panel=column();
        YingqiDialog dialog=new YingqiDialog.Builder(this).setTitle(item.title)
                .setView(panel).setNegativeButton("关闭",null).create();
        String when=item.kickoff>0?android.text.format.DateFormat.format("MM-dd HH:mm",item.kickoff).toString():"";
        String score=item.homeScore.isEmpty()?"":item.homeScore+"  :  "+item.awayScore;
        panel.addView(text(item.source+"    "+item.detail+"    "+when,15,MUTED));
        panel.addView(text(score+"    "+StreamHealth.time(item.kickoff,System.currentTimeMillis(),item.phase),20,TEXT));
        SettingsRows.action(panel,"进入直播",group.size()+" 个房间",()->{dialog.dismiss();chooseRoom(group,tag);});
        if(!item.favoriteUrl.isEmpty())SettingsRows.action(panel,"收藏直播间","",()->{dialog.dismiss();save(item.favoriteUrl,"");});
        followRow(panel,dialog,"联赛",item.competition);
        followRow(panel,dialog,"主播",commentator(item));
        String[] names=item.title.split(" vs ",2);
        if(names.length==2){
            for(String team:names)if(!team.trim().isEmpty()){
                SettingsRows.action(panel,team,teams.contains(team)?"取消关注":"关注",()->{
                    dialog.dismiss();if(!teams.remove(team))teams.add(team);saveTeams();
                });
            }
            int shown=0;
            for(MatchGuide.Fixture f:KickoffReminder.all(this)){
                if(f.sport.equals(item.sport)&&MatchGuide.follows(java.util.Arrays.asList(names),f.title)){
                    if(shown++==0)SettingsRows.section(panel,"两队近期赛程");
                    panel.addView(text(f.description(),14,MUTED));
                    if(shown>=5)break;
                }
            }
        }
        dialog.show();
    }

    private void chooseRoom(List<SportsCatalog.Event> group, Object tag) {
        if (group.size() == 1) {
            SportsCatalog.Event item = group.get(0);
            rememberListingPosition(tag);
            openEvent(item);
            return;
        }
        String[] labels = new String[group.size()];
        for (int i = 0; i < group.size(); i++) {
            SportsCatalog.Event room = group.get(i);
            labels[i] = room.source + (room.detail.isEmpty() ? "" : " · " + room.detail);
        }
        new YingqiDialog.Builder(this).setTitle(group.get(0).title).setItems(labels,(dialog,index) -> {
            SportsCatalog.Event room = group.get(index);
            rememberListingPosition(tag);
            openEvent(room);
        }).show();
    }

    private RouteMemory routes;
    private RouteProbes probes;
    private Runnable pendingWarm=()->{};
    private Future<?> previewProbe;
    private final Runnable endPreview=this::stopPreview;
    private SportsCatalog.Event warmed;
    private Future<List<LiveSource.Stream>> warmLoad;
    private long warmStarted;

    private final android.util.LruCache<String,String> lastScores=new android.util.LruCache<>(300);
    private ExoPlayer previewPlayer;
    private MatchCard previewCard;
    private void stopPreview(){
        handler.removeCallbacks(endPreview);
        if(previewPlayer!=null){
            previewPlayer.release();
            previewPlayer=null;
        }
        if(previewCard!=null)previewCard.removePreview();
        previewCard=null;
    }
    private static final int[] PREVIEW_SECONDS={6,12,30};
    private int previewIndex(){
        int index=guidePrefs().getInt("previewTime",1);
        return index>=0&&index<PREVIEW_SECONDS.length?index:1;
    }
    private View previewDurationSetting(LinearLayout panel){
        String[] labels=new String[PREVIEW_SECONDS.length];
        for(int i=0;i<labels.length;i++)labels[i]=PREVIEW_SECONDS[i]+" 秒";
        String title="静音预览时长";
        return SettingsRows.action(panel,title,labels[previewIndex()],detail->
            new YingqiDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(labels,previewIndex(),(dialog,index)->{
                    guidePrefs().edit().putInt("previewTime",index).apply();
                    detail.setText(labels[index]);
                    dialog.dismiss();
                }).setNegativeButton("取消",null).show());
    }
    private boolean previewAllowed(MatchCard card){
        return foreground&&!watching&&hasWindowFocus()&&card.isAttachedToWindow()&&card.hasFocus()
                &&guidePrefs().getBoolean("silentPreview",true)
                && !((android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE)).isLowRamDevice();
    }
    private void startPreview(MatchCard card,SportsCatalog.Event event,LiveSource.Stream stream){
        if(event!=warmed||!previewAllowed(card)||previewPlayer!=null||LebSource.isRtc(stream))return;
        try{
            DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
                    .setUserAgent(LiveSource.DESKTOP_AGENT).setConnectTimeoutMs(4500).setReadTimeoutMs(5000);
            if(stream.referer!=null)http.setDefaultRequestProperties(Collections.singletonMap("Referer",stream.referer));
            ExoPlayer session=new ExoPlayer.Builder(this).setMediaSourceFactory(new DefaultMediaSourceFactory(http)).build();
            previewPlayer=session;
            previewCard=card;
            session.setVolume(0);
            session.setTrackSelectionParameters(session.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO,true)
                    .setMaxVideoSize(640,360).setForceLowestBitrate(true).build());
            session.setVideoTextureView(card.attachPreview());
            session.addListener(new Player.Listener(){
                boolean shown;
                @Override public void onRenderedFirstFrame(){
                    if(session!=previewPlayer||shown)return;
                    shown=true;
                    handler.removeCallbacks(endPreview);
                    card.showPreview();
                    handler.postDelayed(endPreview,PREVIEW_SECONDS[previewIndex()]*1000L);
                }
                @Override public void onPlayerError(androidx.media3.common.PlaybackException error){
                    if(session==previewPlayer)stopPreview();
                }
            });
            session.setMediaItem(new MediaItem.Builder().setUri(stream.url).setMimeType(stream.mimeType).build());
            handler.postDelayed(endPreview,12000);
            session.prepare();
            session.play();
        }catch(RuntimeException ignored){stopPreview();}
    }
    private void cancelWarm() {
        handler.removeCallbacks(pendingWarm);
        if(previewProbe!=null)previewProbe.cancel(true);
        previewProbe=null;
        stopPreview();
        if (warmLoad != null) warmLoad.cancel(true);
        warmed = null;
        warmLoad = null;
    }

    private void warmCard(MatchCard card,SportsCatalog.Event event) {
        if(guidePrefs().getBoolean("lite",false)||!foreground||watching||!card.hasFocus()||!card.isAttachedToWindow()||!hasWindowFocus())return;
        cancelWarm();
        warmStarted=SystemClock.elapsedRealtime();
        warmed=event;
        boolean preview=previewAllowed(card);
        warmLoad=io.submit(()->{
            List<LiveSource.Stream> streams=event.playback.load();
            if(preview&&!streams.isEmpty()){
                LiveSource.Stream first=streams.get(0);
                handler.post(()->startPreview(card,event,first));
            }
            if(!Thread.currentThread().isInterrupted()&&streams.size()>1&&!qualityWork.isShutdown()){
                LiveSource.Stream target=streams.get(preferred(streams,probes.known(streams)).get(0));
                if(LineQuality.canProbe(target))handler.post(()->{
                    if(warmed==event&&foreground&&card.hasFocus()&&card.isAttachedToWindow()&&!qualityWork.isShutdown())
                        previewProbe=qualityWork.submit(()->probes.readLineQuality(target));
                });
            }
            return streams;
        });
    }

    private final SportsHealth health=new SportsHealth();
    private void rate(LiveSource.Stream stream,int change) {
        if(change<=-2)SportsExtra.failed(playingEvent);
        if(!televisionPlayback&&!sportsReplay&&change<0)health.failure(stream.url,SystemClock.elapsedRealtime());
        if(televisionPlayback&&change<0)probes.failed(stream);
        guidePrefs().edit().putString("routes",routes.record(stream,change,System.currentTimeMillis())).apply();
    }

    private List<Integer> preferred(List<LiveSource.Stream> options,Map<LiveSource.Stream,LineQuality> known) {
        List<Integer> order=new ArrayList<>(routes.order(options,known,System.currentTimeMillis()));
        long now=SystemClock.elapsedRealtime();
        if(!televisionPlayback)order.sort(java.util.Comparator.comparingInt(i->{
            LiveSource.Stream input=options.get(i);
            return health.penalty(input.url,input.label,now);
        }));
        return order;
    }

    private final Map<String,java.util.Set<String>> previousRooms=new LinkedHashMap<>();
    private void notifyFavorites(String provider,List<SportsCatalog.Event> items){
        java.util.Set<String> current=new LinkedHashSet<>();
        for(SportsCatalog.Event e:items){
            String key=e.favoriteUrl.isEmpty()?"event:"+provider+":"+e.id:e.favoriteUrl;
            for(String url:saved) if(ReplayGuide.sameRoom(url,key))current.add(url);
        }
        java.util.Set<String> previous=previousRooms.put(provider,current);
        if(previous==null||!foreground||!guidePrefs().getBoolean("anchorAlerts",true))return;
        for(String url:current)if(!previous.contains(url)){
            UiFeedback.show(this,"收藏开播 · "+favoriteTitle(url),4200);
            break;
        }
    }

    private TextView scoreCard;
    private SportsCatalog.Event scoreEvent;
    private boolean replayStarted;
    private final Runnable updateScore=this::pollScore;
    private void paintScore(){
        if(scoreCard==null||scoreEvent==null)return;
        SportsCatalog.Event e=scoreEvent;
        String score=e.homeScore.isEmpty()?"":"   "+e.homeScore+" : "+e.awayScore;
        String time=e.phase.isEmpty()?e.kickoff<=0?"":"   "+android.text.format.DateFormat.format("HH:mm",e.kickoff)+" 开赛":"   "+e.phase;
        if(scoreCard.getTag()!=null&&!score.equals(scoreCard.getTag()))TvDesign.pulse(scoreCard);
        scoreCard.setTag(score);
        scoreCard.setText(e.title+score+time);
    }
    private void pollScore(){
        SportsCatalog.Event before=scoreEvent;
        if(!watching||!foreground||before==null||isDestroyed())return;
        int generation=roomRequest;
        catalogWork.execute(()->{
            SportsCatalog.Event updated=null;
            try {
                for(SportsCatalog.Event item:SportsCatalog.scoreboard(before)){
                    if(item.id.equals(before.id)&&item.title.equals(before.title)){updated=item;break;}
                }
            }catch(Exception ignored){}
            SportsCatalog.Event found=updated;
            handler.post(()->{
                if(!watching||!foreground||generation!=roomRequest||isDestroyed())return;
                if(found!=null){
                    scoreEvent=found;
                    paintScore();
                    if(found.phase.matches(".*(完场|结束|已完赛).*")){findReplay();return;}
                }
                handler.removeCallbacks(updateScore);
                handler.postDelayed(updateScore,found==null?90000:scoreInterval());
            });
        });
    }
    private ReplayPicker activePicker,checkingPicker,resumePicker;
    private YingqiDialog replayWait;
    private ReplayHistory history;
    private boolean replayRendered;
    private ReplayHistory replayHistory(){
        if(history==null)history=new ReplayHistory(guidePrefs().getString("sportsReplayProgress",""));
        return history;
    }
    private void saveReplay(boolean completed){
        if(!sportsReplay||player==null||!replayRendered)return;
        replayHistory().save(activeRoom,player.getCurrentPosition(),player.getDuration(),
                completed||player.getPlaybackState()==Player.STATE_ENDED);
        guidePrefs().edit().putString("sportsReplayProgress",history.encode()).apply();
    }
    private final Runnable checkpoint=new Runnable(){
        @Override public void run(){
            if(!sportsReplay||player==null)return;
            if(player.isPlaying())saveReplay(false);
            handler.postDelayed(this,15000);
        }
    };
    private void trackCheck(YingqiDialog dialog,Future<?> task,ReplayPicker picker){
        replayWait=dialog;checkingPicker=picker;
        dialog.setOnDismissListener(d->{
            task.cancel(true);
            if(dialog==replayWait){replayWait=null;checkingPicker=null;}
        });
    }
    private void recordings(){
        YingqiDialog waiting=new YingqiDialog.Builder(this).setTitle("赛事回放")
                .setMessage("正在读取最近 72 小时的录像…").setNegativeButton("取消",null).show();
        Future<?> task=io.submit(()->{
            try{
                List<SportsExtra.Recording> rows=SportsExtra.recordings();
                handler.post(()->{
                    if(!waiting.isShowing()||isDestroyed())return;
                    waiting.dismiss();
                    new ReplayPicker(rows).show();
                });
            }catch(Exception failure){
                handler.post(()->{
                    if(!waiting.isShowing()||isDestroyed())return;
                    waiting.dismiss();UiFeedback.show(this,"录像目录暂时无法读取，请稍后重试",2500);
                });
            }
        });
        trackCheck(waiting,task,null);
    }
    private final class ReplayPicker{
        final List<SportsExtra.Recording> all;
        String day="",league="",team="",selectedPath="";
        boolean onlyWatched;
        ReplayPicker(List<SportsExtra.Recording> rows){all=rows;}
        void select(boolean dates){
            LinkedHashSet<String> names=new LinkedHashSet<>();
            names.add(dates?"全部日期":"全部联赛");
            for(SportsExtra.Recording item:all)names.add(dates?item.date:item.league);
            String[] labels=names.toArray(new String[0]);
            new YingqiDialog.Builder(MainActivity.this).setTitle(dates?"日期":"联赛")
                .setItems(labels,(d,i)->{
                    if(dates)day=i==0?"":labels[i];else league=i==0?"":labels[i];
                    show();
                }).setNegativeButton("返回",(d,i)->show()).show();
        }
        private void checkRecording(SportsExtra.Recording r){
            selectedPath=r.path;
            YingqiDialog wait=new YingqiDialog.Builder(MainActivity.this).setTitle(r.title)
                    .setMessage("正在检查录像线路…").setNegativeButton("取消",null).show();
            Future<?> task=io.submit(()->{
                List<LiveSource.Stream> verified=new ArrayList<>();
                try{
                    for(LiveSource.Stream line:r.play()){
                        if(Thread.currentThread().isInterrupted())return;
                        try{if(LineQuality.probeNetworkSpeed(line)>0)verified.add(line);}catch(Exception ignored){}
                        if(verified.size()>=3)break;
                    }
                }catch(Exception ignored){}
                handler.post(()->{
                    if(!wait.isShowing()||isDestroyed()||!foreground)return;
                    wait.dismiss();
                    if(verified.isEmpty()){
                        new YingqiDialog.Builder(MainActivity.this).setTitle(r.title)
                            .setMessage("本场暂时没有可在应用内播放的公开录像。")
                            .setPositiveButton("返回列表",(d,n)->show()).setNegativeButton("关闭",null).show();
                        return;
                    }
                    activePicker=this;
                    openPlayback(r.title,new SportsExtra.ReplayLookup(verified,r::play),false,"record:"+r.path);
                });
            });
            trackCheck(wait,task,this);
        }
        void show(){
            List<SportsExtra.Recording> matches=new ArrayList<>();
            List<String> labels=new ArrayList<>();
            labels.add("日期    "+(day.isEmpty()?"全部":day));
            labels.add("联赛    "+(league.isEmpty()?"全部":league));
            labels.add("球队    "+(team.isEmpty()?"输入队名":team));
            ReplayHistory log=replayHistory();
            int selected=0;
            for(SportsExtra.Recording item:all)if(item.matches(day,league,team)){
                String id="record:"+item.path;
                if(onlyWatched&&!log.watched(id))continue;
                if(item.path.equals(selectedPath))selected=labels.size();
                long ms=log.position(id);
                String progress=ms>0?String.format(java.util.Locale.ROOT,"续看 %d:%02d · ",ms/60000,ms/1000%60)
                        :log.watched(id)?"已看 · ":"";
                matches.add(item);
                labels.add(progress+item.date.substring(5)+"   "+item.league+"   ·   "+item.title);
            }
            YingqiDialog browser=new YingqiDialog.Builder(MainActivity.this)
                .setTitle((onlyWatched?"观看记录":"赛事回放")+" · 近 72 小时 · "+matches.size()+" 场")
                .setItems(labels.toArray(new String[0]),(d,i)->{
                    if(i<2){select(i==0);return;}
                    if(i==2){
                        EditText input=new EditText(MainActivity.this);input.setSingleLine(true);
                        TvDesign.searchField(input);input.setText(team);input.setHint("输入球队名，留空显示全部");
                        new YingqiDialog.Builder(MainActivity.this).setTitle("筛选球队").setView(input)
                            .setPositiveButton("确定",(w,n)->{team=input.getText().toString().trim();show();})
                            .setNegativeButton("取消",(w,n)->show()).show();
                        return;
                    }
                    SportsExtra.Recording r=matches.get(i-3);
                    checkRecording(r);
                }).setNeutralButton(onlyWatched?"全部录像":"观看记录",(d,i)->{
                    onlyWatched=!onlyWatched;show();
                }).setNegativeButton("关闭",null).show();
            if(selected>0){
                ListView list=browser.getListView();
                int index=selected;
                list.post(()->{
                    if(browser.isShowing()){list.requestFocus();list.setSelection(index);}
                });
            }
        }
    }
    private void findReplay(){
        if(replayStarted||scoreEvent==null||!guidePrefs().getBoolean("replays",true))return;
        String title=scoreEvent.title;
        String[] teams=ReplayGuide.teams(title);
        if(teams.length!=2)return;
        replayStarted=true;
        int token=roomRequest;
        List<VodCatalog.Source> sites=ReplayGuide.enabled(getSharedPreferences("cinema",MODE_PRIVATE));
        if(sites.isEmpty())return;
        showPlaybackStatus("直播结束，正在查找双方的比赛录像…");
        java.util.concurrent.atomic.AtomicBoolean done=new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicInteger remaining=new java.util.concurrent.atomic.AtomicInteger(sites.size());
        Runnable noResult=()->{
            if(token==roomRequest&&watching&&!isDestroyed()&&done.compareAndSet(false,true))
                showPlaybackStatus("尚未找到双方的比赛录像");
        };
        handler.postDelayed(noResult,18000);
        for(VodCatalog.Source s:sites) catalogWork.execute(()->{
            if(done.get()||token!=roomRequest)return;
            try{
                String data=VodCatalog.fetch(VodCatalog.query(s,"wd",teams[0].trim()));
                for(VodCatalog.Film film:VodCatalog.films(s,data)){
                    if(!ReplayGuide.accepts(title,film))continue;
                    if(VodCatalog.lines(data,film.id).isEmpty()&&VodCatalog.lines(VodCatalog.fetch(VodCatalog.query(s,"ids",film.id)),film.id).isEmpty())continue;
                    String snapshot=film.snapshot().toString();
                    handler.post(()->{
                        if(token!=roomRequest||!foreground||isDestroyed()||!done.compareAndSet(false,true))return;
                        showPlaybackStatus("发现相关录像，请核对场次");
                        new YingqiDialog.Builder(this).setTitle("相关回放 · 请核对日期").setMessage(film.title+"  "+film.year)
                            .setPositiveButton("查看详情",(d,n)->startActivity(new Intent(this,VodActivity.class).putExtra("replay",snapshot)))
                            .setNegativeButton("关闭",null).show();
                    });
                    break;
                }
            } catch(Exception ignored){} finally {if(remaining.decrementAndGet()==0)handler.post(noResult);}
        });
    }
    private void openEvent(SportsCatalog.Event event) {
        String key = event.favoriteUrl.isEmpty() ? "event:" + event.source + ":" + event.id : event.favoriteUrl;
        if (event != warmed || warmLoad == null || SystemClock.elapsedRealtime()-warmStarted >= 15000) {
            openPlayback(event.title,event.playback,false,key);
            return;
        }
        Future<List<LiveSource.Stream>> pending = warmLoad;
        warmed = null;
        warmLoad = null;
        openPlayback(event.title,new SportsCatalog.Playback() {
            private boolean first = true;
            @Override public List<LiveSource.Stream> load() throws Exception {
                if (first) {
                    first = false;
                    try {
                        List<LiveSource.Stream> cached = pending.get(1200,TimeUnit.MILLISECONDS);
                        if (!cached.isEmpty()) return cached;
                    } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException ignored) {
                        // A speculative lookup must never prevent a fresh request.
                    } finally { pending.cancel(true); }
                }
                return event.playback.load();
            }
        },false,key);
    }

    private static boolean isCatalogFavorite(String key) {return SportsHistory.catalog(key);}

    private static String favoriteSource(String key) {
        return isCatalogFavorite(key) ? key.split(":", 3)[1] : Uri.parse(key).getHost();
    }

    private String favoriteTitle(String url) {
        String custom = customNames.get(url);
        return custom == null ? defaultFavoriteTitle(url) : custom;
    }

    private String defaultFavoriteTitle(String url) {
        String label = automaticNames.get(url);
        if (label != null) return label;
        if (isCatalogFavorite(url)) return favoriteSource(url);
        return LiveSource.isRoom(url)
                ? "直播房间 " + android.net.Uri.parse(url).getLastPathSegment() : "直播直链";
    }

    private void readFavoriteNames(String key, Map<String,String> names) {
        try {
            JSONObject values = new JSONObject(getPreferences(MODE_PRIVATE).getString(key,"{}"));
            for (String url : saved) {
                String name = values.optString(url).trim();
                if (!name.isEmpty()) names.put(url,name);
            }
        } catch (org.json.JSONException ex) {
            android.util.Log.w("YingqiTV","Could not read favorite names",ex);
        }
    }

    private void lookupFavoriteName(String url) {
        if (isCatalogFavorite(url) || !LiveSource.isRoom(url) || !requestedNames.add(url)) return;
        favoriteWork.execute(() -> {
            try {
                String label = LiveSource.favoriteLabel(url);
                if (label.isEmpty()) return;
                handler.post(() -> {
                    if (isDestroyed() || !saved.contains(url) || label.equals(automaticNames.get(url))) return;
                    automaticNames.put(url,label);
                    writeSaved();
                    if (!watching && showSaved && !customNames.containsKey(url)) populate();
                });
            } catch (Exception ex) {
                android.util.Log.d("YingqiTV","Favorite nickname unavailable",ex);
            }
        });
    }

    private void addFavorite(String url) {
        String title = favoriteTitle(url);
        String host = favoriteSource(url);
        LinearLayout card = row();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setTag(url);
        card.setContentDescription(title + " · " + host);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackground(controlBackground());
        card.setPadding(dp(12),dp(9),dp(15),dp(9));
        card.setOnClickListener(view -> {
            rememberListingPosition(view.getTag());
            openRoom(url,title);
        });
        card.setOnLongClickListener(view -> {
            favoriteActions(url);
            return true;
        });

        TextView kind = text(isCatalogFavorite(url) || LiveSource.isRoom(url) ? "房间" : "直链",11,ACCENT);
        kind.setGravity(Gravity.CENTER);
        kind.setBackground(surface(this,SELECTED,0,12,0));
        kind.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(kind,new LinearLayout.LayoutParams(dp(46),dp(38)));

        LinearLayout labels = column();
        labels.setPadding(dp(11),0,dp(8),0);
        TextView name = text(title,16,TEXT);
        name.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(name);
        TextView origin = text(host,11,MUTED);
        origin.setSingleLine(true);
        origin.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(origin);
        card.addView(labels,new LinearLayout.LayoutParams(0,-2,1));

        TextView arrow = text("›",24,ACCENT);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(arrow);
        LinearLayout.LayoutParams position = new LinearLayout.LayoutParams(-1,dp(66));
        position.bottomMargin = dp(7);
        list.addView(card,position);
    }

    private void manageFavorites() {
        List<String> links = new ArrayList<>(saved);
        if (links.isEmpty()) return;
        String[] titles = new String[links.size()];
        for (int i = 0; i < links.size(); i++) {
            String url = links.get(i);
            titles[i] = favoriteTitle(url) + " · " + favoriteSource(url);
        }
        new YingqiDialog.Builder(this).setTitle("管理收藏  ·  "+links.size())
                .setItems(titles,(dialog,index) -> favoriteActions(links.get(index)))
                .setNegativeButton("关闭",null).show();
    }

    private void favoriteActions(String url) {
        LinearLayout panel=column();
        YingqiDialog menu=new YingqiDialog.Builder(this).setTitle(favoriteTitle(url)).setView(panel)
                .setNegativeButton("返回",null).create();
        SettingsRows.section(panel,favoriteSource(url));
        SettingsRows.action(panel,"打开直播","",()->{menu.dismiss();openRoom(url,favoriteTitle(url));});
        SettingsRows.action(panel,"修改名称","",()->{menu.dismiss();renameFavorite(url);});
        SettingsRows.section(panel,"管理");
        SettingsRows.action(panel,"移除收藏","",()->{menu.dismiss();confirmRemoveFavorite(url);});
        menu.show();
        panel.getChildAt(1).requestFocus();
    }

    private void renameFavorite(String url) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        input.setText(favoriteTitle(url));
        input.setSelectAllOnFocus(true);
        LinearLayout field = column();
        field.setPadding(dp(23),0,dp(23),0);
        field.addView(input);
        new YingqiDialog.Builder(this).setTitle("修改收藏名称")
                .setView(field)
                .setNegativeButton("取消",null)
                .setNeutralButton("恢复自动名称",(dialog,which) -> renameFavorite(url,""))
                .setPositiveButton("保存",(dialog,which) -> renameFavorite(url,input.getText().toString().trim()))
                .show();
    }

    private void renameFavorite(String url, String name) {
        if (name.isEmpty()) customNames.remove(url);
        else customNames.put(url,name);
        writeSaved();
        lookupFavoriteName(url);
        populate();
    }

    private void removeFavorite(String url) {
        if (!saved.remove(url)) return;
        requestedNames.remove(url);
        automaticNames.remove(url);
        customNames.remove(url);
        writeSaved();
    }

    private void confirmRemoveFavorite(String url) {
        new YingqiDialog.Builder(this).setTitle("移除收藏")
                .setMessage(favoriteTitle(url) + " · " + favoriteSource(url))
                .setNegativeButton("取消",null)
                .setPositiveButton("移除",(dialog,which) -> {
                    removeFavorite(url);
                    populate();
                    if (!manageFavoritesButton.isShown()) savedNavigation.requestFocus();
                }).show();
    }

    private void selectCompetition() {
        Map<String,Integer> counts = new LinkedHashMap<>();
        for (List<SportsCatalog.Event> events : directory.values()) {
            for (SportsCatalog.Event event : events) {
                if ((!"全部".equals(sport) && !sport.equals(event.sport))
                        || (!SportsCatalog.ALL.equals(source) && !source.equals(event.source))
                        || event.competition.isEmpty()) continue;
                Integer count = counts.get(event.competition);
                counts.put(event.competition,count == null ? 1 : count + 1);
            }
        }
        List<String> live = new ArrayList<>(counts.keySet());
        Collections.sort(live,(left,right) -> {
            int count = Integer.compare(counts.get(right),counts.get(left));
            return count == 0 ? left.compareTo(right) : count;
        });
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        unique.add(Competition.ALL);
        unique.addAll(Competition.featured(sport));
        unique.addAll(live);
        unique.add(competition);
        List<String> options = new ArrayList<>(unique);
        String[] labels = new String[options.size()];
        for (int i = 0; i < labels.length; i++) {
            String option = options.get(i);
            labels[i] = option + (counts.containsKey(option) ? " · 有直播" : "");
        }
        new YingqiDialog.Builder(this).setTitle("筛选赛事")
                .setSingleChoiceItems(labels,options.indexOf(competition),(dialog,index) -> {
                    competition = options.get(index);
                    dialog.dismiss();
                    resetListing();
                }).show();
    }

    private void selectSource() {
        List<String> choices = new ArrayList<>();
        List<String> display = new ArrayList<>();
        choices.add(SportsCatalog.ALL);
        display.add(SportsCatalog.ALL);
        for (String provider : SportsCatalog.SOURCES) {
            if (!supportsSport(provider)) continue;
            choices.add(provider);
            display.add(provider + (loading.contains(provider) ? " · 加载中"
                    : feedErrors.containsKey(provider) ? " · "+feedErrors.get(provider) : directory.containsKey(provider)
                    ? directory.get(provider).isEmpty()?(SportsExtra.handles(provider)?" · "+SportsExtra.status(provider):" · 暂无直播"):" · "+directory.get(provider).size()+" 条 · "+feedMs.get(provider)+" ms" : ""));
        }
        new YingqiDialog.Builder(this).setTitle("信号源  ·  "+(choices.size()-1)+" 个")
                .setSingleChoiceItems(display.toArray(new String[0]),choices.indexOf(source),(dialog,index) -> {
                    source = choices.get(index);
                    dialog.dismiss();
                    resetListing();
                }).show();
    }

    private void refresh() {
        lastRefresh=SystemClock.elapsedRealtime();
        handler.removeCallbacks(refreshTick);
        if (foreground && guidePrefs().getInt("refreshMinutes",5)>0)
            handler.postDelayed(refreshTick,guidePrefs().getInt("refreshMinutes",5)*60000L);
        for (String provider : SportsCatalog.SOURCES) if (loading.add(provider)) {
            catalogWork.execute(() -> {
                long started=SystemClock.elapsedRealtime();
                List<MatchGuide.Fixture> fixtures = new ArrayList<>();
                List<SportsCatalog.Event> result = null;
                String error = null;
                try {
                    result = SportsCatalog.HAIXING.equals(provider)?LiveDirectory.load(mirrorWork,partial->
                        handler.post(()->{
                            if(isDestroyed()||!loading.contains(provider))return;
                            if(directory.get(provider)!=null&&!directory.get(provider).isEmpty())return;
                            directory.put(provider,partial);
                            dirtyFeeds=true;
                            if(foreground&&!watching&&!showSaved&&!showTelevision)renderIfLive();
                        })):SportsCatalog.load(provider,fixtures);
                } catch (Exception | LinkageError ex) {
                    Throwable cause=ex instanceof java.util.concurrent.ExecutionException&&ex.getCause()!=null?ex.getCause():ex;
                    error = SportsExtra.problem(cause);
                    android.util.Log.w("YingqiTV", "Feed " + provider + " unavailable: " + error);
                }
                List<SportsCatalog.Event> events = result;
                String problem = error;
                long elapsed=SystemClock.elapsedRealtime()-started;
                handler.post(() -> {
                    if (isDestroyed()) return;
                    loading.remove(provider);
                    feedMs.put(provider,elapsed);
                    if (events != null) {
                        notifyFavorites(provider,events);
                        directory.put(provider,events);
                        publishGames();
                        updatedAt=android.text.format.DateFormat.format("HH:mm",System.currentTimeMillis()).toString();
                        if (SportsCatalog.DAMI.equals(provider) || SportsCatalog.LIVE178.equals(provider) || SportsCatalog.COFFEE.equals(provider)||SportsExtra.handles(provider)) {
                            KickoffReminder.replace(this,provider,fixtures);
                            syncReminders();
                        }
                        feedErrors.remove(provider);
                        android.util.Log.i("YingqiTV", "Feed " + provider + ": " + events.size() + " events");
                    } else feedErrors.put(provider,problem);
                    dirtyFeeds=true;
                    if (foreground && !watching && !showSaved && !showTelevision && supportsSport(provider)) {
                        handler.removeCallbacks(renderCatalog);
                        handler.postDelayed(renderCatalog,loading.isEmpty()?0:300);
                    }
                });
            });
        }
        if (page!=null && foreground && !watching) populate();
    }

    private void renderTelevisionChannels() {
        prepareTelevision();
        List<TelevisionChannels.Channel> channels = new ArrayList<>(cctvChannels);
        channels.addAll(publicChannels);
        channels.addAll(regionalChannels);
        channels.addAll(gansuUpdates);
        channels.addAll(vbskyChannels);
        channels.addAll(TelevisionChannels.carrierSatellites());
        List<List<TelevisionChannels.Station>> groups=StationGroups.build(channels,internationalSeeds,internationalUpdates,importedChannels);
        List<TelevisionChannels.Station> cctv=groups.get(0), satellite=groups.get(1), regional=groups.get(2),
                international=groups.get(3), imported=groups.get(4);
        if(guidePrefs().getBoolean("frequent",false)){
            SharedPreferences pref=guidePrefs();
            for(List<TelevisionChannels.Station> group:groups)
                group.sort((a,b)->Integer.compare(pref.getInt("visits:"+b.key,0),pref.getInt("visits:"+a.key,0)));
        }
        for(int g=0;g<groups.size();g++){
            String prefix=g==4?"tv-import:":"tv:";
            List<TelevisionChannels.Station> group=groups.get(g);
            group.removeIf(st->marked("hide:",prefix+st.key));
            group.sort((a,b)->Boolean.compare(marked("pin:",prefix+b.key),marked("pin:",prefix+a.key)));
        }
        televisionStations.clear();
        televisionStations.addAll(cctv);
        televisionStations.addAll(satellite);
        televisionStations.addAll(regional);
        televisionStations.addAll(international);
        importedStationStart = televisionStations.size();
        televisionStations.addAll(imported);
        satelliteStart = cctv.size();
        regionalStart = satelliteStart + satellite.size();
        internationalStart = regionalStart + regional.size();
        int visible = 0;
        if(televisionFilter.equals(TV_GROUPS[6])){
            List<Integer> stars=televisionIndexes(6);
            for(int index:stars)addTelevisionGroup("",Collections.singletonList(televisionStations.get(index)),index);
            notice.setText(stars.isEmpty()?"长按频道加入收藏":stars.size()+" 个收藏频道");
            return;
        }
        int start = 0;
        for (int i = 0; i < groups.size(); i++) {
            List<TelevisionChannels.Station> group = groups.get(i);
            if (includesTelevisionGroup(TV_GROUPS[i + 1]) && !group.isEmpty()) {
                addTelevisionGroup(i == 1 ? "国内卫视" : TV_GROUPS[i + 1], group, start);
                visible += group.size();
            }
            start += group.size();
        }
        notice.setText(refreshingTelevision || refreshingVbsky
                ? "正在更新电视直播…" : visible + " 个频道");
    }

    private int televisionGroup(int index) {
        if (index >= importedStationStart) return 5;
        if (index >= internationalStart) return 4;
        if (index >= regionalStart) return 3;
        if (index >= satelliteStart) return 2;
        return 1;
    }

    private List<Integer> televisionIndexes(int group) {
        List<Integer> indexes = new ArrayList<>();
        for (int i = 0; i < televisionStations.size(); i++) {
            String tag=televisionStationTag(i);
            if(!marked("hide:",tag)&&(group==0||televisionGroup(i)==group||group==6&&marked("star:",tag)))indexes.add(i);
        }
        return indexes;
    }

    private boolean includesTelevisionGroup(String group) {
        return "全部".equals(televisionFilter) || televisionFilter.equals(group);
    }

    private void addTelevisionGroup(String title, List<TelevisionChannels.Station> channels, int start) {
        TextView heading = text(title,16,ACCENT);
        heading.setPadding(dp(6),dp(8),dp(6),dp(8));
        if(!title.isEmpty())list.addView(heading);
        int columns = title.isEmpty()?1:mobile ? 2 : 4;
        LinearLayout line = null;
        for (int i = 0; i < channels.size(); i++) {
            if (i % columns == 0) {
                line = row();
                list.addView(line);
            }
            TelevisionChannels.Station channel = channels.get(i);
            int index = start + i;
            String tag = televisionStationTag(index);
            Button entry = button((marked("star:",tag)?"★ ":"")+stationName(index),() -> {
                rememberListingPosition(tag);
                playbackTelevisionGroup = java.util.Arrays.asList(TV_GROUPS).indexOf(televisionFilter);
                openTelevisionStation(index);
            });
            entry.setOnLongClickListener(v->{stationOptions(index);return true;});
            entry.setTag(tag);
            entry.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            entry.setPadding(dp(17),0,dp(12),0);
            TvDesign.icon(entry,R.drawable.ctrl_picture);
            StationLogo.bind(entry,channel,posters,guidePrefs().getBoolean("lite",false));
            entry.setContentDescription(stationName(index) + "，应用内播放");
            LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0,dp(50),1);
            space.setMargins(dp(6),dp(5),dp(6),dp(5));
            line.addView(entry,space);
        }
        for (int count = channels.size() % columns; count > 0 && count < columns; count++) {
            line.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        }
    }

    private String televisionStationTag(int index) {
        return (index < importedStationStart ? "tv:" : "tv-import:") + televisionStations.get(index).key;
    }

    private java.util.concurrent.Future<?> neighborWork,guideWork;
    private boolean countedStation;
    private String previousStation="";
    private final ChannelDial dial=new ChannelDial();
    private void finishDial(){
        int target=dial.take();
        handler.removeCallbacks(tune);
        if(!foreground||!watching||!televisionPlayback)return;
        if(target<0||!televisionIndexes(playbackTelevisionGroup).contains(target)){
            UiFeedback.show(this,"当前分类没有这个频道",1300);
        }else if(target!=televisionStationIndex)openTelevisionStation(target);
    }
    private final Runnable tune=this::finishDial;
    private void cancelDial(){
        dial.clear();
        handler.removeCallbacks(tune);
    }
    private void previousChannel(){
        cancelDial();
        for(int i=0;i<televisionStations.size();i++){
            if(previousStation.equals(televisionStationTag(i))){
                if(!televisionIndexes(playbackTelevisionGroup).contains(i))playbackTelevisionGroup=0;
                openTelevisionStation(i);
                return;
            }
        }
        UiFeedback.show(this,"暂无上一频道",1200);
    }
    private void reopenStation(String tag){
        showSaved=false;showTelevision=true;resetListing();
        for(int i=0;i<televisionStations.size();i++)
            if(tag.equals(televisionStationTag(i))){openTelevisionStation(i);return;}
        UiFeedback.show(this,"频道不在当前列表中",2200);
    }
    private boolean sportsReplay;
    private boolean catchupMode;
    private ChannelFeeds.Meta stationMeta(int index){
        if(index<importedStationStart||feeds==null)return null;
        for(String url:televisionStations.get(index).addresses){
            ChannelFeeds.Meta item=feeds.meta.get(url);
            if(item!=null)return item;
        }
        return null;
    }
    private void fullGuide(int index,long day){
        String name=stationName(index);
        ChannelFeeds.Meta meta=stationMeta(index);
        String xml=meta==null?"":meta.xml;
        String id=!xml.isEmpty()?meta.id:index>=importedStationStart?"":StationGuide.channel(televisionStations.get(index).name);
        if(id.isEmpty()){UiFeedback.show(this,"没有对应的节目单，请检查 XMLTV 和 tvg-id",2400);return;}
        int request=roomRequest;
        String title=name+" · "+ProgramDay.format(day,"MM月dd日");
        YingqiDialog loading=new YingqiDialog.Builder(this).setTitle(title).setMessage("正在读取节目单…")
                .setNegativeButton("取消",null).show();
        java.util.concurrent.Future<?> task=catalogWork.submit(()->{
            List<ProgramDay.Show> shows=new ArrayList<>();
            try{shows.addAll(ProgramDay.load(id,xml,day));}catch(Exception ignored){}
            handler.post(()->{
                if(!loading.isShowing()||isDestroyed()||request!=roomRequest)return;
                loading.dismiss();
                long now=System.currentTimeMillis();
                List<String> labels=new ArrayList<>();
                int current=0;
                for(ProgramDay.Show show:shows){
                    if(show.start<=now)current=labels.size();
                    labels.add(show.label(now)+(replayUrl(meta,show,now).isEmpty()?"":"   · 回看"));
                }
                YingqiDialog.Builder b=new YingqiDialog.Builder(this).setTitle(title).setNegativeButton("关闭",null);
                if(labels.isEmpty())b.setMessage("当天暂无节目数据");
                else b.setSingleChoiceItems(labels.toArray(new String[0]),current,(d,pos)->{
                    ProgramDay.Show show=shows.get(pos);
                    String url=replayUrl(meta,show,now);
                    if(!url.isEmpty()){
                        d.dismiss();
                        openPlayback(name+" · 回看 · "+show.title,()->LiveSource.streams(url),true,"replay");
                    }else if(show.start<=now&&now<show.end){
                        d.dismiss();if(catchupMode)openTelevisionStation(index);
                    }else UiFeedback.show(this,show.start>now?"节目还未开始":"该节目没有可用的回看地址",1800);
                });
                long today=ProgramDay.midnight(now);
                if(day>today-(meta==null?1:meta.days)*ProgramDay.DAY)b.setNeutralButton("前一天",(d,i)->fullGuide(index,day-ProgramDay.DAY));
                if(day<today+ProgramDay.DAY)b.setPositiveButton("后一天",(d,i)->fullGuide(index,day+ProgramDay.DAY));
                b.show();
            });
        });
        loading.setOnDismissListener(d->task.cancel(true));
    }
    private String replayUrl(ChannelFeeds.Meta meta,ProgramDay.Show show,long now){
        return meta==null?"":ProgramDay.catchup(meta.pattern,show,now,meta.days);
    }

    private void stationGuide(LinearLayout panel){
        if(televisionStationIndex<0||televisionStationIndex>=televisionStations.size())return;
        TextView guide=text("",16,TEXT);
        guide.setPadding(dp(12),dp(16),dp(12),dp(16));
        panel.addView(guide);
        requestGuide(guide,televisionStationIndex,0);
    }
    private int guideGeneration;
    private Runnable guideDelay;
    private void cancelGuide(){
        guideGeneration++;
        if(guideDelay!=null)handler.removeCallbacks(guideDelay);
        if(guideWork!=null)guideWork.cancel(true);
    }
    private void requestGuide(TextView view,int index,int delay){
        cancelGuide();
        int generation=guideGeneration;
        String name=stationName(index);
        ChannelFeeds.Meta meta=stationMeta(index);
        String xml=meta==null?"":meta.xml;
        String id=!xml.isEmpty()?meta.id:index>=importedStationStart?"":StationGuide.channel(televisionStations.get(index).name);
        String heading=name+"\n\n";
        view.setText(heading+(id.isEmpty()?"暂无节目单":"正在查询节目单…"));
        if(id.isEmpty())return;
        guideDelay=()->{
            if(!view.isAttachedToWindow()||generation!=guideGeneration)return;
            guideWork=catalogWork.submit(()->{
                String result="";
                try{
                    if(xml.isEmpty())result=StationGuide.load(id);
                    else{
                        long now=System.currentTimeMillis();
                        for(ProgramDay.Show show:ProgramDay.load(id,xml,ProgramDay.midnight(now))){
                            if(show.start>now){result+="\n\n接下来  "+show.label(now);break;}
                            if(show.end>now)result=StationGuide.progress("正在播  "+show.title,show.start,show.end,now);
                        }
                        result=result.trim();
                    }
                }catch(Exception ignored){}
                String display=heading+(result.isEmpty()?"暂无节目单":result);
                handler.post(()->{
                    if(generation==guideGeneration&&view.isAttachedToWindow())view.setText(display);
                });
            });
        };
        handler.postDelayed(guideDelay,delay);
    }
    private void stationStarted(ExoPlayer session){
        int index=televisionStationIndex;
        if(index<0||index>=televisionStations.size())return;
        if(!countedStation){
            countedStation=true;
            String last=guidePrefs().getString("lastStation","");
            if(!last.equals(televisionStationTag(index)))previousStation=last;
            String key="visits:"+televisionStations.get(index).key;
            guidePrefs().edit().putString("lastStation",televisionStationTag(index))
                    .putInt(key,guidePrefs().getInt(key,0)+1).apply();
        }
        if(index>=importedStationStart||guidePrefs().getBoolean("lite",false))return;
        handler.postDelayed(()->{
            if(!foreground||player!=session||!session.isPlaying())return;
            List<TelevisionChannels.Station> neighbors=new ArrayList<>();
            List<Integer> group=televisionIndexes(playbackTelevisionGroup);
            int pos=group.indexOf(index);
            if(pos<0||group.size()<2)return;
            for(int delta:new int[]{1,-1}){
                int at=group.get((pos+delta+group.size())%group.size());
                if(at<importedStationStart&&!neighbors.contains(televisionStations.get(at)))
                    neighbors.add(televisionStations.get(at));
            }
            neighborWork=neighborPool.submit(()->{
                for(TelevisionChannels.Station station:neighbors)probes.warmStation(station);
            });
        },3500);
    }
    private void openTelevisionStation(int index) {
        countedStation=false;
        televisionStationIndex = index;
        returnFocusTag = televisionStationTag(index);
        TelevisionChannels.Station channel = televisionStations.get(index);
        openPlayback(stationName(index), () -> {
            List<LiveSource.Stream> candidates = new ArrayList<>();
            for (String address : channel.addresses) candidates.addAll(LiveSource.streams(address));
            return candidates;
        }, true, "");
    }

    private void showTelevisionStationList() {
        if (televisionStationDialog != null) return;
        if(televisionIndexes(playbackTelevisionGroup).isEmpty())playbackTelevisionGroup=0;
        LinearLayout layout = row();
        layout.setBackground(overlay(this,25));
        layout.setClipToOutline(true);

        LinearLayout categories = column();
        categories.setPadding(dp(10), dp(16), dp(10), dp(14));
        android.widget.ScrollView groups = new android.widget.ScrollView(this);
        groups.setVerticalScrollBarEnabled(false);
        groups.addView(categories);
        layout.addView(groups, new LinearLayout.LayoutParams(dp(mobile ? 105 : 122), -1));
        TextView categoryLabel = compactLabel(this, "分类", 13, MUTED, true);
        categoryLabel.setPadding(dp(9), 0, 0, 0);
        categoryLabel.setGravity(Gravity.CENTER_VERTICAL);
        categories.addView(categoryLabel, new LinearLayout.LayoutParams(-1, dp(34)));

        View divider = new View(this);
        divider.setBackgroundColor(0x21ffffff);
        layout.addView(divider, new LinearLayout.LayoutParams(dp(1), -1));

        LinearLayout stationColumn = column();
        stationColumn.setPadding(dp(12), dp(16), dp(12), dp(10));
        layout.addView(stationColumn, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout heading = row();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(dp(12), 0, dp(9), 0);
        TextView title = compactLabel(this, "电视频道", 18, TEXT, true);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView channelCount = compactLabel(this, "", 12, MUTED, false);
        heading.addView(channelCount);
        stationColumn.addView(heading, new LinearLayout.LayoutParams(-1, dp(34)));

        ListView stations = new ListView(this);
        stations.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        stations.setDivider(new ColorDrawable(Color.TRANSPARENT));
        stations.setDividerHeight(dp(TvDesign.CONTROL_GAP));
        stations.setSelector(new ColorDrawable(Color.TRANSPARENT));
        stations.setVerticalScrollBarEnabled(false);
        stationColumn.addView(stations, new LinearLayout.LayoutParams(-1, 0, 1));

        boolean wide=!mobile&&getResources().getConfiguration().screenWidthDp>=850;
        TextView preview=text("",15,TEXT);
        if(wide){
            preview.setPadding(dp(18),dp(26),dp(18),dp(18));
            preview.setLineSpacing(dp(5),1);
            preview.setBackgroundColor(0x10000000);
            layout.addView(preview,new LinearLayout.LayoutParams(dp(220),-1));
        }
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(layout);
        List<Integer> indexes = new ArrayList<>();
        if(wide)stations.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,View view,int pos,long id){
                if(pos>=0&&pos<indexes.size())requestGuide(preview,indexes.get(pos),350);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent){
                cancelGuide();preview.setText("");
            }
        });
        Runnable updateStations = () -> {
            indexes.clear();
            indexes.addAll(televisionIndexes(playbackTelevisionGroup));
            channelCount.setText(indexes.size() + " 个");
            List<String> names = new ArrayList<>();
            for (int index : indexes) names.add((names.size()+1)+"    "+(marked("star:",televisionStationTag(index))?"★ ":"")+stationName(index));
            stations.setAdapter(new ArrayAdapter<String>(this, 0, names) {
                @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                    CheckedTextView entry = convertView==null?YingqiDialog.entry(MainActivity.this):(CheckedTextView)convertView;
                    entry.setText(getItem(position));
                    YingqiDialog.checkMark(entry);
                    entry.setTag(R.id.station_logo,null);
                    entry.setCompoundDrawablesRelative(null,null,null,null);
                    if(position<indexes.size())StationLogo.bind(entry,televisionStations.get(indexes.get(position)),posters,guidePrefs().getBoolean("lite",false));
                    entry.setLayoutParams(new AbsListView.LayoutParams(-1, dp(48)));
                    entry.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                    entry.setSingleLine();
                    entry.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    entry.setPaddingRelative(dp(12), 0, dp(9), 0);
                    entry.setTextSize(mobile ? 14 : 16);
                    return entry;
                }
            });
            int current = indexes.indexOf(televisionStationIndex);
            if (current >= 0) stations.setItemChecked(current, true);
            stations.setSelection(Math.max(0, current));
        };
        Map<Integer, Button> categoryButtons = new LinkedHashMap<>();
        for (int group = 0; group < TV_GROUPS.length; group++) {
            int selectedGroup = group;
            if (televisionIndexes(group).isEmpty()) continue;
            Button category = button(TV_GROUPS[group], () -> {
                playbackTelevisionGroup = selectedGroup;
                for (Map.Entry<Integer, Button> entry : categoryButtons.entrySet()) {
                    entry.getValue().setSelected(entry.getKey() == selectedGroup);
                }
                updateStations.run();
                stations.requestFocus();
            });
            category.setSelected(group == playbackTelevisionGroup);
            category.setOnKeyListener((view, key, event) -> key == KeyEvent.KEYCODE_DPAD_RIGHT
                    && event.getAction() == KeyEvent.ACTION_DOWN && stations.requestFocus());
            categoryButtons.put(group, category);
            category.setTextSize(mobile ? 13 : 15);
            LinearLayout.LayoutParams categorySpace = new LinearLayout.LayoutParams(-1, dp(43));
            categorySpace.bottomMargin = dp(TvDesign.CONTROL_GAP);
            categories.addView(category, categorySpace);
        }
        stations.setOnKeyListener((view, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_LEFT || event.getAction() != KeyEvent.ACTION_DOWN) return false;
            Button current = categoryButtons.get(playbackTelevisionGroup);
            return current != null && current.requestFocus();
        });
        stations.setOnItemLongClickListener((parent,view,position,id)->{
            int index=indexes.get(position);dialog.dismiss();stationOptions(index);return true;
        });
        stations.setOnItemClickListener((parent, view, position, id) -> {
            int index = indexes.get(position);
            dialog.dismiss();
            if (catchupMode||index != televisionStationIndex) openTelevisionStation(index);
        });
        updateStations.run();
        televisionStationDialog = dialog;
        dialog.setOnDismissListener(ignored -> {
            cancelGuide();
            televisionStationDialog = null;
            if (watching && televisionStationIndex >= 0) playbackStage.requestFocusFromTouch();
        });
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            TvDesign.frost(window,25);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            window.getDecorView().setSystemUiVisibility(getWindow().getDecorView().getSystemUiVisibility());
            window.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            WindowManager.LayoutParams placement = window.getAttributes();
            placement.x = dp(12);
            window.setAttributes(placement);
        }
        dialog.show();
        if (window != null) {
            Configuration screen = getResources().getConfiguration();
            int width = mobile ? Math.min(380, screen.screenWidthDp - 26)
                    : wide?Math.min(720,screen.screenWidthDp*70/100):Math.min(540, Math.max(355, screen.screenWidthDp * 42 / 100));
            window.setLayout(dp(width), dp(screen.screenHeightDp - 24));
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        stations.requestFocus();
        stations.setSelection(Math.max(0, indexes.indexOf(televisionStationIndex)));
    }

    private ChannelFeeds feeds;
    private final java.util.Set<String> fetching=new java.util.HashSet<>();
    private void reloadFeeds(){
        loadTelevisionChannels(getPreferences(MODE_PRIVATE));
        if(showTelevision&&!watching)populate();
    }
    private void refreshFeeds(){
        for(String id:feeds.ids()){
            if(feeds.get(id,"url").isEmpty())continue;
            long age=System.currentTimeMillis()-guidePrefs().getLong(ChannelFeeds.key(id,"time"),0);
            if(age>6*3600000L||age<0)fetchFeed(id,feeds.get(id,"url"),null,false);
        }
    }
    private void fetchFeed(String id,String url,Uri file,boolean manual){
        if(!fetching.add(id))return;
        if(manual)UiFeedback.show(this,"正在检查频道列表…",1500);
        io.execute(()->{
            String text="";
            try{text=file==null?ChannelFeeds.read(url):TelevisionChannels.read(getContentResolver().openInputStream(file));}
            catch(Exception ignored){}
            String raw=text;
            handler.post(()->{
                fetching.remove(id);
                if(isDestroyed()||(!manual&&!feeds.ids().contains(id)))return;
                boolean fresh=!feeds.ids().contains(id);
                String result=feeds.save(id,url,raw,manual);
                reloadFeeds();
                if(manual){
                    UiFeedback.show(this,result,3000);
                    String xml=ChannelFeeds.epg(raw);
                    if(fresh&&feeds.ids().contains(id)&&!xml.isEmpty()){
                        new YingqiDialog.Builder(this).setTitle("使用列表附带的节目单？")
                            .setMessage("读取 "+Uri.parse(xml).getHost()+" 的 XMLTV 节目单")
                            .setPositiveButton("使用",(d,i)->{feeds.put(id,"xml",xml);reloadFeeds();})
                            .setNegativeButton("暂不",null).show();
                    }
                }
            });
        });
    }
    private void manageFeeds(){
        List<String> ids=feeds.ids();
        if(ids.isEmpty()){UiFeedback.show(this,"尚未添加订阅，请先导入列表",2200);return;}
        String[] labels=new String[ids.size()];
        for(int i=0;i<ids.size();i++){
            String id=ids.get(i),url=feeds.get(id,"url");
            labels[i]=(i+1)+"  "+(url.isEmpty()?"本地列表":Uri.parse(url).getHost())+" · "+feeds.get(id,"status");
        }
        new YingqiDialog.Builder(this).setTitle("我的订阅 · 联网列表每 6 小时检查更新")
            .setItems(labels,(d,i)->{
                String id=ids.get(i),url=feeds.get(id,"url");
                if(fetching.contains(id)){UiFeedback.show(this,"列表更新中，请稍后再试",1800);return;}
                LinearLayout panel=column();
                YingqiDialog sheet=new YingqiDialog.Builder(this).setTitle(labels[i]).setView(panel).setNegativeButton("关闭",null).create();
                if(!url.isEmpty())SettingsRows.action(panel,"立即更新","",()->{sheet.dismiss();fetchFeed(id,url,null,true);});
                SettingsRows.action(panel,"XMLTV 节目单",feeds.get(id,"xml").isEmpty()?"设置":"已配置",()->{
                    sheet.dismiss();
                    EditText input=new EditText(this);input.setSingleLine(true);
                    input.setHint("https://…/epg.xml 或 .xml.gz");
                    input.setText(feeds.get(id,"xml"));
                    new YingqiDialog.Builder(this).setTitle("节目单地址 · 留空停用").setView(input)
                        .setPositiveButton("保存",(a,b)->{
                            String value=input.getText().toString().trim();
                            if(!value.isEmpty()&&!ChannelFeeds.https(value)){UiFeedback.show(this,"需要 HTTPS 地址",1800);return;}
                            feeds.put(id,"xml",value);reloadFeeds();
                        }).setNegativeButton("取消",null).show();
                });
                if(!feeds.get(id,"backup").isEmpty())SettingsRows.action(panel,"恢复上一版","",()->{
                    sheet.dismiss();feeds.rollback(id);reloadFeeds();UiFeedback.show(this,"已恢复上一版频道",1600);
                });
                SettingsRows.action(panel,"移除列表","",()->{
                    sheet.dismiss();
                    new YingqiDialog.Builder(this).setTitle("移除此列表及其本地备份？").setPositiveButton("移除",(a,b)->{
                        feeds.remove(id);reloadFeeds();
                    }).setNegativeButton("取消",null).show();
                });
                sheet.show();
            }).setNegativeButton("关闭",null).show();
    }
    private boolean marked(String field,String tag){return guidePrefs().getBoolean(field+tag,false);}
    private String stationName(int index){
        return guidePrefs().getString("alias:"+televisionStationTag(index),televisionStations.get(index).name);
    }
    private void stationOptions(int index){
        String tag=televisionStationTag(index);
        String[] fields={"star:","pin:","hide:"};
        String[] labels={marked(fields[0],tag)?"取消收藏":"收藏频道",marked(fields[1],tag)?"取消置顶":"分类内置顶",
            marked(fields[2],tag)?"取消隐藏":"隐藏频道","修改名称"};
        new YingqiDialog.Builder(this).setTitle(stationName(index)).setItems(labels,(d,i)->{
            if(i==3){
                EditText name=new EditText(this);name.setSingleLine(true);name.setText(stationName(index));
                name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
                new YingqiDialog.Builder(this).setTitle("频道名称 · 留空恢复默认").setView(name)
                    .setPositiveButton("保存",(a,b)->{
                        String s=name.getText().toString().trim();
                        guidePrefs().edit().putString("alias:"+tag,s.isEmpty()?null:s).apply();
                        if(!watching)resetListing();
                    }).setNegativeButton("取消",null).show();
            }else{
                guidePrefs().edit().putBoolean(fields[i]+tag,!marked(fields[i],tag)).apply();
                if(!watching)resetListing();
                else UiFeedback.show(this,"已更新频道设置",1500);
            }
        }).setNegativeButton("取消",null).show();
    }
    private void restoreHidden(){
        List<String> tags=new ArrayList<>();
        for(String key:guidePrefs().getAll().keySet())if(key.startsWith("hide:tv")&&guidePrefs().getBoolean(key,false))tags.add(key);
        if(tags.isEmpty()){UiFeedback.show(this,"没有隐藏频道",1500);return;}
        String[] names=new String[tags.size()];
        for(int i=0;i<names.length;i++){
            String tag=tags.get(i).substring(5);
            names[i]=guidePrefs().getString("alias:"+tag,tag.substring(tag.indexOf(':')+1));
        }
        new YingqiDialog.Builder(this).setTitle("选择要恢复的频道").setItems(names,(d,i)->{
            guidePrefs().edit().remove(tags.get(i)).apply();resetListing();
        }).setNegativeButton("关闭",null).show();
    }

    private void chooseTelevisionImport() {
        new YingqiDialog.Builder(this).setTitle("频道管理 · 长按频道可编辑")
                .setItems(new String[]{"从文件导入","从 HTTPS 地址导入","管理订阅与节目单","恢复隐藏频道"}, (dialog, index) -> {
                    if (index == 0) {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
                        try {
                            startActivityForResult(intent,IMPORT_CHANNELS);
                        } catch (ActivityNotFoundException unavailable) {
                            showTelevisionPlaylistUrl();
                        }
                    } else if(index==1)showTelevisionPlaylistUrl();
                    else if(index==2)manageFeeds();
                    else restoreHidden();
                }).setNegativeButton("取消",null).show();
    }

    private void showTelevisionPlaylistUrl() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://…/channels.m3u");
        YingqiDialog dialog = new YingqiDialog.Builder(this).setTitle("频道列表地址")
                .setView(input).setNegativeButton("取消",null).setPositiveButton("导入",null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(YingqiDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String address = input.getText().toString().trim();
            Uri uri = Uri.parse(address);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                input.setError("请输入 HTTPS 频道列表地址");
                return;
            }
            dialog.dismiss();
            String id=java.util.UUID.randomUUID().toString();
            for(String known:feeds.ids())if(address.equals(feeds.get(known,"url")))id=known;
            fetchFeed(id,address,null,true);
        }));
        dialog.show();
    }

    private String pendingReport;
    private static final int SAVE_REPORT=1821;
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if(request==SAVE_REPORT){
            String report=pendingReport; pendingReport=null;
            if(result!=RESULT_OK||data==null||data.getData()==null||report==null)return;
            io.execute(()->{
                try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){
                    out.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    handler.post(()->{if(!isDestroyed())UiFeedback.show(this,"报告已保存",2000);});
                }catch(Exception ex){handler.post(()->{if(!isDestroyed())UiFeedback.show(this,"保存失败，请尝试复制报告",2500);});}
            });
            return;
        }
        if (request == IMPORT_CHANNELS && result == RESULT_OK && data != null && data.getData() != null) {
            Uri document = data.getData();
            fetchFeed(java.util.UUID.randomUUID().toString(),"",document,true);
        }
    }

    private void loadTelevisionChannels(SharedPreferences settings) {
        importedChannels.clear();
        try {
            JSONArray savedChannels = new JSONArray(settings.getString("televisionChannels","[]"));
            for (int i = 0; i < savedChannels.length(); i++) {
                JSONObject item = savedChannels.getJSONObject(i);
                importedChannels.add(new TelevisionChannels.Channel(item.getString("name"),item.getString("address")));
            }
        } catch (org.json.JSONException ignored) {
            importedChannels.clear();
        }
        feeds.append(importedChannels);
    }

    private void loadPublicChannels(SharedPreferences settings) {
        JSONObject config;
        try {
            config = new JSONObject(readBundledPlaylist("television-defaults.json"));
        } catch (org.json.JSONException error) {
            config = new JSONObject();
        }
        String group = config.optString("defaultFilter");
        if (java.util.Arrays.asList(TV_GROUPS).subList(0, 5).contains(group)) televisionFilter = group;
        televisionRefreshInterval = TimeUnit.HOURS.toMillis(Math.max(1, config.optInt("refreshHours", 6)));
        vbskyConfig = config.optJSONObject("vbskycn");
        vbskyChannels = TelevisionChannels.parse(settings.getString(TV_VBSKY_PLAYLIST, ""));
        gansuUpdates = TelevisionChannels.parse(settings.getString(TV_GANSU_PLAYLIST, ""));
        regionalChannels = TelevisionChannels.parse(readBundledPlaylist(config.optString("regionalFallback", "regional-tv.m3u")));
        internationalSeeds = TelevisionChannels.parse(readBundledPlaylist(config.optString("internationalFallback", "international-tv.m3u")));
        internationalUpdates = TelevisionChannels.parse(settings.getString(TV_INTERNATIONAL_PLAYLIST, ""));
        publicChannels = TelevisionChannels.parsePublic(settings.getString(TV_PLAYLIST, ""));
        if (!publicChannels.isEmpty()) return;
        publicChannels = TelevisionChannels.parsePublic(readBundledPlaylist(config.optString("publicFallback", "public-tv.m3u")));
    }

    private String readBundledPlaylist(String asset) {
        try {
            return TelevisionChannels.read(getAssets().open(asset));
        } catch (java.io.IOException error) {
            android.util.Log.w("YingqiTV", "Could not read bundled playlist " + asset, error);
            return "";
        }
    }

    private void refreshTelevision(boolean manual) {
        prepareTelevision();
        refreshFeeds();
        refreshVbsky(manual);
        if (refreshingTelevision) return;
        SharedPreferences settings = getPreferences(MODE_PRIVATE);
        long updatedAt = settings.getLong(TV_PLAYLIST_UPDATED, 0);
        long age = System.currentTimeMillis() - updatedAt;
        if (!manual && ((age >= 0 && age < televisionRefreshInterval)
                || SystemClock.elapsedRealtime() < televisionRetryAt)) return;
        refreshingTelevision = true;
        if (foreground && !watching) populate();
        io.execute(() -> {
            String domestic = "";
            String worldwide = "";
            try {
                domestic = TelevisionChannels.fetchPublicPlaylist();
            } catch (java.io.IOException error) {
                android.util.Log.w("YingqiTV", "Could not refresh public television channels", error);
            }
            try {
                worldwide = IptvShowcase.fetch(internationalSeeds);
            } catch (java.io.IOException error) {
                android.util.Log.w("YingqiTV", "Could not refresh international television channels", error);
            }
            String gansu = "";
            try {
                gansu = GansuTelevision.fetch();
            } catch (java.io.IOException error) {
                android.util.Log.w("YingqiTV", "Could not refresh Gansu television channels", error);
            }
            String domesticResult = domestic;
            String internationalResult = worldwide;
            String gansuResult = gansu;
            handler.post(() -> finishTelevisionRefresh(domesticResult, internationalResult, gansuResult, manual));
        });
    }

    private void finishTelevisionRefresh(String playlist, String worldwide, String gansu, boolean manual) {
        if (isDestroyed()) return;
        refreshingTelevision = false;
        List<TelevisionChannels.Channel> channels = TelevisionChannels.parsePublic(playlist);
        List<TelevisionChannels.Channel> international = TelevisionChannels.parse(worldwide);
        List<TelevisionChannels.Channel> gansuChannels = TelevisionChannels.parse(gansu);
        if (channels.isEmpty() && international.isEmpty() && gansuChannels.isEmpty()) {
            televisionRetryAt = SystemClock.elapsedRealtime() + TV_RETRY_INTERVAL_MS;
            if (manual && showTelevision && !watching) {
                UiFeedback.show(this, "频道列表暂时无法更新",2600);
            }
        } else {
            televisionRetryAt = 0;
            SharedPreferences.Editor settings = getPreferences(MODE_PRIVATE).edit();
            if (!channels.isEmpty()) {
                publicChannels = channels;
                settings.putString(TV_PLAYLIST, playlist);
            }
            if (!international.isEmpty()) {
                internationalUpdates = international;
                settings.putString(TV_INTERNATIONAL_PLAYLIST, worldwide);
            }
            if (!gansuChannels.isEmpty()) {
                gansuUpdates = gansuChannels;
                settings.putString(TV_GANSU_PLAYLIST, gansu);
                android.util.Log.i("YingqiTV", "Gansu TV: " + gansuChannels.size() + " routes");
            }
            settings.putLong(TV_PLAYLIST_UPDATED, System.currentTimeMillis()).apply();
        }
        if (showTelevision && !watching) populate();
        finishRouteSearch(!refreshingVbsky);
    }

    private void refreshVbsky(boolean manual) {
        if (vbskyConfig == null || refreshingVbsky) return;
        SharedPreferences settings = getPreferences(MODE_PRIVATE);
        long age = System.currentTimeMillis() - settings.getLong(TV_VBSKY_UPDATED, 0);
        if (!manual && ((age >= 0 && age < televisionRefreshInterval)
                || SystemClock.elapsedRealtime() < vbskyRetryAt)) return;
        refreshingVbsky = true;
        if (showTelevision && !watching) populate();
        catalogWork.execute(() -> {
            String playlist = "";
            try {
                playlist = VbskycnDirectory.fetch(vbskyConfig);
            } catch (java.io.IOException error) {
                android.util.Log.w("YingqiTV", "Could not refresh vbskycn channels", error);
            }
            String result = playlist;
            handler.post(() -> {
                if (isDestroyed()) return;
                refreshingVbsky = false;
                List<TelevisionChannels.Channel> channels = TelevisionChannels.parse(result);
                if (!channels.isEmpty()) {
                    vbskyChannels = channels;
                    vbskyRetryAt = 0;
                    settings.edit().putString(TV_VBSKY_PLAYLIST, result)
                            .putLong(TV_VBSKY_UPDATED, System.currentTimeMillis()).apply();
                    android.util.Log.i("YingqiTV", "vbskycn TV: " + channels.size() + " routes");
                } else {
                    vbskyRetryAt = SystemClock.elapsedRealtime() + TV_RETRY_INTERVAL_MS;
                }
                if (showTelevision && !watching) populate();
                finishRouteSearch(!refreshingTelevision);
            });
        });
    }

    private void openRoom(String url, String title) {
        String key=HaixingPortal.canonical(url);
        openPlayback(title,roomLookup(key),false,key);
    }
    private SportsCatalog.Playback roomLookup(String url){
        if(!isCatalogFavorite(url))return ()->LiveSource.streams(url);
        String[] parts=url.split(":",3);
        List<SportsCatalog.Event> available=directory.get(parts[1]);
        if(available!=null&&!feedErrors.containsKey(parts[1])){
            for(SportsCatalog.Event item:available)if(item.id.equals(parts[2]))return item.playback;
        }
        return ()->{
            for(SportsCatalog.Event event:SportsCatalog.load(parts[1]))
                if(event.id.equals(parts[2]))return event.playback.load();
            throw new java.io.IOException("当前来源里找不到这场直播，可能已下播。");
        };
    }

    private void rememberListingPosition(Object tag) {
        returnFocusTag = tag;
        returnScrollOffset = cardScroll.getScrollY();
    }

    private Button favoriteButton(String key, String title) {
        Button toggle = styledButton(saved.contains(key) ? "取消收藏" : "收藏");
        toggle.setOnClickListener(view -> {
            if (saved.contains(key)) {
                removeFavorite(key);
                TvDesign.controlLabel(toggle,"收藏");
            } else {
                if (!automaticNames.containsKey(key)) automaticNames.put(key, title);
                save(key, "");
                TvDesign.controlLabel(toggle,"取消收藏");
            }
            showPlaybackMenu();
        });
        return toggle;
    }

    private MatchRecovery recovery=new MatchRecovery();
    private boolean reloaded,recovering,resumeRecovery;
    private SportsCatalog.Playback activeLookup;
    private SportsCatalog.Event playingEvent;
    private boolean recoverLive(){
        if(!watching||televisionPlayback||!foreground||isDestroyed()||activeRoom.isEmpty())return false;
        if(sportsReplay){
            if(reloaded||activeLookup==null)return false;
            reloaded=true;
            int token=roomRequest;
            handler.post(()->{
                if(watching&&sportsReplay&&token==roomRequest&&foreground)
                    openPlayback(historyTitle,activeLookup,false,activeRoom,true);
            });
            return true;
        }
        if(recovering)return true;
        if(playingEvent==null)for(List<SportsCatalog.Event> feed:directory.values())
            for(SportsCatalog.Event event:feed)if(MatchRecovery.key(event).equals(activeRoom))playingEvent=event;
        if(!reloaded){
            reloaded=true;
            recovering=true;
            int token=roomRequest;
            SportsCatalog.Playback lookup=activeLookup;
            if(player!=null){liveWatch.stop();player.pause();}
            showRoomLoading(true);
            roomLoading.showHint("正在重新获取直播地址");
            cancelRoomLoad();
            roomLoad=io.submit(()->{
                List<LiveSource.Stream> fresh=new ArrayList<>();
                try{fresh.addAll(lookup.load());}catch(Exception ignored){}
                handler.post(()->{
                    if(token!=roomRequest||!watching||isDestroyed()||!recovering)return;
                    recovering=false;
                    if(!foreground){showRoomLoading(false);resumeRecovery=true;return;}
                    if(fresh.isEmpty()){
                        if(!recoverLive())recoveryFailed();
                        return;
                    }
                    closeLineChooser();
                    streams=fresh;lineQuality.clear();decodedQuality.clear();attemptedLines.clear();testedBackup=-1;
                    lineQuality.putAll(probes.known(fresh));
                    startLine(preferred(streams,lineQuality).get(0),true);
                });
            });
            return true;
        }
        if(!guidePrefs().getBoolean("sameMatch",true))return false;
        SportsCatalog.Event next=recovery.next(playingEvent,directory.values());
        if(next==null)return false;
        openPlayback(next.title,next.playback,false,MatchRecovery.key(next),true);
        UiFeedback.show(this,"同场切换 · "+next.source+" "+commentator(next),2200);
        return true;
    }
    private void recoveryFailed(){
        showRoomLoading(false);
        showPlaybackStatus("没有找到可用线路，请稍后重试");
        showPlaybackMenu();
    }
    private void openPlayback(String title,SportsCatalog.Playback playback,boolean preferNetworkSpeed,String favoriteKey){
        openPlayback(title,playback,preferNetworkSpeed,favoriteKey,false);
    }
    private void openPlayback(String title,SportsCatalog.Playback playback,boolean preferNetworkSpeed,
                              String favoriteKey,boolean fallback) {
        saveReplay(false);
        replayRendered=false;
        if(!favoriteKey.startsWith("record:"))activePicker=null;
        if(!fallback)recovery=new MatchRecovery();
        resumeLive=false;
        reloaded=fallback;recovering=false;resumeRecovery=false;activeLookup=playback;playingEvent=null;
        if(!preferNetworkSpeed)for(List<SportsCatalog.Event> feed:directory.values())
            for(SportsCatalog.Event event:feed)if(MatchRecovery.key(event).equals(favoriteKey))playingEvent=event;

        cancelRoomCheck();returnRoom="";
        cancelWarm();
        cancelDial();
        handler.removeCallbacks(updateScore);
        replayStarted=false;
        scoreCard=null;
        scoreEvent=null;
        if(!preferNetworkSpeed&&isCatalogFavorite(favoriteKey)){
            String[] parts=favoriteKey.split(":",3);
            List<SportsCatalog.Event> matches=directory.get(parts[1]);
            if(matches!=null)for(SportsCatalog.Event e:matches)if(e.id.equals(parts[2])){scoreEvent=e;break;}
        }
        watching = true;
        televisionPlayback = preferNetworkSpeed;
        sportsReplay=favoriteKey.startsWith("record:");
        activeRoom=televisionPlayback?"":favoriteKey;
        carrierRetried=false;
        tunnelFailed=false;
        catchupMode=preferNetworkSpeed&&"replay".equals(favoriteKey);
        historyTitle = catchupMode?stationName(televisionStationIndex):title;
        historyKey = preferNetworkSpeed && televisionStationIndex >= 0 ? televisionStationTag(televisionStationIndex) : favoriteKey;
        if(sportsReplay)historyKey="";
        int request = ++roomRequest;
        cancelRoomLoad();
        closeLineChooser();
        releasePlayer();
        streams = new ArrayList<>();
        lineQuality.clear();
        decodedQuality.clear();
        attemptedLines.clear();
        searchedForStation = false;
        line = 0;
        playbackStage = new FrameLayout(this);
        playbackStage.setBackgroundColor(Color.BLACK);
        playbackStage.setFocusable(true);
        playbackStage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout dock = mobile ? column() : row();
        LinearLayout controls = mobile ? row() : dock;
        playbackDock = dock;
        lastPlaybackFocus = null;
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(dp(8),dp(4),dp(4),dp(4));
        dock.setBackground(overlay(this,25));
        LinearLayout details = column();
        TextView roomTitle = compactLabel(this,title,15,TEXT,true);
        details.addView(roomTitle,new LinearLayout.LayoutParams(-1,-2));
        notice = text("",12,ACCENT);
        notice.setMaxLines(2);
        notice.setVisibility(View.GONE);
        details.addView(notice);
        LinearLayout.LayoutParams detailSpace = mobile ? new LinearLayout.LayoutParams(-1,-2)
                : new LinearLayout.LayoutParams(0,-2,1);
        detailSpace.setMargins(dp(6),0,dp(12),mobile ? dp(7) : 0);
        dock.addView(details,detailSpace);
        if (mobile) dock.addView(horizontalScroller(controls),new LinearLayout.LayoutParams(-1,-2));
        playbackBack = button("返回", this::showHome);
        controls.addView(playbackBack,chipSpace(dp(40)));
        controls.addView(button("重新检查", () -> openPlayback(title, playback, preferNetworkSpeed, favoriteKey)),chipSpace(dp(40)));
        controls.addView(button(HaixingPortal.modern(favoriteKey)?"线路与画质":"换线路", this::showLineChooser),chipSpace(dp(40)));
        playbackButton = button("暂停", () -> {
            if (player == null) return;
            if (player.getPlayWhenReady()) player.pause();
            else player.play();
        });
        playbackButton.setVisibility(View.GONE);
        controls.addView(playbackButton,chipSpace(dp(40)));
        if(sportsReplay){
            Button speed=button("倍速",this::replayOptions);
            controls.addView(speed,chipSpace(dp(40)));
        }else controls.addView(button("弹幕", this::showDanmakuSettings),chipSpace(dp(40)));
        controls.addView(button("信息",()->{
            if(player!=null && activeTransfer!=null) info=new PlaybackInfo(this,player,activeTransfer,monitor);
        }),chipSpace(dp(40)));
        if (!sportsReplay&&!televisionPlayback&&!favoriteKey.isEmpty()) controls.addView(favoriteButton(favoriteKey, title),chipSpace(dp(40)));
        int[] icons={R.drawable.ctrl_back,R.drawable.nav_refresh,R.drawable.ctrl_source,R.drawable.ctrl_pause,
                sportsReplay?R.drawable.ctrl_speed:R.drawable.ctrl_chat,R.drawable.ctrl_info,R.drawable.ctrl_star};
        for(int i=0;i<controls.getChildCount();i++){
            View child=controls.getChildAt(i);
            if(child instanceof Button)TvDesign.control((Button)child,icons[i-(mobile?0:1)]);
        }
        Button quick=button(televisionPlayback?"节目单":"快捷",this::quickPlay);
        TvDesign.control(quick,R.drawable.ctrl_episodes);
        controls.addView(quick,chipSpace(dp(40)));
        FrameLayout stage = playbackStage;
        playerView = new PlayerView(this);
        playerView.setKeepContentOnPlayerReset(true);
        playerView.setUseController(false);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        playerView.setKeepScreenOn(true);
        if (mobile) playerView.setOnClickListener(ignored -> showPlaybackMenu());
        stage.addView(playerView,new FrameLayout.LayoutParams(-1,-1));
        danmakuView = new DanmakuView(this);
        applyDanmakuAppearance();
        FrameLayout videoFrame = playerView.findViewById(androidx.media3.ui.R.id.exo_content_frame);
        (videoFrame == null ? stage : videoFrame).addView(danmakuView,new FrameLayout.LayoutParams(-1,-1));
        roomLoading = new RoomLoadingView(this);
        stage.addView(roomLoading,new FrameLayout.LayoutParams(dp(135),-2,Gravity.CENTER));
        FrameLayout.LayoutParams dockSpace = new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        dockSpace.setMargins(dp(18),0,dp(18),dp(12));
        if(scoreEvent!=null&&ReplayGuide.teams(scoreEvent.title).length==2){
            scoreCard=compactLabel(this,"",15,TEXT,true);
            scoreCard.setBackground(overlay(this,20));
            scoreCard.setPadding(dp(14),dp(8),dp(14),dp(8));
            FrameLayout.LayoutParams scoreSpace=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START);
            scoreSpace.setMargins(dp(20),0,dp(20),dp(mobile?119:80));
            stage.addView(scoreCard,scoreSpace);
            paintScore();
            handler.postDelayed(updateScore,scoreInterval());
        }
        stage.addView(dock,dockSpace);
        setContentView(stage);
        showRoomLoading(true);
        if (televisionStationIndex >= 0 && !mobile) playbackStage.requestFocusFromTouch();
        else playbackBack.requestFocus();
        final boolean recording=sportsReplay;
        roomLoad = io.submit(() -> {
            try {
                List<LiveSource.Stream> result = playback.load();
                if (result.isEmpty()) throw new java.io.IOException(recording?"本场暂无可在应用内播放的公开录像":"当前房间没有公开可播放的直播。");
                if(preferNetworkSpeed&&!probes.prepared(result))probes.orderTelevisionLines(result);
                Map<LiveSource.Stream,LineQuality> known=probes.known(result);
                boolean fast=!HaixingPortal.modern(result.get(0).referer)&&known.values().stream().anyMatch(q->q.height>=1080);
                Map<LiveSource.Stream, LineQuality> measured = preferNetworkSpeed
                        ? Collections.emptyMap() : fast?known:probes.probeInitialQualities(result);
                handler.post(() -> {
                    if (isDestroyed() || request != roomRequest) return;
                    streams = result;
                    lineQuality.putAll(measured);
                    startLine(preferNetworkSpeed ? 0 : preferred(streams, lineQuality).get(0), true);
                    if(fast&&!HaixingPortal.modern(result.get(0).referer)&&!preferNetworkSpeed&&known.size()<result.size()){
                        roomLoad=io.submit(()->{
                            Map<LiveSource.Stream,LineQuality> more=probes.probeInitialQualities(result);
                            handler.post(()->{if(request!=roomRequest||!watching||streams!=result||result.isEmpty())return;
                                lineQuality.putAll(more);refreshLineRows();
                                int best=preferred(result,lineQuality).get(0);
                                LineQuality higher=lineQuality.get(result.get(best)),current=lineQuality.get(result.get(line));
                                if(foreground&&higher!=null&&current!=null&&higher.height>current.height)
                                    UiFeedback.show(this,"发现 "+higher.height+"P · 可在换源中选择线路 "+(best+1),3800);});
                            return null;
                        });
                    }
                });
            } catch (InterruptedException canceled) {
                Thread.currentThread().interrupt();
            } catch (Exception | LinkageError ex) {
                String message = ex.getMessage();
                boolean offline = message != null && (message.startsWith("本场暂无")||message.startsWith("主播") || message.startsWith("当前房间") || message.startsWith("开播了"));
                if (!offline) android.util.Log.w("YingqiTV", "Could not load the room: "+ex.getClass().getSimpleName());
                handler.post(() -> {
                    if (!isDestroyed() && request == roomRequest) {
                        PlaybackJournal.record(MainActivity.this,ex instanceof HaixingPortal.UnsupportedStream?"无原生线路":offline?"房间未开播":ex instanceof java.net.SocketTimeoutException?"网络超时":"直播地址获取失败");
                        if(ex instanceof HaixingPortal.UnsupportedStream)reloaded=true;
                        if(!recording&&(undoSwitch()||((!offline||ex instanceof HaixingPortal.UnsupportedStream)&&recoverLive())))return;
                        showRoomLoading(false);
                        showPlaybackStatus(offline ? message : "连接失败，请重新检查。");
                    }
                });
            }
        });
    }

    private void cancelRoomLoad() {
        if (roomLoad == null) return;
        roomLoad.cancel(true);
        roomLoad = null;
    }

    private void showLineChooser() {
        if (streams.isEmpty()) {
            if (!roomLoading.isShown()) showPlaybackStatus("暂无可选线路。");
            return;
        }
        if (lineDialog != null) return;
        ArrayAdapter<String> entries = new ArrayAdapter<>(this, 0);
        entries.setNotifyOnChange(false);
        lineAdapter = entries;
        refreshLineRows();
        YingqiDialog dialog = new YingqiDialog.Builder(this).setTitle("选择线路和画质")
                .setSingleChoiceItems(entries, line, (whichDialog, index) -> {
                    whichDialog.dismiss();
                    if (index != line || player == null || player.getPlayerError() != null
                            || player.getPlaybackState() == Player.STATE_ENDED) startLine(index, false);
                }).setNegativeButton("关闭", null).create();
        if(!mobile){
            dialog.getWindow().setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            dialog.getWindow().setDimAmount(.22f);
            WindowManager.LayoutParams lp=dialog.getWindow().getAttributes();
            lp.x=dp(18);lp.width=Math.min(dp(410),getResources().getDisplayMetrics().widthPixels-dp(36));
            dialog.getWindow().setAttributes(lp);
        }
        lineDialog = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (lineDialog == dialog) {
                lineDialog = null;
                lineAdapter = null;
                if (lineDetails != null) lineDetails.cancel(true);
                lineDetails = null;
                schedulePlaybackMenuHide();
            }
        });
        dialog.show();
        if(!mobile)dialog.getWindow().setLayout(Math.min(dp(410),getResources().getDisplayMetrics().widthPixels-dp(36)),-2);
        List<LiveSource.Stream> unmeasured = new ArrayList<>();
        for (LiveSource.Stream stream : streams) {
            if (!lineQuality.containsKey(stream) && !decodedQuality.containsKey(stream)
                    && LineQuality.canProbe(stream)) unmeasured.add(stream);
        }
        if (unmeasured.isEmpty()) return;
        lineDetails = qualityWork.submit(() -> {
            for (LiveSource.Stream stream : unmeasured) {
                if (Thread.currentThread().isInterrupted()) return;
                LineQuality result = probes.readLineQuality(stream);
                if (result != null) handler.post(() -> {
                    if (lineDialog != dialog) return;
                    lineQuality.put(stream, result);
                    refreshLineRows();
                });
            }
        });
    }

    private void closeLineChooser() {
        if (lineDialog != null) lineDialog.dismiss();
    }

    private void refreshLineRows() {
        if (lineAdapter == null) return;
        lineAdapter.setNotifyOnChange(false);
        lineAdapter.clear();
        for (int i = 0; i < streams.size(); i++) {
            LiveSource.Stream stream = streams.get(i);
            LineQuality selected = decodedQuality.get(stream);
            LineQuality offered = lineQuality.get(stream);
            String quality = offered == null ? LineQuality.advertised(stream) : offered.display();
            if (selected != null) quality = selected.display() + (offered != null && offered.adaptive
                    ? " · " + offered.display() : "");
            String sourceLabel = LineQuality.tier(stream.label);
            lineAdapter.add((i + 1) + ". " + sourceLabel + " · " + LineQuality.protocol(stream)
                    + " · " + quality + (supportsDanmaku(stream) ? " · 弹幕" : "")
                    + (!televisionPlayback&&health.penalty(stream.url,stream.label,SystemClock.elapsedRealtime())>0?" · 暂不推荐":""));
        }
        lineAdapter.notifyDataSetChanged();
    }

    private static boolean supportsDanmaku(LiveSource.Stream stream) {
        return HaixingChat.supports(stream)||androidx.media3.common.MimeTypes.APPLICATION_M3U8.equals(stream.mimeType)
                && (LiveSource.isDirectoryRoom(stream.referer) || KqtDanmaku.supports(stream.referer));
    }

    private ExoPlayer staging;
    private Runnable stageTimeout,pictureCheck;
    private void cancelStage(){
        if(stageTimeout!=null)handler.removeCallbacks(stageTimeout);
        stageTimeout=null;
        if(staging!=null){ExoPlayer old=staging;staging=null;old.release();}
    }

    private void startLine(int index,boolean autoFallback){
        startLine(index,autoFallback,null,null,null,0);
    }
    private void startLine(int index,boolean automatic,ExoPlayer prepared,
                           RoomLoadingView.LineTransfer preparedTransfer,HlsSegmentClock preparedClock,long began){
        cancelStage();
        final boolean autoFallback=automatic||!televisionPlayback;
        boolean stage=prepared==null&&!automatic&&!televisionPlayback&&!sportsReplay&&player!=null
                &&player.isPlaying()&&index!=line&&!guidePrefs().getBoolean("lite",false)
                &&!guidePrefs().getBoolean("tunnel",false)&&!LebSource.isRtc(streams.get(index))
                &&!((android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE)).isLowRamDevice();
        if(!stage){
            saveReplay(false);
            replayRendered=false;
            if(!automatic)attemptedLines.clear();
            releasePlayer();
            line=index;
            recovering=false;
            applyFit();
            attemptedLines.add(index);
        }
        LiveSource.Stream stream = streams.get(index);
        RoomLoadingView.LineTransfer transfer=preparedTransfer!=null?preparedTransfer:new RoomLoadingView.LineTransfer();
        if(!stage){
            notice.setVisibility(View.GONE);
            playbackButton.setVisibility(View.GONE);
            activeTransfer=transfer;
            roomLoading.setTransfer(transfer);
            showRoomLoading(prepared==null);
            playerView.setVisibility(View.VISIBLE);
        }
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(LiveSource.DESKTOP_AGENT)
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(8000)
                .setTransferListener(transfer);
        if (stream.referer != null) {
            http.setDefaultRequestProperties(Collections.singletonMap("Referer", stream.referer));
        }
        HlsSegmentClock segments = null;
        if ((LiveSource.isDirectoryRoom(stream.referer)||HaixingChat.supports(stream))
                && androidx.media3.common.MimeTypes.APPLICATION_M3U8.equals(stream.mimeType)) {
            segments = new HlsSegmentClock();
        }
        if(prepared!=null)segments=preparedClock;
        HlsSegmentClock segmentClock = segments;
        boolean carrierChannel = stream.url.startsWith(TelevisionChannels.CCTV_ORIGIN);
        boolean cable = televisionPlayback && TelevisionChannels.isCablePlaylist(stream.url);
        boolean reuse=televisionPlayback&&!catchupMode;
        ResolvingDataSource.Factory playbackData = new ResolvingDataSource.Factory(() -> {
            DefaultHttpDataSource data = http.createDataSource();
            if (segmentClock != null) data.addTransferListener(segmentClock);
            return reuse?new NeighborData(data):data;
        }, request -> {
            if (!carrierChannel && "http".equalsIgnoreCase(request.uri.getScheme())) {
                if (!cable || !(TelevisionChannels.isCablePlaylist(request.uri.toString())
                        || TelevisionChannels.isCableSegment(new URL(request.uri.toString())))) {
                    throw new java.io.IOException("当前线路不支持 HTTP 视频");
                }
            }
            return request;
        });
        int offsetMs=guidePrefs().getInt("offsetMs",0);
        boolean tunnel=!tunnelFailed&&offsetMs==0&&guidePrefs().getBoolean("tunnel",false);
        androidx.media3.exoplayer.trackselection.DefaultTrackSelector selector=new androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this);
        selector.setParameters(selector.buildUponParameters().setTunnelingEnabled(tunnel));
        boolean rtc=LebSource.isRtc(stream);
        androidx.media3.datasource.DataSource.Factory sourceFactory=rtc?()->{
            LebSource source=new LebSource(stream.url);
            source.addTransferListener(transfer);
            return source;
        }:playbackData;
        ExoPlayer.Builder playerBuilder = new ExoPlayer.Builder(this,new PlaybackEngine(this,offsetMs))
                .setTrackSelector(selector)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(sourceFactory));
        MediaItem.Builder media = new MediaItem.Builder().setUri(rtc?"leb://live/room.flv":stream.url).setMimeType(stream.mimeType);
        if (carrierChannel) {
            // The carrier playlist contains only three ten-second segments.
            playerBuilder.setLoadControl(new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(18000, 30000, 2500, 6000)
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build());
            media.setLiveConfiguration(new MediaItem.LiveConfiguration.Builder()
                    .setMinPlaybackSpeed(1f)
                    .setMaxPlaybackSpeed(1f)
                    .build());
        }
        if(!carrierChannel&&!sportsReplay){
            boolean lite=guidePrefs().getBoolean("lite",false);
            int[] thresholds=PlaybackEngine.buffer(lite,routes.reliability(stream,System.currentTimeMillis())<0,
                    !televisionPlayback&&guidePrefs().getBoolean("lowLatency",false));
            playerBuilder.setLoadControl(new PlaybackEngine.Elastic(thresholds,lite));
        }
        if(!sportsReplay&&!carrierChannel && !televisionPlayback && stream.url.contains(".m3u8"))
            media.setLiveConfiguration(new MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(guidePrefs().getBoolean("lowLatency",false)?2300:4000).setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1.04f).build());
        final long startedAt=prepared==null?SystemClock.elapsedRealtime():began;
        ExoPlayer session=prepared!=null?prepared:playerBuilder.build();
        if(stage){
            staging=session;
            UiFeedback.show(this,"正在准备新线路",1200);
            stageTimeout=()->{
                if(staging!=session)return;
                rate(stream,-2);
                cancelStage();
                UiFeedback.show(this,"新线路未就绪，保留当前播放",2000);
            };
            handler.postDelayed(stageTimeout,8500);
            session.addListener(new Player.Listener(){
                @Override public void onPlaybackStateChanged(int state){
                    if(staging!=session||state!=Player.STATE_READY)return;
                    session.removeListener(this);
                    handler.post(()->{
                        if(staging!=session)return;
                        if(!foreground||!watching||player==null||!player.getPlayWhenReady()||index>=streams.size()||streams.get(index)!=stream){cancelStage();return;}
                        staging=null;
                        startLine(index,false,session,transfer,segmentClock,startedAt);
                    });
                }
                @Override public void onPlayerError(PlaybackException error){
                    if(staging==session)handler.post(stageTimeout);
                }
            });
            session.setMediaItem(media.build());
            session.prepare();
            return;
        }
        player = session;
        applyFrameStrategy(session);
        monitor=new LiveMonitor(session,guidePrefs().getBoolean("adaptive",true));
        monitor.segments=segments;
        playerView.setPlayer(session);
        connectDanmaku(stream, session, segments);
        session.addListener(new Player.Listener() {
            private boolean ready=prepared!=null;
            private long lastRebuffer,lastChase;
            private boolean firstFrame;
            private long startupLimit() {
                return autoFallback && !televisionPlayback && attemptedLines.size() < streams.size()
                        ? 6500 : SLOW_START_MS;
            }
            @Override public void onRenderedFirstFrame() {
                if (player != session) return;
                if (!firstFrame) {
                    firstFrame = true;returnRoom="";
                    if(sportsReplay){
                        replayRendered=true;
                        saveReplay(false);
                        handler.postDelayed(checkpoint,15000);
                    }
                    if(!televisionPlayback&&!sportsReplay){
                        watchPicture(session,stream);
                        rememberVoice(session);
                    }
                    if(HaixingPortal.modern(stream.referer))android.util.Log.i("YingqiTV","海星直连 "+stream.label+" "+LineQuality.protocol(stream)+" "+session.getVideoSize().width+"x"+session.getVideoSize().height+" audio="+(session.getAudioFormat()!=null));
                    if(rtc)android.util.Log.i("YingqiTV","原生快直播首帧 "+session.getVideoSize().width+"x"+session.getVideoSize().height+" audio="+(session.getAudioFormat()!=null));
                    if(!sportsReplay&&!activeRoom.isEmpty()&&!activeRoom.equals(lastGoodRoom)){
                        if(!lastGoodRoom.isEmpty())alternateRoom=lastGoodRoom;
                        else for(String k:recent.items.keySet()){
                            if(!activeRoom.equals(k)&&(isCatalogFavorite(k)||LiveSource.valid(k))){alternateRoom=k;break;}
                        }
                        lastGoodRoom=activeRoom;
                    }
                    if(televisionPlayback&&!catchupMode)stationStarted(session);
                    long elapsed=SystemClock.elapsedRealtime()-startedAt;
                    PlaybackJournal.record(MainActivity.this,(televisionPlayback?"电视":"体育")+" · 首帧 "+elapsed+" ms");
                    if(elapsed<1800)rate(stream,1);
                    else if(elapsed>5000)rate(stream,-1);
                    handler.postDelayed(() -> {
                        if (player == session && session.isPlaying() && lastRebuffer == 0) rate(stream,1);
                    },10000);
                }
                if (!historyKey.isEmpty()) {
                    guidePrefs().edit().putString("recent",recent.visit(historyKey,historyTitle)).apply();
                    historyKey = "";
                }
            }

            @Override public void onPlaybackStateChanged(int state) {
                if (player != session) return;
                cancelPlaybackStallCheck();
                if (carrierChannel && (state == Player.STATE_BUFFERING || state == Player.STATE_READY)) {
                    android.util.Log.d("YingqiTV", "CCTV playback "
                            + (state == Player.STATE_READY ? "ready" : "buffering")
                            + " bufferMs=" + session.getTotalBufferedDuration()
                            + " liveOffsetMs=" + session.getCurrentLiveOffset());
                }
                if (state == Player.STATE_BUFFERING) {
                    showRoomLoading(true);
                    long now = SystemClock.elapsedRealtime();
                    boolean repeated = ready && lastRebuffer > 0 && now - lastRebuffer <= STALL_WINDOW_MS;
                    if (repeated) rate(stream,-1);
                    if(ready && autoFallback)warmBackup(session);
                    if (ready) lastRebuffer = now;
                    scheduleStallCheck(repeated ? REPEATED_STALL_MS : ready ? LONG_STALL_MS : startupLimit());
                } else if (state == Player.STATE_READY) {
                    if(ready&&!sportsReplay&&!catchupMode&&!carrierChannel&&lastRebuffer>0&&session.getPlayWhenReady()
                            &&session.isCurrentMediaItemLive()&&session.isCurrentMediaItemSeekable()
                            &&session.getCurrentLiveOffset()>15000&&guidePrefs().getBoolean("chase",true)
                            &&(lastChase==0||SystemClock.elapsedRealtime()-lastChase>60000)){
                        lastChase=SystemClock.elapsedRealtime();
                        handler.post(()->{if(player==session&&session.isPlaying())session.seekToDefaultPosition();});
                    }
                    ready = true;
                    showRoomLoading(false);
                    if(!firstFrame)handler.postDelayed(()->{
                        if(player==session&&!firstFrame&&session.isPlaying()&&session.getVideoFormat()!=null)
                            retryStandard(session,index,autoFallback,tunnel);
                    },6500);
                    playbackButton.setVisibility(View.VISIBLE);
                    showLineStatus(index, stream);
                    schedulePlaybackMenuHide();
                } else if (state == Player.STATE_ENDED) {
                    if(sportsReplay){saveReplay(true);showRoomLoading(false);showPlaybackStatus("录像播放完毕");showPlaybackMenu();return;}
                    if (televisionPlayback && autoFallback && recoverStation(session)) return;
                    showRoomLoading(false);
                    showPlaybackStatus("当前线路已结束。");
                    if(!televisionPlayback)findReplay();
                    showPlaybackMenu();
                }
            }
            @Override public void onPlayWhenReadyChanged(boolean playWhenReady,int reason) {
                if (player != session) return;
                if(!mobile)TvDesign.icon(playbackButton,playWhenReady?R.drawable.ctrl_pause:R.drawable.ctrl_play);
                TvDesign.controlLabel(playbackButton,playWhenReady ? "暂停" : "继续");
                if (!playWhenReady) cancelPlaybackStallCheck();
                else if (session.getPlaybackState() == Player.STATE_BUFFERING && checkPlaybackStall == null) {
                    scheduleStallCheck(ready ? LONG_STALL_MS : startupLimit());
                }
            }

            private void scheduleStallCheck(long delay) {
                checkPlaybackStall = () -> {
                    checkPlaybackStall = null;
                    if (player != session || !session.getPlayWhenReady()
                            || session.getPlaybackState() != Player.STATE_BUFFERING) return;
                    if(retryStandard(session,index,autoFallback,tunnel))return;
                    int candidate = autoFallback ? nextPlaybackLine() : -1;
                    if (candidate >= 0) {
                        if (lineDialog == null) {
                            rate(stream,-2);
                            startLine(candidate, true);
                            roomLoading.showHint("正在切换线路");
                            return;
                        }
                        scheduleStallCheck(REPEATED_STALL_MS);
                    }
                    if (candidate < 0 && autoFallback && (recoverStation(session)||recoverLive())) return;
                    roomLoading.showHint("线路响应较慢");
                };
                handler.postDelayed(checkPlaybackStall, delay);
            }
            @Override public void onVideoSizeChanged(VideoSize size) {
                if (player != session || size.width <= 0 || size.height <= 0) return;
                if (!televisionPlayback && !lineQuality.containsKey(stream))
                    routes.cache(stream,new LineQuality(size.width,size.height,false),SystemClock.elapsedRealtime());
                decodedQuality.put(stream, new LineQuality(size.width, size.height, false));
                refreshLineRows();
                if (session.getPlaybackState() == Player.STATE_READY) showLineStatus(index, stream);
            }
            @Override public void onPlayerError(PlaybackException error) {
                if (player != session) return;
                if(rtc)android.util.Log.w("YingqiTV","原生快直播失败 "+error.getErrorCodeName());
                PlaybackJournal.record(MainActivity.this,(televisionPlayback?"电视":"体育")+" · "+PlaybackJournal.describe(error));
                if(carrierChannel&&!carrierRetried&&error.errorCode==PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED){
                    // Request a fresh redirect from the operator without relaxing HTTP policy.
                    carrierRetried=true;
                    handler.post(()->{if(player==session&&watching)startLine(index,autoFallback);});
                    return;
                }
                if(error.errorCode>=4000&&error.errorCode<6000&&retryStandard(session,index,autoFallback,tunnel))return;
                rate(stream,-3);
                cancelPlaybackStallCheck();
                int candidate = autoFallback ? nextPlaybackLine() : -1;
                if (candidate >= 0) {
                    handler.post(() -> {
                        if (watching && player == session) startLine(candidate, true);
                    });
                    return;
                }
                if (autoFallback && recoverStation(session)) return;
                if(undoSwitch()||(autoFallback&&recoverLive()))return;
                showRoomLoading(false);
                playbackButton.setVisibility(View.GONE);
                showPlaybackStatus(autoFallback ? "所有线路连接失败，可以重新检查直播状态。" : "当前线路连接失败，可以从列表选择其他线路。");
                showPlaybackMenu();
            }
        });
        if(prepared!=null){
            VideoSize size=session.getVideoSize();
            if(size.height>0)decodedQuality.put(stream,new LineQuality(size.width,size.height,false));
            android.util.Log.i("YingqiTV","线路预备完成 "+(index+1)+" · "+(SystemClock.elapsedRealtime()-startedAt)+" ms");
        }
        if(prepared==null){
            if(sportsReplay)player.setMediaItem(media.build(),replayHistory().position(activeRoom));
            else player.setMediaItem(media.build());
            player.prepare();
        }else{
            playbackButton.setVisibility(View.VISIBLE);
            showLineStatus(index,stream);
            schedulePlaybackMenuHide();
        }
        final boolean[] recovered={false};
        liveWatch.start(session,()->{
            if(session!=player||!foreground||retryStandard(session,index,autoFallback,tunnel))return;
            rate(stream,-2);
            int next=autoFallback?nextPlaybackLine():-1;
            if(next>=0)startLine(next,true);
            else if(!recovered[0]){
                recovered[0]=true;
                if(sportsReplay){
                    long position=session.getCurrentPosition();
                    session.stop();session.seekTo(position);
                }else session.seekToDefaultPosition();
                session.prepare();
            }else{
                liveWatch.stop();session.pause();
                PlaybackJournal.record(MainActivity.this,"画面停滞 · 尝试恢复");
                if(autoFallback&&(recoverStation(session)||recoverLive()))return;
                showRoomLoading(false);
                showPlaybackStatus("画面未恢复，请换线路或重新检查。");
                showPlaybackMenu();
            }
        });
        if(foreground)player.play();else resumeLive=true;
    }

    private void watchPicture(ExoPlayer session,LiveSource.Stream stream){
        if(android.os.Build.VERSION.SDK_INT<24||guidePrefs().getBoolean("lite",false)
                ||!(playerView.getVideoSurfaceView() instanceof android.view.SurfaceView))return;
        android.view.SurfaceView surface=(android.view.SurfaceView)playerView.getVideoSurfaceView();
        SportsHealth samples=new SportsHealth();
        pictureCheck=new Runnable(){
            public void run(){
                if(session!=player)return;
                handler.postDelayed(this,6000);
                if(!foreground||!session.isPlaying()||!surface.getHolder().getSurface().isValid())return;
                Bitmap pixels=Bitmap.createBitmap(32,18,Bitmap.Config.ARGB_8888);
                try{
                    android.view.PixelCopy.request(surface,pixels,status->{
                        if(status!=0||session!=player||!session.isPlaying())return;
                        int[] rgb=new int[576];
                        pixels.getPixels(rgb,0,32,0,0,32,18);
                        if(samples.unchanged(rgb))health.staticPicture(stream.url,SystemClock.elapsedRealtime());
                    },handler);
                }catch(IllegalArgumentException ignored){}
            }
        };
        handler.postDelayed(pictureCheck,6000);
    }
    private String activeRoom="",lastGoodRoom="",alternateRoom="";
    private boolean tunnelFailed,carrierRetried;
    private String commentator(SportsCatalog.Event e){
        return SportsCatalog.HAIXING.equals(e.source)?e.detail.trim():e.anchor.trim();
    }
    private void promoteVoices(List<List<SportsCatalog.Event>> groups){
        Map<String,List<Integer>> slots=new LinkedHashMap<>();
        for(int i=0;i<groups.size();i++){
            SportsCatalog.Event e=groups.get(i).get(0);
            String pair=MatchRecovery.pair(e);
            if(!pair.isEmpty())slots.computeIfAbsent(e.sport+"/"+e.competition+"/"+pair,k->new ArrayList<>()).add(i);
        }
        for(List<Integer> indexes:slots.values()){
            if(indexes.size()<2)continue;
            List<List<SportsCatalog.Event>> items=new ArrayList<>();
            for(int index:indexes)items.add(groups.get(index));
            items.sort((a,b)->preferredVoice(a)==preferredVoice(b)?Integer.compare(visits(b),visits(a)):Boolean.compare(preferredVoice(b),preferredVoice(a)));
            for(int i=0;i<items.size();i++)groups.set(indexes.get(i),items.get(i));
        }
    }
    private int visits(List<SportsCatalog.Event> group){
        int count=0;
        for(SportsCatalog.Event e:group){
            String name=commentator(e);
            if(!name.isEmpty())count=Math.max(count,guidePrefs().getInt("voiceCount."+name,0));
        }
        return count;
    }
    private int voiceRequest=-1;
    private void rememberVoice(ExoPlayer session){
        int token=roomRequest;
        String name=playingEvent==null?"":commentator(playingEvent);
        if(name.isEmpty()||voiceRequest==token)return;
        handler.postDelayed(()->{
            if(player!=session||roomRequest!=token||!session.isPlaying()||voiceRequest==token)return;
            voiceRequest=token;
            String key="voiceCount."+name;
            guidePrefs().edit().putInt(key,Math.min(100,guidePrefs().getInt(key,0)+1)).apply();
        },30000);
    }
    private boolean preferredVoice(List<SportsCatalog.Event> group){
        String name=guidePrefs().getString("voice","");
        if(name.isEmpty())return false;
        for(SportsCatalog.Event e:group)if(name.equals(commentator(e)))return true;
        return false;
    }
    private Future<?> roomCheck;
    private int checking;
    private String returnRoom="";
    private void cancelRoomCheck(){
        checking++;
        if(roomCheck!=null)roomCheck.cancel(true);
        roomCheck=null;
    }
    private void checkRoom(String key,String title,SportsCatalog.Playback lookup){
        cancelRoomCheck();
        int ticket=checking;
        String previous=activeRoom;
        UiFeedback.show(this,"正在检查另一场直播…",1600);
        roomCheck=io.submit(()->{
            try{
                List<LiveSource.Stream> result=new ArrayList<>(lookup.load());
                if(result.isEmpty())throw new java.io.IOException();
                boolean live=false;
                for(int at:routes.order(result,probes.known(result),System.currentTimeMillis())){
                    if(Thread.currentThread().isInterrupted())return;
                    try{
                        if(LineQuality.probeNetworkSpeed(result.get(at))>0){live=true;break;}
                    }catch(Exception ignored){}
                }
                if(!live)throw new java.io.IOException();
                handler.post(()->{
                    if(ticket!=checking||!foreground||!watching||isDestroyed())return;
                    roomCheck=null;
                    openPlayback(title,new SportsCatalog.Playback(){
                        private boolean fresh=true;
                        public List<LiveSource.Stream> load() throws Exception{
                            if(!fresh)return lookup.load();
                            fresh=false;return result;
                        }
                    },false,key);
                    returnRoom=previous;
                });
            }catch(Exception | LinkageError e){
                handler.post(()->{if(ticket==checking)roomUnavailable(key);});
            }
        });
        handler.postDelayed(()->{if(ticket==checking&&roomCheck!=null)roomUnavailable(key);},8500);
    }
    private void roomUnavailable(String key){
        cancelRoomCheck();
        if(key.equals(alternateRoom))alternateRoom="";
        if(watching&&foreground)UiFeedback.show(this,"目标场次暂不可播，已保留当前直播",2200);
    }
    private boolean undoSwitch(){
        String old=returnRoom;
        returnRoom="";
        if(old.isEmpty()||!recent.items.containsKey(old))return false;
        int ticket=roomRequest;
        handler.post(()->{
            if(watching&&ticket==roomRequest){
                alternateRoom="";
                openRoom(old,recent.items.get(old));
                UiFeedback.show(this,"目标场次未能起播，正在返回原直播",2200);
            }
        });
        return true;
    }
    private void pickRoom(){
        List<String> names=new ArrayList<>();
        List<SportsCatalog.Event> choices=new ArrayList<>();
        java.util.Set<String> seen=new LinkedHashSet<>();
        for(List<SportsCatalog.Event> events:directory.values())for(SportsCatalog.Event item:events){
            String key=item.favoriteUrl.isEmpty()?"event:"+item.source+":"+item.id:item.favoriteUrl;
            if(activeRoom.equals(key)||!seen.add(key)||item.kickoff>System.currentTimeMillis())continue;
            names.add(item.title+"  ·  "+item.source+(item.detail.isEmpty()?"":"  ·  "+item.detail));
            choices.add(item);
        }
        if(names.isEmpty()){UiFeedback.show(this,"暂时没有其他场次",1800);return;}
        new YingqiDialog.Builder(this).setTitle("选择第二场 · 播放后按 ↑ 互换")
            .setItems(names.toArray(new String[0]),(d,pos)->{
                SportsCatalog.Event item=choices.get(pos);
                String key=item.favoriteUrl.isEmpty()?"event:"+item.source+":"+item.id:item.favoriteUrl;
                checkRoom(key,item.title,item.playback);
            }).setNegativeButton("取消",null).show();
    }
    private void switchRoom(){
        String key=alternateRoom;
        if(!key.isEmpty()&&recent.items.containsKey(key)){
            checkRoom(key,recent.items.get(key),roomLookup(key));return;
        }
        pickRoom();
    }
    private void engineSettings(){
        LinearLayout panel=column();
        int old=guidePrefs().getInt("offsetMs",0);
        boolean tunnel=guidePrefs().getBoolean("tunnel",false);
        if(android.os.Build.VERSION.SDK_INT>=30)preferenceSwitch(panel,"自动匹配帧率 · 仅无缝切换","matchFrame");
        preferenceSwitch(panel,"硬件隧道播放 · 实验性","tunnel");
        preferenceSwitch(panel,"卡顿后追赶直播","chase");
        TextView note=text("音频偏移为正时画面提前。校准时使用常规解码，应用后将重新连接。",14,MUTED);
        note.setPadding(dp(8),dp(5),dp(8),dp(5));panel.addView(note);
        int[] value={old};
        LinearLayout buttons=row();
        TvDesign.space(buttons);
        TextView number=text(old+" ms",16,TEXT);number.setGravity(Gravity.CENTER);
        Button minus=button("− 50",()->{value[0]=Math.max(-500,value[0]-50);number.setText(value[0]+" ms");});
        Button plus=button("+ 50",()->{value[0]=Math.min(500,value[0]+50);number.setText(value[0]+" ms");});
        for(View child:new View[]{minus,number,plus})buttons.addView(child,new LinearLayout.LayoutParams(0,dp(44),1));
        panel.addView(buttons);
        new YingqiDialog.Builder(this).setTitle("播放调校").setView(panel)
            .setNeutralButton("重置偏移",(d,w)->{
                guidePrefs().edit().putInt("offsetMs",0).apply();
            }).setPositiveButton("完成",(d,w)->guidePrefs().edit().putInt("offsetMs",value[0]).apply())
            .setOnDismissListener(d->{
                if(player==null||!watching)return;
                applyFrameStrategy(player);
                if(tunnel!=guidePrefs().getBoolean("tunnel",false)||old!=guidePrefs().getInt("offsetMs",0)){
                    tunnelFailed=false;startLine(line,true);
                }
            }).show();
    }
    private void applyFrameStrategy(ExoPlayer session){
        if(android.os.Build.VERSION.SDK_INT>=30)
            session.setVideoChangeFrameRateStrategy(guidePrefs().getBoolean("matchFrame",true)?
                androidx.media3.common.C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS:
                androidx.media3.common.C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF);
    }
    private boolean retryStandard(ExoPlayer session,int index,boolean auto,boolean requested){
        if(!requested||tunnelFailed||player!=session)return false;
        tunnelFailed=true;
        guidePrefs().edit().putBoolean("tunnel",false).apply();
        handler.post(()->{
            if(player==session&&watching){
                startLine(index,auto);
                UiFeedback.show(this,"已切回常规解码",1800);
            }
        });
        return true;
    }

    private void replayOptions(){
        if(player==null)return;
        float[] speeds={0.75f,1f,1.25f,1.5f,2f};
        new YingqiDialog.Builder(this).setTitle("回放速度")
            .setItems(new String[]{"0.75×","1×","1.25×","1.5×","2×"},(d,i)->{
                if(player!=null)player.setPlaybackSpeed(speeds[i]);
            }).setNegativeButton("关闭",null).show();
    }
    private void quickPlay(){
        if(sportsReplay){
            if(player==null)return;
            long duration=player.getDuration();
            new YingqiDialog.Builder(this).setTitle("赛事回放 · "+player.getCurrentPosition()/60000+" 分钟")
                .setItems(new String[]{"从头播放","回退 30 秒","快进 30 秒","播放速度"},(d,i)->{
                    if(player==null)return;
                    if(i==3){replayOptions();return;}
                    long next=i==0?0:Math.max(0,player.getCurrentPosition()+(i==1?-30000:30000));
                    player.seekTo(duration>0?Math.min(duration,next):next);player.play();
                }).setNegativeButton("关闭",null).show();
            return;
        }
        LinearLayout panel=column();
        YingqiDialog menu=new YingqiDialog.Builder(this).setTitle(televisionPlayback?"节目单":"直播快捷操作")
                .setView(panel).setNegativeButton("关闭",null).create();
        long offset=player==null?-1:player.getCurrentLiveOffset();
        String behind=offset>=0&&!catchupMode?String.format(java.util.Locale.ROOT,"距直播 %.1f 秒",offset/1000.0):"";
        SettingsRows.action(panel,"回到直播",behind,()->{
            menu.dismiss();
            if(catchupMode)openTelevisionStation(televisionStationIndex);
            else if(player!=null){player.seekToDefaultPosition();player.play();}
        });
        if(player!=null){
            String[] modes={"原始比例","铺满屏幕","裁切填满"};
            int[] values={0,3,4};
            String key=fitKey();
            int current=guidePrefs().getInt(key,0);
            SettingsRows.action(panel,"画面比例",modes[current==3?1:current==4?2:0],()->{
                menu.dismiss();
                new YingqiDialog.Builder(this).setTitle("画面比例 · 按来源记忆")
                    .setItems(modes,(d,i)->{
                        guidePrefs().edit().putInt(key,values[i]).apply();
                        if(player!=null)applyFit();
                    }).show();
            });
        }
        SettingsRows.action(panel,"播放调校","帧率、隧道、音画同步",()->{menu.dismiss();engineSettings();});
        if(televisionPlayback){
            if(!previousStation.isEmpty())SettingsRows.action(panel,"返回上一频道","",()->{
                menu.dismiss(); previousChannel();
            });
            SettingsRows.action(panel,"全天节目单",stationMeta(televisionStationIndex)!=null&&!stationMeta(televisionStationIndex).pattern.isEmpty()?"节目与回看":"按时间浏览",()->{
                menu.dismiss();fullGuide(televisionStationIndex,ProgramDay.midnight(System.currentTimeMillis()));
            });
            SettingsRows.action(panel,"管理频道",marked("star:",televisionStationTag(televisionStationIndex))?"已收藏":"收藏、置顶与隐藏",()->{
                menu.dismiss();stationOptions(televisionStationIndex);
            });
            stationGuide(panel);
        }
        else{
            SettingsRows.action(panel,"选择第二场","按 ↑ 互换",()->{menu.dismiss();pickRoom();});
            if(recent.items.containsKey(alternateRoom))SettingsRows.action(panel,"切回上一场 · ↑",recent.items.get(alternateRoom),()->{
                menu.dismiss();switchRoom();
            });
            String voice="";
            for(List<SportsCatalog.Event> events:directory.values())for(SportsCatalog.Event event:events){
                if(!activeRoom.isEmpty()&&activeRoom.equals(MatchRecovery.key(event))&&!commentator(event).isEmpty())voice=commentator(event);
            }
            String anchor=voice;
            String savedVoice=guidePrefs().getString("voice","");
            if(!anchor.isEmpty()||!savedVoice.isEmpty()){
                boolean clear=anchor.isEmpty()||anchor.equals(savedVoice);
                SettingsRows.action(panel,clear?"取消优先解说":"优先此解说",clear?savedVoice:anchor,()->{
                    guidePrefs().edit().putString("voice",clear?"":anchor).apply();
                    menu.dismiss();UiFeedback.show(this,clear?"已清除偏好":"首页将优先展示该解说",1600);
                });
            }
            int n=0;
            for(String key:recent.items.keySet()){
                if(key.equals(activeRoom)||key.equals(alternateRoom))continue;
                if(!isCatalogFavorite(key)&&!LiveSource.valid(key))continue;
                String title=recent.items.get(key);
                SettingsRows.action(panel,title,"最近观看",()->{menu.dismiss();checkRoom(key,title,roomLookup(key));});
                if(++n==5)break;
            }
        }
        menu.show();
    }

    private boolean renewSubscription(ExoPlayer session,TelevisionChannels.Station station){
        Map<String,String> urls=new LinkedHashMap<>();
        for(String id:feeds.ids()){
            String url=feeds.get(id,"url");
            if(ChannelFeeds.https(url)&&feeds.belongs(id,station.addresses)&&!fetching.contains(id))urls.put(id,url);
        }
        if(urls.isEmpty())return false;
        waitingForRoutes=session;
        showRoomLoading(true);roomLoading.showHint("正在重新获取频道地址");
        handler.postDelayed(routeTimeout,15000);
        io.execute(()->{
            Map<String,String> fresh=new LinkedHashMap<>();
            for(Map.Entry<String,String> item:urls.entrySet()){
                if(Thread.currentThread().isInterrupted())return;
                try{fresh.put(item.getKey(),ChannelFeeds.read(item.getValue()));}catch(Exception ignored){}
            }
            handler.post(()->{
                if(isDestroyed()||waitingForRoutes!=session||session!=player||!watching)return;
                for(Map.Entry<String,String> item:fresh.entrySet()){
                    String id=item.getKey(),url=urls.get(id);
                    if(feeds.ids().contains(id)&&url.equals(feeds.get(id,"url")))feeds.save(id,url,item.getValue(),false);
                }
                reloadFeeds();
                finishRouteSearch(true);
            });
        });
        return true;
    }
    private boolean recoverStation(ExoPlayer session) {
        if (catchupMode || !televisionPlayback || televisionStationIndex < 0 || session != player) return false;
        if (waitingForRoutes == session) return true;
        int next = nextPlaybackLine();
        if (next >= 0) {
            handler.post(() -> {
                if (watching && player == session) startLine(next, true);
            });
            return true;
        }
        if(searchedForStation)return false;
        if(televisionStationIndex>=importedStationStart){
            searchedForStation=true;
            TelevisionChannels.Station station=televisionStations.get(televisionStationIndex);
            for(String id:feeds.ids()){
                String old=feeds.get(id,"backup");
                if(old.isEmpty()||!feeds.belongs(id,station.addresses))continue;
                for(TelevisionChannels.Station fallback:TelevisionChannels.groupStations(TelevisionChannels.parse(old))){
                    if(!fallback.key.equals(station.key))continue;
                    int first=streams.size();
                    for(String address:fallback.addresses)if(station.addresses.add(address)){
                        streams.add(new LiveSource.Stream("上版订阅",address,LiveSource.mime(address),null));
                    }
                    if(streams.size()>first){
                        handler.post(()->{if(player==session&&watching){
                            startLine(first,true);roomLoading.showHint("正在尝试上版订阅的同名频道");
                        }});
                        return true;
                    }
                }
            }
            return renewSubscription(session,station);
        }
        searchedForStation = true;
        waitingForRoutes = session;
        showRoomLoading(true);
        roomLoading.showHint("正在查找同一频道的新线路");
        handler.postDelayed(routeTimeout, 15000);
        refreshTelevision(true);
        finishRouteSearch(false);
        return true;
    }

    // Keep the current station order stable while the two directory refreshes complete.
    private void finishRouteSearch(boolean finished) {
        if (waitingForRoutes == null || waitingForRoutes != player || !watching) return;
        TelevisionChannels.Station station = televisionStations.get(televisionStationIndex);
        List<TelevisionChannels.Channel> updated = new ArrayList<>();
        if(televisionStationIndex>=importedStationStart)updated.addAll(importedChannels);
        else if (televisionStationIndex >= internationalStart) {
            updated.addAll(internationalUpdates);
        } else {
            updated.addAll(publicChannels);
            updated.addAll(vbskyChannels);
            updated.addAll(gansuUpdates);
        }
        int firstNew = streams.size();
        for (TelevisionChannels.Station candidate : TelevisionChannels.groupStations(updated)) {
            if (!candidate.key.equals(station.key)) continue;
            for (String address : candidate.addresses) {
                if (station.addresses.add(address)) {
                    streams.add(new LiveSource.Stream("新线路", address,LiveSource.mime(address), null));
                }
            }
        }
        if (firstNew == streams.size() && !finished) return;
        waitingForRoutes = null;
        handler.removeCallbacks(routeTimeout);
        if (firstNew < streams.size()) {
            refreshLineRows();
            if (lineDialog == null) {
                startLine(firstNew, true);
                return;
            }
            showPlaybackStatus("已找到新线路，请在列表中选择。");
        } else {
            showPlaybackStatus("暂未找到其他线路，可稍后重新检查。");
        }
        showRoomLoading(false);
        showPlaybackMenu();
    }

    private int nextPlaybackLine() {
        if (televisionPlayback) {
            for (int i = 0; i < streams.size(); i++) if (!attemptedLines.contains(i)) return i;
            return -1;
        }
        if(testedBackup>=0 && testedBackup<streams.size() && !attemptedLines.contains(testedBackup))return testedBackup;
        for (int candidate : preferred(streams,lineQuality)) {
            if (!attemptedLines.contains(candidate)) return candidate;
        }
        return -1;
    }

    private void cancelPlaybackStallCheck() {
        if (checkPlaybackStall == null) return;
        handler.removeCallbacks(checkPlaybackStall);
        checkPlaybackStall = null;
    }

    private void showLineStatus(int index, LiveSource.Stream stream) {
        LineQuality quality = decodedQuality.get(stream);
        showPlaybackStatus("线路 " + (index + 1) + " / " + streams.size() + " · " + LineQuality.tier(stream.label)
                + (quality == null ? "" : " · " + quality.display()));
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if(watching&&key==KeyEvent.KEYCODE_MENU){
            if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled())showLineChooser();
            return true;
        }
        if(watching&&sportsReplay&&player!=null&&getCurrentFocus()==playbackStage&&
                (key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)){
            if(event.getAction()==KeyEvent.ACTION_DOWN)player.seekTo(Math.max(0,player.getCurrentPosition()+
                    (key==KeyEvent.KEYCODE_DPAD_LEFT?-15000:15000)));
            return true;
        }
        if(watching&&!sportsReplay&&!televisionPlayback&&getCurrentFocus()==playbackStage&&
                (key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_LAST_CHANNEL)){
            if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled())switchRoom();
            return true;
        }
        if(watching && getCurrentFocus()==playbackStage &&
                (key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER)
                && event.getAction()==KeyEvent.ACTION_DOWN && event.isLongPress()){
            cancelDial();
            if(televisionPlayback&&televisionStationIndex>=0)stationOptions(televisionStationIndex);else quickPlay();
            return true;
        }
        if(watching && televisionPlayback && televisionStationIndex>=0 && getCurrentFocus()==playbackStage){
            boolean number=key>=KeyEvent.KEYCODE_0&&key<=KeyEvent.KEYCODE_9;
            boolean ok=key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER;
            int step=(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_CHANNEL_DOWN)?-1:
                    (key==KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_CHANNEL_UP)?1:0;
            if(number||ok||step!=0||key==KeyEvent.KEYCODE_LAST_CHANNEL){
                if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled()){
                    handler.removeCallbacks(tune);
                    if(ok){
                        if(dial.pending())finishDial();else showTelevisionStationList();
                    }else if(key==KeyEvent.KEYCODE_LAST_CHANNEL)previousChannel();
                    else{
                        List<Integer> group=televisionIndexes(playbackTelevisionGroup);
                        if(number){
                            UiFeedback.show(this,"频道  "+dial.digit(group,key-KeyEvent.KEYCODE_0),1050);
                            handler.postDelayed(tune,1000);
                        }else{
                            int index=dial.step(group,televisionStationIndex,step);
                            if(index>=0){
                                UiFeedback.show(this,(group.indexOf(index)+1)+"   "+televisionStations.get(index).name,900);
                                handler.postDelayed(tune,240);
                            }
                        }
                    }
                }
                return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_DOWN)cancelDial();
        }
        if (watching && event.getAction() == KeyEvent.ACTION_DOWN
                && key == KeyEvent.KEYCODE_DPAD_DOWN
                && playbackDock != null && !playbackDock.hasFocus()) {
            showPlaybackMenu();
            if (!playbackDock.hasFocus()) playbackBack.requestFocusFromTouch();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        schedulePlaybackMenuHide();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused){schedulePlaybackMenuHide();handler.post(themeTick);}
        else {cancelWarm();handler.removeCallbacks(hidePlaybackMenu);}
    }

    private void showPlaybackMenu() {
        if(scoreCard!=null)scoreCard.setVisibility(View.VISIBLE);
        if (playbackDock.getVisibility() != View.VISIBLE) {
            playbackDock.setVisibility(View.VISIBLE);
            if (lastPlaybackFocus == null || !lastPlaybackFocus.isShown() || !lastPlaybackFocus.requestFocus()) {
                playbackBack.requestFocus();
            }
        }
        schedulePlaybackMenuHide();
    }

    private boolean canHidePlaybackMenu() {
        return watching && playbackDock != null && playbackDock.getVisibility() == View.VISIBLE
                && (player != null && player.getPlaybackState() == Player.STATE_READY
                && player.getPlayerError() == null) && hasWindowFocus();
    }

    private void schedulePlaybackMenuHide() {
        handler.removeCallbacks(hidePlaybackMenu);
        if (canHidePlaybackMenu()) handler.postDelayed(hidePlaybackMenu,PLAYBACK_MENU_TIMEOUT_MS);
    }

    private void hidePlaybackMenu() {
        if (!canHidePlaybackMenu()) return;
        lastPlaybackFocus = playbackDock.findFocus();
        if(scoreCard!=null)scoreCard.setVisibility(View.GONE);
        playbackDock.setVisibility(View.GONE);
        playbackStage.requestFocus();
    }

    private void connectDanmaku(LiveSource.Stream stream, ExoPlayer session, HlsSegmentClock segments) {
        RoomDanmaku.Source source;
        if(HaixingChat.supports(stream)){
            source=RoomDanmaku.polling(handler,chatWork,new HaixingChat(stream));
        }else if(!androidx.media3.common.MimeTypes.APPLICATION_M3U8.equals(stream.mimeType))return;
        else if (segments != null) {
            source = new HaixingDanmaku(playbackStage, handler, chatWork, stream.referer);
        } else {
            if (!KqtDanmaku.supports(stream.referer)) return;
            source = RoomDanmaku.polling(handler,chatWork,() -> KqtDanmaku.recent(stream.referer));
        }
        roomDanmaku = new RoomDanmaku(session,danmakuView,handler,source,segments);
        if (foreground && danmakuEnabled) roomDanmaku.enable();
    }

    private int readOption(SharedPreferences preferences, String key, int count) {
        int option = preferences.getInt(key,0);
        return option >= 0 && option < count ? option : 0;
    }

    private void applyDanmakuAppearance() {
        danmakuView.setAppearance(DANMAKU_COLORS[danmakuColor],DANMAKU_AREAS[danmakuArea]);
        danmakuView.configure(getPreferences(MODE_PRIVATE));
    }

    private void showDanmakuSettings() {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        LinearLayout settings = column();
        settings.setPadding(dp(4),dp(4),dp(4),dp(5));
        String description = roomDanmaku == null
                ? "当前线路不支持弹幕。设置对支持弹幕的线路生效。"
                : "设置对支持弹幕的线路生效。";
        settings.addView(text(description,14,MUTED));
        SettingsRows.Toggle show=new SettingsRows.Toggle(this,"显示弹幕",danmakuEnabled);
        show.setOnCheckedChangeListener((button, checked) -> {
            danmakuEnabled = checked;
            preferences.edit().putBoolean("danmakuEnabled",checked).apply();
            if (roomDanmaku != null) {
                if (checked) roomDanmaku.enable();
                else roomDanmaku.disable();
            }
        });
        SettingsRows.toggle(settings,show);
        addDanmakuOptions(settings,"弹幕颜色",DANMAKU_COLOR_NAMES,danmakuColor,index -> {
            danmakuColor = index;
            preferences.edit().putInt("danmakuColor",index).apply();
            applyDanmakuAppearance();
        });
        addDanmakuOptions(settings,"显示范围",DANMAKU_AREA_NAMES,danmakuArea,index -> {
            danmakuArea = index;
            preferences.edit().putInt("danmakuArea",index).apply();
            applyDanmakuAppearance();
        });
        SettingsRows.Toggle safe=new SettingsRows.Toggle(this,"避开顶部比分区",preferences.getBoolean("chatSafe",true));
        safe.setOnCheckedChangeListener((v,on)->{
            preferences.edit().putBoolean("chatSafe",on).apply();applyDanmakuAppearance();
        });
        SettingsRows.toggle(settings,safe);
        SettingsRows.action(settings,"屏蔽词","编辑",()->{
            EditText field=new EditText(this);
            TvDesign.searchField(field);
            field.setHint("用空格或逗号分隔，最多 40 个");
            field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(320)});
            field.setText(preferences.getString("chatWords",""));
            new YingqiDialog.Builder(this).setTitle("弹幕屏蔽词").setView(field)
                .setNegativeButton("取消",null).setPositiveButton("保存",(d,w)->{
                    preferences.edit().putString("chatWords",field.getText().toString().trim()).apply();
                    applyDanmakuAppearance();
                }).show();
        });
        String[] names={"不透明度","字号","滚动速度","过滤重复弹幕"};
        String[] keys={"chatAlpha","chatSize","chatSpeed","chatFilter"};
        String[][] choices={{"53%","76%","100%"},{"小","标准","大"},{"慢","标准","快"},{"关闭","开启"}};
        for(int i=0;i<names.length;i++){
            String key=keys[i];
            addDanmakuOptions(settings,names[i],choices[i],preferences.getInt(key,i==0?2:1),value->{
                preferences.edit().putInt(key,value).apply();
                applyDanmakuAppearance();
            });
        }
        new YingqiDialog.Builder(this).setTitle("弹幕设置").setView(settings)
                .setPositiveButton("完成",null).show();
        show.requestFocus();
    }

    private void addDanmakuOptions(LinearLayout settings, String title, String[] labels, int selected,
                                   java.util.function.IntConsumer onSelect) {
        TextView heading = text(title,15,TEXT);
        heading.setPadding(dp(4),dp(3),0,0);
        TvDesign.space(settings);
        settings.addView(heading);
        RadioGroup choices = new RadioGroup(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            RadioButton choice = new RadioButton(this);
            choice.setId(View.generateViewId());
            choice.setText(labels[i]);
            choice.setButtonDrawable((android.graphics.drawable.Drawable)null);
            TvDesign.option(choice,false);
            choice.setGravity(Gravity.CENTER);
            choice.setTextSize(14);
            choice.setFocusable(true);
            RadioGroup.LayoutParams space = new RadioGroup.LayoutParams(0,dp(43),1);
            if (i > 0) space.setMarginStart(dp(TvDesign.CONTROL_GAP));
            choices.addView(choice,space);
            if (i == selected) choices.check(choice.getId());
        }
        choices.setOnCheckedChangeListener((group, id) -> {
            int index = group.indexOfChild(group.findViewById(id));
            if (index >= 0) onSelect.accept(index);
        });
        settings.addView(choices,new LinearLayout.LayoutParams(-1,-2));
    }

    private void showRoomLoading(boolean loadingRoom) {
        roomLoading.setLoading(loadingRoom);
    }

    private void showPlaybackStatus(String message) {
        notice.setText(message);
        notice.setVisibility(View.VISIBLE);
    }

    private HorizontalScrollView horizontalScroller(View child) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(child);
        return scroll;
    }

    private AppUpdates updates;
    private Companion companion;
    private YingqiDialog pairingPrompt;
    private RoomLoadingView.LineTransfer activeTransfer;
    private PlaybackInfo info;
    private LiveMonitor monitor;
    private java.util.concurrent.Future<?> warmingLine;
    private int testedBackup=-1;
    private void warmBackup(ExoPlayer session){
        if(!foreground || televisionPlayback || warmingLine!=null || guidePrefs().getBoolean("lite",false)
                || !guidePrefs().getBoolean("warmBackup",true))return;
        int candidate=nextPlaybackLine();
        if(candidate<0)return;
        LiveSource.Stream stream=streams.get(candidate);
        if(!LineQuality.canProbe(stream))return;
        warmingLine=qualityWork.submit(()->{
            try{
                if(LineQuality.probeNetworkSpeed(stream)>0)handler.post(()->{
                    if(session==player && foreground)testedBackup=candidate;
                });
            }catch(java.io.IOException|RuntimeException ignored){
                handler.post(()->{if(session==player && foreground)rate(stream,-1);});
            }
        });
    }

    private String fitKey(){
        LiveSource.Stream s=streams.get(line);
        return "scale."+(televisionPlayback?"tv":Uri.parse(s.referer==null?s.url:s.referer).getHost());
    }
    private void applyFit(){
        playerView.setResizeMode(guidePrefs().getInt(fitKey(),0));
    }
    private final Runnable expireCompanion = this::disconnect;

    private void disconnect() {
        handler.removeCallbacks(expireCompanion);
        if (pairingPrompt!=null) pairingPrompt.dismiss();
        pairingPrompt=null;
        Companion previous=companion;
        companion=null;
        phoneGames.clear();
        if(previous!=null) previous.stop();
    }

    private static boolean defaultSwitch(String key){
        return !key.equals("tunnel")&&!key.equals("lowLatency")&&!key.equals("lite")&&!key.equals("resumeStation")&&!key.equals("frequent");
    }
    private void preferenceSwitch(LinearLayout panel,String label,String key){
        preferenceSwitch(panel,label,key,null);
    }
    private void preferenceSwitch(LinearLayout panel,String label,String key,Runnable update){
        SettingsRows.Toggle toggle=new SettingsRows.Toggle(this,label,guidePrefs().getBoolean(key,key.equals("voiceRank")||defaultSwitch(key)));
        toggle.setOnCheckedChangeListener((v,on)->{
            guidePrefs().edit().putBoolean(key,on).apply();
            if(update!=null)update.run();
        });
        SettingsRows.toggle(panel,toggle);
    }

    private void diagnostics(){
        LinearLayout panel=column();
        TextView data=text("",15,TEXT);
        data.setLineSpacing(dp(5),1);
        YingqiDialog sheet=new YingqiDialog.Builder(this).setTitle("直播来源诊断")
                .setNegativeButton("关闭",null).setView(panel).create();
        SettingsRows.action(panel,"重新检测","刷新赛事列表",this::refresh);
        SettingsRows.action(panel,"导出诊断","不含片名和地址",()->{
            String report="映栖台 "+updates.version()+" · Android "+android.os.Build.VERSION.SDK_INT+"\n"+data.getText();
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("映栖台诊断",report));
            UiFeedback.show(this,"已复制诊断报告",2200);
        });
        SettingsRows.action(panel,"保存为文件","最近 20 条播放记录与来源状态",()->{
            pendingReport="映栖台 "+updates.version()+" · Android "+android.os.Build.VERSION.SDK_INT+"\n"+data.getText();
            try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"yingqi-diagnostics.txt"),SAVE_REPORT);}
            catch(ActivityNotFoundException e){UiFeedback.show(this,"此设备不支持保存文件，请使用复制",2800);}
        });
        panel.addView(data);
        Runnable repaint=new Runnable(){
            public void run(){
                if(!sheet.isShowing()||isDestroyed())return;
                StringBuilder lines=new StringBuilder();
                String recentLog=PlaybackJournal.prefs(MainActivity.this).getString("events","");
                if(!recentLog.isEmpty())lines.append("最近播放 · 仅保存在本机\n").append(recentLog).append("\n\n直播来源\n");
                for(String name:SportsCatalog.SOURCES){
                    lines.append(name).append("    ");
                    if(loading.contains(name))lines.append("检测中");
                    else{
                        if(feedErrors.containsKey(name))lines.append(feedErrors.get(name));
                        else if(SportsExtra.handles(name)&&directory.containsKey(name)&&directory.get(name).isEmpty())lines.append(SportsExtra.status(name));
                        else if(directory.containsKey(name))lines.append(directory.get(name).isEmpty()?"暂无直播 · ":"正常 · ").append(directory.get(name).size()).append(" 条赛事");
                        else lines.append("未检测");
                        if(feedMs.containsKey(name))lines.append("    ").append(feedMs.get(name)).append(" ms");
                    }
                    lines.append('\n');
                }
                data.setText(lines.toString());
                if(!loading.isEmpty())data.postDelayed(this,750);
            }
        };
        panel.getChildAt(0).setOnClickListener(v->{refresh();data.removeCallbacks(repaint);repaint.run();});
        sheet.setOnDismissListener(d->data.removeCallbacks(repaint));
        sheet.show();
        repaint.run();
    }

    private void options() {
        int minutes=guidePrefs().getInt("refreshMinutes",5);
        String[] themes={"暮紫","深海","纯黑 OLED","石墨蓝 · 默认","云白","自动 · 7 时至 19 时浅色"};
        int selected=guidePrefs().getInt("theme",DEFAULT_THEME);
        LinearLayout panel=column();
        YingqiDialog menu=new YingqiDialog.Builder(this).setTitle("设置").setView(panel)
                .setNegativeButton("完成",null).create();
        SettingsRows.section(panel,"外观与直播");
        SettingsRows.action(panel,"界面主题",themes[selected],()->{
            menu.dismiss();
            LinearLayout samples=column();
            TextView sample=text("映栖台   ·   正在直播",19,TEXT);
            sample.setGravity(Gravity.CENTER);
            samples.addView(sample,-1,dp(68));
            YingqiDialog picker=new YingqiDialog.Builder(this).setTitle("界面主题").setView(samples).setNegativeButton("取消",null).create();
            for(int n=0;n<themes.length;n++){
                int i=n;
                Button entry=button((selected==i?"✓  ":"")+themes[i],()->{
                    picker.dismiss();guidePrefs().edit().putInt("theme",i).apply();TvDesign.apply(i);showHome();
                });
                Runnable preview=()->{
                    TvDesign.apply(i);sample.setTextColor(ACCENT);sample.setBackground(TvDesign.glass(this,18));TvDesign.apply(selected);
                };
                entry.setOnFocusChangeListener((v,on)->{if(on)preview.run();});
                if(i==selected)preview.run();
                samples.addView(entry,-1,dp(43));
            }
            picker.show();samples.getChildAt(selected+1).requestFocus();
        });
        SettingsRows.action(panel,"体育自动刷新",minutes==0?"仅手动":"每 "+minutes+" 分钟",()->{
            menu.dismiss();setRefreshInterval();
        });
        if(!mobile){
            boolean lowRam=((android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE)).isLowRamDevice();
            View duration=previewDurationSetting(panel);
            panel.removeView(duration);
            Runnable update=()->{
                boolean enabled=guidePrefs().getBoolean("silentPreview",true)&&!guidePrefs().getBoolean("lite",false)&&!lowRam;
                duration.setEnabled(enabled);
                duration.setFocusable(enabled);
                duration.setClickable(enabled);
                duration.setAlpha(enabled?1f:.42f);
                if(!enabled)cancelWarm();
            };
            preferenceSwitch(panel,"赛事静音预览","silentPreview",update);
            panel.addView(duration);
            preferenceSwitch(panel,"低性能模式 · 减少动画和预加载","lite",update);
            update.run();
        }else preferenceSwitch(panel,"低性能模式 · 减少动画和预加载","lite");
        preferenceSwitch(panel,"启动时播放上次电视频道","resumeStation");
        preferenceSwitch(panel,"分类内常看频道优先","frequent");
        SettingsRows.Toggle sameMatch=new SettingsRows.Toggle(this,"线路失效时切换同场主播",guidePrefs().getBoolean("sameMatch",true));
        sameMatch.setOnCheckedChangeListener((v,on)->guidePrefs().edit().putBoolean("sameMatch",on).apply());
        SettingsRows.toggle(panel,sameMatch);
        preferenceSwitch(panel,"同场常看主播优先","voiceRank");
        preferenceSwitch(panel,"体育低延迟 · 下次进房生效","lowLatency");
        preferenceSwitch(panel,"卡顿时预检备用线路","warmBackup");
        preferenceSwitch(panel,"多画质直播自动降档与恢复","adaptive");
        preferenceSwitch(panel,"收藏开播提示","anchorAlerts");
        preferenceSwitch(panel,"直播结束查找回放","replays");
        SettingsRows.section(panel,"设备与数据");
        SettingsRows.action(panel,"手机遥控",companion==null?"未连接":"已连接",()->{
            menu.dismiss();pairDevice(false);
        });
        if(companion!=null)SettingsRows.action(panel,"断开手机连接","",()->{
            menu.dismiss();disconnect();options();
        });
        SettingsRows.action(panel,"扫码备份与恢复","",()->{menu.dismiss();pairDevice(true);});
        SettingsRows.section(panel,"关于映栖台");
        SettingsRows.action(panel,"直播来源诊断","",()->{menu.dismiss();diagnostics();});
        SettingsRows.action(panel,"检查更新","版本 "+updates.version(),()->{
            menu.dismiss();handler.postDelayed(()->updates.check(true),200);
        });
        menu.show();
        panel.getChildAt(1).requestFocus();
    }

    private String snapshot() throws Exception {
        ProfileBackup p=new ProfileBackup();
        for(String key:saved) p.links.put(key,customNames.containsKey(key)?customNames.get(key):"");
        p.teams.addAll(teams);
        p.history.putAll(recent.items);
        p.words=getPreferences(MODE_PRIVATE).getString("chatWords","");
        p.safe=getPreferences(MODE_PRIVATE).getBoolean("chatSafe",true);
        p.theme=guidePrefs().getInt("theme",DEFAULT_THEME);
        p.reminders=guidePrefs().getBoolean("enabled",false);
        p.danmaku=danmakuEnabled; p.color=danmakuColor; p.area=danmakuArea;
        for(String key:ProfileBackup.CHAT)p.levels.put(key,getPreferences(MODE_PRIVATE).getInt(key,key.equals("chatAlpha")?2:1));
        p.levels.put("previewTime",previewIndex());
        p.levels.put("refreshMinutes",guidePrefs().getInt("refreshMinutes",5));
        for(String key:ProfileBackup.SWITCHES)p.switches.put(key,guidePrefs().getBoolean(key,defaultSwitch(key)));
        return p.json();
    }

    private final Map<String,SportsCatalog.Event> phoneGames=new LinkedHashMap<>();
    private void publishGames(){
        if(companion==null)return;
        Map<String,String> ids=new LinkedHashMap<>();
        for(Map.Entry<String,SportsCatalog.Event> e:phoneGames.entrySet())
            ids.put(e.getValue().source+"/"+e.getValue().id,e.getKey());
        phoneGames.clear();
        JSONArray rows=new JSONArray();
        for(String name:SportsCatalog.SOURCES){
            List<SportsCatalog.Event> feed=directory.get(name);
            if(feed==null)continue;
            for(SportsCatalog.Event event:feed){
                String id=ids.get(event.source+"/"+event.id);
                if(id==null)id=java.util.UUID.randomUUID().toString();
                phoneGames.put(id,event);
                Map<String,String> row=new LinkedHashMap<>();
                row.put("id",id);
                row.put("title",event.title+" · "+event.detail+" · "+name);
                rows.put(new JSONObject(row));
            }
        }
        companion.listings(rows.toString());
    }

    private void pairDevice(boolean backup) {
        disconnect();
        try {
            String ip=localIp();
            Companion session=new Companion(this,ip,backup?snapshot():null,
                    (client,cmd,arg)->handler.postDelayed(()->handlePhone(client,cmd,arg),
                            cmd.equals("stop") || cmd.equals("restore") ? 450 : 0));
            companion=session;
            if(!backup)publishGames();
            session.start(5000,true);
            PairingCode code=new PairingCode(this,220);
            code.setCode(session.address(ip));
            pairingPrompt=new YingqiDialog.Builder(this).setTitle(backup?"扫码备份与恢复":"手机遥控")
                    .setMessage(backup?"仅在可信网络扫码。备份含收藏链接、直播历史和偏好，5 分钟内有效。":"同一局域网扫码，按手机上的按钮后自动关闭此窗口。30 分钟后断开。")
                    .setView(code).setNegativeButton("关闭",null).create();
            pairingPrompt.setOnDismissListener(d->{ if(pairingPrompt==d) { pairingPrompt=null; disconnect(); } });
            pairingPrompt.show();
            handler.postDelayed(expireCompanion,backup?300000:1800000);
        } catch(Exception e) {
            disconnect();
            UiFeedback.show(this,"无法启动连接，请检查局域网或备份大小",4200);
        }
    }

    private void handlePhone(Companion client,String cmd,String arg) {
        if(!foreground || client!=companion || isDestroyed()) return;
        if(cmd.equals("restore")) {
            if(pairingPrompt==null) return;
            try {
                ProfileBackup p=ProfileBackup.parse(arg);
                for(String key:p.links.keySet()) if(!isCatalogFavorite(key) && !LiveSource.valid(key)) throw new IllegalArgumentException();
                for(String key:p.history.keySet()) if(!key.startsWith("tv:") && !key.startsWith("tv-import:") && !isCatalogFavorite(key) && !LiveSource.valid(key)) throw new IllegalArgumentException();
                disconnect();
                new YingqiDialog.Builder(this).setTitle("确认恢复？")
                        .setMessage("合并 "+p.links.size()+" 个收藏、"+p.teams.size()+" 支球队、"+p.history.size()+" 条直播记录，并应用主题、弹幕和提醒设置。")
                        .setNegativeButton("取消",null).setPositiveButton("恢复",(d,w)->restoreProfile(p)).show();
            } catch(Exception e) { UiFeedback.show(this,"备份文件无效",2600); }
            return;
        }
        if(pairingPrompt!=null) {
            YingqiDialog prompt=pairingPrompt;
            pairingPrompt=null;
            prompt.dismiss();
        }
        if(cmd.equals("stop")) { disconnect(); return; }
        if(!hasWindowFocus() && televisionStationDialog==null && lineDialog==null) {
            handler.postDelayed(()->{ if(hasWindowFocus()) handlePhone(client,cmd,arg); },200);
            return;
        }
        int key=RemoteKeys.code(cmd);
        if(key>0) {
            for(int action:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP}) {
                KeyEvent event=new KeyEvent(action,key);
                if(televisionStationDialog!=null) televisionStationDialog.dispatchKeyEvent(event);
                else if(lineDialog!=null) lineDialog.dispatchKeyEvent(event);
                else if(key==KeyEvent.KEYCODE_BACK) { if(watching && action==KeyEvent.ACTION_UP) showHome(); }
                else dispatchKeyEvent(event);
            }
            return;
        }
        if(televisionStationDialog!=null || lineDialog!=null) return;
        if(cmd.equals("playMatch")){
            SportsCatalog.Event match=phoneGames.get(arg);
            if(match==null)UiFeedback.show(this,"比赛已下线，请重新选择",2600);
            else {if(watching)showHome();openEvent(match);}
            return;
        }
        if(cmd.equals("search") || cmd.equals("channels")) {
            onlyFollowed=false;
            if(watching) showHome();
            showTelevision=cmd.equals("channels"); showSaved=false;
            sport="全部"; competition=Competition.ALL; source=SportsCatalog.ALL;
            televisionFilter="全部"; query=arg.trim();
            resetListing();
            list.post(()->list.requestFocus(View.FOCUS_DOWN));
        } else if(watching && player!=null) {
            if(cmd.equals("toggle")) player.setPlayWhenReady(!player.getPlayWhenReady());
            if(cmd.equals("menu")) showPlaybackMenu();
            if(cmd.endsWith("Line") && streams.size()>1)
                startLine((line+(cmd.equals("nextLine")?1:-1)+streams.size())%streams.size(),false);
            if((cmd.equals("next") || cmd.equals("previous")) && televisionStationIndex>=0) {
                List<Integer> indices=televisionIndexes(playbackTelevisionGroup);
                if(!indices.isEmpty()) openTelevisionStation(indices.get((indices.indexOf(televisionStationIndex)
                        +(cmd.equals("next")?1:-1)+indices.size())%indices.size()));
            }
        }
    }

    private void restoreProfile(ProfileBackup p) {
        saved.addAll(p.links.keySet());
        for(Map.Entry<String,String> entry:p.links.entrySet())
            if(!entry.getValue().isEmpty()) customNames.put(entry.getKey(),entry.getValue());
        normalizeFavorites();writeSaved();
        teams.addAll(p.teams);
        List<String> records=new ArrayList<>(p.history.keySet());
        Collections.reverse(records);
        for(String id:records)guidePrefs().edit().putString("recent",recent.visit(id,p.history.get(id))).apply();
        SharedPreferences.Editor prefs=guidePrefs().edit(),chat=getPreferences(MODE_PRIVATE).edit();
        for(String key:p.switches.keySet())prefs.putBoolean(key,p.switches.get(key));
        for(String key:p.levels.keySet())(key.startsWith("chat")?chat:prefs).putInt(key,p.levels.get(key));
        prefs.putStringSet("teams",new LinkedHashSet<>(teams)).putInt("theme",p.theme)
                .putBoolean("enabled",p.reminders).apply();
        if(p.words!=null)chat.putString("chatWords",p.words).putBoolean("chatSafe",p.safe);
        chat.putBoolean("danmakuEnabled",p.danmaku)
                .putInt("danmakuColor",p.color).putInt("danmakuArea",p.area).apply();
        TvDesign.apply(p.theme);
        danmakuEnabled=p.danmaku; danmakuColor=p.color; danmakuArea=p.area;
        syncReminders();
        showHome();
        UiFeedback.show(this,"已恢复收藏和偏好",2600);
    }

    private void showMobileLink() {
        LinearLayout form = column();
        form.setPadding(dp(22),0,dp(22),0);
        EditText link = new EditText(this);
        link.setSingleLine(true);
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        link.setHint("HTTPS 直播链接");
        form.addView(link);
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("收藏名称（可选）");
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        form.addView(name);
        YingqiDialog dialog = new YingqiDialog.Builder(this).setTitle(R.string.add_live_link)
                .setView(form).setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(YingqiDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String url = link.getText().toString().trim();
            if (!LiveSource.valid(url)) {
                link.setError("请输入受支持的 HTTPS 直播间或视频直链");
                return;
            }
            dialog.dismiss();
            save(url,name.getText().toString().trim());
            showTelevision = false;
            showSaved = true;
            resetListing();
        }));
        dialog.show();
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (mobile && page!=null && !watching) showHome();
    }

    private void showPairing() {
        disconnect();
        stopPairing();
        try {
            String ip = localIp();
            phone = new PhoneLink(ip, getString(R.string.app_name), (url,name) -> handler.post(() -> {
                if (!isDestroyed()) save(url,name);
            }));
            phone.start(5000, true);
            String address = phone.address(ip);
            android.util.Log.i("YingqiTV", "Pairing started at " + ip + ":" + phone.getListeningPort());
            LinearLayout contents = column();
            contents.setGravity(Gravity.CENTER_HORIZONTAL);
            contents.setPadding(dp(18), dp(8), dp(18), dp(8));
            PairingCode image = new PairingCode(this,165);
            image.setContentDescription("用手机扫码打开链接填写页");
            image.setCode(address);
            contents.addView(image, new LinearLayout.LayoutParams(dp(165), dp(165)));
            TextView description = text("手机和电视连同一个 Wi‑Fi，用相机扫码。\n有效期 5 分钟。", 15, TEXT);
            description.setGravity(Gravity.CENTER);
            contents.addView(description);
            TextView manual = text(address, 11, MUTED);
            manual.setGravity(Gravity.CENTER);
            contents.addView(manual);
            YingqiDialog dialog = new YingqiDialog.Builder(this).setTitle("用手机添加直播链接")
                    .setView(contents).setPositiveButton("关闭", null).create();
            addCode=dialog;
            Runnable expire=dialog::dismiss;
            dialog.setOnDismissListener(ignored -> {
                handler.removeCallbacks(expire);
                if(addCode==dialog)stopPairing();
            });
            dialog.show();
            handler.postDelayed(expire,300_000);
        } catch (Exception ex) {
            stopPairing();
            notice.setText("没找到电视的局域网地址。请连接 Wi‑Fi 或网线后重试。");
        }
    }

    private void normalizeFavorites(){
        LinkedHashSet<String> keys=new LinkedHashSet<>();
        for(String old:saved){
            String key=HaixingPortal.canonical(old);
            keys.add(key);
            if(old.equals(key))continue;
            for(Map<String,String> names:java.util.Arrays.asList(customNames,automaticNames)){
                String name=names.remove(old);
                if(name!=null&&!names.containsKey(key))names.put(key,name);
            }
        }
        if(!keys.equals(saved)){saved.clear();saved.addAll(keys);writeSaved();}
    }

    private void save(String raw, String name) {
        String url=HaixingPortal.canonical(raw);
        boolean added = saved.add(url);
        boolean renamed = !name.isEmpty() && !name.equals(customNames.put(url,name));
        if (added || renamed) writeSaved();
        lookupFavoriteName(url);
        if (!watching) {
            View focused = getCurrentFocus();
            populate();
            if (focused != null && focused.isAttachedToWindow()) focused.requestFocus();
            notice.setText(added ? "已添加直播链接。" : renamed ? "已更新收藏名称。" : "此链接已收藏。");
        }
    }

    private void writeSaved() {
        FavoriteStore.save(getPreferences(MODE_PRIVATE),saved,customNames,automaticNames);
    }

    static String localIp() throws Exception {
        List<NetworkInterface> networks = Collections.list(NetworkInterface.getNetworkInterfaces());
        for (boolean preferred : new boolean[]{true, false}) {
            for (NetworkInterface network : networks) {
                String name = network.getName();
                if (preferred != (name.startsWith("wlan") || name.startsWith("eth"))) continue;
                if (!network.isUp() || network.isLoopback()) continue;
                for (java.net.InetAddress address : Collections.list(network.getInetAddresses())) {
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) return address.getHostAddress();
                }
            }
        }
        throw new IllegalStateException("No LAN address");
    }

    static Bitmap qr(String value) throws Exception {
        com.google.zxing.common.BitMatrix matrix = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 0, 0);
        int size=matrix.getWidth();
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) pixels[y * size + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }

    @Override public void onBackPressed() {
        if(dial.pending()){cancelDial();return;}
        if (watching) showHome();
        else super.onBackPressed();
    }

    @Override protected void onStop() {
        cancelDial();
        super.onStop();
        cancelRoomCheck();
        disconnect();
        stopPairing();
        if(warmingLine!=null){warmingLine.cancel(true);warmingLine=null;}
        testedBackup=-1;
        if(roomDanmaku!=null)roomDanmaku.disable();
        if(player!=null){resumeLive=resumeLive||player.getPlayWhenReady();player.pause();}
    }

    @Override protected void onDestroy() {
        if(updates!=null)updates.close();
        stopPairing();
        if (televisionStationDialog != null) televisionStationDialog.dismiss();
        cancelRoomLoad();
        closeLineChooser();
        releasePlayer();
        handler.removeCallbacksAndMessages(null);
        io.shutdownNow();
        catalogWork.shutdownNow();
        favoriteWork.shutdownNow();
        chatWork.shutdownNow();
        qualityWork.shutdownNow();
        neighborPool.shutdownNow();mirrorWork.shutdownNow();
        posters.close();
        super.onDestroy();
    }

    @Override public void onTrimMemory(int level){
        super.onTrimMemory(level);
        if(level>=TRIM_MEMORY_UI_HIDDEN||level==TRIM_MEMORY_RUNNING_CRITICAL){
            if(posters!=null)posters.trim();
            stopPreview();
        }
    }
    private void releasePlayer() {
        handler.removeCallbacks(checkpoint);
        cancelStage();
        if(pictureCheck!=null)handler.removeCallbacks(pictureCheck);
        pictureCheck=null;
        liveWatch.stop();resumeLive=false;
        if(monitor!=null){monitor.close();monitor=null;}
        if(warmingLine!=null){warmingLine.cancel(true);warmingLine=null;}
        testedBackup=-1;
        if(neighborWork!=null)neighborWork.cancel(true);
        cancelGuide();
        if(info!=null) { info.close(); info=null; }
        waitingForRoutes = null;
        handler.removeCallbacks(routeTimeout);
        handler.removeCallbacks(hidePlaybackMenu);
        cancelPlaybackStallCheck();
        if (roomLoading != null) {
            showRoomLoading(false);
            roomLoading.setTransfer(null);
        }
        if (roomDanmaku != null) {
            roomDanmaku.disable();
            roomDanmaku = null;
        }
        if (player != null) {
            if (playerView != null) playerView.setPlayer(null);
            player.release();
            player = null;
        }
    }

    private YingqiDialog addCode;
    private void stopPairing() {
        YingqiDialog old=addCode;
        addCode=null;
        if(old!=null && old.isShowing())old.dismiss();
        if (phone != null) {
            phone.stop();
            phone = null;
        }
    }

    private Button button(String label, Runnable click) {
        Button button = styledButton(label);
        button.setOnClickListener(view -> click.run());
        return button;
    }

    private Button styledButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        TvDesign.styleAction(button);
        button.setMinWidth(dp(55));
        button.setMinimumWidth(dp(55));
        button.setMinHeight(dp(42));
        button.setMinimumHeight(dp(42));
        button.setPadding(dp(TvDesign.ACTION_INSET), dp(7), dp(TvDesign.ACTION_INSET), dp(7));
        TvDesign.pill(button,false);
        return button;
    }

    private StateListDrawable controlBackground() {
        return selectable(this,12);
    }

    private TextView text(String label, int size, int color) {
        return TvDesign.text(this,label,size,color);
    }

    private LinearLayout column() {
        LinearLayout layout = row();
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() { return new LinearLayout(this); }
    private int dp(int value) { return TvDesign.dp(this,value); }
}
