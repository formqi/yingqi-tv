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
        buildHome();
        refreshHeat();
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
    private boolean lowMemory(){return ((android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE)).isLowRamDevice();}
    private int px(int n) { return dp(this,n); }

    private LinearLayout box(boolean vertical) {
        LinearLayout v=new LinearLayout(this);
        v.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if (!vertical) v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private void backdrop(View v) {
        if (BG==android.graphics.Color.BLACK) v.setBackgroundColor(BG);
        else v.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{SELECTED,BG,BG}));
    }

    private TextView label(String name,int size,int color,boolean bold) {
        return compactLabel(this,name,size,color,bold);
    }

    private Button chip(LinearLayout parent,String name,Runnable click) {
        Button b=new Button(this);
        b.setAllCaps(false);
        b.setText(name);
        TvDesign.styleAction(b);
        b.setTextColor(new android.content.res.ColorStateList(new int[][]{
                {-android.R.attr.state_enabled},{android.R.attr.state_focused},{android.R.attr.state_selected},{}},
                new int[]{MUTED,TEXT,ACCENT,TEXT}));
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(px(ACTION_INSET),0,px(ACTION_INSET),0);
        b.setSingleLine(true);
        android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},surface(this,FOCUS,ACCENT,12,2));
        bg.addState(new int[]{android.R.attr.state_selected},surface(this,SELECTED,BORDER,12,1));
        bg.addState(new int[]{},surface(this,PANEL,BORDER,12,1));
        b.setBackground(bg);
        b.setOnClickListener(v->click.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,px(36));
        lp.rightMargin=px(6);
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
                                    if (!isDestroyed()) Toast.makeText(this,left==0?"已清除影视缓存":"部分海报仍在使用",Toast.LENGTH_SHORT).show();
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
            if (feature.isShown()&&!feature.hasFocus()&&hasWindowFocus()&&detailPage==null){
                slide=(slide+1)%6;
                updateFeature();
                feature.setAlpha(.65f);
                feature.animate().alpha(1f).setDuration(380).start();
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
            Button b=chip(continueRow,f.title+"  "+row.optString("label")+" · "+extra,()->open(f));
            b.setMaxWidth(px(270));
            b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if(continueRow.getChildCount()>=10) break;
        }
    }

    private void tint(ImageView target,android.graphics.Bitmap bitmap){
        if(bitmap==null||BG==android.graphics.Color.BLACK)return;
        View panel=target==thumbnail?feature:target==detailCover?detailPage:null;
        if(panel==null)return;
        int r=0,g=0,b=0;
        for(int i=1;i<=5;i++)for(int j=1;j<=5;j++){
            int c=bitmap.getPixel(bitmap.getWidth()*i/6,bitmap.getHeight()*j/6);
            r+=android.graphics.Color.red(c);g+=android.graphics.Color.green(c);b+=android.graphics.Color.blue(c);
        }
        int tone=android.graphics.Color.rgb(r/65,g/65,b/65);
        PosterBackdrop art=new PosterBackdrop(bitmap,panel==feature?px(15):0);
        GradientDrawable shade=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{tone,(tone&0xffffff)|0xe0000000,(BG&0xffffff)|(panel==feature?0x65000000:0xda000000),BG});
        if(panel==feature)shade.setCornerRadius(px(15));
        panel.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{art,shade}));
    }
    private String detailScore="";
    private ImageView detailCover;
    private void related(Film base){
        List<Film> choices=new ArrayList<>();
        for(List<Film> group:grouped.values()){
            Film f=group.get(0);
            if(!f.title.equals(base.title)&&category(f.type).equals(category(base.type)))choices.add(f);
        }
        heat.sort(choices);
        if(choices.isEmpty())for(Film item:data(category(base.type)).films)if(!item.title.equals(base.title))choices.add(item);
        if(choices.isEmpty()){Toast.makeText(this,"暂无同类推荐",Toast.LENGTH_SHORT).show();return;}
        List<String> titles=new ArrayList<>();
        for(Film f:choices){titles.add(f.title+"   "+f.year+"   "+f.type);if(titles.size()==16)break;}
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

    private void buildHome() {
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
        page.setPadding(px(20),px(12),px(20),0);
        LinearLayout header=box(false);
        ImageView mark=new ImageView(this);
        mark.setImageResource(R.drawable.yingqi_mark);
        header.addView(mark,px(33),px(33));
        header.addView(label("  影视    ",23,TEXT,true));
        tabs=box(false);
        chip(tabs,"发现",()->search(""));
        chip(tabs,"热门",()->popular(false,0));
        shelf=chip(tabs,"我的收藏",()->library(1));
        chip(tabs,"观看历史",()->library(2));
        header.addView(tabs);
        gap(header);
        chip(header,"搜索影片",()->prompt(false));
        chip(header,"片源管理",this::manage);
        chip(header,"返回",this::finish);
        page.addView(strip(header),-1,px(44));

        filters=box(false);
        for (String name:new String[]{"全部","电影","剧集","综艺","动漫","短剧","纪录"}) {
            chip(filters,name,()->{category=name; filter=new VodLibrary(); localMovies=false; if (chart()) loadChart(name,false); render(true);});
        }
        gap(filters);
        filterButton=chip(filters,"筛选",this::filterDialog);
        checkNow=chip(filters,"检查更新",()->{
            checkSubscriptions(true);
            Toast.makeText(this,checking.isEmpty()?"没有可检查的剧集":"正在检查 "+checking.size()+" 部收藏",Toast.LENGTH_SHORT).show();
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
        feature.setPadding(px(7),px(4),px(4),px(4));
        thumbnail=new ImageView(this);
        thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int height=Math.min(124,Math.max(66,getResources().getConfiguration().screenHeightDp/5));
        feature.addView(thumbnail,px((height-8)*7/10),px(height-8));
        featured=chip(feature,"热门推荐",()->{if (highlight!=null) open(highlight);});
        featured.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        featured.setEllipsize(android.text.TextUtils.TruncateAt.END);
        featured.setTextSize(18);
        featured.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        featured.setBackground(TvDesign.heroButton(this));
        LinearLayout.LayoutParams heroParams=(LinearLayout.LayoutParams)featured.getLayoutParams();
        heroParams.width=0; heroParams.weight=1; heroParams.height=px(height-14); heroParams.leftMargin=px(8);
        chip(feature,"换一部",()->{slide=(slide+1)%6;updateFeature();});
        page.addView(feature,-1,px(height));
        continueRow=box(false);
        LinearLayout recentBar=box(false);
        recentBar.addView(label("继续观看   ",14,ACCENT,true));
        recentBar.addView(strip(continueRow),new LinearLayout.LayoutParams(0,-1,1));
        continueScroll=recentBar;
        page.addView(recentBar,-1,px(44));
        readRecent();
        LinearLayout section=box(false);
        status=label("",16,TEXT,true);
        counter=label("",12,MUTED,false);
        section.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        section.addView(counter);
        page.addView(section,-1,px(34));
        grid=new GridView(this);
        int width=getResources().getConfiguration().screenWidthDp;
        columns=Math.max(3,Math.min(8,(width-30)/143));
        grid.setNumColumns(columns);
        grid.setHorizontalSpacing(px(8));
        grid.setVerticalSpacing(px(9));
        grid.setPadding(0,px(4),0,px(16));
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
        search("");
        if (!getResources().getBoolean(R.bool.mobile_app)) tabs.getChildAt(0).requestFocus();
    }

    private class Card extends LinearLayout {
        final ProgressBar progress=new ProgressBar(VodActivity.this,null,android.R.attr.progressBarStyleHorizontal);
        final ImageView image=new ImageView(VodActivity.this);
        final TextView name=label("",15,TEXT,true),meta=label("",12,MUTED,false);
        final TextView badge=label("",11,TEXT,true),stamp=label("",11,TEXT,true);
        final TextView fallback=text(VodActivity.this,"",19,TEXT);
        Card() {
            super(VodActivity.this);
            setOrientation(VERTICAL);
            setPadding(px(5),px(5),px(5),px(6));
            android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_selected},surface(getContext(),FOCUS,ACCENT,14,3));
            bg.addState(new int[]{android.R.attr.state_pressed},surface(getContext(),FOCUS,ACCENT,14,3));
            bg.addState(new int[]{},surface(getContext(),PANEL,0,14,0));
            setBackground(bg);
            FrameLayout cover=new FrameLayout(getContext());
            cover.setBackground(surface(getContext(),PANEL,0,10,0));
            cover.setClipToOutline(true);
            fallback.setGravity(Gravity.CENTER);
            fallback.setPadding(px(12),0,px(12),0);
            fallback.setMaxLines(3);
            cover.addView(fallback,-1,-1);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.addView(image,-1,-1);
            View shade=new View(getContext());
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,new int[]{0xe0080710,0x00080710}));
            cover.addView(shade,new FrameLayout.LayoutParams(-1,px(56),Gravity.BOTTOM));
            stamp.setPadding(px(8),0,px(8),px(7));
            cover.addView(stamp,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
            badge.setBackground(surface(getContext(),SELECTED,0,7,0));
            badge.setPadding(px(7),px(3),px(7),px(3));
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);
            lp.setMargins(px(6),px(6),px(6),0);
            cover.addView(badge,lp);
            progress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x60ffffff));
            cover.addView(progress,new FrameLayout.LayoutParams(-1,px(5),Gravity.BOTTOM));
            int w=(getResources().getConfiguration().screenWidthDp-40-8*(columns-1))/columns-10;
            addView(cover,-1,px(Math.round(w*1.38f)));
            name.setGravity(Gravity.CENTER_VERTICAL);
            name.setPadding(px(4),0,px(4),0);
            meta.setPadding(px(4),0,px(4),0);
            addView(name,-1,px(29));
            addView(meta,-1,px(17));
        }
        @Override public void setSelected(boolean selected) {
            boolean changed=selected!=isSelected();
            super.setSelected(selected);
            if (changed && !lowMemory()) {
                float scale=selected?1.035f:1f;
                animate().scaleX(scale).scaleY(scale).setDuration(145).start();
            }
        }
        void bind(Film f) {
            name.setText(f.title);
            fallback.setText(f.title);
            int[] tones={0xff593a65,0xff33556a,0xff80424c,0xff325e56,0xff795636};
            fallback.setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                    new int[]{tones[Math.abs(f.title.hashCode()%tones.length)],PANEL}));
            meta.setText(f.meta);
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
                tag="有更新";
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

    private LinearLayout feature;
    private Button featured,shelf;
    private ImageView thumbnail;
    private Film highlight,recent;

    private void updateFeature() {
        int updates=saved.updateCount(sources);
        shelf.setText(updates==0?"我的收藏":"我的收藏 · "+updates+" 新");
        boolean home=mode==0&&keyword.isEmpty()&&category.equals("全部")&&!filter.active();
        feature.setVisibility(home?View.VISIBLE:View.GONE);
        continueScroll.setVisibility(home&&recent!=null?View.VISIBLE:View.GONE);
        if (!home) return;
        List<Film> movies=data("电影").films;
        Film first=movies.isEmpty()?(visible.isEmpty()?null:visible.get(0)):movies.get(slide%movies.size());
        if (sources.isEmpty()) first=null;
        if (first!=highlight) {
            highlight=first;
            if (first!=null) poster(thumbnail,first); else tryPoster(thumbnail,Collections.emptyList());
        }
        featured.setEnabled(first!=null);
        featured.setText(first==null?(sources.isEmpty()?"请先启用片源":"正在载入推荐"):(movies.isEmpty()?"新上架   ":"热门推荐   ")+first.title);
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
                                VodShelf.refresh(row,item,System.currentTimeMillis());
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
        YingqiDialog dialog=new YingqiDialog.Builder(this).setTitle(title).setView(field)
                .setPositiveButton("确定",(d,p)->{
                    String value=field.getText().toString().trim();
                    if (!value.isEmpty()) submit.accept(value);
                }).setNegativeButton("取消",null).setNeutralButton("手机输入",null).show();
        dialog.getButton(-3).setOnClickListener(v->pair(field,title));
    }

    private void pair(EditText field,String title) {
        try {
            String ip=MainActivity.localIp();
            ImageView code=new ImageView(this);
            code.setAdjustViewBounds(true);
            YingqiDialog box=new YingqiDialog.Builder(this).setTitle("同一网络扫码输入 · 5 分钟有效")
                    .setView(code).setNegativeButton("关闭",null).create();
            inputServer=new VodInput(ip,title,value->runOnUiThread(()->{
                if (box.isShowing()) { field.setText(value); box.dismiss(); }
            }));
            inputServer.start(5000,true);
            code.setImageBitmap(MainActivity.qr(inputServer.address(ip)));
            box.setOnDismissListener(d->stopInput());
            box.show();
            code.postDelayed(box::dismiss,300000);
        } catch (Exception ex) {
            stopInput();
            Toast.makeText(this,"请检查局域网连接",Toast.LENGTH_SHORT).show();
        }
    }

    private void stopInput() {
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
    private void request(int number) {
        main.removeCallbacks(refreshCards);
        int token=++epoch;
        pending=sources.size();
        failed=0;
        render(number==1);
        if (pending==0) return;
        String term=keyword;
        for (Source s:sources) pool.execute(()->{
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
                    List<Film> items=films(s,fetch(url));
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
        boolean discovery=!filter.needsDetails()&&mode==0&&category.equals("全部")&&keyword.isEmpty();
        if (discovery && !sources.isEmpty()) {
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
        if (mode==1&&saved.entries.isEmpty()) heading="在影片详情中选择「＋ 收藏」，即可在这里追剧";
        if (mode==2&&history.entries.isEmpty()) heading="看过的影片会保存在这里";
        if (mode==1 && updatesOnly) heading=visible.isEmpty()?"当前分类暂无更新":"最近有更新";
        if (movieTab) heading=localMovies?"片源更新":active.films.isEmpty()?
                (active.loading?"正在加载豆瓣热门…":"热门榜暂不可用，可切换片源更新"):"豆瓣热门"+(category.equals("动漫")?"动画电影":category.equals("纪录")?"纪录片":category);
        if (chart() && active.stale && !active.films.isEmpty()) heading+=" · 刷新失败，保留已有榜单";
        if (category.equals("短剧") && mode==0 && keyword.isEmpty()) heading="短剧 · 片源更新";
        updateFeature();
        if (filter.active()) heading=(visible.isEmpty()?"暂无匹配影片":chart()?"榜单筛选":mode==0?"片源筛选":"已筛选")+" · "+visible.size()+" 部";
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

    private void open(Film f) {
        detailScore=f.score;
        int id=++lookupId;
        options.clear();
        alternatives.clear();
        openLine=0;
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
                    if (found.isEmpty()) found=lines(fetch(query(source,"ids",match.id)),match.id);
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

    private void register(Film film,List<Line> found,long ms) {
        for (int n=0;n<found.size();n++) {
            VodChoice choice=new VodChoice(film,found,n,ms);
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
        detailPage.setPadding(px(24),px(18),px(24),px(18));
        LinearLayout art=box(true);
        ImageView cover=new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(surface(this,PANEL,0,14,0));
        cover.setClipToOutline(true);
        detailCover=cover;
        poster(cover,f);
        int h=Math.min(318,getResources().getConfiguration().screenHeightDp-110);
        art.addView(cover,px(h*7/10),px(h));
        detailPage.addView(art);
        LinearLayout pane=box(true);
        pane.setPadding(px(24),0,0,0);
        detailPage.addView(pane,new LinearLayout.LayoutParams(0,-1,1));
        if(detailScore.isEmpty())detailScore=f.score;
        TextView heading=label(f.title,24,TEXT,true);
        heading.setOnClickListener(v->castDetails(f));
        pane.addView(heading,-1,px(38));
        pane.addView(label(f.meta+"    "+f.remark+(detailScore.isEmpty()?"":"   ★ "+detailScore)+(f.director.isEmpty()?"":"   导演 "+f.director),14,ACCENT,false),-1,px(24));
        if (getResources().getConfiguration().screenHeightDp>=400 && !f.cast.isEmpty()) pane.addView(label("主演   "+f.cast,13,MUTED,false),-1,px(22));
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
        chip(buttons,"返回",this::leaveDetail);
        pane.addView(strip(buttons),-1,px(48));
        linesBar=box(false);
        pane.addView(strip(linesBar),-1,px(44));
        info=label("正在获取选集…",13,MUTED,false);
        pane.addView(info,-1,px(28));
        episodes=new GridView(this);
        episodes.setNumColumns(Math.max(3,(getResources().getConfiguration().screenWidthDp-h*7/10-80)/100));
        episodes.setHorizontalSpacing(px(6)); episodes.setVerticalSpacing(px(6));
        episodes.setSelector(new android.graphics.drawable.ColorDrawable(0));
        episodes.setOnItemClickListener((parent,v,i,id)->play(f,line,reversed?line.urls.size()-1-i:i,0));
        pane.addView(episodes,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(detailPage);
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
                List<Line> found=knownLines(f);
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
            String prefix=f.source.name+"  ·  线路 "+(n+1);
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
        window.setGravity(Gravity.END);
        window.setLayout(Math.min(px(420),getResources().getDisplayMetrics().widthPixels*2/3),-1);
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
        window.setDimAmount(0.15f);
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
                .setSingleChoiceItems(line.labels.toArray(new String[0]),at,(d,i)->{
                    d.dismiss();
                    if(original==line)go.accept(i);
                }).create();
        ListView list=dialog.getListView();
        previous.setOnClickListener(v->{dialog.dismiss();if(original==line)go.accept(at-1);});
        next.setOnClickListener(v->{dialog.dismiss();if(original==line)go.accept(at+1);});
        Button first=next.isEnabled()?next:previous;
        dialog.setOnKeyListener((d,key,event)->{
            if(!multiple || event.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(shortcuts.hasFocus()&&key==KeyEvent.KEYCODE_DPAD_DOWN){
                if(event.getRepeatCount()==0){
                    list.requestFocus();
                    list.setSelectionFromTop(at,at==0?0:px(54));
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
        list.setSelectionFromTop(at,at==0?0:px(54));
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
                                if (at<0) { Toast.makeText(this,"未匹配当前集，已保留原线路",Toast.LENGTH_SHORT).show(); return; }
                                long position=session.getCurrentPosition();
                                boolean resume=session.getPlayWhenReady()||session.getPlayerError()!=null;
                                checkpoint();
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
                t.setLayoutParams(new AbsListView.LayoutParams(-1,px(38)));
                android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
                bg.addState(new int[]{android.R.attr.state_selected},surface(VodActivity.this,FOCUS,ACCENT,10,2));
                bg.addState(new int[]{},surface(VodActivity.this,getItem(p).equals(last==null?"":last.optString("label"))?SELECTED:PANEL,BORDER,10,1));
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
        detailToken++;
        lookupId++;
        choosing=false;
        detailCover=null;
        detailPage=null;
        setContentView(page);
        readRecent();
        int position=grid.getSelectedItemPosition();
        if (mode!=0) library(mode); else render(false);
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
    private final Runnable giveUp=()->{
        if (waiting && player!=null) {
            waiting=false;
            if (player.getPlayerError()!=null) controls.error();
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
        VodChoice next=VodChoice.best(options,current,label,attempted);
        if (next==null || attempted.size()>=5) {
            if (remaining>0 && !waiting && attempted.size()<5) {
                waiting=true;
                main.postDelayed(giveUp,6000);
            } else if (!waiting && player.getPlayerError()!=null) controls.error();
            return;
        }
        stopWaiting();
        int at=VodShelf.match(next.route().labels,label);
        long position=player.getCurrentPosition();
        boolean resume=player.getPlayWhenReady();
        checkpoint();
        current=next.film;
        line=next.route();
        openLine=next.index;
        actual="";
        changedSource=true;
        player.setMediaItems(playlist(current,line),at,position);
        player.prepare();
        player.setPlayWhenReady(resume);
        nowPlaying();
        Toast.makeText(this,"已切换到 "+current.source.name+" · 线路 "+(openLine+1),Toast.LENGTH_SHORT).show();
    }

    private VodMedia media;
    private boolean introChecked;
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
                boolean next=p.hasNextMediaItem() && prefs.getBoolean("autoplay",true);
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
        }catch(ActivityNotFoundException e){Toast.makeText(this,"设备没有文件选择器",Toast.LENGTH_SHORT).show();}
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
        if(mime==null){Toast.makeText(this,"请选择 SRT、VTT、SSA 或 ASS 字幕",Toast.LENGTH_SHORT).show();return;}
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
        stage.addView(loading,new FrameLayout.LayoutParams(px(132),-2,Gravity.CENTER));
        screen.setOnClickListener(v->overlay.show(false));
        setContentView(stage);
        screen.requestFocus();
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
                if (state==Player.STATE_BUFFERING) main.postDelayed(stalled,12000);
                if (state==Player.STATE_READY) stopWaiting();
                loading.setLoading(state==Player.STATE_BUFFERING);
                if (state==Player.STATE_READY) overlay.ready();
                if (state==Player.STATE_ENDED) overlay.show(false);
            }
            @Override public void onRenderedFirstFrame() {
                if (player==session) {checkBreaks();overlay.previewFrame();}
                android.util.Log.i("YingqiCinema","First frame rendered");
            }
            @Override public void onMediaItemTransition(MediaItem item,int reason) {
                if(player==session){introChecked=false;media.approachingNext=false;}
                if (player==session && reason!=Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                    stopWaiting();
                    attempted.clear();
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
                main.post(()->{ if (player==session && session.getPlayerError()==error) retryPlayback(); });
            }
        });

        player.prepare();
        player.play();
        overlay.show(false);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        return (player!=null&&controls.handle(e)) || super.dispatchKeyEvent(e);
    }

    private void checkpoint() {
        if (player==null||player.getDuration()<=0) return;
        try {
            history.put(current,line.labels.get(player.getCurrentMediaItemIndex()),
                    player.getPlaybackState()==Player.STATE_ENDED?0:player.getCurrentPosition());
            history.entries.get(current.key()).put("duration",player.getDuration());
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
        player.release();
        player=null;
        screen=null;
        controls=null;
        if (changedSource) {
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
        else if (mode!=0||!keyword.isEmpty()) search("");
        else super.onBackPressed();
    }
    @Override protected void onStart(){
        super.onStart();
        main.postDelayed(retrySites,60000);
        main.removeCallbacks(rotate);
        main.postDelayed(rotate,8000);
    }

    @Override protected void onStop() {
        main.removeCallbacks(rotate);
        main.removeCallbacks(retrySites);
        super.onStop();
        if (player!=null) { controls.releaseBoost(); stopWaiting(); checkpoint(); player.pause(); }
    }

    @Override protected void onDestroy() {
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
        pool.shutdownNow();
        if (player!=null) { screen.removeCallbacks(skipBreak); controls.hide(); player.release(); }
        super.onDestroy();
    }
}
