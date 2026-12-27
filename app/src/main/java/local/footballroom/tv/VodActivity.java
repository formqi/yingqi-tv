package local.footballroom.tv;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;
import static local.footballroom.tv.TvDesign.*;
import static local.footballroom.tv.VodCatalog.*;

public final class VodActivity extends Activity {
    private final ExecutorService pool=Executors.newFixedThreadPool(4);
    private final List<Source> sources=new ArrayList<>();
    private final List<Source> custom=new ArrayList<>();
    private final Set<String> extraSites=new HashSet<>();
    private final Set<String> disabled=new HashSet<>();
    private SharedPreferences prefs;
    private LinearLayout page;
    private TextView status;
    private volatile int epoch;
    private int pending, failed;
    private ExoPlayer player;
    private PlayerView screen;
    private Film current;
    private Line line;
    private VodInput inputServer;
    private YingqiDialog inputCode;

    @Override protected void onSaveInstanceState(Bundle state){
        if(player!=null&&current!=null){
            checkpoint();
            state.putString("film18",current.key());
            state.putBoolean("play18",player.getPlayWhenReady());
        }
        state.putString("term18",keyword);
        super.onSaveInstanceState(state);
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=getSharedPreferences("cinema",MODE_PRIVATE);
        disabled.addAll(prefs.getStringSet("disabled",Collections.emptySet()));
        try { custom.addAll(sources(prefs.getString("sources","{}"))); }
        catch (Exception ignored) {}
        extraSites.addAll(prefs.getStringSet("extraSites",Collections.emptySet()));
        for (Source builtin:BUILTINS)
            for (Iterator<Source> it=custom.iterator();it.hasNext();)
                if (builtin.url.equals(it.next().url)) it.remove();
        sources.addAll(active(custom,disabled,extraSites));
        TvDesign.apply(getSharedPreferences("kickoff",MODE_PRIVATE).getInt("theme",DEFAULT_THEME));
        buildHome();
        refreshHeat();
        if(state!=null){
            JSONObject row=history.entries.get(state.getString("film18",""));
            if(row!=null)for(Source site:sources)if(site.url.equals(row.optString("site"))){
                open(new Film(site,row));playOnMatch=state.getBoolean("play18",false);return;
            }
            if(!state.getString("term18","").isEmpty()){search(state.getString("term18"));return;}
        }
        if(getIntent().getBooleanExtra("updates",false)){library(1);updatesOnly=true;render(true);}
        if(getIntent().hasExtra("replay"))try{
            JSONObject row=new JSONObject(getIntent().getStringExtra("replay"));
            for(Source site:sources)if(site.url.equals(row.optString("site"))){open(new Film(site,row));break;}
        }catch(Exception ignored){}
    }

    private final Map<String,List<Film>> grouped=new LinkedHashMap<>();
    private final List<Film> visible=new ArrayList<>();
    private final ExecutorService posters=Executors.newFixedThreadPool(5);
    private final android.util.LruCache<String,android.graphics.Bitmap> cache=
            new android.util.LruCache<String,android.graphics.Bitmap>(12582912) {
                protected int sizeOf(String key,android.graphics.Bitmap b) { return b.getByteCount(); }
            };
    private final Set<String> downloading=new HashSet<>(), missed=new HashSet<>();
    private final Set<ImageView> targets=Collections.newSetFromMap(new WeakHashMap<>());
    private GridView grid;
    private BaseAdapter cards;
    private LinearLayout filters,tabs;
    private TextView counter;
    private Button more;
    private String keyword="",category="全部";
    private int mode,pg,columns,detailToken;
    private VodShelf history,saved;
    private Film selected;
    private LinearLayout detailPage,linesBar;
    private GridView episodes;
    private TextView info;
    private Button start,reverse;
    private boolean reversed;
    private final List<Film> alternatives=new ArrayList<>();
    private int selectedLine;
    private List<Line> routes=Collections.emptyList();
    private boolean lowMemory(){return getSharedPreferences("kickoff",MODE_PRIVATE).getBoolean("lite",false)||((android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE)).isLowRamDevice();}
    private int px(int n) { return dp(this,n); }

    private LinearLayout box(boolean vertical) {
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if (!vertical) v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private void backdrop(View v) {
        TvDesign.backdrop(v);
    }

    private TextView label(String name,int size,int color,boolean bold) {
        return compactLabel(this,name,size,color,bold);
    }

    private Button chip(LinearLayout parent,String name,Runnable click) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(name);
        TvDesign.styleAction(b);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(px(ACTION_INSET),0,px(ACTION_INSET),0);
        b.setSingleLine(true);
        TvDesign.pill(b,parent==tabs||parent==filters);
        b.setOnClickListener(v->click.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,px(getResources().getBoolean(R.bool.mobile_app)?44:36));
        if(parent!=tabs)lp.setMarginEnd(px(TvDesign.CONTROL_GAP));
        parent.addView(b,lp);
        return b;
    }

    private HorizontalScrollView strip(LinearLayout child) {
        HorizontalScrollView scroller=new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setFillViewport(true);
        scroller.addView(child);
        return scroller;
    }

    private void gap(LinearLayout row) {
        row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
    }

    private Button updateFilter,checkNow;
    private boolean updatesOnly;
    private final Set<String> checking=new HashSet<>();

    private boolean removeRecord(int position) {
        if (mode==0 || position<0 || position>=visible.size()) return false;
        Film item=visible.get(position);
        boolean favorite=mode==1;
        new YingqiDialog.Builder(this).setTitle(item.title)
                .setMessage(favorite?"取消收藏这部影片？":"删除这部影片的观看记录和续播进度？")
                .setNegativeButton("取消",null).setPositiveButton("确定",(d,i)->{
                    VodShelf target=favorite?saved:history;
                    target.entries.remove(item.key());
                    SharedPreferences.Editor edit=prefs.edit().putString(favorite?"saved":"history",target.json());
                    if (!favorite) edit.remove("film").remove("site");
                    edit.apply();
                    readRecent();
                    grouped.remove(item.key());
                    render(false);
                    if (!visible.isEmpty()) grid.setSelection(Math.min(position,visible.size()-1));
                    else tabs.getChildAt(favorite?2:3).requestFocus();
                }).show();
        return true;
    }

    private final ExecutorService storage=Executors.newSingleThreadExecutor();
    private void cacheSettings() {
        storage.execute(()->{
            long bytes=VodPosters.storage(getCacheDir(),false);
            runOnUiThread(()->{
                if (isDestroyed()||isFinishing()) return;
                new YingqiDialog.Builder(this).setTitle(String.format(Locale.CHINA,"影视海报 · %.1f MB",bytes/1048576.0))
                        .setMessage("清除本机影视海报和榜单缓存，保留收藏、观看进度和片源设置。已打开的榜单本次仍可查看。")
                        .setNegativeButton("返回",null).setPositiveButton("清除缓存",(d,i)->{
                            SharedPreferences.Editor edit=prefs.edit();
                            for (String key:prefs.getAll().keySet())
                                if (key.startsWith("chart13.")||key.startsWith("hotMovieCards")||key.startsWith("hotTv")) edit.remove(key);
                            edit.apply();
                            cache.evictAll();
                            missed.clear();
                            storage.execute(()->{
                                long left=VodPosters.storage(getCacheDir(),true);
                                runOnUiThread(()->{
                                    if (!isDestroyed()) UiFeedback.show(this,left==0?"已清除影视缓存":"部分海报仍在使用",2600);
                                });
                            });
                        }).show();
            });
        });
    }

