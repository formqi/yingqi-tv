package local.footballroom.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

final class MatchArtwork extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final String sport;
    private Bitmap image;

    MatchArtwork(Context context, String sport) {
        super(context);
        this.sport = sport;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void show(Bitmap bitmap) {
        image = bitmap;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float width = getWidth(), height = getHeight();
        if (width == 0 || height == 0) return;
        int start = sport.equals("篮球") ? 0xff59382a : sport.equals("电竞") ? 0xff573871 : 0xff493849;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, height, width, 0, 0xff23192e, start, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, height, paint);
        paint.setShader(null);
        if (image != null) {
            float fit = Math.max(width / image.getWidth(), height / image.getHeight());
            float w = image.getWidth() * fit, h = image.getHeight() * fit;
            paint.setColor(Color.WHITE);
            canvas.drawBitmap(image,null,new RectF((width-w)/2,(height-h)/2,(width+w)/2,(height+h)/2),paint);
            paint.setShader(new LinearGradient(0, 0, 0, height, 0x6626152d, 0x0026152d, Shader.TileMode.CLAMP));
            canvas.drawRect(0,0,width,height,paint);
            paint.setShader(null);
            return;
        }
        canvas.save();
        canvas.translate(width * .58f, height * .65f);
        canvas.rotate(-13);
        float length = width * .64f, depth = height * .79f;
        paint.setColor(0x70ffc394);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, height * .012f));
        if (sport.equals("电竞")) {
            Path bracket = new Path();
            bracket.moveTo(-length / 2, -depth / 2);
            bracket.lineTo(-length / 5, -depth / 2);
            bracket.lineTo(-length / 5, 0);
            bracket.lineTo(length / 5, 0);
            bracket.lineTo(length / 5, depth / 2);
            bracket.lineTo(length / 2, depth / 2);
            canvas.drawPath(bracket,paint);
            canvas.drawCircle(0,0,depth * .16f,paint);
        } else {
            canvas.drawRoundRect(-length/2,-depth/2,length/2,depth/2,3,3,paint);
            canvas.drawLine(0,-depth/2,0,depth/2,paint);
            canvas.drawCircle(0,0,depth * .22f,paint);
            float box = sport.equals("篮球") ? .29f : .19f;
            canvas.drawRect(-length/2,-depth*box,-length*.29f,depth*box,paint);
            canvas.drawRect(length*.29f,-depth*box,length/2,depth*box,paint);
        }
        canvas.restore();
        paint.setStyle(Paint.Style.FILL);
    }
}
