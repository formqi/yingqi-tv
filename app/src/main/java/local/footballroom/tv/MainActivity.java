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

    @Override public void onCreate(Bundle state) {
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
        routes = new RouteMemory(guidePrefs().getString("routes","[]"),System.currentTimeMillis());
        probes=new RouteProbes(qualityWork,routes);
        updates=new AppUpdates(this,io,mobile);
        TvDesign.apply(guidePrefs().getInt("theme",DEFAULT_THEME));
        handler.postDelayed(()->{ if(foreground && !watching) updates.check(false); },5000);
        recent = new MatchGuide.Recent(guidePrefs().getString("recent","[]"));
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
                if(!fromMatch&&foreground&&!watching&&!showSaved&&!showTelevision&&guidePrefs().getBoolean("resumeStation",false)){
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
        handler.post(themeTick);
        handler.post(()->{if(!isDestroyed()&&foreground)refreshShelf();});
        if(roomDanmaku!=null && danmakuEnabled)roomDanmaku.enable();
        if(resumeLive && player!=null){resumeLive=false;player.play();}
        if(watching&&scoreCard!=null)handler.postDelayed(updateScore,scoreInterval());
        if (dirtyFeeds && page!=null) renderIfLive();
        checkRefresh();
        syncReminders();
    }

    @Override protected void onPause() {
        foreground = false;
        handler.removeCallbacks(themeTick);
        handler.removeCallbacks(refreshTick);
        handler.removeCallbacks(renderCatalog);
        handler.removeCallbacks(updateScore);
        cancelWarm();
        syncReminders();
        super.onPause();
    }

    private boolean followed(List<SportsCatalog.Event> group) {
        for (SportsCatalog.Event item : group) if (MatchGuide.follows(teams,item.title)) return true;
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
        if (teams.isEmpty()) onlyFollowed=false;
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
        cancelRoomCheck();returnRoom="";
        cancelDial();
        TvDesign.apply(guidePrefs().getInt("theme",DEFAULT_THEME));
        homeLight=TvDesign.light;
        handler.removeCallbacks(updateScore);
        scoreEvent=null;scoreCard=null;
        watching = false;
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
        page.addView(televisionFilters, new LinearLayout.LayoutParams(-1, dp(43)));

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
            if (teams.isEmpty()) { editTeams(); return; }
            onlyFollowed=!onlyFollowed;
            resetListing();
        });
        sportsFilters.addView(followedButton,chipSpace(dp(39)));
        sportsFilters.addView(button("我的主队",this::myTeams),chipSpace(dp(39)));
        sportsFilters.addView(button("七天赛程",()->schedule(sport.equals("电竞")?"全部":sport,onlyFollowed)),chipSpace(dp(39)));
        sportsRow=horizontalScroller(sportsFilters);
        page.addView(sportsRow,new LinearLayout.LayoutParams(-1,dp(44)));
        cardScroll = new ScrollView(this);
        cardScroll.setFillViewport(true);
        list = column();cardShape="";
        list.setPadding(0,dp(7),0,dp(13));
        cardScroll.addView(list);
        page.addView(cardScroll,new LinearLayout.LayoutParams(-1,0,1));
        populate();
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
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-2,height);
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
    private String cardShape="",shelfStamp="";
    private int tracked;
    private final List<org.json.JSONObject> resumeTitles=new ArrayList<>();
    private void refreshShelf(){
        SharedPreferences prefs=getSharedPreferences("cinema",MODE_PRIVATE);
        String savedJson=prefs.getString("saved","[]"),history=prefs.getString("history","[]");
        String stamp=savedJson.hashCode()+"/"+history.hashCode();
        if(stamp.equals(shelfStamp))return;
        shelfStamp=stamp;
        List<VodCatalog.Source> sites=ReplayGuide.enabled(prefs);
        tracked=new VodShelf(savedJson).updateCount(sites);
        resumeTitles.clear();
        for(org.json.JSONObject film:new VodShelf(history).entries.values()){
            if(film.optLong("ms")<=0)continue;
            for(VodCatalog.Source site:sites)if(site.url.equals(film.optString("site"))){
                resumeTitles.add(0,film);break;
            }
        }
        if(page!=null&&!watching&&!showTelevision&&!showSaved)populate();
    }
    private void continueRow(){
        LinearLayout track=row();
        if(tracked>0)track.addView(button("追剧更新 · "+tracked,()->startActivity(
            new android.content.Intent(this,VodActivity.class).putExtra("updates",true))),chipSpace(dp(38)));
        for(org.json.JSONObject film:resumeTitles){
            if(track.getChildCount()>=3)break;
            Button b=button(film.optString("vod_name")+"  "+film.optString("label"),()->startActivity(
                new android.content.Intent(this,VodActivity.class).putExtra("replay",film.toString())));
            b.setMaxWidth(dp(200));b.setTag("film:"+film.optString("key"));track.addView(b,chipSpace(dp(38)));
        }
        for(String key:recent.items.keySet()){
            boolean tv=key.startsWith("tv:")||key.startsWith("tv-import:");
            if(!tv&&!isCatalogFavorite(key)&&!LiveSource.valid(key))continue;
            Button b=button(recent.items.get(key),()->{if(tv)reopenStation(key);else openRoom(key,recent.items.get(key));});
            b.setMaxWidth(dp(210));b.setTag("continue:"+key);track.addView(b,chipSpace(dp(38)));
            if(track.getChildCount()>=8)break;
        }
        if(track.getChildCount()==0)return;
        track.addView(text("  继续观看    ",14,MUTED),0);
        track.setGravity(Gravity.CENTER_VERTICAL);
        list.addView(horizontalScroller(track),new LinearLayout.LayoutParams(-1,dp(48)));
    }
    private void clearCards(){
        cancelWarm();
        list.removeAllViews();
        cardGroups.clear();activeCards.clear();cardShape="";
    }
    private boolean patchCards(List<List<SportsCatalog.Event>> groups){
        if(activeCards.size()!=Math.min(groups.size(),visibleCards))return false;
        for(int i=0;i<activeCards.size();i++){
            List<SportsCatalog.Event> old=cardGroups.get(i),fresh=groups.get(i);
            if(old.size()!=fresh.size())return false;
            for(int j=0;j<old.size();j++){
                SportsCatalog.Event a=old.get(j),b=fresh.get(j);
                if(!a.id.equals(b.id)||!a.source.equals(b.source)||!a.title.equals(b.title)
                    ||!a.detail.equals(b.detail)||!a.favoriteUrl.equals(b.favoriteUrl)
                    ||!a.homeBadge.equals(b.homeBadge)||!a.awayBadge.equals(b.awayBadge)
                    ||!a.leagueBadge.equals(b.leagueBadge)||!a.phase.equals(b.phase)||a.kickoff!=b.kickoff
                    ||a.homeScore.isEmpty()!=b.homeScore.isEmpty()||a.awayScore.isEmpty()!=b.awayScore.isEmpty())return false;
            }
        }
        for(int i=0;i<activeCards.size();i++){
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
        followedButton.setVisibility(teams.isEmpty()?View.GONE:View.VISIBLE);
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
                else if (directory.containsKey(provider)) connected++;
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
            int priorityCount=ordered.size();
            ordered.addAll(rest);
            if(priorityCount>0&&!onlyFollowed)followedButton.setText("★ 只看关注 · "+priorityCount);
            String shape=columns+"|"+visibleCards+"|"+ordered.size()+"|"+sport+"|"+competition+"|"+source+"|"+query+"|"+onlyFollowed+"|"+teams+"|"+recent.items+"|"+shelfStamp;
            if(!ordered.isEmpty()&&shape.equals(cardShape)&&patchCards(ordered))return;
            clearCards();
            cardShape=shape;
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
        cardGroups.add(group);
        MatchCard card = new MatchCard(this,group,posters,followed(group));
        activeCards.add(card);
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
        line.addView(card,position);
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
        if(event!=warmed||!previewAllowed(card)||previewPlayer!=null)return;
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

    private void rate(LiveSource.Stream stream,int change) {
        if(televisionPlayback&&change<0)probes.failed(stream);
        guidePrefs().edit().putString("routes",routes.record(stream,change,System.currentTimeMillis())).apply();
    }

    private List<Integer> preferred(List<LiveSource.Stream> options,Map<LiveSource.Stream,LineQuality> known) {
        return routes.order(options,known,System.currentTimeMillis());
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

    private static boolean isCatalogFavorite(String key) {
        if (!key.startsWith("event:")) return false;
        String[] parts = key.split(":", 3);
        return parts.length == 3 && !parts[2].isEmpty()
                && java.util.Arrays.asList(SportsCatalog.SOURCES).contains(parts[1]);
    }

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
                    : feedErrors.containsKey(provider) ? " · 暂不可用" : directory.containsKey(provider)
                    ? " · "+directory.get(provider).size()+" 条 · "+feedMs.get(provider)+" ms" : ""));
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
                    result = SportsCatalog.load(provider,fixtures);
                } catch (Exception | LinkageError ex) {
                    error = ex.getClass().getSimpleName();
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
                        if (SportsCatalog.DAMI.equals(provider) || SportsCatalog.LIVE178.equals(provider) || SportsCatalog.COFFEE.equals(provider)) {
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
            neighborWork=qualityWork.submit(()->{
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
                    entry.setLayoutParams(new AbsListView.LayoutParams(-1, dp(mobile ? 45 : 48)));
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

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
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
        openPlayback(title,roomLookup(url),false,url);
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

    private void openPlayback(String title, SportsCatalog.Playback playback, boolean preferNetworkSpeed,
                              String favoriteKey) {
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
        activeRoom=televisionPlayback?"":favoriteKey;
        carrierRetried=false;
        tunnelFailed=false;
        catchupMode=preferNetworkSpeed&&"replay".equals(favoriteKey);
        historyTitle = catchupMode?stationName(televisionStationIndex):title;
        historyKey = preferNetworkSpeed && televisionStationIndex >= 0 ? televisionStationTag(televisionStationIndex) : favoriteKey;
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
        controls.addView(button("换线路", this::showLineChooser),chipSpace(dp(40)));
        playbackButton = button("暂停", () -> {
            if (player == null) return;
            if (player.getPlayWhenReady()) player.pause();
            else player.play();
        });
        playbackButton.setVisibility(View.GONE);
        controls.addView(playbackButton,chipSpace(dp(40)));
        controls.addView(button("弹幕", this::showDanmakuSettings),chipSpace(dp(40)));
        controls.addView(button("信息",()->{
            if(player!=null && activeTransfer!=null) info=new PlaybackInfo(this,player,activeTransfer,monitor);
        }),chipSpace(dp(40)));
        if (!televisionPlayback&&!favoriteKey.isEmpty()) controls.addView(favoriteButton(favoriteKey, title),chipSpace(dp(40)));
        int[] icons={R.drawable.ctrl_back,R.drawable.nav_refresh,R.drawable.ctrl_source,R.drawable.ctrl_pause,
                R.drawable.ctrl_chat,R.drawable.ctrl_info,R.drawable.ctrl_star};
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
        roomLoad = io.submit(() -> {
            try {
                List<LiveSource.Stream> result = playback.load();
                if (result.isEmpty()) throw new java.io.IOException("当前房间没有公开可播放的直播。");
                if(preferNetworkSpeed&&!probes.prepared(result))probes.orderTelevisionLines(result);
                Map<LiveSource.Stream,LineQuality> known=probes.known(result);
                boolean fast=known.values().stream().anyMatch(q->q.height>=1080);
                Map<LiveSource.Stream, LineQuality> measured = preferNetworkSpeed
                        ? Collections.emptyMap() : fast?known:probes.probeInitialQualities(result);
                handler.post(() -> {
                    if (isDestroyed() || request != roomRequest) return;
                    streams = result;
                    lineQuality.putAll(measured);
                    startLine(preferNetworkSpeed ? 0 : preferred(streams, lineQuality).get(0), true);
                    if(fast&&!preferNetworkSpeed&&known.size()<result.size()){
                        roomLoad=io.submit(()->{
                            Map<LiveSource.Stream,LineQuality> more=probes.probeInitialQualities(result);
                            handler.post(()->{if(request==roomRequest&&watching)lineQuality.putAll(more);});
                            return null;
                        });
                    }
                });
            } catch (InterruptedException canceled) {
                Thread.currentThread().interrupt();
            } catch (Exception | LinkageError ex) {
                String message = ex.getMessage();
                boolean offline = message != null && (message.startsWith("主播") || message.startsWith("当前房间") || message.startsWith("开播了"));
                if (!offline) android.util.Log.w("YingqiTV", "Could not load the room", ex);
                handler.post(() -> {
                    if (!isDestroyed() && request == roomRequest) {
                        if(undoSwitch())return;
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
            String quality = offered == null ? "分辨率待识别" : offered.display();
            if (selected != null) quality = selected.display() + (offered != null && offered.adaptive
                    ? " · " + offered.display() : "");
            String sourceLabel = LineQuality.tier(stream.label);
            lineAdapter.add((i + 1) + ". " + sourceLabel + " · " + LineQuality.protocol(stream)
                    + " · " + quality + (supportsDanmaku(stream) ? " · 弹幕" : ""));
        }
        lineAdapter.notifyDataSetChanged();
    }

    private static boolean supportsDanmaku(LiveSource.Stream stream) {
        return androidx.media3.common.MimeTypes.APPLICATION_M3U8.equals(stream.mimeType)
                && (LiveSource.isDirectoryRoom(stream.referer) || KqtDanmaku.supports(stream.referer));
    }

    private void startLine(int index, boolean autoFallback) {
        releasePlayer();
        line = index;
        applyFit();
        attemptedLines.add(index);
        LiveSource.Stream stream = streams.get(index);
        notice.setVisibility(View.GONE);
        playbackButton.setVisibility(View.GONE);
        RoomLoadingView.LineTransfer transfer = new RoomLoadingView.LineTransfer();
        activeTransfer=transfer;
        roomLoading.setTransfer(transfer);
        showRoomLoading(true);
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(LiveSource.DESKTOP_AGENT)
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(8000)
                .setTransferListener(transfer);
        if (stream.referer != null) {
            http.setDefaultRequestProperties(Collections.singletonMap("Referer", stream.referer));
        }
        HlsSegmentClock segments = null;
        if (LiveSource.isDirectoryRoom(stream.referer)
                && androidx.media3.common.MimeTypes.APPLICATION_M3U8.equals(stream.mimeType)) {
            segments = new HlsSegmentClock();
        }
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
        ExoPlayer.Builder playerBuilder = new ExoPlayer.Builder(this,new PlaybackEngine(this,offsetMs))
                .setTrackSelector(selector)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(playbackData));
        MediaItem.Builder media = new MediaItem.Builder().setUri(stream.url).setMimeType(stream.mimeType);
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
        if(!carrierChannel){
            boolean lite=guidePrefs().getBoolean("lite",false);
            int[] thresholds=PlaybackEngine.buffer(lite,routes.reliability(stream,System.currentTimeMillis())<0,
                    !televisionPlayback&&guidePrefs().getBoolean("lowLatency",false));
            playerBuilder.setLoadControl(new PlaybackEngine.Elastic(thresholds,lite));
        }
        if(!carrierChannel && !televisionPlayback && stream.url.contains(".m3u8"))
            media.setLiveConfiguration(new MediaItem.LiveConfiguration.Builder()
                    .setTargetOffsetMs(guidePrefs().getBoolean("lowLatency",false)?2300:4000).setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1.04f).build());
        final long startedAt=SystemClock.elapsedRealtime();
        ExoPlayer session = playerBuilder.build();
        player = session;
        applyFrameStrategy(session);
        monitor=new LiveMonitor(session,guidePrefs().getBoolean("adaptive",true));
        monitor.segments=segments;
        playerView.setPlayer(session);
        connectDanmaku(stream, session, segments);
        session.addListener(new Player.Listener() {
            private boolean ready;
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
                    if(!activeRoom.isEmpty()&&!activeRoom.equals(lastGoodRoom)){
                        if(!lastGoodRoom.isEmpty())alternateRoom=lastGoodRoom;
                        else for(String k:recent.items.keySet()){
                            if(!activeRoom.equals(k)&&(isCatalogFavorite(k)||LiveSource.valid(k))){alternateRoom=k;break;}
                        }
                        lastGoodRoom=activeRoom;
                    }
                    if(televisionPlayback&&!catchupMode)stationStarted(session);
                    long elapsed=SystemClock.elapsedRealtime()-startedAt;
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
                    if(ready&&!catchupMode&&!carrierChannel&&lastRebuffer>0&&session.getPlayWhenReady()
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
                    if (candidate < 0 && autoFallback && recoverStation(session)) return;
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
                if(undoSwitch())return;
                showRoomLoading(false);
                playbackButton.setVisibility(View.GONE);
                showPlaybackStatus(autoFallback ? "所有线路连接失败，可以重新检查直播状态。" : "当前线路连接失败，可以从列表选择其他线路。");
                showPlaybackMenu();
            }
        });
        player.setMediaItem(media.build());
        player.prepare();
        final boolean[] recovered={false};
        liveWatch.start(session,()->{
            if(session!=player||!foreground||retryStandard(session,index,autoFallback,tunnel))return;
            rate(stream,-2);
            int next=autoFallback?nextPlaybackLine():-1;
            if(next>=0)startLine(next,true);
            else if(!recovered[0]){
                recovered[0]=true;session.seekToDefaultPosition();session.prepare();
            }else{
                liveWatch.stop();session.pause();
                showRoomLoading(false);
                showPlaybackStatus("画面未恢复，请换线路或重新检查。");
                showPlaybackMenu();
            }
        });
        if(foreground)player.play();else resumeLive=true;
    }

    private String activeRoom="",lastGoodRoom="",alternateRoom="";
    private boolean tunnelFailed,carrierRetried;
    private String commentator(SportsCatalog.Event e){
        return SportsCatalog.HAIXING.equals(e.source)?e.detail.trim():"";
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

    private void quickPlay(){
        LinearLayout panel=column();
        YingqiDialog menu=new YingqiDialog.Builder(this).setTitle(televisionPlayback?"节目单":"直播快捷操作")
                .setView(panel).setNegativeButton("关闭",null).create();
        SettingsRows.action(panel,"回到直播","",()->{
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
                if(!activeRoom.isEmpty()&&activeRoom.equals(event.favoriteUrl)&&!commentator(event).isEmpty())voice=commentator(event);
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
            return false;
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
        if (televisionStationIndex >= internationalStart) {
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
                    streams.add(new LiveSource.Stream("新线路", address,
                            androidx.media3.common.MimeTypes.APPLICATION_M3U8, null));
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
        if(watching&&!televisionPlayback&&getCurrentFocus()==playbackStage&&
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
                && player != null && player.getPlaybackState() == Player.STATE_READY
                && player.getPlayerError() == null && hasWindowFocus();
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
        if (!androidx.media3.common.MimeTypes.APPLICATION_M3U8.equals(stream.mimeType)) return;
        RoomDanmaku.Source source;
        if (segments != null) {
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
        SettingsRows.Toggle toggle=new SettingsRows.Toggle(this,label,guidePrefs().getBoolean(key,defaultSwitch(key)));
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
        SettingsRows.action(panel,"导出诊断","仅含版本、来源和耗时",()->{
            String report="映栖台 "+updates.version()+" · Android "+android.os.Build.VERSION.SDK_INT+"\n"+data.getText();
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("映栖台诊断",report));
            UiFeedback.show(this,"已复制诊断报告",2200);
        });
        panel.addView(data);
        Runnable repaint=new Runnable(){
            public void run(){
                if(!sheet.isShowing()||isDestroyed())return;
                StringBuilder lines=new StringBuilder();
                for(String name:SportsCatalog.SOURCES){
                    lines.append(name).append("    ");
                    if(loading.contains(name))lines.append("检测中");
                    else{
                        if(feedErrors.containsKey(name))lines.append("请求失败 · ").append(feedErrors.get(name));
                        else if(directory.containsKey(name))lines.append(directory.get(name).size()).append(" 条赛事");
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
        writeSaved();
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
        if (mobile && !watching) showHome();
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

    private void save(String url, String name) {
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