    private final Runnable progressTick=new Runnable() {
        public void run() {
            if (player==null||!player.isPlaying()) return;
            checkpoint();
            main.postDelayed(this,30000);
        }
    };
    private final Runnable refreshCards=()->{
        if (!isDestroyed() && mode==0 && detailPage==null && !chart()) render(false);
    };

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level>=TRIM_MEMORY_UI_HIDDEN) cache.evictAll();
        else if (level>=TRIM_MEMORY_RUNNING_LOW) cache.trimToSize(cache.maxSize()/2);
    }

    private VodLibrary filter=new VodLibrary();
    private Button filterButton;
    private void filterDialog(){
        String[] order={"默认","评分优先","年份最新","片名"};
        String[] names={"年份","地区","类型","最低评分","排序","重置筛选"};
        String[] values={filter.year,filter.area,filter.type,filter.minScore==0?"":filter.minScore+" 分",order[filter.order]};
        for(int i=0;i<values.length;i++) names[i]+="    "+(values[i].isEmpty()?"不限":values[i]);
        new YingqiDialog.Builder(this).setTitle("筛选已加载影片 · 年份、地区和类型使用片源资料")
            .setItems(names,(d,n)->{
                if(n==5){filter=new VodLibrary();render(true);return;}
                List<String> options=new ArrayList<>();
                if(n==4) Collections.addAll(options,order);
                else if(n==3) Collections.addAll(options,"不限","5","6","7","8","9");
                else {
                    options.add("不限");
                    Set<String> unique=new TreeSet<>();
                    for(List<Film> group:grouped.values()){
                        Film f=group.get(0);
                        if(!category.equals("全部")&&!category.equals(category(f.type)))continue;
                        String v=n==0?f.year:n==1?f.region:f.type;
                        if(!v.isEmpty())unique.add(v);
                    }
                    options.addAll(unique);
                    if(n==0) Collections.reverse(options.subList(1,options.size()));
                }
                new YingqiDialog.Builder(this).setTitle(names[n]).setItems(options.toArray(new String[0]),(a,i)->{
                    String v=i==0?"":options.get(i);
                    switch(n){
                        case 0:filter.year=v;break;
                        case 1:filter.area=v;break;
                        case 2:filter.type=v;break;
                        case 3:filter.minScore=i==0?0:Integer.parseInt(v);break;
                        case 4:filter.order=i;break;
                    }
                    render(true);
                    filterDialog();
                }).setNegativeButton("返回",(a,i)->filterDialog()).show();
            }).setPositiveButton("查看结果",null).show();
    }

    private LinearLayout continueRow;
    private View continueScroll;
    private int slide;
    private final Runnable rotate=new Runnable(){
        public void run(){
            if (isDestroyed()) return;
            if (feature.isShown()&&!feature.hasFocus()&&!discovery.hasFocus()&&!continueRow.hasFocus()&&hasWindowFocus()&&detailPage==null){
                slide=(slide+1)%6;
                updateFeature();

            }
            main.postDelayed(this,8000);
        }
    };
    private void buildContinue(){
        continueRow.removeAllViews();
        for(Film f:history.available(sources)){
            JSONObject row=history.entries.get(f.key());
            int percent=VodShelf.progress(row);
            String extra=percent==0?clock(row.optLong("ms")):percent+"%";
            LinearLayout card=box(false);
            card.setFocusable(true);
            card.setOnClickListener(v->open(f));
            card.setBackground(selectable(this,14));
            card.setPadding(px(6),px(5),px(9),px(5));
            ImageView cover=new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(cover,px(32),px(46));
            poster(cover,f);
            LinearLayout caption=box(true);
            caption.setPadding(px(8),0,0,0);
            TextView title=label(f.title,14,TEXT,true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
            card.setOnFocusChangeListener((v,on)->{
                title.setSelected(on);
                if(on)spotlight(f);
            });
            caption.addView(title,-1,px(21));
            caption.addView(label(row.optString("label")+" · "+extra,11,MUTED,false),-1,px(18));
            ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x44ffffff));
            bar.setProgress(percent);
            caption.addView(bar,-1,px(5));
            card.addView(caption,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams space=new LinearLayout.LayoutParams(px(198),px(58));
            space.rightMargin=px(8);
            continueRow.addView(card,space);
            if(continueRow.getChildCount()>=10) break;
        }
    }

    private void tint(ImageView target,android.graphics.Bitmap bitmap){
        if(bitmap==null)return;
        if(target==thumbnail&&banner.getDrawable()!=null)return;
        View panel=(target==thumbnail||target==banner)?feature:target==detailCover?detailPage:null;
        if(panel==null||(panel!=feature&&BG==android.graphics.Color.BLACK))return;
        int r=0,g=0,b=0;
        for(int i=1;i<=5;i++)for(int j=1;j<=5;j++){
            int c=bitmap.getPixel(bitmap.getWidth()*i/6,bitmap.getHeight()*j/6);
            r+=android.graphics.Color.red(c);g+=android.graphics.Color.green(c);b+=android.graphics.Color.blue(c);
        }
        int tone=android.graphics.Color.rgb(r/65,g/65,b/65);
        if(panel==feature){
            // A tiny colour field keeps printed poster titles out of the banner.
            boolean wide=bitmap.getWidth()>bitmap.getHeight();
            android.graphics.Bitmap soft=wide?bitmap:android.graphics.Bitmap.createScaledBitmap(bitmap,14,10,true);
            GradientDrawable shade=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{tone,(tone&0xffffff)|0xdc000000,0x56111218,0x97111218});
            shade.setCornerRadius(px(19));
            shade.setStroke(1,0x27ffffff);
            PosterBackdrop art=new PosterBackdrop(soft,px(19));
            TvDesign.dissolve(panel,new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{art,shade}));
            TvDesign.atmosphere(page,soft,tone);
            return;
        }
        PosterBackdrop art=new PosterBackdrop(bitmap,0);
        GradientDrawable shade=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{tone,(tone&0xffffff)|0xe0000000,(BG&0xffffff)|0xda000000,BG});
        panel.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{art,shade}));
    }
    private String detailScore="";
    private ImageView detailCover;
    private int affinity(Film base,Film item){
        int points=!base.director.isEmpty()&&base.director.equals(item.director)?5:0;
        for(String actor:base.cast.split("[,，、/]")){
            if(actor.trim().length()>1&&item.cast.contains(actor.trim())){points+=3;break;}
        }
        if(!base.region.isEmpty()&&base.region.equals(item.region))points++;
        return points;
    }
    private void related(Film base){
        List<Film> choices=new ArrayList<>();
        for(List<Film> group:grouped.values()){
            Film f=group.get(0);
            if(!f.title.equals(base.title)&&category(f.type).equals(category(base.type)))choices.add(f);
        }
        heat.sort(choices);
        Collections.sort(choices,(a,b)->Integer.compare(affinity(base,b),affinity(base,a)));
        if(choices.isEmpty())for(Film item:data(category(base.type)).films)if(!item.title.equals(base.title))choices.add(item);
        if(choices.isEmpty()){UiFeedback.show(this,"暂无同类推荐",2600);return;}
        List<String> titles=new ArrayList<>();
        for(Film f:choices){titles.add(f.title+"   "+f.year+"   "+f.type+(f.score.isEmpty()?"":"   ★ "+f.score));if(titles.size()==16)break;}
        new YingqiDialog.Builder(this).setTitle("相关推荐").setItems(titles.toArray(new String[0]),(d,i)->open(choices.get(i))).show();
    }

    private void castDetails(Film f){
        LinearLayout content=box(true),actors=box(false);
        content.addView(label("导演  "+(f.director.isEmpty()?"暂无资料":f.director),15,ACCENT,true));
        String[] names=f.cast.split("[,，、/]");
        String[] images=f.photos.split("[,，|]");
        for(int i=0;i<Math.min(names.length,10);i++){
            String name=names[i].trim();
            if(name.isEmpty())continue;
            LinearLayout person=box(true);
            FrameLayout avatar=new FrameLayout(this);
            TextView initials=label(name.substring(0,name.offsetByCodePoints(0,1)),25,ACCENT,true);
            initials.setGravity(Gravity.CENTER);
            avatar.setBackground(surface(this,SELECTED,BORDER,30,1));
            avatar.setClipToOutline(true);
            avatar.addView(initials,-1,-1);
            ImageView image=new ImageView(this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avatar.addView(image,-1,-1);
            if(i<images.length&&secure(images[i].trim()))tryPoster(image,Collections.singletonList(images[i].trim()));
            person.setGravity(Gravity.CENTER);
            person.addView(avatar,px(58),px(58));
            person.addView(label(name,12,TEXT,false));
            actors.addView(person,px(94),px(92));
        }
        content.addView(strip(actors));
        content.addView(text(this,f.summary.isEmpty()?"暂无简介":f.summary,14,TEXT));
        new YingqiDialog.Builder(this).setTitle(f.title+(detailScore.isEmpty()?"":"   ★ "+detailScore)).setView(content).setPositiveButton("关闭",null).show();
    }

    private boolean pageLight;
    private final Runnable checkTheme=new Runnable(){
        public void run(){
            main.removeCallbacks(this);
            if(isDestroyed()||isFinishing())return;
            if(hasWindowFocus()&&player==null&&detailPage==null&&pageLight!=TvDesign.day()
                    &&getSharedPreferences("kickoff",MODE_PRIVATE).getInt("theme",DEFAULT_THEME)==5){
                int position=grid.getSelectedItemPosition();
                boolean inGrid=grid.hasFocus();
                TvDesign.apply(5);
                buildHome();
                if(inGrid){grid.requestFocus();grid.setSelection(Math.max(0,position));}
            }
            main.postDelayed(this,60020-System.currentTimeMillis()%60000);
        }
    };
    private boolean layoutDirty;
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        if(page==null)return;
        if(player!=null){layoutDirty=true;return;}
        if(detailPage==null)buildHome();
        else{
            layoutDirty=true;
            if(detailPage.getChildCount()==2){
                detailPage.getChildAt(0).setVisibility(config.screenWidthDp<540?View.GONE:View.VISIBLE);
                detailPage.getChildAt(1).setPadding(config.screenWidthDp<540?0:px(24),0,0,0);
            }
            episodes.setNumColumns(config.screenWidthDp<540?3:Math.max(3,(config.screenWidthDp-300)/100));
        }
    }

    private void buildHome() {
        layoutDirty=false;
        boolean rebuilding=page!=null;
        pageLight=TvDesign.light;
        saved=new VodShelf(prefs.getString("saved","[]"));
        history=new VodShelf(prefs.getString("history","[]"));
        if (history.entries.isEmpty()) for (Source s:sources) {
            if (s.url.equals(prefs.getString("site",""))) try {
                Film old=new Film(s,new JSONObject(prefs.getString("film","{}")));
                if (!old.id.isEmpty()) history.put(old,prefs.getString("label",""),prefs.getLong("ms",0));
            } catch (Exception ignored) {}
        }
        page=box(true);
        backdrop(page);
        int side=getResources().getConfiguration().screenWidthDp<540?10:20;
        page.setPadding(px(side),px(12),px(side),0);
        LinearLayout header=box(false);
        ImageView mark=new ImageView(this);
        mark.setImageResource(R.drawable.yingqi_mark);
        header.addView(mark,px(33),px(33));
        header.addView(label("  影视    ",23,TEXT,true));
        tabs=box(false);
        TvDesign.island(tabs);
        chip(tabs,"发现",()->search(""));
        chip(tabs,"热门",()->popular(false,0));
        shelf=chip(tabs,"我的收藏",()->library(1));
        chip(tabs,"观看历史",()->library(2));
        header.addView(tabs);
        gap(header);
        TvDesign.icon(chip(header,"搜索影片",()->prompt(false)),R.drawable.nav_search);
        chip(header,"片源管理",this::manage);
        chip(header,"返回",this::finish);
        page.addView(strip(header),-1,px(52));

        filters=box(false);
        for (String name:new String[]{"全部","电影","剧集","综艺","动漫","短剧","纪录"}) {
            chip(filters,name,()->{browseAll=false;expandedChart="";category=name; filter=new VodLibrary(); localMovies=false; if (chart()) loadChart(name,false); render(true);});
        }
        gap(filters);
        filterButton=chip(filters,"筛选",this::filterDialog);
        TvDesign.icon(filterButton,R.drawable.nav_filter);
        checkNow=chip(filters,"检查更新",()->{
            checkSubscriptions(true);
            UiFeedback.show(this,checking.isEmpty()?"没有可检查的剧集":"正在检查 "+checking.size()+" 部收藏",2600);
        });
        updateFilter=chip(filters,"只看更新",()->{updatesOnly=!updatesOnly; render(true);});
        movieOrder=chip(filters,"片源更新",()->{localMovies=!localMovies;render(true);});
        more=chip(filters,"加载更多",()->{
            if (chart()) { loadChart(category,true); render(false); }
            else if (mode!=0) clearShelf(); else request(++pg);
        });
        page.addView(strip(filters),-1,px(50));
        feature=box(false);
        feature.setBackground(surface(this,SELECTED,BORDER,14,1));
        feature.setPadding(px(side),px(7),px(side),px(7));
        banner=new ImageView(this);
        thumbnail=new ImageView(this);
        thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int screenHeight=getResources().getConfiguration().screenHeightDp;
        int height=side==10?144:Math.max(112,Math.min(204,screenHeight-398));
        LinearLayout copy=box(true);
        copy.setGravity(Gravity.CENTER_VERTICAL);
        heroCaption=label("热门推荐",12,WHITE,true);
        heroName=label("正在载入推荐",height>=135?25:19,WHITE,true);
        heroStory=label("",13,0xffdedee5,false);
        copy.addView(heroCaption,-1,px(18));
        copy.addView(heroName,-1,px(height>=135?36:29));
        copy.addView(heroStory,-1,px(22));
        heroStory.setVisibility(View.GONE);
        LinearLayout heroActions=box(false);
        featured=chip(heroActions,"播放",()->{if(highlight!=null)playFeature();});
        TvDesign.icon(featured,R.drawable.ctrl_play);
        featured.setSelected(true);
        featured.setEnabled(false);
        chip(heroActions,"详情",()->{if(highlight!=null)open(highlight);});
        chip(heroActions,"换一部",()->{slide++;updateFeature();});
        copy.addView(strip(heroActions),-1,px(46));
        feature.addView(copy,new LinearLayout.LayoutParams(0,-1,1));
        indicators=box(false);
        feature.addView(indicators);
        for(int i=0;i<6;i++){
            View dot=new View(this);
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(px(6),px(6));
            size.rightMargin=px(7);
            indicators.addView(dot,size);
        }
        thumbnail.setBackground(surface(this,PANEL,0,11,0));
        thumbnail.setClipToOutline(true);
        thumbnail.setScaleType(ImageView.ScaleType.FIT_CENTER);
        thumbnail.setElevation(px(7));
        LinearLayout.LayoutParams coverParams=new LinearLayout.LayoutParams(px((height-18)*7/10),px(height-18));
        coverParams.leftMargin=px(16);
        feature.addView(thumbnail,coverParams);
        page.addView(feature,-1,px(height));
        continueRow=box(false);
        LinearLayout recentBar=box(false);
        recentBar.addView(label("继续观看   ",14,ACCENT,true));
        recentBar.addView(strip(continueRow),new LinearLayout.LayoutParams(0,-1,1));
        continueScroll=recentBar;
        page.addView(recentBar,-1,px(66));
        readRecent();
        LinearLayout section=box(false);
        status=label("",16,TEXT,true);
        counter=label("",12,MUTED,false);
        section.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        section.addView(counter);
        page.addView(section,-1,px(30));
        discovery=new ScrollView(this);
        discovery.setVerticalScrollBarEnabled(false);
        rails=box(true);
        discovery.addView(rails);
        discovery.setVisibility(View.GONE);
        page.addView(discovery,new LinearLayout.LayoutParams(-1,0,1));
        grid=new GridView(this){
            @Override protected void onMeasure(int w,int h){
                gridHeight=MeasureSpec.getSize(h);
                super.onMeasure(w,h);
            }
        };
        int width=getResources().getConfiguration().screenWidthDp;
        columns=Math.max(2,Math.min(10,(width-30)/126));
        grid.setNumColumns(columns);
        grid.setHorizontalSpacing(px(8));
        grid.setVerticalSpacing(px(9));
        grid.setPadding(0,px(4),0,px(4));
        grid.setClipToPadding(false);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        grid.setVerticalScrollBarEnabled(false);
        grid.setOnItemLongClickListener((p,v,i,id)->removeRecord(i));
        grid.setOnItemClickListener((p,v,i,id)->open(visible.get(i)));
        cards=new BaseAdapter() {
            public int getCount() { return visible.size(); }
            public Film getItem(int i) { return visible.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i,View recycled,ViewGroup parent) {
                Card card=recycled instanceof Card?(Card)recycled:new Card();
                card.bind(getItem(i));
                return card;
            }
        };
        grid.setAdapter(cards);
        page.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(page);
        TvDesign.enter(page);
        if(rebuilding){railKey="";highlight=null;render(true);}else search("");
        if (!getResources().getBoolean(R.bool.mobile_app)) tabs.getChildAt(0).requestFocus();
    }

    private int gridHeight;
    private class Card extends LinearLayout {
        int rowHeight;
        final ProgressBar progress=new ProgressBar(VodActivity.this,null,android.R.attr.progressBarStyleHorizontal);
        final ImageView image=new ImageView(VodActivity.this){
            @Override public void setImageBitmap(android.graphics.Bitmap bitmap){
                super.setImageBitmap(bitmap);
                if(fallback!=null)fallback.setTextColor(bitmap==null?TEXT:android.graphics.Color.TRANSPARENT);
            }
        };
        final TextView name=label("",15,TEXT,true),meta=label("",12,MUTED,false);
        final TextView badge=label("",11,TEXT,true),stamp=label("",11,TEXT,true);
        final TextView fallback=text(VodActivity.this,"",19,TEXT);
        final FrameLayout cover=new FrameLayout(VodActivity.this);
        Card() {
            super(VodActivity.this);
            setOrientation(VERTICAL);
            setPadding(px(5),px(5),px(5),px(6));
            android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_selected},surface(getContext(),SELECTED,WHITE,17,3));
            bg.addState(new int[]{android.R.attr.state_pressed},surface(getContext(),SELECTED,WHITE,17,3));
            bg.addState(new int[]{},surface(getContext(),0,0,17,0));
            setBackground(bg);

            cover.setBackground(surface(getContext(),PANEL,0,10,0));
            cover.setClipToOutline(true);
            fallback.setGravity(Gravity.CENTER);
            fallback.setPadding(px(12),0,px(12),0);
            fallback.setMaxLines(3);
            cover.addView(fallback,-1,-1);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cover.addView(image,-1,-1);
            View shade=new View(getContext());
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,new int[]{0xe0080710,0x00080710}));
            cover.addView(shade,new FrameLayout.LayoutParams(-1,px(56),Gravity.BOTTOM));
            stamp.setPadding(px(8),0,px(8),px(7));
            cover.addView(stamp,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
            badge.setBackground(surface(getContext(),0xcc17171c,0,9,0));
            badge.setPadding(px(7),px(3),px(7),px(3));
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);
            lp.setMargins(px(6),px(6),px(6),0);
            cover.addView(badge,lp);
            progress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x60ffffff));
            cover.addView(progress,new FrameLayout.LayoutParams(-1,px(5),Gravity.BOTTOM));
            addView(cover,-1,px(144));
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setPadding(px(3),0,px(3),0);
            name.setSingleLine(false);
            name.setMaxLines(2);
            meta.setPadding(px(3),0,px(3),0);
            // Chinese fallback fonts can have taller lines than the default Latin metrics.
            name.setText("映栖台\n第十季");
            name.measure(MeasureSpec.makeMeasureSpec(px(180),MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            addView(name,-1,Math.max(px(45),name.getMeasuredHeight()+px(3)));
            name.setText("");
            addView(meta,-1,meta.getLineHeight()+px(3));
        }
        @Override protected void onMeasure(int width,int height){
            int textHeight=name.getLayoutParams().height+meta.getLayoutParams().height;
            int ideal=Math.round((MeasureSpec.getSize(width)-px(10))*1.42f);
            cover.getLayoutParams().height=rowHeight>0?Math.max(px(54),rowHeight-textHeight-px(15)):PosterLayout.coverHeight(gridHeight,ideal,textHeight,getResources().getDisplayMetrics().density);
            super.onMeasure(width,height);
        }
        private void titleMode(boolean focused){
            boolean scroll=focused&&name.getPaint().measureText(name.getText().toString())>
                    Math.max(px(60),getMeasuredWidth()-px(20))*1.85f;
            name.setSingleLine(scroll);
            name.setMaxLines(scroll?1:2);
            name.setEllipsize(scroll?android.text.TextUtils.TruncateAt.MARQUEE:android.text.TextUtils.TruncateAt.END);
            name.setMarqueeRepeatLimit(-1);
            name.setSelected(focused);
        }
        @Override public void setSelected(boolean selected) {
            boolean changed=selected!=isSelected();
            super.setSelected(selected);
            if(changed)titleMode(selected);
            if (changed && !lowMemory()) {
                float scale=selected?1.018f:1f;
                animate().scaleX(scale).scaleY(scale).setDuration(145).start();
            }
        }
        void bind(Film f) {
            name.setText(f.title);
            setContentDescription(f.title+" "+f.meta+" "+f.remark);
            if(isSelected())titleMode(true);
            fallback.setText(f.title);
            fallback.setTextColor(image.getDrawable()==null?TEXT:android.graphics.Color.TRANSPARENT);
            int[] tones={0xff593a65,0xff33556a,0xff80424c,0xff325e56,0xff795636};
            fallback.setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                    new int[]{tones[Math.abs(f.title.hashCode()%tones.length)],PANEL}));
            String concise=f.year.isEmpty()?category(f.type):f.year+" · "+category(f.type);
            meta.setText(f.score.isEmpty()?concise:"★ "+f.score+"   "+f.year);
            JSONObject seen=history.entries.get(f.key());
            int percent=VodShelf.progress(seen);
            progress.setVisibility(percent==0?GONE:VISIBLE);
            progress.setProgress(percent);
            stamp.setText(mode==2&&seen!=null?seen.optString("label")+"  "+clock(seen.optLong("ms")):f.remark);
            List<Film> versions=grouped.get(f.key());
            String tag=saved.entries.containsKey(f.key())?"已收藏":
                    versions!=null&&versions.size()>1?versions.size()+" 个片源":f.score.isEmpty()?"":"★ "+f.score;
            JSONObject tracked=saved.entries.get(f.key());
            if (tracked!=null && tracked.optBoolean("updated")) {
                int ahead=VodShelf.remaining(seen,tracked.optString("vod_remarks"));
                tag=ahead>0?"后续 "+ahead+" 集":"有更新";
                stamp.setText(tracked.optString("vod_remarks"));
            }
            if (f.source==VodHeat.CHART) {
                tag=chart()?"TOP "+(visible.indexOf(f)+1):f.type+" · 热门";
                meta.setText(f.score.isEmpty()?"暂无评分":"★ "+f.score+"   豆瓣评分");
                stamp.setText("");
            }
            badge.setVisibility(tag.isEmpty()?GONE:VISIBLE);
            badge.setText(tag);
            poster(image,f);
        }
    }

    private void poster(ImageView target,Film film) {
        List<Film> matches=grouped.get(film.key());
        List<String> urls=new ArrayList<>();
        urls.add(film.poster);
        if (matches!=null) for (Film other:matches)
            if (!urls.contains(other.poster)) urls.add(other.poster);
        tryPoster(target,urls);
    }

    private final Map<ImageView,List<String>> fallbackUrls=new WeakHashMap<>();

    private void tryPoster(ImageView target,List<String> urls) {
        fallbackUrls.put(target,urls);
        String choice="";
        for (String candidate:urls) {
            if (!secure(candidate)||missed.contains(candidate)) continue;
            if (choice.isEmpty()) choice=candidate;
            if (cache.get(candidate)!=null) { choice=candidate; break; }
        }
        final String url=choice;
        targets.add(target);
        target.setTag(url);
        android.graphics.Bitmap cached=cache.get(url);
        if (cached!=null || target.getDrawable()!=null) target.setImageBitmap(cached);
        tint(target,cached);
        if (!secure(url)||cached!=null||missed.contains(url)||!downloading.add(url)) return;
        main.postDelayed(()->{
            if (isDestroyed()) return;
            for (ImageView view:targets) if (view!=null && url.equals(view.getTag())) {
                downloadPoster(url);
                return;
            }
            downloading.remove(url);
        },90);
    }

    private void downloadPoster(String url) {
        posters.execute(()->{
            android.graphics.Bitmap bitmap=VodPosters.load(getCacheDir(),url);
            runOnUiThread(()->{
                if (isDestroyed()) return;
                downloading.remove(url);
                if (bitmap==null) {
                    missed.add(url);
                    for (ImageView v:new ArrayList<>(targets))
                        if (v!=null && url.equals(v.getTag())) tryPoster(v,fallbackUrls.get(v));
                    return;
                }
                cache.put(url,bitmap);
                for (ImageView v:targets) if (url.equals(v.getTag())) {v.setImageBitmap(bitmap);tint(v,bitmap);}
            });
        });
    }

    private static String clock(long ms) {
        return CinemaControls.stamp(ms);
    }

    private final VodHeat heat=new VodHeat();

    private static final class Chart {
        final List<Film> films=new ArrayList<>();
        int offset;
        boolean loading,end,initialized,stale;
    }
    private final Map<String,Chart> charts=new HashMap<>();
    private Button movieOrder;
    private boolean localMovies;
    private boolean hasChart() {
        return mode==0 && keyword.isEmpty() && !category.equals("全部") && !category.equals("短剧");
    }
    private boolean chart() { return hasChart()&&!localMovies&&!filter.needsDetails(); }

    private Chart data(String kind) {
        Chart result=charts.get(kind);
        if (result==null) charts.put(kind,result=new Chart());
        return result;
    }

    private void loadChart(String kind,boolean more) {
        Chart state=data(kind);
        if (state.loading || (!more && state.initialized && !state.stale)) return;
        String key="chart13."+kind;
        if (!state.initialized) {
            state.initialized=true;
            long age=System.currentTimeMillis()-prefs.getLong(key+"Time",0);
            if (age>=0 && age<86400000L) try {
                org.json.JSONArray rows=new org.json.JSONArray(prefs.getString(key,"[]"));
                state.films.addAll(VodHeat.cards(rows,kind));
                state.offset=rows.length();
                if (kind.equals("电影")||kind.equals("剧集")) heat.update(kind.equals("剧集"),rows);
                if (age<1800000L&&!state.films.isEmpty()) return;
            } catch (Exception ignored) {}
        }
        state.loading=true;
        int offset=more?state.offset:0;
        checks.execute(()->{
            try {
                org.json.JSONArray rows=new JSONObject(fetch(VodHeat.chartUrl(kind,offset))).getJSONArray("subjects");
                List<Film> next=VodHeat.cards(rows,kind);
                if (offset==0) {
                    if (next.isEmpty()) throw new java.io.IOException();
                    prefs.edit().putString(key,rows.toString()).putLong(key+"Time",System.currentTimeMillis()).apply();
                }
                runOnUiThread(()->{
                    if (isDestroyed()) return;
                    if (offset==0) {
                        state.films.clear();
                        if (kind.equals("电影")||kind.equals("剧集")) heat.update(kind.equals("剧集"),rows);
                    }
                    Set<String> ids=new HashSet<>();
                    for (Film f:state.films) ids.add(f.id);
                    int before=state.films.size();
                    for (Film f:next) if (ids.add(f.id)) state.films.add(f);
                    state.offset=offset+rows.length();
                    state.end=rows.length()<50 || before==state.films.size();
                    state.loading=state.stale=false;
                    if (mode==0) render(false);
                });
            } catch (Exception e) {
                runOnUiThread(()->{
                    state.loading=false;
                    state.stale=true;
                    if (!isDestroyed()&&chart()&&category.equals(kind)) render(false);
                });
            }
        });
    }

    private void refreshHeat() {
        loadChart("电影",false);
        loadChart("剧集",false);
        render(false);
        checkSubscriptions();
    }

    private LinearLayout feature,indicators,rails;
    private ScrollView discovery;
    private TextView heroName,heroCaption,heroStory;
    private View returnPoster;
    private boolean browseAll;
    private String expandedChart="";
    private String railKey="",railHeading="";
    private boolean discovering(){
        return mode==0&&keyword.isEmpty()&&category.equals("全部")&&!filter.active()&&!browseAll;
    }
    private void spotlight(Film film){
        if(film==null||!discovering()||feature.getVisibility()!=View.VISIBLE)return;
        Film details=film;
        for(List<Film> group:grouped.values()){
            Film candidate=group.get(0);
            if(VodChoice.matches(film,candidate)&&!candidate.summary.isEmpty()){details=candidate;break;}
        }
        String caption=category(film.type)+(details.year.isEmpty()?"":"    ·    "+details.year)
                +(film.score.isEmpty()?"":"    ★ "+film.score);
        heroName.setText(film.title);
        heroCaption.setText(caption);
        String blurb=details.summary.isEmpty()?details.cast.isEmpty()?details.remark:details.cast:details.summary;
        heroStory.setText(blurb);
        heroStory.setVisibility(blurb.isEmpty()||feature.getLayoutParams().height<px(135)?View.GONE:View.VISIBLE);
        featured.setText(history.entries.containsKey(film.key())?"继续观看":"播放");
        indicators.setVisibility(discovery.hasFocus()||continueRow.hasFocus()?View.GONE:
                getResources().getConfiguration().screenWidthDp>540?View.VISIBLE:View.GONE);
        if(highlight==film)return;
        highlight=film;
        String wide=film.banner.isEmpty()?details.banner:film.banner;
        tryPoster(banner,secure(wide)?Collections.singletonList(wide):Collections.emptyList());
        poster(thumbnail,film);
        if(thumbnail.getDrawable()==null&&banner.getDrawable()==null)
            TvDesign.dissolve(feature,surface(this,SELECTED,BORDER,19,1));
    }

    private final Runnable rebuildRails=()->{
        if(!isDestroyed()&&detailPage==null&&discovery.isShown()&&!discovery.hasFocus()){
            railKey="";
            renderRails(false);
        }
    };
    private void renderRails(boolean reset){
        boolean show=discovering()&&!visible.isEmpty()&&getResources().getConfiguration().screenHeightDp>=450;
        grid.setVisibility(show?View.GONE:View.VISIBLE);
        discovery.setVisibility(show?View.VISIBLE:View.GONE);
        if(!show){
            railKey="";returnPoster=null;
            if(rails.getChildCount()>0){rails.removeAllViews();TvDesign.backdrop(page);}
            return;
        }
        if(!reset&&discovery.hasFocus()){
            if(!railHeading.isEmpty())status.setText(railHeading);
            return;
        }
        if(!reset&&pending>0&&rails.getChildCount()>0&&!railKey.isEmpty()){
            main.removeCallbacks(rebuildRails);
            main.postDelayed(rebuildRails,480);
            return;
        }
        int width=getResources().getConfiguration().screenWidthDp;
        int count=Math.max(2,Math.min(10,(width-36)/122));
        int w=(width-40)/count;
        int available=getResources().getConfiguration().screenHeightDp-114-30-
                Math.round(feature.getLayoutParams().height/getResources().getDisplayMetrics().density)
                -(continueScroll.getVisibility()==View.VISIBLE?66:0);
        int h=Math.max(148,Math.min(256,available-2));
        Map<String,List<Film>> rows=new LinkedHashMap<>();
        rows.put("近期热门",new ArrayList<>());
        DiscoveryRows.add(rows,visible);
        for(Film film:visible){
            if(rows.get("近期热门").size()<14)rows.get("近期热门").add(film);
            String type=category(film.type);
            if(!rows.containsKey(type))rows.put(type,new ArrayList<>());
            if(rows.get(type).size()<14)rows.get(type).add(film);
        }
        StringBuilder key=new StringBuilder().append(h);
        for(List<Film> row:rows.values())for(Film f:row)key.append('|').append(f.key()).append(f.poster);
        if(!reset&&railKey.equals(key.toString()))return;
        railKey=key.toString();
        rails.removeAllViews();
        int number=0;
        for(Map.Entry<String,List<Film>> section:rows.entrySet()){
            if(number>=(lowMemory()?3:6)||number>0&&section.getValue().size()<2)continue;
            if(number++>0)rails.addView(label(section.getKey(),16,TEXT,true),-1,px(30));
            LinearLayout track=box(false);
            track.setClipChildren(false);
            for(Film f:section.getValue()){
                Card tile=new Card();
                tile.rowHeight=px(h);
                tile.setFocusable(true);
                tile.bind(f);
                tile.setOnFocusChangeListener((v,on)->{
                    tile.setSelected(on);
                    if(on){
                        railHeading=section.getKey();
                        status.setText(railHeading);
                        v.postDelayed(()->{if(v.hasFocus()&&v.isAttachedToWindow())spotlight(f);},120);
                    }
                });
                tile.setOnClickListener(v->{returnPoster=v;open(f);});
                track.addView(tile,px(w),px(h));
            }
            chip(track,"浏览全部",()->{
                String kind=section.getKey();
                expandedChart=DiscoveryRows.isChart(kind)?kind:"";
                if(!expandedChart.isEmpty()||kind.equals("近期热门")||kind.equals("其他"))browseAll=true;
                else{category=kind;localMovies=false;if(chart())loadChart(kind,false);}
                render(true);grid.requestFocus();
            });
            rails.addView(strip(track),-1,px(h));
        }
        discovery.scrollTo(0,0);
    }

    private Button featured,shelf;
    private ImageView thumbnail,banner;
    private Film highlight,recent;

    private void updateFeature() {
        int updates=saved.updateCount(sources);
        shelf.setText(updates==0?"我的收藏":"我的收藏 · "+updates+" 新");
        boolean home=discovering();
        int screenHeight=getResources().getConfiguration().screenHeightDp;
        feature.setVisibility(home&&screenHeight>=450?View.VISIBLE:View.GONE);
        continueScroll.setVisibility(home&&recent!=null&&screenHeight>=375?View.VISIBLE:View.GONE);
        if (!home){highlight=null;return;}
        List<Film> movies=data("电影").films;
        if(movies.isEmpty())movies=visible;
        slide=movies.isEmpty()?0:slide%Math.min(6,movies.size());
        Film first=movies.isEmpty()||sources.isEmpty()?null:movies.get(slide);
        featured.setEnabled(first!=null);
        if(first==null){
            highlight=null;
            heroName.setText(sources.isEmpty()?"请先启用片源":"正在载入推荐");
            heroStory.setVisibility(View.GONE);
            tryPoster(thumbnail,Collections.emptyList());
            tryPoster(banner,Collections.emptyList());
        }else if(!discovery.hasFocus()&&!continueRow.hasFocus())spotlight(first);
        indicators.setVisibility(!discovery.hasFocus()&&!continueRow.hasFocus()&&movies.size()>1 && getResources().getConfiguration().screenWidthDp>540?View.VISIBLE:View.GONE);
        for(int i=0;i<6;i++){
            View dot=indicators.getChildAt(i);
            dot.setVisibility(i<movies.size()?View.VISIBLE:View.GONE);
            dot.setBackground(surface(this,i==slide?WHITE:0x55ffffff,0,4,0));
        }
    }

    private void readRecent() {
        List<Film> available=history.available(sources);
        recent=available.isEmpty()?null:available.get(0);
        buildContinue();
    }

    private final ExecutorService subscriptions=Executors.newSingleThreadExecutor();
    private void checkSubscriptions() { checkSubscriptions(false); }
    private void checkSubscriptions(boolean force) {
        for (Film film:saved.available(sources)) {
            if (category(film.type).equals("电影")) continue;
            JSONObject row=saved.entries.get(film.key());
            if (row==null||(!force&&System.currentTimeMillis()-row.optLong("checked")<21600000L)
                    ||!checking.add(film.key())) continue;
            checkNow.setText("检查中…");
            subscriptions.execute(()->{
                try {
                    for (Film item:films(film.source,fetch(query(film.source,"ids",film.id)))) {
                        if (!item.id.equals(film.id)||!item.key().equals(film.key())) continue;
                        runOnUiThread(()->{
                            if (isDestroyed()||saved.entries.get(item.key())!=row||!sources.contains(film.source)) return;
                            try {
                                String old=row.optString("vod_remarks");
                                VodShelf.refresh(row,item,System.currentTimeMillis());
                                if(hasWindowFocus() && player==null && row.optBoolean("updated") && !old.equals(row.optString("vod_remarks")))
                                    UiFeedback.show(this,item.title+" · "+item.remark,3500);
                                prefs.edit().putString("saved",saved.json()).apply();
                                if (mode==1 && detailPage==null) {
                                    grouped.put(item.key(),new ArrayList<>(Collections.singletonList(new Film(item.source,row))));
                                    render(false);
                                } else updateFeature();
                            } catch (Exception ignored) {}
                        });
                        break;
                    }
                } catch (Exception ignored) {
                } finally { runOnUiThread(()->{
                    checking.remove(film.key());
                    if (!isDestroyed() && checking.isEmpty()) checkNow.setText("检查更新");
                }); }
            });
        }
    }

    private void popular(boolean tv,int offset) {
        int token=++popularToken;
        String type=tv?"tv":"movie";
        String header=tv?"热门剧集":"热门电影";
        List<String> labels=new ArrayList<>();
        List<Film> titles=new ArrayList<>();
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,0,labels);
        YingqiDialog dialog=new YingqiDialog.Builder(this).setTitle(header+" · 加载中")
                .setAdapter(adapter,(d,i)->open(titles.get(i)))
                .setNeutralButton(tv?"电影":"剧集",(d,i)->popular(!tv,0))
                .setPositiveButton("换一批",(d,i)->popular(tv,offset+20))
                .setNegativeButton("关闭",null).show();
        pool.execute(()->{
            try {
                String url=VodHeat.endpoint(tv,20,offset);
                org.json.JSONArray rows=new JSONObject(fetch(url)).getJSONArray("subjects");
                List<String> names=new ArrayList<>(),items=new ArrayList<>();
                for (int i=0;i<rows.length();i++) {
                    JSONObject row=rows.getJSONObject(i);
                    String name=row.optString("title").trim();
                    if (name.isEmpty()) continue;
                    names.add(name);
                    items.add(name+"     "+row.optString("rate"));
                }
                runOnUiThread(()->{
                    if (token!=popularToken||!dialog.isShowing()) return;
                    try { titles.addAll(VodHeat.cards(rows,tv?"剧集":"电影")); } catch (Exception e) { return; }
                    adapter.addAll(items);
                    dialog.setTitle(items.isEmpty()?"暂无更多推荐":header+" · 选择影片查看详情");
                });
            } catch (Exception e) {runOnUiThread(()->{
                if (dialog.isShowing()) dialog.setTitle("榜单暂不可用，请使用搜索");
            });}
        });
    }
    private int popularToken;

    private void exportSites() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"yingqi-sources.json"),2);
        } catch (ActivityNotFoundException e) { status.setText("设备没有文件选择器"); }
    }

    private void chooseSites() {
        boolean[] checked=new boolean[BUILTINS.size()];
        String[] names=new String[checked.length];
        for (int i=0;i<checked.length;i++) {
            Source site=BUILTINS.get(i);
            checked[i]=sources.contains(site);
            names[i]=site.name+"    "+prefs.getString("probe:"+site.url,"");
        }
        YingqiDialog selection=new YingqiDialog.Builder(this).setTitle("内置片源 · 搜索词会发送到勾选的站点")
                .setMultiChoiceItems(names,checked,(d,i,on)->{
                    checked[i]=on;
                    YingqiDialog selected=(YingqiDialog)d;
                    selected.getButton(-3).setText(selected.getListView().getCheckedItemCount()==checked.length?"全不选":"全选");
                })
                .setNeutralButton("全选",null).setNegativeButton("取消",null).setPositiveButton("应用",(d,p)->{
                    extraSites.clear();
                    disabled.clear();
                    for (int i=0;i<checked.length;i++) {
                        Source site=BUILTINS.get(i);
                        if (!checked[i]) disabled.add(site.url);
                        else if (!DEFAULTS.contains(site)) extraSites.add(site.url);
                    }
                    saveSources();
                }).show();
        selection.getButton(-3).setText(selection.getListView().getCheckedItemCount()==checked.length?"全不选":"全选");
        selection.getButton(-3).setOnClickListener(v->{
            boolean enable=selection.getListView().getCheckedItemCount()!=checked.length;
            for (int i=0;i<checked.length;i++) selection.getListView().setItemChecked(i,checked[i]=enable);
            selection.getButton(-3).setText(enable?"全不选":"全选");
        });
    }

    private void testSources() {
        List<Source> all=new ArrayList<>(BUILTINS);
        all.addAll(custom);
        List<String> results=new ArrayList<>();
        for (Source s:all) results.add(s.name+"    等待检测");
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,0,results);
        YingqiDialog dialog=new YingqiDialog.Builder(this).setTitle("片单接口检测 · 不代表视频可播放")
                .setAdapter(adapter,null).setNegativeButton("关闭",null).show();
        java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();
        dialog.setOnDismissListener(d->stop.set(true));
        for (int i=0;i<all.size();i++) {
            int n=i;
            Source site=all.get(i);
            checks.execute(()->{
                if (stop.get()) return;
                long begin=android.os.SystemClock.elapsedRealtime();
                String result;
                try {
                    int count=films(site,fetch(query(site,"pg","1"))).size();
                    result=count+" 条  ·  "+(android.os.SystemClock.elapsedRealtime()-begin)+" ms";
                } catch (Exception e) { result="暂不可用"; }
                String value=result;
                runOnUiThread(()->{
                    if (stop.get()) return;
                    results.set(n,site.name+"    "+value);
                    if (!value.equals("暂不可用"))prefs.edit().remove(healthKey(site)).remove(healthKey(site)+"until").apply();
                    prefs.edit().putString("probe:"+site.url,value).apply();
                    adapter.notifyDataSetChanged();
                });
            });
        }
    }

    private void manage() {
        List<String> items=new ArrayList<>(Arrays.asList("内置片源  ·  "+BUILTINS.size()+" 个","批量检测片源","导出已启用片源","内容过滤  ·  "+(prefs.getBoolean("filter",true)?"已开启":"已关闭"),
                "跳过已标注广告  ·  "+(prefs.getBoolean("skipAds",true)?"已开启":"已关闭"),"导入配置网址","从文件导入 JSON","添加单个点播接口","影视缓存管理"));
        for (Source s:custom) items.add("移除   "+s.name);
        new YingqiDialog.Builder(this).setTitle("片源管理 · 已启用 "+sources.size()+" 个")
                .setItems(items.toArray(new String[0]),(d,p)->{
                    if (p==0) { chooseSites(); return; }
                    if (p==1) { testSources(); return; }
                    if (p==2) { exportSites(); return; }
                    if (p==3) {
                        prefs.edit().putBoolean("filter",!prefs.getBoolean("filter",true)).apply();
                        search(keyword); return;
                    }
                    if (p==4) {
                        prefs.edit().putBoolean("skipAds",!prefs.getBoolean("skipAds",true)).apply();
                        manage(); return;
                    }
                    if (p==8) { cacheSettings(); return; }
                    if (p>8) p--;
                    p-=5;
                    if (p==0) prompt(true);
                    else if (p==1) {
                        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),1); }
                        catch (ActivityNotFoundException e) { status.setText("设备没有文件选择器，请用网址导入。"); }
                    } else if (p==2) address(true);
                    else {
                        Source s=custom.get(p-3);
                        new YingqiDialog.Builder(this).setMessage("移除 "+s.name+"？")
                                .setNegativeButton("取消",null).setPositiveButton("移除",(a,b)->{
                                    custom.remove(s);
                                    if (s.url.equals(prefs.getString("site",""))) prefs.edit().remove("site").remove("film").apply();
                                    saveSources();
                                }).show();
                    }
                }).show();
    }

    private void prompt(boolean config) {
        if (config) address(false);
        else if (sources.isEmpty()) manage();
        else input("搜索片名","输入片名",this::search);
    }

    private void address(boolean direct) {
        input(direct?"添加点播接口":"导入片源配置",
                direct?"https://…/api.php/provide/vod":"https://…/config.json",url->{
            if (!secure(url)) { status.setText("请输入完整的 HTTPS 地址。"); return; }
            if (direct) confirm(Collections.singletonList(new Source("",url)));
            else load(()->fetch(url));
        });
    }

    private interface Submit { void accept(String value); }

    private void input(String title,String hint,Submit submit) {
        EditText field=new EditText(this);
        field.setSingleLine();
        field.setHint(hint);
        boolean searching=title.equals("搜索片名");
        if(searching)TvDesign.searchField(field);
        YingqiDialog dialog=new YingqiDialog.Builder(this).setTitle(title).setView(field)
                .setPositiveButton(searching?"搜索":"确定",(d,p)->{
                    String value=field.getText().toString().trim();
                    if (!value.isEmpty()) submit.accept(value);
                }).setNegativeButton("取消",null).setNeutralButton("手机输入",null).show();
        if(searching)field.requestFocus();
        if(searching)field.setOnEditorActionListener((v,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
            return true;
        });
        dialog.getButton(-3).setOnClickListener(v->pair(field,title));
    }

    private void pair(EditText field,String title) {
        stopInput();
        try {
            String ip=MainActivity.localIp();
            PairingCode code=new PairingCode(this,264);
            YingqiDialog box=new YingqiDialog.Builder(this).setTitle("同一网络扫码输入 · 5 分钟有效")
                    .setView(code).setNegativeButton("关闭",null).create();
            inputCode=box;
            inputServer=new VodInput(ip,title,value->main.postDelayed(()->{
                if(inputCode==box && box.isShowing() && !isDestroyed()){
                    field.setText(value);
                    field.setSelection(field.length());
                    box.dismiss();
                    field.requestFocus();
                }
            },250));
            inputServer.start(5000,true);
            code.setCode(inputServer.address(ip));
            Runnable expire=box::dismiss;
            box.setOnDismissListener(d->{main.removeCallbacks(expire);if(inputCode==box)stopInput();});
            box.show();
            main.postDelayed(expire,300000);
        } catch (Exception ex) {
            stopInput();
            UiFeedback.show(this,"请检查局域网连接",2600);
        }
    }

    private void stopInput() {
        YingqiDialog code=inputCode;
        inputCode=null;
        if(code!=null && code.isShowing())code.dismiss();
        if (inputServer!=null) inputServer.stop();
        inputServer=null;
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==35 && player!=null){
            if(result==RESULT_OK)importSubtitle(data);
            player.setPlayWhenReady(resumeFile);
            return;
        }
        if (request==2 && result==RESULT_OK && data!=null && data.getData()!=null) {
            List<Source> snapshot=new ArrayList<>(sources);
            pool.execute(()->{
                try (java.io.OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")) {
                    out.write(serialize(snapshot).getBytes("UTF-8"));
                    runOnUiThread(()->status.setText("已导出 "+snapshot.size()+" 个片源"));
                } catch (Exception e) { runOnUiThread(()->status.setText("无法导出到此位置")); }
            });
        }
        if (request==1 && result==RESULT_OK && data!=null && data.getData()!=null)
            load(()->read(getContentResolver().openInputStream(data.getData())));
    }

    private void load(Callable<String> task) {
        batch.cancel(disconnects);
        int token=++epoch;
        status.setText("正在读取配置…");
        pool.execute(()->{
            try {
                List<Source> found=sources(task.call());
                runOnUiThread(()->{ if (epoch==token && !isFinishing()) confirm(found); });
            } catch (Exception e) { message(token,"读取失败，请检查地址、文件或网络。"); }
        });
    }

    private void confirm(List<Source> found) {
        Set<String> known=new HashSet<>();
        for (Source s:custom) known.add(s.url);
        for (Source s:BUILTINS) known.add(s.url);
        List<Source> extra=new ArrayList<>();
        StringBuilder names=new StringBuilder();
        for (Source s:found) if (known.add(s.url) && known.size()<=100) {
            extra.add(s);
            names.append(s.name).append(" · ").append(java.net.URI.create(s.url).getHost()).append("\n");
        }
        if (extra.isEmpty()) { status.setText("没有可新增的 HTTPS 片源，最多保存 100 个。"); return; }
        new YingqiDialog.Builder(this).setTitle("添加 "+extra.size()+" 个片源？")
                .setMessage("搜索词会发送给以下站点，请确认来源可信。\n\n"+names)
                .setNegativeButton("取消",null).setPositiveButton("添加",(d,p)->{
                    custom.addAll(extra);
                    saveSources();
                }).show();
    }

    private void saveSources() {
        sources.clear();
        sources.addAll(active(custom,disabled,extraSites));
        try { prefs.edit().putString("sources",serialize(custom))
                .putStringSet("extraSites",new HashSet<>(extraSites)).putStringSet("disabled",new HashSet<>(disabled)).apply(); }
        catch (Exception e) { status.setText("配置保存失败"); return; }
        readRecent();
        search("");
    }

    private void message(int token,String msg) {
        runOnUiThread(()->{ if (epoch==token) status.setText(msg); });
    }

    private void search(String term) {
        browseAll=false;expandedChart="";
        mode=0;
        filter=new VodLibrary();
        localMovies=false;
        keyword=term;
        category="全部";
        grouped.clear();
        missed.clear();
        request(pg=1);
    }

    private final Runnable retrySites=new Runnable(){
        public void run(){
            if(isDestroyed())return;
            if(detailPage==null && hasWindowFocus() && pending==0){
                long now=System.currentTimeMillis();
                int budget=2;
                for(Source site:sources){
                    String id=healthKey(site);
                    long until=prefs.getLong(id+"until",0);
                    if(until<=0||until>now||prefs.getInt(id,0)<2)continue;
                    prefs.edit().putLong(id+"until",now+60000L).apply();
                    pool.execute(()->{
                        try {
                            films(site,fetch(query(site,"pg","1")));
                            prefs.edit().remove(id).remove(id+"until").apply();
                        }catch(Exception e){
                            int n=prefs.getInt(id,0)+1;
                            prefs.edit().putInt(id,n).putLong(id+"until",System.currentTimeMillis()+VodLibrary.retryAfter(n)).apply();
                        }
                    });
                    if(--budget==0)break;
                }
            }
            main.postDelayed(this,60000);
        }
    };

    private String healthKey(Source source){
        return "health."+UUID.nameUUIDFromBytes(source.url.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private SearchBatch batch=new SearchBatch();
    private final ExecutorService disconnects=Executors.newSingleThreadExecutor();
    private void request(int number) {
        batch.cancel(disconnects);
        SearchBatch active=batch=new SearchBatch();
        main.removeCallbacks(refreshCards);
        int token=++epoch;
        pending=sources.size();
        failed=0;
        render(number==1);
        if (pending==0) return;
        String term=keyword;
        for (Source s:sources) active.submit(pool,()->{
            if (epoch!=token) return;
            try {
                String url=query(s,"pg",String.valueOf(number));
                if (!term.isEmpty()) url+="&wd="+java.net.URLEncoder.encode(term,"UTF-8");
                String id=healthKey(s);
                if(prefs.getLong(id+"until",0)>System.currentTimeMillis()){
                    runOnUiThread(()->received(token,null));
                    return;
                }
                try{
                    List<Film> items=searchResults(films(s,fetch(url,active)),term);
                    prefs.edit().remove(id).remove(id+"until").apply();
                    runOnUiThread(()->received(token,items));
                }catch(Exception e){
                    if(epoch!=token)return;
                    int count=prefs.getInt(id,0)+1;
                    prefs.edit().putInt(id,count).putLong(id+"until",System.currentTimeMillis()+VodLibrary.retryAfter(count)).apply();
                    throw e;
                }
            } catch (Exception e) { runOnUiThread(()->received(token,null)); }
        });
    }

    private void received(int token,List<Film> items) {
        if (epoch!=token) return;
        pending--;
        if (items==null) failed++;
        else for (Film f:items) {
            if (prefs.getBoolean("filter",true)&&restricted(f.type)) continue;
            List<Film> matches=grouped.get(f.key());
            if (matches==null) { matches=new ArrayList<>(); grouped.put(f.key(),matches); }
            boolean duplicate=false;
            for (Film old:matches) if (old.source.url.equals(f.source.url)&&old.id.equals(f.id)) duplicate=true;
            if (!duplicate) matches.add(f);
        }
        if (detailPage!=null || chart()) return;
        if (pending==0 || visible.isEmpty()) {
            main.removeCallbacks(refreshCards);
            render(false);
        } else if (!renderPending) {
            renderPending=true;
            main.postDelayed(refreshCards,180);
        }
    }

    private boolean renderPending;
    private void render(boolean reset) {
        main.removeCallbacks(refreshCards);
        renderPending=false;
        checkNow.setVisibility(mode==1?View.VISIBLE:View.GONE);
        updateFilter.setVisibility(mode==1?View.VISIBLE:View.GONE);
        updateFilter.setSelected(updatesOnly);
        updateFilter.setText(updatesOnly?"✓ 只看更新":"只看更新");
        int position=grid.getSelectedItemPosition();
        Film focused=!reset&&grid.hasFocus()&&position>=0&&position<visible.size()?visible.get(position):null;
        visible.clear();
        boolean movieTab=hasChart();
        Chart active=data(category);
        movieOrder.setVisibility(movieTab&&!filter.needsDetails()?View.VISIBLE:View.GONE);
        movieOrder.setText(localMovies?"豆瓣热门":"片源更新");
        if (chart()) visible.addAll(active.films);
        else for (List<Film> versions:grouped.values()) {
            Film f=versions.get(0);
            if (mode==1 && updatesOnly) {
                JSONObject row=saved.entries.get(f.key());
                if (row==null||!row.optBoolean("updated")) continue;
            }
            if (category.equals("全部")||category.equals(category(f.type))) visible.add(f);
        }
        boolean includeRankings=!filter.needsDetails()&&mode==0&&category.equals("全部")&&keyword.isEmpty();
        if (includeRankings && !sources.isEmpty()) {
            Set<String> listed=new HashSet<>();
            for (Film f:visible) listed.add(f.title+"|"+category(f.type));
            for (String kind:new String[]{"电影","剧集"}) {
                List<Film> leaders=data(kind).films;
                for (int i=0;i<Math.min(6,leaders.size());i++) {
                    Film f=leaders.get(i);
                    if (listed.add(f.title+"|"+kind)) visible.add(f);
                }
            }
        }
        if (mode==0&&!movieTab&&!category.equals("短剧")) heat.sort(visible);
        filter.apply(visible);
        if(mode==0&&!keyword.isEmpty())
            visible.sort(Comparator.comparingInt(f->relevance(f.title,keyword)));
        if(!expandedChart.isEmpty()){
            List<Film> rankedFilms=DiscoveryRows.all(expandedChart,visible);
            visible.clear();visible.addAll(rankedFilms);
        }
        filterButton.setText(filter.active()?"筛选 ✓":"筛选");
        boolean ranked=mode==0&&!visible.isEmpty()&&heat.rank(visible.get(0))!=Integer.MAX_VALUE;
        for (int i=0;i<tabs.getChildCount();i++) tabs.getChildAt(i).setSelected(i==(mode==0?0:mode+1));
        for (int i=0;i<7;i++) {
            Button b=(Button)filters.getChildAt(i);
            b.setSelected(category.equals(b.getText()));
        }
        String heading=mode==1?"我的收藏":mode==2?"观看历史":keyword.isEmpty()?(ranked?"豆瓣近期热门优先":"最近更新"):"搜索  ·  "+keyword;
        if (visible.isEmpty()&&pending==0)
            heading=sources.isEmpty()?"请在片源管理中启用片源":mode==0?"暂无结果，试试其他分类或加载更多":"当前分类还没有记录";
        if(mode==0&&!keyword.isEmpty()&&visible.isEmpty()&&pending==0&&!sources.isEmpty())
            heading=failed==sources.size()?"片源暂时无法连接，请稍后重试":"没有匹配的影片，试试更短的片名";
        if (mode==1&&saved.entries.isEmpty()) heading="在影片详情中选择「＋ 收藏」，即可在这里追剧";
        if (mode==2&&history.entries.isEmpty()) heading="看过的影片会保存在这里";
        if (mode==1 && updatesOnly) heading=visible.isEmpty()?"当前分类暂无更新":"最近有更新";
        if (movieTab) heading=localMovies?"片源更新":active.films.isEmpty()?
                (active.loading?"正在加载豆瓣热门…":"热门榜暂不可用，可切换片源更新"):"豆瓣热门"+(category.equals("动漫")?"动画电影":category.equals("纪录")?"纪录片":category);
        if (chart() && active.stale && !active.films.isEmpty()) heading+=" · 刷新失败，保留已有榜单";
        if (category.equals("短剧") && mode==0 && keyword.isEmpty()) heading="短剧 · 片源更新";
        updateFeature();
        if (filter.active()) heading=(visible.isEmpty()?"暂无匹配影片":chart()?"榜单筛选":mode==0?"片源筛选":"已筛选")+" · "+visible.size()+" 部";
        if(!expandedChart.isEmpty())heading=expandedChart+(visible.isEmpty()?" · 暂无匹配影片":"");
        status.setText(heading);
        counter.setText(visible.size()+" 部"+(pending>0?"    ·    正在加载 "+pending+" 个片源":"")
                +(failed>0?"    ·    "+failed+" 个片源未响应":""));
        if (mode!=0) counter.setText(visible.isEmpty()?"":visible.size()+" 部  ·  长按移除单条");
        more.setText(mode==0?"加载更多":mode==1?"清空收藏":"清空历史");
        more.setEnabled(pending==0);
        if (chart()) {
            counter.setText(visible.size()+" 部   ·   选择影片查看详情");
            more.setText(active.loading?"加载中":active.end?"已到底":active.films.isEmpty()?"重试":"加载更多");
            more.setEnabled(!active.loading&&!active.end);
        }
        renderRails(reset);
        if(reset&&grid.isAttachedToWindow())TvDesign.enter(discovery.isShown()?discovery:grid);
        cards.notifyDataSetChanged();
        if (!reset && focused!=null && focused.source==VodHeat.CHART && !visible.contains(focused)) {
            for (Film item:visible) if (VodChoice.matches(focused,item)) {
                focused=item;
                break;
            }
        }
        if (reset) grid.setSelection(0);
        else if (focused!=null && visible.contains(focused) && visible.indexOf(focused)!=position) grid.setSelection(visible.indexOf(focused));
    }

    private void library(int which) {
        expandedChart="";browseAll=false;
        epoch++;
        if (mode!=which) { filter=new VodLibrary(); updatesOnly=false; category="全部"; }
        mode=which;
        pending=failed=0;
        grouped.clear();
        for (Film f:(mode==1?saved:history).available(sources))
            grouped.put(f.key(),new ArrayList<>(Collections.singletonList(f)));
        render(true);
    }

    private void clearShelf() {
        new YingqiDialog.Builder(this).setMessage(mode==1?"清空影视收藏？":"清空观看历史和续播进度？")
                .setNegativeButton("取消",null).setPositiveButton("清空",(d,p)->{
                    if (mode==1) { saved.entries.clear(); prefs.edit().remove("saved").apply(); }
                    else { history.entries.clear(); recent=null; prefs.edit().remove("history").remove("film").remove("site").apply(); }
                    library(mode);
                }).show();
    }

    private final ExecutorService lookup=Executors.newFixedThreadPool(5);
    private final List<VodChoice> options=new ArrayList<>();
    private volatile int lookupId;
    private int remaining;
    private boolean choosing;
    private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());

    private boolean playOnMatch;
    private void playFeature(){
        Film pick=highlight;
        open(pick);
        playOnMatch=true;
        if(!routes.isEmpty()&&start.isEnabled()){playOnMatch=false;resumeSelected();}
    }
    private void open(Film f) {
        if(!discovery.hasFocus())returnPoster=null;
        playOnMatch=false;
        detailScore=f.score;
        int id=++lookupId;
        options.clear();
        alternatives.clear();
        openLine=0;
        JSONObject last=history.entries.get(f.key());
        if(last!=null&&last.optString("site").equals(f.source.url))openLine=Math.max(0,last.optInt("route",0));
        if (f.source!=VodHeat.CHART && grouped.containsKey(f.key())) alternatives.addAll(grouped.get(f.key()));
        if (f.source!=VodHeat.CHART && !alternatives.contains(f)) alternatives.add(0,f);
        remaining=sources.size();
        showDetail(f);
        choosing=f.source==VodHeat.CHART;
        if (remaining==0) { finishChoice(id); return; }
        if (choosing) main.postDelayed(()->finishChoice(id),14000);
        for (Source source:sources) {
            Film existing=null;
            for (Film v:alternatives) if (v.source.url.equals(source.url)) { existing=v; break; }
            final Film known=existing;
            if (source.url.equals(f.source.url)||prefs.getLong(healthKey(source)+"until",0)>System.currentTimeMillis()) {
                remaining--;continue;
            }
            lookup.execute(()->{
                if (id!=lookupId) return;
                long begin=android.os.SystemClock.elapsedRealtime();
                try {
                    Film match=known;
                    String json=null;
                    if (match==null) {
                        json=fetch(query(source,"wd",f.title));
                        for (Film item:films(source,json)) if (VodChoice.matches(f,item)) {
                            if (match!=null&&!match.year.equals(item.year)) return;
                            match=item;
                        }
                    }
                    if (match==null || id!=lookupId) return;
                    List<Line> found=json==null?Collections.emptyList():lines(json,match.id);
                    if (found.isEmpty()) {
                        String details=fetch(query(source,"ids",match.id));
                        found=lines(details,match.id);
                        for(Film full:films(source,details))if(full.id.equals(match.id)){match=full;break;}
                    }
                    if (found.isEmpty()) return;
                    Film film=match;
                    List<Line> routesFound=found;
                    long ms=android.os.SystemClock.elapsedRealtime()-begin;
                    runOnUiThread(()->{
                        if (id!=lookupId) return;
                        if (!alternatives.contains(film)) alternatives.add(film);
                        boolean first=options.isEmpty();
                        register(film,routesFound,ms);
                        if (choosing&&first) main.postDelayed(()->finishChoice(id),1400);
                        if (waiting) retryPlayback();
                    });
                } catch (Exception ignored) {
                } finally {
                    runOnUiThread(()->{
                        if (id!=lookupId) return;
                        if (--remaining==0 && options.isEmpty()) finishChoice(id);
                    });
                }
            });
        }
        if(remaining==0&&choosing)finishChoice(id);
    }

    private long routeStarted;
    private boolean rendered;
    private int stalls;
    private String metricKey(Film film,int index){return healthKey(film.source)+".route."+index+".";}
    private void startTiming(){
        routeStarted=android.os.SystemClock.elapsedRealtime();rendered=false;stalls=0;
    }
    private void notePerformance(boolean first){
        int at=currentIndex();
        if(at<0)return;
        String k=metricKey(current,at);
        int elapsed=first?(int)Math.min(60000,android.os.SystemClock.elapsedRealtime()-routeStarted):prefs.getInt(k+"start",0);
        if(!first)stalls++;
        prefs.edit().putInt(k+"start",elapsed).putInt(k+"stalls",stalls).putLong(k+"at",System.currentTimeMillis()).apply();
        for(VodChoice c:options)if(c.index==at&&current.source.url.equals(c.film.source.url)){
            c.stalls=stalls;c.firstFrame=elapsed;
        }
    }
    private int currentIndex(){
        for(VodChoice c:options)if(c.route()==line)return c.index;
        return routes.indexOf(line);
    }
    private void register(Film film,List<Line> found,long ms) {
        for (int n=0;n<found.size();n++) {
            VodChoice choice=new VodChoice(film,found,n,ms);
            String k=metricKey(film,n);
            if(System.currentTimeMillis()-prefs.getLong(k+"at",0)<86400000L){
                choice.firstFrame=prefs.getInt(k+"start",0);
                choice.stalls=prefs.getInt(k+"stalls",0);
            }
            JSONObject previous=history.entries.get(film.key());
            choice.remembered=previous!=null&&previous.optString("site").equals(film.source.url)
                    &&previous.optInt("route",-1)==n&&VodShelf.match(choice.route().labels,previous.optString("label"))>=0;
            options.add(choice);
            String url=choice.route().urls.get(0);
            if (film==selected||n>1||!url.toLowerCase(Locale.ROOT).contains(".m3u8")) continue;
            int id=lookupId;
            checks.execute(()->{
                if (id!=lookupId) return;
                try {
                    LineQuality q=LineQuality.probe(new LiveSource.Stream("",url,MimeTypes.APPLICATION_M3U8,null));
                    if (q!=null) {
                        resolutions.put(url,q.display());
                        runOnUiThread(()->choice.height=q.height);
                    }
                } catch (Exception ignored) { runOnUiThread(()->choice.failed=true); }
            });
        }
    }

    private void finishChoice(int id) {
        if (id!=lookupId||!choosing||detailPage==null||player!=null) return;
        choosing=false;
        VodChoice best=VodChoice.best(options,selected,"",Collections.emptySet());
        if (best==null && selected.source!=VodHeat.CHART) {
            start.setText("重新加载");
            start.setEnabled(true);
            start.setOnClickListener(v->open(selected));
            info.setText("没有匹配的备用线路，请重试或手动切源");
            return;
        }
        if (best==null) {
            info.setText("没有找到同名同类的可用线路，可手动搜索其他版本");
            start.setText("重试");
            start.setEnabled(true);
            start.setOnClickListener(v->open(selected));
            return;
        }
        for (VodChoice choice:options) if (!choice.film.year.equals(best.film.year)) {
            info.setText("发现不同年份的同名作品，请手动选择");
            start.setText("选择版本");
            start.setEnabled(true);
            start.setOnClickListener(v->{
                List<VodChoice> versions=new ArrayList<>(options);
                List<String> names=new ArrayList<>();
                for(VodChoice option:versions)names.add(option.film.title+"   "+
                        (option.film.year.isEmpty()?"年份未知":option.film.year)+"   "+option.film.source.name);
                new YingqiDialog.Builder(this).setTitle("选择版本").setItems(names.toArray(new String[0]),(d,n)->{
                    VodChoice chosen=versions.get(n);
                    openLine=chosen.index;
                    showDetail(chosen.film);
                }).show();
            });
            return;
        }
        openLine=best.index;
        showDetail(best.film);
    }

    private List<Line> knownLines(Film film) throws Exception {
        return lines(fetch(query(film.source,"ids",film.id)),film.id);
    }

    private void showDetail(Film f) {
        choosing=false;
        selected=f;
        JSONObject tracked=saved.entries.get(f.key());
        if (tracked!=null && tracked.remove("updated")!=null)
            prefs.edit().putString("saved",saved.json()).apply();
        int token=++detailToken;
        routes=Collections.emptyList();
        reversed=false;
        detailPage=box(false);
        backdrop(detailPage);
        boolean narrow=getResources().getConfiguration().screenWidthDp<540;
        int inset=narrow?12:24;
        detailPage.setPadding(px(inset),px(18),px(inset),px(18));
        LinearLayout art=box(true);
        ImageView cover=new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(surface(this,PANEL,0,14,0));
        cover.setClipToOutline(true);
        detailCover=cover;
        poster(cover,f);
        int h=Math.min(318,getResources().getConfiguration().screenHeightDp-110);
        art.addView(cover,px(h*7/10),px(h));
        if(!narrow)detailPage.addView(art);
        LinearLayout pane=box(true);
        pane.setPadding(narrow?0:px(24),0,0,0);
        detailPage.addView(pane,new LinearLayout.LayoutParams(0,-1,1));
        if(detailScore.isEmpty())detailScore=f.score;
        TextView heading=label(f.title,24,TEXT,true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        heading.setSelected(true);
        heading.setOnClickListener(v->castDetails(f));
        pane.addView(heading,-1,px(38));
        pane.addView(label(f.meta+"    "+f.remark+(detailScore.isEmpty()?"":"   ★ "+detailScore)+(f.director.isEmpty()?"":"   导演 "+f.director),14,ACCENT,false),-1,px(24));
        TextView castLine=label("",13,MUTED,false);
        if(getResources().getConfiguration().screenHeightDp>=400)pane.addView(castLine,-1,px(22));
        castLine.setVisibility(f.cast.isEmpty()?View.GONE:View.VISIBLE);
        castLine.setText("主演   "+f.cast);
        TextView bio=text(this,f.summary.isEmpty()?"暂无简介":f.summary,13,MUTED);
        bio.setMaxLines(2);
        bio.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bio.setPadding(0,px(4),0,px(5));
        if (getResources().getConfiguration().screenHeightDp>=400) pane.addView(bio);
        LinearLayout buttons=box(false);
        start=chip(buttons,"正在加载",this::resumeSelected);
        start.setEnabled(false);
        start.setSelected(true);
        Button save=chip(buttons,saved.entries.containsKey(f.key())?"取消收藏":"＋ 收藏",()->{});
        save.setOnClickListener(v->{
            try {
                if (saved.entries.remove(f.key())==null) saved.put(f,"",0);
                save.setText(saved.entries.containsKey(f.key())?"取消收藏":"＋ 收藏");
                prefs.edit().putString("saved",saved.json()).apply();
                cards.notifyDataSetChanged();
            } catch (Exception ignored) {}
        });
        if (f.source==VodHeat.CHART) {
            save.setVisibility(View.GONE);
            chip(buttons,"手动搜索",()->{ leaveDetail(); search(f.title); });
        } else chip(buttons,"切换片源",this::chooseSource);
        chip(buttons,"演职员与简介",()->heading.performClick());
        chip(buttons,"相关推荐",()->related(f));
        if(!f.director.isEmpty()||!f.cast.isEmpty())chip(buttons,"同导演 / 演员",()->{
            Set<String> names=new LinkedHashSet<>();
            for(String person:(f.director+","+f.cast).split("[,，、/|]")){
                if(!person.trim().isEmpty()&&!person.trim().equals("未知"))names.add(person.trim());
            }
            String[] items=names.toArray(new String[0]);
            new YingqiDialog.Builder(this).setTitle("搜索其他作品").setSingleChoiceItems(items,-1,(d,i)->{
                d.dismiss();leaveDetail();search(items[i]);
            }).show();
        });
        chip(buttons,"返回",this::leaveDetail);
        pane.addView(strip(buttons),-1,px(48));
        linesBar=box(false);
        pane.addView(strip(linesBar),-1,px(44));
        info=label("正在获取选集…",13,MUTED,false);
        pane.addView(info,-1,px(28));
        episodes=new GridView(this);
        episodes.setNumColumns(narrow?3:Math.max(3,(getResources().getConfiguration().screenWidthDp-h*7/10-80)/100));
        episodes.setHorizontalSpacing(px(6)); episodes.setVerticalSpacing(px(6));
        episodes.setSelector(new android.graphics.drawable.ColorDrawable(0));
        episodes.setOnItemClickListener((parent,v,i,id)->play(f,line,reversed?line.urls.size()-1-i:i,0));
        pane.addView(episodes,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(detailPage);
        TvDesign.enter(detailPage);
        if (f.source==VodHeat.CHART) {
            start.setText("匹配中");
            info.setText("正在查找同名影片并检测线路…");
            buttons.getChildAt(2).requestFocus();
            return;
        }
        save.requestFocus();
        List<Line> cached=null;
        for (VodChoice choice:options) if (choice.film==f) { cached=choice.lines; break; }
        final List<Line> existing=cached;
        if (existing!=null) {
            displayRoutes(f,token,save,existing);
            return;
        }
        lookup.execute(()->{
            try {
                long begin=android.os.SystemClock.elapsedRealtime();
                String details=fetch(query(f.source,"ids",f.id));
                List<Line> found=lines(details,f.id);
                for(Film richer:films(f.source,details))if(f.id.equals(richer.id)){
                    runOnUiThread(()->{
                        if(detailToken!=token)return;
                        if(!richer.cast.isEmpty()){
                            castLine.setVisibility(View.VISIBLE);
                            castLine.setText("主演   "+richer.cast);
                            heading.setOnClickListener(v->castDetails(richer));
                        }
                        if(!richer.summary.isEmpty())bio.setText(richer.summary);
                    });
                    break;
                }
                long elapsed=android.os.SystemClock.elapsedRealtime()-begin;
                runOnUiThread(()->{
                    if (detailToken!=token) return;
                    register(f,found,elapsed);
                    displayRoutes(f,token,save,found);
                });
            } catch (Exception e) { runOnUiThread(()->{if (token==detailToken) unavailable();}); }
        });
    }

    private void displayRoutes(Film f,int token,Button save,List<Line> found) {
        if (detailToken!=token) return;
        if (found.isEmpty()) { unavailable(); return; }
        routes=found;
        for (int i=0;i<routes.size();i++) {
            int n=i;
            String k=metricKey(f,n);
            int elapsed=prefs.getInt(k+"start",0);
            boolean recent=System.currentTimeMillis()-prefs.getLong(k+"at",0)<86400000L;
            String speed=recent&&elapsed>0?String.format(Locale.ROOT," · 首帧 %.1fs · 卡顿 %d",elapsed/1000.0,prefs.getInt(k+"stalls",0)):"";
            String prefix=f.source.name+"  ·  线路 "+(n+1)+speed;
            Button route=chip(linesBar,prefix,()->selectLine(n));
            quality(found.get(n).urls.get(0),q->{
                if (token!=detailToken) return;
                route.setText(prefix+"  "+q);
                for (VodChoice option:options) if (option.film==f&&option.index==n) {
                    java.util.regex.Matcher dimensions=java.util.regex.Pattern.compile("×([0-9]{2,5})").matcher(q);
                    if (dimensions.find()) option.height=Integer.parseInt(dimensions.group(1));
                }
            });
        }
        reverse=chip(linesBar,"倒序",()->{
            reversed=!reversed;
            reverse.setText(reversed?"正序":"倒序");
            selectLine(selectedLine);
        });
        selectLine(Math.min(openLine,routes.size()-1)); openLine=0;
        if (save.hasFocus()) start.requestFocus();
        if(playOnMatch&&player==null&&hasWindowFocus()&&start.isEnabled()){
            playOnMatch=false;resumeSelected();
        }
    }

    private void unavailable() {
        VodChoice fallback=VodChoice.best(options,selected,"",Collections.emptySet());
        if (fallback!=null) { openLine=fallback.index; showDetail(fallback.film); return; }
        if (remaining>0) {
            choosing=true;
            int id=lookupId;
            main.postDelayed(()->finishChoice(id),14000);
            info.setText("当前线路不可用，正在匹配其他片源…");
            return;
        }
        start.setText("重新加载");
        start.setEnabled(true);
        start.setOnClickListener(v->showDetail(selected));
        info.setText("当前线路不可用，请重试或切换片源。");
    }

    private final ExecutorService checks=Executors.newFixedThreadPool(3);
    private final Map<String,String> resolutions=new ConcurrentHashMap<>();
    private CinemaControls controls;
    private String actual="";
    private boolean changedSource;

    private void quality(String url,java.util.function.Consumer<String> show) {
        String cached=resolutions.get(url);
        if (cached!=null) { show.accept(cached); return; }
        checks.execute(()->{
            String result="画质未知";
            try {
                if (url.toLowerCase(Locale.ROOT).contains(".m3u8")) {
                    LineQuality q=LineQuality.probe(new LiveSource.Stream("",url,MimeTypes.APPLICATION_M3U8,null));
                    if (q!=null) {
                        result=q.display();
                        if (resolutions.size()>200) resolutions.clear();
                        resolutions.put(url,result);
                    }
                }
            } catch (Exception ignored) {}
            String value=result;
            runOnUiThread(()->{ if (!isDestroyed()) show.accept(value); });
        });
    }

    private void nowPlaying() {
        if (player==null || player.getCurrentMediaItemIndex()>=line.labels.size()) return;
        controls.identify(current.title,line.labels.get(player.getCurrentMediaItemIndex()),current.source.name,actual);
    }

    private void side(YingqiDialog dialog) {
        dialog.show();
        Window window=dialog.getWindow();
        window.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        window.setLayout(Math.min(px(420),getResources().getDisplayMetrics().widthPixels*2/3),-1);
        TvDesign.frost(window,25);
        window.setDimAmount(0.15f);
        TvDesign.slideIn(window,px(14));
    }

    private final class EpisodeRow extends LinearLayout implements Checkable {
        final ImageView shot=new ImageView(VodActivity.this);
        final TextView caption=label("",15,TEXT,true);
        final TextView percent=label("",12,MUTED,false);
        final ProgressBar bar=new ProgressBar(VodActivity.this,null,android.R.attr.progressBarStyleHorizontal);
        boolean checked;
        int index;
        EpisodeRow(){
            super(VodActivity.this);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(px(8),px(6),px(14),px(6));
            setLayoutParams(new AbsListView.LayoutParams(-1,px(65)));
            shot.setScaleType(ImageView.ScaleType.CENTER_CROP);
            shot.setBackground(surface(getContext(),PANEL,0,9,0));
            shot.setClipToOutline(true);
            addView(shot,px(86),px(49));
            LinearLayout copy=box(true);
            copy.setGravity(Gravity.CENTER_VERTICAL);
            copy.setPadding(px(12),0,px(10),0);
            copy.addView(caption,-1,px(26));
            copy.addView(bar,-1,px(7));
            addView(copy,new LinearLayout.LayoutParams(0,-1,1));
            addView(percent);
            android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_selected},surface(getContext(),WHITE,0,16,0));
            bg.addState(new int[]{android.R.attr.state_activated},surface(getContext(),FOCUS,0,16,0));
            bg.addState(new int[]{},surface(getContext(),0x15ffffff,0,16,0));
            setBackground(bg);
        }
        @Override public void setChecked(boolean on){checked=on;setActivated(on);colors();}
        @Override public boolean isChecked(){return checked;}
        @Override public void toggle(){setChecked(!checked);}
        @Override public void setSelected(boolean on){super.setSelected(on);colors();}
        private void colors(){
            if(caption==null)return;
            caption.setTextColor(isSelected()?INK:TEXT);
            percent.setTextColor(isSelected()?INK:checked?WHITE:MUTED);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(isSelected()?FOCUS:WHITE));
            bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(isSelected()?0x22000000:0x42ffffff));
        }
        void bind(int i,Film film,Line original,ExoPlayer session){
            index=i;
            boolean playing=i==session.getCurrentMediaItemIndex();
            String name=original.labels.get(i);
            caption.setText(name);
            int watched=playing&&session.getDuration()>0?(int)(session.getCurrentPosition()*100/session.getDuration()):history.watched(film,name);
            percent.setText(playing?"播放中":watched>0?watched+"%":"");
            bar.setVisibility(watched>0||playing?VISIBLE:GONE);
            bar.setProgress(watched);
            poster(shot,film);
            if(playing)post(()->{
                if(index==i&&player==session&&isAttachedToWindow())controls.episodeImage(shot,original.urls.get(i),true);
            });
        }
    }

    private void pickEpisode() {
        ExoPlayer session=player;
        int at=session.getCurrentMediaItemIndex();
        java.util.function.IntConsumer go=i->{
            if(session!=player || i<0 || i>=session.getMediaItemCount())return;
            stopWaiting();
            attempted.clear();
            checkpoint();
            session.seekTo(i,0);
            session.prepare();
            session.play();
            nowPlaying();
        };
        LinearLayout header=box(true);
        LinearLayout shortcuts=box(false);
        Button previous=chip(shortcuts,"上一集",()->{});
        Button next=chip(shortcuts,"下一集",()->{});
        previous.setEnabled(at>0);
        next.setEnabled(at+1<line.labels.size());
        for(Button button:new Button[]{previous,next}){
            LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)button.getLayoutParams();
            lp.width=0;
            lp.weight=1;
            lp.height=px(41);
            if(!button.isEnabled())button.setAlpha(.4f);
        }
        next.setLayoutParams(new LinearLayout.LayoutParams(0,px(41),1));
        header.addView(shortcuts);
        TextView hint=label("↓  定位当前集     左右键回到切集按钮",12,MUTED,false);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(hint,-1,px(32));
        boolean multiple=line.labels.size()>1;
        if(!multiple) header.setVisibility(View.GONE);
        Line original=line;
        YingqiDialog dialog=new YingqiDialog.Builder(this).setTitle(current.title+" · "+line.labels.get(at))
                .setListHeader(header)
                .customRows().setSingleChoiceItems(new ArrayAdapter<String>(this,0,original.labels){
                    @Override public View getView(int i,View old,ViewGroup parent){
                        EpisodeRow row=old instanceof EpisodeRow?(EpisodeRow)old:new EpisodeRow();
                        row.bind(i,current,original,session);
                        return row;
                    }
                },at,(d,i)->{
                    d.dismiss();
                    if(original==line)go.accept(i);
                }).create();
        ListView list=dialog.getListView();
        list.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> parent){}
            public void onItemSelected(AdapterView<?> parent,View v,int i,long id){
                if(!(v instanceof EpisodeRow)||i==at)return;
                EpisodeRow row=(EpisodeRow)v;
                list.postDelayed(()->{
                    if(dialog.isShowing()&&session==player&&row.index==i&&list.getSelectedView()==row)
                        controls.episodeImage(row.shot,original.urls.get(i),false);
                },650);
            }
        });
        previous.setOnClickListener(v->{dialog.dismiss();if(original==line)go.accept(at-1);});
        next.setOnClickListener(v->{dialog.dismiss();if(original==line)go.accept(at+1);});
        Button first=next.isEnabled()?next:previous;
        dialog.setOnKeyListener((d,key,event)->{
            if(!multiple || event.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(shortcuts.hasFocus()&&key==KeyEvent.KEYCODE_DPAD_DOWN){
                if(event.getRepeatCount()==0){
                    list.requestFocus();
                    list.setSelectionFromTop(at,at==0?0:px(70));
                }
                return true;
            }
            if(list.hasFocus()&&(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)){
                Button target=key==KeyEvent.KEYCODE_DPAD_LEFT?previous:next;
                (target.isEnabled()?target:first).requestFocus();
                return true;
            }
            return false;
        });
        Player.Listener keepCurrent=new Player.Listener(){
            @Override public void onMediaItemTransition(MediaItem item,int reason){
                if(dialog.isShowing())dialog.dismiss();
            }
        };
        session.addListener(keepCurrent);
        dialog.setOnDismissListener(d->{if(player==session)session.removeListener(keepCurrent);});
        side(dialog);
        list.setSelectionFromTop(at,at==0?0:px(70));
        if(multiple) first.requestFocus();
        else list.requestFocus();
    }

    private List<MediaItem> playlist(Film film,Line route) {
        List<MediaItem> items=new ArrayList<>();
        for (int i=0;i<route.urls.size();i++) {
            MediaMetadata data=new MediaMetadata.Builder().setTitle(film.title+" · "+route.labels.get(i)).build();
            items.add(new MediaItem.Builder().setUri(route.urls.get(i)).setMediaMetadata(data).build());
        }
        return items;
    }

    private void chooseSource() {
        ExoPlayer session=player;
        Film base=session==null?selected:current;
        int episode=session==null?-1:session.getCurrentMediaItemIndex();
        JSONObject record=history.entries.get(base.key());
        String wanted=session==null?(record==null?"":record.optString("label")):line.labels.get(episode);
        LinearLayout body=box(true);
        body.setPadding(px(14),px(12),px(14),px(12));
        ScrollView pane=new ScrollView(this);
        pane.addView(body);
        YingqiDialog dialog=new YingqiDialog.Builder(this).setTitle("选择片源  "+wanted).setView(pane).create();
        side(dialog);
        for (Source source:sources) {
            Film known=null;
            for (Film v:alternatives) if (v.source.url.equals(source.url)) { known=v; break; }
            Film candidate=known;
            TextView state=label(source.name+"   正在检测…",14,MUTED,false);
            body.addView(state,-1,px(36));
            LinearLayout section=box(true);
            body.addView(section);
            pool.execute(()->{
                if (!dialog.isShowing()) return;
                long begin=android.os.SystemClock.elapsedRealtime();
                try {
                    Film match=candidate;
                    if (match==null) for (Film item:films(source,fetch(query(source,"wd",base.title))))
                        if (item.key().equals(base.key())) { match=item; break; }
                    if (match==null) {
                        runOnUiThread(()->state.setText(source.name+"   未找到同版影片")); return;
                    }
                    Film film=match;
                    List<Line> found=lines(fetch(query(source,"ids",film.id)),film.id);
                    long elapsed=android.os.SystemClock.elapsedRealtime()-begin;
                    runOnUiThread(()->{
                        if (!dialog.isShowing()||session!=player) return;
                        state.setText(source.name+(found.isEmpty()?"   无可用线路":"   接口 "+elapsed+" ms"));
                        if (!alternatives.contains(film)) alternatives.add(film);
                        for (int i=0;i<found.size();i++) {
                            int n=i;
                            Line route=found.get(i);
                            int index=wanted.isEmpty()?0:VodShelf.match(route.labels,wanted);
                            String prefix="线路 "+(n+1)+"   "+route.labels.size()+" 集   ";
                            Button b=chip(section,prefix+"检测中",()->{
                                if (session!=player) return;
                                dialog.dismiss();
                                if (session==null) { openLine=n; showDetail(film); return; }
                                int at=VodShelf.match(route.labels,line.labels.get(session.getCurrentMediaItemIndex()));
                                if (at<0) { UiFeedback.show(this,"未匹配当前集，已保留原线路",2600); return; }
                                if(incompatible.contains(route.urls.get(at))){
                                    UiFeedback.show(this,"该线路时长不符，请选择其他线路",2600);return;
                                }
                                long position=session.getCurrentPosition();
                                boolean resume=session.getPlayWhenReady()||session.getPlayerError()!=null;
                                checkpoint();
                                rememberRoute();
                                stopWaiting();
                                attempted.clear();
                                openLine=n;
                                current=film;
                                line=route;
                                actual="";
                                changedSource=true;
                                session.setMediaItems(playlist(film,route),at,position);
                                session.prepare();
                                session.setPlayWhenReady(resume);
                                nowPlaying();
                            });
                            b.getLayoutParams().width=-1;
                            if (session!=null && index<0) {
                                b.setText(prefix+"无此集"); b.setEnabled(false); continue;
                            }
                            String url=route.urls.get(Math.max(index,0));
                            if (session!=null && url.equals(line.urls.get(episode))) {
                                b.setSelected(true);
                                if (!actual.isEmpty()) { b.setText(prefix+actual+"  当前"); continue; }
                            }
                            quality(url,value->b.setText(prefix+value));
                        }
                    });
                } catch (Exception e) { runOnUiThread(()->state.setText(source.name+"   检测失败")); }
            });
        }
    }
    private int openLine;

    private void selectLine(int pos) {
        selectedLine=pos;
        line=routes.get(pos);
        for (int i=0;i<routes.size();i++) linesBar.getChildAt(i).setSelected(i==pos);
        JSONObject last=history.entries.get(selected.key());
        int match=last==null?-1:VodShelf.match(line.labels,last.optString("label"));
        start.setEnabled(true);
        start.setText(match<0?"立即播放":"续播  "+clock(last.optLong("ms")));
        info.setText("选集   ·   共 "+line.urls.size()+" 集"+(match<0?"":"     上次观看  "+line.labels.get(match)));
        List<String> labels=new ArrayList<>(line.labels);
        if (reversed) Collections.reverse(labels);
        episodes.setAdapter(new ArrayAdapter<String>(this,0,labels){
            @Override public View getView(int p,View recycled,ViewGroup parent) {
                TextView t=label(getItem(p),13,TEXT,false);
                t.setGravity(Gravity.CENTER);
                t.setLayoutParams(new AbsListView.LayoutParams(-1,px(getResources().getBoolean(R.bool.mobile_app)?46:38)));
                android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
                bg.addState(new int[]{android.R.attr.state_selected},surface(VodActivity.this,WHITE,0,14,0));
                bg.addState(new int[]{},surface(VodActivity.this,getItem(p).equals(last==null?"":last.optString("label"))?FOCUS:0x22ffffff,0,14,0));
                t.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_selected},{}},new int[]{INK,TEXT}));
                t.setBackground(bg);
                return t;
            }
        });
    }

    private void resumeSelected() {
        JSONObject last=history.entries.get(selected.key());
        int match=last==null?-1:VodShelf.match(line.labels,last.optString("label"));
        play(selected,line,Math.max(0,match),match<0?0:last.optLong("ms"));
    }

    private void leaveDetail() {
        playOnMatch=false;
        detailToken++;
        lookupId++;
        choosing=false;
        detailCover=null;
        detailPage=null;
        if(layoutDirty)buildHome();
        main.post(checkTheme);
        setContentView(page);
        readRecent();
        int position=grid.getSelectedItemPosition();
        if (mode!=0) library(mode); else render(false);
        if(discovery.isShown()){
            if(returnPoster!=null&&returnPoster.isAttachedToWindow())returnPoster.requestFocus();
            else featured.requestFocus();
            returnPoster=null;
            return;
        }
        grid.requestFocus();
        if (position>=0 && position<visible.size()) grid.setSelection(position);
    }

    private List<long[]> breaks=Collections.emptyList();
    private int manifestGeneration;
    private final Runnable skipBreak=new Runnable(){
        @Override public void run() {
            if (player==null||breaks.isEmpty()) return;
            if (player.isPlaying() && prefs.getBoolean("skipAds",true)) {
                long position=player.getCurrentPosition();
                for (long[] span:breaks) if (position>=span[0]&&position<span[1]) {
                    player.seekTo(span[1]);
                    break;
                }
            }
            screen.postDelayed(this,400);
        }
    };

    private void checkBreaks() {
        int token=++manifestGeneration;
        screen.removeCallbacks(skipBreak);
        breaks=Collections.emptyList();
        Object manifest=player.getCurrentManifest();
        if (!(manifest instanceof androidx.media3.exoplayer.hls.HlsManifest)) return;
        androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist media=
                ((androidx.media3.exoplayer.hls.HlsManifest)manifest).mediaPlaylist;
        if (!media.hasEndTag||!secure(media.baseUri)||!media.tags.toString().contains("#EXT-X-CUE-OUT")) return;
        checks.execute(()->{
            try {
                List<long[]> spans=VodBreaks.parse(fetch(media.baseUri),media.durationUs/1000);
                runOnUiThread(()->{
                    if (token!=manifestGeneration||player==null||isDestroyed()) return;
                    breaks=spans;
                    skipBreak.run();
                });
            } catch (Exception ignored) {}
        });
    }

    private final Set<String> attempted=new HashSet<>();
    private boolean waiting;
    private final Runnable stalled=()->{
        if (player!=null && player.getPlaybackState()==Player.STATE_BUFFERING && player.getPlayWhenReady())
            retryPlayback();
    };
    private final FrameWatch watch=new FrameWatch();
    private boolean resumeFilm;
    private long expectedDuration;
    private final Set<String> incompatible=new HashSet<>();
    private final class PreviousRoute {
        final Film film=current;
        final Line route=line;
        final int episode=player.getCurrentMediaItemIndex(),number=openLine;
        final long position=player.getCurrentPosition();
        final boolean resume=player.getPlayWhenReady(),changed=changedSource;
    }
    private PreviousRoute previousRoute;
    private void rememberRoute(){
        if(previousRoute!=null||player.getDuration()<=0)return;
        previousRoute=new PreviousRoute();
        expectedDuration=player.getDuration();
    }
    private void clearGuard(){
        previousRoute=null;
        expectedDuration=0;
    }
    private void rejectRoute(ExoPlayer session){
        PreviousRoute old=previousRoute;
        incompatible.add(line.urls.get(session.getCurrentMediaItemIndex()));
        session.pause();
        clearGuard();
        stopWaiting();
        attempted.clear();
        current=old.film;line=old.route;openLine=old.number;changedSource=old.changed;
        session.setMediaItems(playlist(current,line),old.episode,old.position);
        session.prepare();
        session.setPlayWhenReady(old.resume);
        nowPlaying();
        UiFeedback.show(this,"片源时长不符，已恢复原线路和播放进度",3400);
    }
    private void failure(){
        if(player==null)return;
        stopWaiting();
        if(player.getPlayerError()==null)player.stop();
        controls.error();
    }
    private final Runnable giveUp=()->{
        if (waiting && player!=null) {
            waiting=false;
            failure();
        }
    };

    private void stopWaiting() {
        waiting=false;
        main.removeCallbacks(stalled);
        main.removeCallbacks(giveUp);
    }

    private void retryPlayback() {
        if (player==null) return;
        int index=player.getCurrentMediaItemIndex();
        if (index<0||index>=line.labels.size()) return;
        String label=line.labels.get(index);
        attempted.add(line.urls.get(index));
        Set<String> excluded=new HashSet<>(attempted);
        excluded.addAll(incompatible);
        VodChoice next=VodChoice.best(options,current,label,excluded);
        if (next==null || attempted.size()>=5) {
            if (remaining>0 && !waiting && attempted.size()<5) {
                waiting=true;
                main.postDelayed(giveUp,6000);
            } else if(!waiting)failure();
            return;
        }
        stopWaiting();
        int at=VodShelf.match(next.route().labels,label);
        long position=player.getCurrentPosition();
        boolean resume=player.getPlayWhenReady();
        checkpoint();
        rememberRoute();
        current=next.film;
        line=next.route();
        openLine=next.index;
        actual="";
        changedSource=true;
        player.setMediaItems(playlist(current,line),at,position);
        player.prepare();
        player.setPlayWhenReady(resume);
        nowPlaying();
        UiFeedback.show(this,"已切换到 "+current.source.name+" · 线路 "+(openLine+1),2600);
    }

    private VodMedia media;
    private boolean introChecked,cancelNext;
    private Button countdown;
    private void cancelCountdown(){
        cancelNext=true;
        countdown.setVisibility(View.GONE);
        media.approachingNext=false;
        player.setPauseAtEndOfMediaItems(true);
        UiFeedback.show(this,"本集结束后暂停",2100);
    }
    private final Runnable playbackTick=new Runnable(){
        public void run(){
            ExoPlayer p=player;
            if(p==null||!p.isPlaying())return;
            long duration=p.getDuration(),at=p.getCurrentPosition();
            String key=current.key();
            long head=prefs.getInt("intro."+key,0)*1000L,tail=prefs.getInt("outro."+key,0)*1000L;
            if(duration>0){
                if(!introChecked){
                    introChecked=true;
                    if(head>0&&at<1500&&head+tail+5000<duration&&p.isCurrentMediaItemSeekable())p.seekTo(head);
                }
                boolean next=!cancelNext && p.hasNextMediaItem() && prefs.getBoolean("autoplay",true);
                long end=duration-(duration>head+tail+5000?tail:0);
                long left=(long)((end-at)/Math.max(.25f,p.getPlaybackParameters().speed));
                if(next && left>0 && left<=10000){
                    countdown.setText("下一集  "+((left+999)/1000)+" 秒    ·    返回取消");
                    countdown.setVisibility(View.VISIBLE);
                }else countdown.setVisibility(View.GONE);
                media.approachingNext=next&&duration-at<=45000;
                if(tail>0&&duration>head+tail+5000&&at>=duration-tail){
                    if(next)p.seekToNextMediaItem();
                    else if(p.isCurrentMediaItemSeekable()){p.pause();p.seekTo(duration);controls.show(false);}
                }
            }
            main.removeCallbacks(this);
            if(p==player&&p.isPlaying())main.postDelayed(this,750);
        }
    };
    private boolean resumeFile;
    private void subtitleFile(){
        resumeFile=player.getPlayWhenReady();
        try{
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),35);
        }catch(ActivityNotFoundException e){UiFeedback.show(this,"设备没有文件选择器",2600);}
    }
    private void importSubtitle(Intent data){
        android.net.Uri uri=data==null?null:data.getData();
        if(uri==null||!"content".equals(uri.getScheme()))return;
        String name=uri.toString();
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)name=c.getString(0);
        }catch(Exception ignored){}
        String ext=name.toLowerCase(Locale.ROOT);
        String mime=ext.endsWith(".srt")?MimeTypes.APPLICATION_SUBRIP:ext.endsWith(".vtt")?MimeTypes.TEXT_VTT:
                ext.endsWith(".ssa")||ext.endsWith(".ass")?MimeTypes.TEXT_SSA:null;
        if(mime==null){UiFeedback.show(this,"请选择 SRT、VTT、SSA 或 ASS 字幕",2600);return;}
        int index=player.getCurrentMediaItemIndex();
        long position=player.getCurrentPosition();
        List<MediaItem> items=playlist(current,line);
        MediaItem.SubtitleConfiguration file=new MediaItem.SubtitleConfiguration.Builder(uri).setMimeType(mime)
                .setLabel("外挂字幕").setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build();
        items.set(index,items.get(index).buildUpon().setSubtitleConfigurations(Collections.singletonList(file)).build());
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).build());
        player.setMediaItems(items,index,position);
        player.prepare();
    }
    private void play(Film f,Line l,int pos,long ms) {
        playOnMatch=false;
        attempted.clear();
        current=f;
        line=l;
        RoomLoadingView.LineTransfer transfer=new RoomLoadingView.LineTransfer();
        RoomLoadingView loading=new RoomLoadingView(this);
        loading.setTransfer(transfer);
        androidx.media3.datasource.DefaultDataSource.Factory data=
                new androidx.media3.datasource.DefaultDataSource.Factory(this).setTransferListener(transfer);
        media=new VodMedia(lowMemory());
        introChecked=false;
        ExoPlayer session=new ExoPlayer.Builder(this)
                .setLoadControl(media)
                .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(data))
                .build();
        player=session;
        screen=new PlayerView(this);
        screen.setPlayer(player);
        screen.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        screen.setUseController(false);
        screen.setFocusable(true);
        screen.setKeepScreenOn(true);
        FrameLayout stage=new FrameLayout(this);
        stage.addView(screen,-1,-1);
        actual="";
        CinemaControls overlay=new CinemaControls(this,session,screen,transfer,f.key(),this::pickEpisode,this::chooseSource,this::closeVideo,this::subtitleFile);
        controls=overlay;
        stage.addView(overlay,-1,-1);
        cancelNext=false;
        countdown=new Button(this);
        countdown.setTextColor(0xffffffff);
        countdown.setBackground(TvDesign.overlay(this,20));
        countdown.setTextSize(15);
        countdown.setPadding(px(18),0,px(18),0);
        countdown.setVisibility(View.GONE);
        countdown.setOnClickListener(v->cancelCountdown());
        FrameLayout.LayoutParams badge=new FrameLayout.LayoutParams(-2,px(44),Gravity.END|Gravity.TOP);
        badge.setMargins(px(20),px(24),px(26),0);
        stage.addView(countdown,badge);
        stage.addView(loading,new FrameLayout.LayoutParams(px(132),-2,Gravity.CENTER));
        screen.setOnClickListener(v->overlay.show(false));
        setContentView(stage);
        screen.requestFocus();
        clearGuard();incompatible.clear();
        watch.start(session,this::retryPlayback);
        startTiming();
        session.setMediaItems(playlist(f,l),pos,ms);
        nowPlaying();
        player.addListener(new Player.Listener(){
            @Override public void onIsPlayingChanged(boolean playing) {
                if (player!=session) return;
                main.removeCallbacks(progressTick);
                main.removeCallbacks(playbackTick);
                if (playing) {main.postDelayed(progressTick,30000);main.post(playbackTick);}
                else if (session.getPlaybackState()==Player.STATE_READY) checkpoint();
            }
            @Override public void onPlaybackStateChanged(int state) {
                if (player!=session) return;
                main.removeCallbacks(stalled);
                if (state==Player.STATE_BUFFERING){
                    if(rendered&&session.getPlayWhenReady()){
                        long generation=routeStarted;
                        main.postDelayed(()->{
                            if(player==session&&generation==routeStarted&&session.getPlayWhenReady()
                                &&session.getPlaybackState()==Player.STATE_BUFFERING)notePerformance(false);
                        },900);
                    }
                    main.postDelayed(stalled,12000);
                }
                if(state==Player.STATE_READY){
                    stopWaiting();
                    if(previousRoute!=null&&DiscoveryRows.mismatch(expectedDuration,session.getDuration())){
                        rejectRoute(session);
                        return;
                    }
                    clearGuard();
                }
                loading.setLoading(state==Player.STATE_BUFFERING);
                if (state==Player.STATE_READY) overlay.ready();
                if (state==Player.STATE_ENDED) overlay.show(false);
            }
            @Override public void onRenderedFirstFrame() {
                if (player==session) {
                    if(!rendered){rendered=true;notePerformance(true);}
                    checkBreaks();overlay.previewFrame();
                }
                android.util.Log.i("YingqiCinema","First frame rendered");
            }
            @Override public void onMediaItemTransition(MediaItem item,int reason) {
                if(player==session){
                    startTiming();
                    introChecked=false;media.approachingNext=false;
                    countdown.setVisibility(View.GONE);
                    cancelNext=false;
                    session.setPauseAtEndOfMediaItems(!prefs.getBoolean("autoplay",true));
                }
                if (player==session && reason!=Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                    stopWaiting();
                    attempted.clear();clearGuard();incompatible.clear();
                }
                if (player==session) { manifestGeneration++; breaks=Collections.emptyList(); actual=""; nowPlaying(); }
            }
            @Override public void onVideoSizeChanged(VideoSize size) {
                if (session==player && size.width>0 && size.height>0) {
                    actual=size.width+"×"+size.height;
                    nowPlaying();
                }
            }
            @Override public void onPlayerError(PlaybackException error) {
                if (player!=session) return;
                loading.setLoading(false);
                PlaybackJournal.record(VodActivity.this,"影视 · "+PlaybackJournal.describe(error));
                main.post(()->{ if (player==session && session.getPlayerError()==error) retryPlayback(); });
            }
        });

        player.prepare();
        player.play();
        overlay.show(false);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if(player!=null && e.getKeyCode()==KeyEvent.KEYCODE_BACK && countdown.getVisibility()==View.VISIBLE){
            if(e.getAction()==KeyEvent.ACTION_UP && !e.isCanceled())cancelCountdown();
            return true;
        }
        return (player!=null&&controls.handle(e)) || super.dispatchKeyEvent(e);
    }

    private void checkpoint() {
        if (player==null||player.getDuration()<=0||expectedDuration>0) return;
        try {
            history.checkpoint(current,line.labels.get(player.getCurrentMediaItemIndex()),player.getCurrentPosition(),
                    player.getDuration(),player.getPlaybackState()==Player.STATE_ENDED);
            JSONObject row=history.entries.get(current.key());
            if(row!=null&&currentIndex()>=0)row.put("route",currentIndex());
            prefs.edit().putString("history",history.json()).apply();
        } catch (Exception ignored) {}
    }

    private void closeVideo() {
        main.removeCallbacks(progressTick);
        stopWaiting();
        checkpoint();
        main.removeCallbacks(playbackTick);
        controls.releaseBoost();
        media=null;
        controls.hide();
        manifestGeneration++;
        screen.removeCallbacks(skipBreak);
        screen.setPlayer(null);
        watch.stop();resumeFilm=false;clearGuard();incompatible.clear();
        player.release();
        player=null;
        screen=null;
        controls=null;
        if (changedSource||layoutDirty) {
            changedSource=false;
            showDetail(current);
            return;
        }
        setContentView(detailPage);
        selectLine(selectedLine);
        JSONObject last=history.entries.get(selected.key());
        if (last!=null) {
            int index=VodShelf.match(line.labels,last.optString("label"));
            if (index>=0) episodes.setSelection(reversed?line.labels.size()-1-index:index);
        }
        start.requestFocus();
    }

    @Override public void onBackPressed() {
        if (player!=null) closeVideo();
        else if (detailPage!=null) leaveDetail();
        else if(browseAll){
            browseAll=false;expandedChart="";render(true);
            if(discovery.isShown())discovery.requestFocus();else tabs.getChildAt(0).requestFocus();
        }
        else if (mode!=0||!keyword.isEmpty()) search("");
        else super.onBackPressed();
    }
    @Override protected void onStart(){
        super.onStart();
        main.post(checkTheme);
        if(resumeFilm&&player!=null){
            resumeFilm=false;player.play();
            if(player.getPlaybackState()==Player.STATE_BUFFERING){main.removeCallbacks(stalled);main.postDelayed(stalled,12000);}
        }
        main.postDelayed(retrySites,60000);
        main.removeCallbacks(rotate);
        main.postDelayed(rotate,8000);
    }

    @Override protected void onStop() {
        stopInput();
        playOnMatch=false;
        main.removeCallbacks(rotate);
        main.removeCallbacks(retrySites);
        main.removeCallbacks(checkTheme);
        super.onStop();
        if (player!=null) { controls.releaseBoost();resumeFilm=player.getPlayWhenReady()&&player.getPlaybackState()!=Player.STATE_IDLE;stopWaiting();checkpoint();player.pause(); }
    }

    @Override protected void onDestroy() {
        watch.stop();
        epoch++;
        detailToken++;
        lookupId++;
        main.removeCallbacksAndMessages(null);
        lookup.shutdownNow();
        storage.shutdownNow();
        subscriptions.shutdownNow();
        checks.shutdownNow();
        posters.shutdownNow();
        stopInput();
        batch.cancel(disconnects);disconnects.shutdown();
        pool.shutdownNow();
        if (player!=null) { screen.removeCallbacks(skipBreak); controls.hide(); player.release(); }
        super.onDestroy();
    }
}
