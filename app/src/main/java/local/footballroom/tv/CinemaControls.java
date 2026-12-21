package local.footballroom.tv;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.*;
import java.util.Locale;
import static local.footballroom.tv.TvDesign.*;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class CinemaControls extends FrameLayout {
    private final ExoPlayer session;
    private final PlayerView video;
    private final RoomLoadingView.LineTransfer transfer;
    private final TextView title,subtitle,network,position,end,play;
    private final DefaultTimeBar rail;
    private final LinearLayout actions;
    private final View episodes;
    private View lastAction;
    private final LiveMonitor telemetry;
    private String film="",episode="",source="",quality="";
    private long sampled,bytes;
    private boolean scrubbing,remaining,failed;
    private long sleepAt;
    private final Runnable sleepNow=()->pauseAfterTimer();
    private void pauseAfterTimer() {
        sleepAt=0;
        if (!isAttachedToWindow()) return;
        session.pause();
        show(false);
        UiFeedback.show(getContext(),"定时已到，已暂停播放",2600);
    }
    private void timer() {
        int[] choices={0,15,30,45,60,90};
        long left=Math.max(0,sleepAt-SystemClock.uptimeMillis());
        new YingqiDialog.Builder(getContext()).setTitle(left==0?"定时暂停":"还剩 "+((left+59999)/60000)+" 分钟")
                .setItems(new String[]{"取消定时","15 分钟","30 分钟","45 分钟","60 分钟","90 分钟"},(d,i)->{
                    if (!isAttachedToWindow()) return;
                    removeCallbacks(sleepNow);
                    long delay=choices[i]*60000L;
                    sleepAt=delay==0?0:SystemClock.uptimeMillis()+delay;
                    if (delay>0) postDelayed(sleepNow,delay);
                    UiFeedback.show(getContext(),delay==0?"已取消定时":choices[i]+" 分钟后暂停",2600);
                }).show();
    }
    private final Runnable timeout=this::hide;
    private final Runnable ticker=new Runnable(){
        @Override public void run(){
            if (!isShown()) return;
            update();
            postDelayed(this,500);
        }
    };

    private final String identity;
    private final android.content.SharedPreferences prefs;
    private final ImageView preview;
    private final java.util.concurrent.ExecutorService frames=java.util.concurrent.Executors.newSingleThreadExecutor();
    private volatile int frameId;
    private final Runnable clearPreview=()->dismissPreview();
    private void dismissPreview(){frameId++;preview.setVisibility(GONE);}
    private long awaitingSeek;
    void previewFrame(){
        if(awaitingSeek==0||SystemClock.uptimeMillis()-awaitingSeek>4500)return;
        awaitingSeek=0;
        if(android.os.Build.VERSION.SDK_INT<24 || !(video.getVideoSurfaceView() instanceof SurfaceView))return;
        SurfaceView surface=(SurfaceView)video.getVideoSurfaceView();
        if(!surface.getHolder().getSurface().isValid())return;
        int token=frameId;
        Bitmap frame=Bitmap.createBitmap(240,135,Bitmap.Config.ARGB_8888);
        try {
            android.view.PixelCopy.request(surface,frame,result->{
                if(result!=android.view.PixelCopy.SUCCESS||!isAttachedToWindow()||frameId!=token)return;
                preview.setImageBitmap(frame);
                preview.setVisibility(VISIBLE);
                removeCallbacks(clearPreview);
                postDelayed(clearPreview,1400);
            },getHandler());
        }catch(IllegalArgumentException ignored){}
    }
    private void scrub(long at){
        position.setText(stamp(at));
        long duration=session.getDuration();
        if(duration<=0)return;
        float x=rail.getX()+rail.getWidth()*(float)at/duration;
        float bound=Math.max(0,(getWidth()-preview.getWidth())/2f-d(12));
        preview.setTranslationX(Math.max(-bound,Math.min(bound,x-getWidth()/2f)));
        previewAt(at);
    }
    void episodeImage(ImageView target,String url,boolean playing){
        if(!isAttachedToWindow()||!target.isAttachedToWindow())return;
        target.setTag(url);
        if(playing&&android.os.Build.VERSION.SDK_INT>=24&&video.getVideoSurfaceView() instanceof SurfaceView){
            SurfaceView surface=(SurfaceView)video.getVideoSurfaceView();
            if(!surface.getHolder().getSurface().isValid())return;
            Bitmap frame=Bitmap.createBitmap(192,108,Bitmap.Config.ARGB_8888);
            try{
                android.view.PixelCopy.request(surface,frame,result->{
                    if(result==android.view.PixelCopy.SUCCESS&&url.equals(target.getTag())&&target.isAttachedToWindow())
                        target.setImageBitmap(frame);
                },getHandler());
            }catch(IllegalArgumentException ignored){}
        }else if(!playing&&TvDesign.motion(getContext())){
            int token=++frameId;
            frames.execute(()->{
                if(frameId!=token)return;
                Bitmap frame=VodMedia.frame(url,30000);
                if(frame!=null)post(()->{
                    if(target.isAttachedToWindow()&&url.equals(target.getTag()))target.setImageBitmap(frame);
                });
            });
        }
    }
    private void previewAt(long position){
        if(session.getCurrentMediaItem()==null||session.getCurrentMediaItem().localConfiguration==null)return;
        String url=session.getCurrentMediaItem().localConfiguration.uri.toString();
        long target=position;
        Object manifest=session.getCurrentManifest();
        if (manifest instanceof androidx.media3.exoplayer.hls.HlsManifest){
            androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist m=((androidx.media3.exoplayer.hls.HlsManifest)manifest).mediaPlaylist;
            for(int i=m.segments.size()-1;i>=0;i--){
                androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist.Segment seg=m.segments.get(i);
                if(seg.relativeStartTimeUs>position*1000)continue;
                if(seg.fullSegmentEncryptionKeyUri!=null||seg.initializationSegment!=null||seg.byteRangeOffset!=0)return;
                url=androidx.media3.common.util.UriUtil.resolve(m.baseUri,seg.url);
                target=position-seg.relativeStartTimeUs/1000;
                break;
            }
        }
        String address=url;
        long at=target;
        int token=++frameId;
        long started=SystemClock.elapsedRealtime();
        postDelayed(()->{
            if(token!=frameId||!isAttachedToWindow())return;
            frames.execute(()->{
                if(token!=frameId)return;
                Bitmap image=VodMedia.frame(address,at);
                if(image!=null)post(()->{
                    if(token!=frameId||!isAttachedToWindow()||SystemClock.elapsedRealtime()-started>3500)return;
                    preview.setImageBitmap(image);
                    preview.setVisibility(VISIBLE);
                    removeCallbacks(clearPreview);
                    postDelayed(clearPreview,1500);
                });
            });
        },160);
    }

    private void tracks(int type,Runnable importFile){
        java.util.List<String> names=new java.util.ArrayList<>();
        java.util.List<TrackSelectionOverride> picks=new java.util.ArrayList<>();
        boolean subtitle=type==C.TRACK_TYPE_TEXT;
        names.add("自动选择");
        if(subtitle){ names.add("关闭字幕");names.add("从文件导入…"); }
        int base=names.size();
        for(Tracks.Group g:session.getCurrentTracks().getGroups()){
            if(g.getType()!=type)continue;
            for(int i=0;i<g.length;i++){
                if(!g.isTrackSupported(i))continue;
                Format f=g.getTrackFormat(i);
                String title=f.label!=null?f.label:f.language!=null?f.language:"轨道 "+(picks.size()+1);
                names.add((g.isTrackSelected(i)?"✓  ":"")+title+"   "+(f.sampleMimeType==null?"":f.sampleMimeType));
                picks.add(new TrackSelectionOverride(g.getMediaTrackGroup(),i));
            }
        }
        new YingqiDialog.Builder(getContext()).setTitle((subtitle?"字幕":"音轨")+" · "+picks.size()+" 条")
            .setItems(names.toArray(new String[0]),(d,i)->{
                if(!isAttachedToWindow())return;
                if(subtitle&&i==2){importFile.run();return;}
                TrackSelectionParameters.Builder b=session.getTrackSelectionParameters().buildUpon()
                        .clearOverridesOfType(type).setTrackTypeDisabled(type,subtitle&&i==1);
                if(i>=base)b.setOverrideForType(picks.get(i-base));
                session.setTrackSelectionParameters(b.build());
            }).show();
    }
    private void adjust(boolean light){
        String[] choices={"系统默认","10%","20%","30%","40%","50%","60%","70%","80%","90%","100%"};
        if(!light)choices[0]="静音";
        new YingqiDialog.Builder(getContext()).setTitle(light?"当前窗口亮度":"播放器音量").setItems(choices,(d,i)->{
            if(!isAttachedToWindow())return;
            if(!light){session.setVolume(i/10f);return;}
            Window w=((android.app.Activity)getContext()).getWindow();
            WindowManager.LayoutParams p=w.getAttributes();
            p.screenBrightness=i==0?-1f:i/10f;
            w.setAttributes(p);
        }).show();
    }
    private void trim(boolean head){
        String key=(head?"intro.":"outro.")+identity;
        int[] seconds={0,10,15,30,45,60,75,90,120,150,180};
        String[] labels=new String[seconds.length];
        for(int i=0;i<labels.length;i++)labels[i]=(prefs.getInt(key,0)==seconds[i]?"✓  ":"")+(i==0?"不跳过":seconds[i]+" 秒");
        new YingqiDialog.Builder(getContext()).setTitle(head?"本剧片头":"本剧片尾").setItems(labels,
            (d,i)->prefs.edit().putInt(key,seconds[i]).apply()).show();
    }
    private boolean holding,boosting;
    private float previous;
    private final Runnable boost=()->startBoost();
    private void startBoost(){
        if(!holding||!session.isPlaying())return;
        previous=session.getPlaybackParameters().speed;
        boosting=true;
        session.setPlaybackSpeed(Math.max(2f,previous+0.5f));
        show(false);
    }
    void releaseBoost(){
        removeCallbacks(boost);
        holding=false;
        if(boosting)session.setPlaybackSpeed(previous);
        boosting=false;
    }
    private int d(int n){return dp(getContext(),n);}
    private LinearLayout row(){
        LinearLayout r=new LinearLayout(getContext());
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }
    private TextView label(String value,int size,int color,boolean bold){
        return compactLabel(getContext(),value,size,color,bold);
    }
    private LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,-2,1);}
    private TextView action(String value,Runnable run){
        TextView t=label(value,14,TEXT,true);
        t.setFocusable(true);
        t.setMinWidth(d(56));
        t.setGravity(Gravity.CENTER);
        t.setPadding(d(11),0,d(11),0);
        int icon=value.equals("播放")?R.drawable.ctrl_play:value.equals("选集")?R.drawable.ctrl_episodes:
                value.equals("换源")?R.drawable.ctrl_source:value.equals("播放与画面")?R.drawable.ctrl_picture:R.drawable.ctrl_volume;
        TvDesign.pill(t,false);
        if(android.os.Build.VERSION.SDK_INT>=23)t.setCompoundDrawableTintList(t.getTextColors());
        t.setOnFocusChangeListener((v,on)->{if(on){lastAction=v;renew();}});
        TvDesign.control(t,icon);
        t.setOnClickListener(v->{lastAction=v;renew();run.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,d(40));
        lp.rightMargin=d(8);
        actions.addView(t,lp);
        return t;
    }

    CinemaControls(Context c,ExoPlayer player,PlayerView screen,RoomLoadingView.LineTransfer traffic,
                    String key,Runnable chooseEpisode,Runnable chooseSource,Runnable close,Runnable subtitleFile){
        super(c);
        session=player;
        telemetry=new LiveMonitor(player,false);
        video=screen;
        transfer=traffic;
        identity=key;
        prefs=c.getSharedPreferences("cinema",Context.MODE_PRIVATE);
        session.setPlaybackSpeed(prefs.getFloat("vodSpeed."+identity,1f));
        remaining=prefs.getBoolean("remaining",false);
        setOnClickListener(v->hide());
        boolean compact=getResources().getConfiguration().screenWidthDp<760;
        int inset=d(compact?12:18);
        LinearLayout top=row();
        top.setPadding(inset,d(14),inset,d(28));
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xe6000000,0x99000000,0}));
        ImageView back=new ImageView(c);
        back.setImageResource(R.drawable.cinema_back);
        back.setContentDescription("返回详情");
        back.setOnClickListener(v->close.run());
        back.setFocusable(false);
        back.setBackground(overlay(c,22));
        back.setPadding(d(8),d(8),d(8),d(8));
        top.addView(back,d(42),d(42));
        LinearLayout titles=new LinearLayout(c);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(d(8),0,d(12),0);
        title=label("",compact?18:23,TEXT,true);
        subtitle=label("",13,0xffdbd8e2,false);
        subtitle.setPadding(0,d(5),0,0);
        titles.addView(title);titles.addView(subtitle);
        top.addView(titles,flex());
        network=label("",13,0xffede9f6,false);
        network.setPadding(0,0,d(20),0);
        LinearLayout status=row();
        status.setBackground(overlay(c,22));
        status.setPadding(d(14),0,d(14),0);
        status.addView(network);
        TextClock clock=new TextClock(c);
        clock.setFormat12Hour("HH:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(19);
        clock.setTextColor(Color.WHITE);
        status.addView(clock);
        top.addView(status,-2,d(42));
        addView(top,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));

        LinearLayout lower=new LinearLayout(c);
        lower.setOrientation(LinearLayout.VERTICAL);
        lower.setBackground(overlay(c,28));
        lower.setPadding(d(8),0,d(8),d(6));
        LinearLayout time=row();
        position=label("00:00",14,TEXT,true);
        end=label("--:--",14,TEXT,false);
        end.setOnClickListener(v->{remaining=!remaining;prefs.edit().putBoolean("remaining",remaining).apply();update();renew();});
        end.setFocusable(false);
        time.addView(position);
        preview=new ImageView(c);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setVisibility(GONE);
        preview.setBackground(surface(c,Color.BLACK,WHITE,14,1));
        preview.setClipToOutline(true);
        preview.setElevation(d(6));
        preview.setPadding(d(2),d(2),d(2),d(2));
        rail=(DefaultTimeBar)LayoutInflater.from(c).inflate(R.layout.cinema_progress,time,false);
        rail.setFocusable(false);
        rail.setPlayedColor(ACCENT);
        rail.setScrubberColor(Color.WHITE);
        rail.setBufferedColor(0x99ffffff);
        rail.setUnplayedColor(0x35ffffff);
        rail.addListener(new TimeBar.OnScrubListener(){
            public void onScrubStart(TimeBar bar,long at){scrubbing=true;removeCallbacks(timeout);scrub(at);}
            public void onScrubMove(TimeBar bar,long at){scrub(at);}
            public void onScrubStop(TimeBar bar,long at,boolean cancel){
                scrubbing=false;
                if (!cancel&&isAttachedToWindow()) {awaitingSeek=SystemClock.uptimeMillis();session.seekTo(at);}
                else dismissPreview();
                renew();
            }
        });
        LinearLayout.LayoutParams railSize=new LinearLayout.LayoutParams(0,d(40),1);
        railSize.setMargins(d(8),0,d(8),0);
        time.addView(rail,railSize);time.addView(end);
        lower.addView(time,-1,d(40));
        actions=row();
        play=action("播放",this::toggle);
        play.setMinWidth(d(42));
        episodes=action("选集",chooseEpisode);
        action("换源",chooseSource);
        actions.addView(new View(c),new LinearLayout.LayoutParams(0,1,1));
        action("播放与画面",this::pictureMenu);
        action("声音与字幕",()->soundMenu(subtitleFile));
        if (prefs.getBoolean("vodZoom."+identity,false)) video.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        session.setPauseAtEndOfMediaItems(!prefs.getBoolean("autoplay",true));
        HorizontalScrollView scroll=new HorizontalScrollView(c);
        scroll.setFillViewport(true);scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(actions,-2,d(42));
        lower.addView(scroll,-1,d(42));
        FrameLayout.LayoutParams dock=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        dock.setMargins(inset,0,inset,d(12));
        addView(lower,dock);
        FrameLayout.LayoutParams thumb=new FrameLayout.LayoutParams(d(192),d(108),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        thumb.bottomMargin=d(125);
        addView(preview,thumb);
    }

    private void menu(String name,String[] items,java.util.function.IntConsumer onSelect){
        removeCallbacks(timeout);
        YingqiDialog dialog=new YingqiDialog.Builder(getContext()).setTitle(name)
                .setItems(items,(d,i)->{if(isAttachedToWindow())onSelect.accept(i);})
                .setNegativeButton("关闭",null).create();
        dialog.setOnDismissListener(d->{if(isAttachedToWindow())renew();});
        dialog.show();
        Window w=dialog.getWindow();
        w.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        w.setLayout(Math.min(d(365),getWidth()*3/4),-2);
        w.setDimAmount(.18f);
        TvDesign.slideIn(w,d(18));
    }

    private String trimLabel(String key){
        int seconds=prefs.getInt(key+identity,0);
        return seconds==0?"不跳过":seconds+" 秒";
    }

    private void pictureMenu(){
        boolean zoom=video.getResizeMode()==AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
        boolean autoplay=prefs.getBoolean("autoplay",true);
        float brightness=((android.app.Activity)getContext()).getWindow().getAttributes().screenBrightness;
        long left=Math.max(0,sleepAt-SystemClock.uptimeMillis());
        String[] items={"播放速度        "+session.getPlaybackParameters().speed+"×",
                "画面比例        "+(zoom?"铺满":"适应"),
                "跳过片头        "+trimLabel("intro."),"跳过片尾        "+trimLabel("outro."),
                "自动连播        "+(autoplay?"开启":"关闭"),
                "亮度               "+(brightness<0?"系统默认":Math.round(brightness*100)+"%"),
                "定时暂停        "+(left==0?"关闭":((left+59999)/60000)+" 分钟"),"播放信息"};
        menu("播放与画面",items,i->{
            switch(i){
                case 0:
                    String[] rates={"0.5","0.75","1.0","1.25","1.5","1.75","2.0"};
                    String[] labels=new String[rates.length];
                    for(int n=0;n<rates.length;n++)labels[n]=rates[n]+"×"+
                            (Float.parseFloat(rates[n])==session.getPlaybackParameters().speed?"     ✓ 当前":"");
                    menu("播放速度",labels,n->{
                        float rate=Float.parseFloat(rates[n]);
                        session.setPlaybackSpeed(rate);
                        prefs.edit().putFloat("vodSpeed."+identity,rate).apply();
                        show(false);
                    });
                    break;
                case 1:
                    menu("画面比例",new String[]{"适应 · 保留完整画面","铺满 · 裁切边缘"},n->{
                        video.setResizeMode(n==0?AspectRatioFrameLayout.RESIZE_MODE_FIT:AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
                        prefs.edit().putBoolean("vodZoom."+identity,n==1).apply();
                    });
                    break;
                case 2:case 3:trim(i==2);break;
                case 4:
                    prefs.edit().putBoolean("autoplay",!autoplay).apply();
                    session.setPauseAtEndOfMediaItems(autoplay);
                    UiFeedback.show(getContext(),autoplay?"已关闭连播":"已开启连播",2600);
                    break;
                case 5:adjust(true);break;
                case 6:timer();break;
                case 7:new PlaybackInfo((android.app.Activity)getContext(),session,transfer,telemetry);break;
            }
        });
    }
    private void soundMenu(Runnable subtitleFile){
        menu("声音与字幕",new String[]{"音轨","字幕","播放器音量      "+Math.round(session.getVolume()*100)+"%"},i->{
            if(i==0)tracks(C.TRACK_TYPE_AUDIO,null);
            else if(i==1)tracks(C.TRACK_TYPE_TEXT,subtitleFile);
            else adjust(false);
        });
    }

    void identify(String name,String part,String origin,String resolution){
        film=name;episode=part;source=origin;quality=resolution;
        if (!failed) refreshLabels();
    }
    private void refreshLabels(){
        title.setText(film+"   "+episode);
        Format fmt=session.getVideoFormat();
        String hdr=fmt!=null&&fmt.colorInfo!=null&&(fmt.colorInfo.colorTransfer==C.COLOR_TRANSFER_ST2084
                ||fmt.colorInfo.colorTransfer==C.COLOR_TRANSFER_HLG)?"   HDR":"";
        subtitle.setText((session.getPlaybackParameters().speed==1f?"":session.getPlaybackParameters().speed+"×   ")+source+(quality.isEmpty()?"":"   ·   "+quality)+hdr);
    }
    static String stamp(long ms){
        long s=Math.max(0,ms)/1000;
        return s<3600?String.format(Locale.ROOT,"%02d:%02d",s/60,s%60):
                String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60);
    }
    private void update(){
        long duration=session.getDuration(),at=session.getCurrentPosition();
        rail.setDuration(duration);
        rail.setEnabled(duration>0&&session.isCurrentMediaItemSeekable());
        rail.setBufferedPosition(session.getBufferedPosition());
        if (!scrubbing) {rail.setPosition(at);position.setText(stamp(at));}
        end.setText(duration<=0?"--:--":remaining?"−"+stamp(duration-at):stamp(duration));
        int icon=session.getPlayWhenReady()&&!failed&&session.getPlaybackState()!=Player.STATE_ENDED?R.drawable.ctrl_pause:R.drawable.ctrl_play;
        if(android.os.Build.VERSION.SDK_INT>=23&&!getResources().getBoolean(R.bool.mobile_app)&&!Integer.valueOf(icon).equals(play.getTag())){
            play.setCompoundDrawablesRelativeWithIntrinsicBounds(icon,0,0,0);
            play.setTag(icon);
        }
        TvDesign.controlLabel(play,failed?"重试":session.getPlaybackState()==Player.STATE_ENDED?"重播":session.getPlayWhenReady()?"暂停":"播放");

        long now=SystemClock.elapsedRealtime(),total=transfer.bytes();
        if (now-sampled>=450){
            double kb=(total-bytes)*1000.0/(now-sampled)/1024;
            network.setText(sampled==0?"":kb>=1024?String.format(Locale.ROOT,"%.1f MB/s",kb/1024):String.format(Locale.ROOT,"%.0f KB/s",kb));
            sampled=now;bytes=total;
        }
        if (!failed) refreshLabels();
    }
    private void renew(){
        removeCallbacks(timeout);
        if (!failed&&!scrubbing&&session.getPlayWhenReady()) postDelayed(timeout,hasFocus()?5000:3000);
    }
    void show(boolean focus){
        setVisibility(VISIBLE);
        if(focus){
            View target=failed?play:lastAction!=null&&lastAction.isShown()?lastAction:episodes;
            if(!target.requestFocus())post(()->{if(isShown())target.requestFocus();});
        }
        removeCallbacks(ticker);
        ticker.run();
        renew();
    }
    void hide(){
        removeCallbacks(timeout);removeCallbacks(ticker);
        awaitingSeek=0;dismissPreview();setVisibility(GONE);video.requestFocus();
    }
    void error(){
        failed=true;
        PlaybackException e=session.getPlayerError();
        String why="线路无响应";
        if(e!=null){
            String code=e.getErrorCodeName();
            why=code.contains("TIMEOUT")?"网络超时":code.contains("DECOD")?"设备解码失败":
                code.contains("HTTP")?"服务器拒绝请求或地址失效":code.contains("PARSING")?"媒体格式无法解析":
                code.contains("NETWORK")?"网络连接失败":"播放错误";
            why+=" ("+e.errorCode+")";
        }
        subtitle.setText(why+"，可重试或切换片源");show(true);
    }
    void ready(){
        failed=false;
        if (isShown()) {update();renew();}
    }
    private void toggle(){
        if (failed){failed=false;session.prepare();session.play();}
        else if (session.getPlaybackState()==Player.STATE_ENDED){session.seekTo(0);session.play();}
        else if (session.getPlayWhenReady()) session.pause(); else session.play();
        show(false);
    }
    private void skip(long delta){
        if (session.isCurrentMediaItemSeekable()) {
            long at=Math.max(0,session.getCurrentPosition()+delta);
            if (session.getDuration()>0) at=Math.min(at,session.getDuration());
            preview.setTranslationX(0);
            awaitingSeek=SystemClock.uptimeMillis();
            if(android.os.Build.VERSION.SDK_INT<24)previewAt(at);
            else {
                frameId++;
                preview.setVisibility(GONE);
                removeCallbacks(clearPreview);
            }
            session.seekTo(at);
        }
        show(false);
    }
    boolean handle(KeyEvent event){
        int k=event.getKeyCode();
        boolean center=k==KeyEvent.KEYCODE_DPAD_CENTER||k==KeyEvent.KEYCODE_ENTER;
        if(center && (holding||!hasFocus())){
            if(event.getAction()==KeyEvent.ACTION_DOWN && !holding && event.getRepeatCount()==0){
                holding=true;
                postDelayed(boost,420);
            } else if(event.getAction()==KeyEvent.ACTION_UP && holding){
                boolean tap=!boosting&&!event.isCanceled();
                releaseBoost();
                if(tap)toggle(); else show(false);
            }
            return true;
        }
        if (event.getAction()!=KeyEvent.ACTION_DOWN) return false;
        if (hasFocus()) {
            renew();
            if (k==KeyEvent.KEYCODE_DPAD_DOWN||k==KeyEvent.KEYCODE_DPAD_UP) {hide();return true;}
            return false;
        }
        switch(k){
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: show(true);return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: skip(-10000);return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: skip(10000);return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if(event.getRepeatCount()==0) toggle();
                return true;
            default:return false;
        }
    }
    @Override protected void onDetachedFromWindow(){
        removeCallbacks(boost); removeCallbacks(clearPreview); frameId++; frames.shutdownNow();
        telemetry.close();
        removeCallbacks(sleepNow); removeCallbacks(timeout); removeCallbacks(ticker);super.onDetachedFromWindow();
    }
}
