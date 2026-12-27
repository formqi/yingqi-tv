package local.footballroom.tv;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.widget.TextView;
import android.os.Build;

final class StationLogo implements PosterCache.Target {
    private final TextView label;
    private final int width;
    private StationLogo(TextView view){
        label=view;width=TvDesign.dp(view.getContext(),30);
    }
    static void bind(TextView label,TelevisionChannels.Station station,PosterCache cache,boolean lite){
        if(lite||station.logo.isEmpty())return;
        StationLogo target=new StationLogo(label);
        label.setTag(R.id.station_logo,target);
        cache.load(station.logo,target);
    }
    @Override public void show(Bitmap bitmap){
        if(bitmap==null||label.getTag(R.id.station_logo)!=this)return;
        BitmapDrawable logo=new BitmapDrawable(label.getResources(),bitmap);
        int h=bitmap.getHeight(),w=bitmap.getWidth(),scale=Math.max(w,h);
        logo.setBounds(0,0,Math.max(1,w*width/scale),Math.max(1,h*width/scale));
        if(Build.VERSION.SDK_INT>=23)label.setCompoundDrawableTintList(null);
        label.setCompoundDrawablesRelative(logo,null,null,null);
        label.setCompoundDrawablePadding(TvDesign.dp(label.getContext(),8));
    }
}
