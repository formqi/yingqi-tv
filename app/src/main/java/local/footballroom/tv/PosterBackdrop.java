package local.footballroom.tv;

import android.graphics.*;
import android.graphics.drawable.Drawable;

final class PosterBackdrop extends Drawable {
    private final Bitmap bitmap;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final BitmapShader shader;
    private final float corner;
    PosterBackdrop(Bitmap bitmap,float corner){
        this.bitmap=bitmap;
        this.corner=corner;
        shader=new BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
        paint.setShader(shader);
    }
    @Override protected void onBoundsChange(Rect r){
        float scale=Math.max((float)r.width()/bitmap.getWidth(),(float)r.height()/bitmap.getHeight());
        Matrix matrix=new Matrix();
        matrix.setScale(scale,scale);
        matrix.postTranslate(r.left+(r.width()-scale*bitmap.getWidth())*.5f,
                r.top+(r.height()-scale*bitmap.getHeight())*.35f);
        shader.setLocalMatrix(matrix);
    }
    @Override public void draw(Canvas c){
        Rect r=getBounds();
        c.drawRoundRect(r.left,r.top,r.right,r.bottom,corner,corner,paint);
    }
    @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
