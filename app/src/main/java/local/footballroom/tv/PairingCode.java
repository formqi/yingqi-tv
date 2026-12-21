package local.footballroom.tv;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

/** Draw the entire QR including its white margin, even in a short TV dialog. */
final class PairingCode extends View {
    private final int limit;
    private final Paint paint=new Paint();
    private final Rect bounds=new Rect();
    private Bitmap symbol;

    PairingCode(Context context,int maxDp){
        super(context);
        limit=TvDesign.dp(context,maxDp);
        paint.setFilterBitmap(false);
        setContentDescription("用手机扫描二维码");
    }
    void setCode(String url)throws Exception {
        symbol=MainActivity.qr(url);
        invalidate();
    }
    @Override protected void onMeasure(int width,int height){
        int w=resolveSize(limit,width);
        setMeasuredDimension(w,resolveSize(Math.min(limit,w),height));
    }
    static int side(int width,int height,int limit,int modules){
        int available=Math.max(0,Math.min(limit,Math.min(width,height)));
        return available<modules?available:available/modules*modules;
    }
    @Override protected void onDraw(Canvas canvas){
        if(symbol==null)return;
        int size=side(getWidth(),getHeight(),limit,symbol.getWidth());
        int x=(getWidth()-size)/2,y=(getHeight()-size)/2;
        bounds.set(x,y,x+size,y+size);
        canvas.drawBitmap(symbol,null,bounds,paint);
    }
}
