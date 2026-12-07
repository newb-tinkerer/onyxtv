package com.tvos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;

/**
 * Dark gradient background pre-rendered once into a half-res dithered Bitmap.
 * Eliminates 3x fullscreen per-frame multi-stop gradient shader passes on Mali-G31.
 */
public class AmbientBackdropView extends View {

    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dstRect = new Rect();
    private Bitmap cachedBackdrop;

    public AmbientBackdropView(Context context) {
        super(context);
        bitmapPaint.setAntiAlias(false);
        bitmapPaint.setDither(false);
        bitmapPaint.setXfermode(null);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;

        dstRect.set(0, 0, w, h);

        // Smooth ambient gradients have zero sharp edges; 1/6 resolution (320x180 = ~230 KB)
        // stays hot in Mali-G31 L1/L2 texture cache while bilinear upscaling stays banding-free.
        int bw = Math.max(1, w / 6);
        int bh = Math.max(1, h / 6);

        if (cachedBackdrop != null) {
            if (cachedBackdrop.getWidth() == bw && cachedBackdrop.getHeight() == bh) {
                return;
            }
            cachedBackdrop.recycle();
            cachedBackdrop = null;
        }

        Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        Paint basePaint = new Paint(Paint.DITHER_FLAG);
        basePaint.setShader(new LinearGradient(
            0, 0, bw * 0.38f, bh,
            new int[]{0xFF0A0B0F, 0xFF0E1015, 0xFF111319, 0xFF0A0B0F, 0xFF060709},
            new float[]{0f, 0.28f, 0.52f, 0.78f, 1f},
            Shader.TileMode.CLAMP
        ));
        c.drawRect(0, 0, bw, bh, basePaint);

        Paint topGlowPaint = new Paint(Paint.DITHER_FLAG);
        topGlowPaint.setShader(new RadialGradient(
            bw * 0.24f, bh * 0.14f, Math.max(bw, bh) * 0.64f,
            new int[]{0x15FFFFFF, 0x0BFFFFFF, 0x04FFFFFF, 0x00000000},
            new float[]{0f, 0.32f, 0.66f, 1f},
            Shader.TileMode.CLAMP
        ));
        c.drawRect(0, 0, bw, bh, topGlowPaint);

        Paint vignettePaint = new Paint(Paint.DITHER_FLAG);
        vignettePaint.setShader(new RadialGradient(
            bw * 0.5f, bh * 0.44f, Math.max(bw, bh) * 0.76f,
            new int[]{0x00000000, 0x1E000000, 0x52000000, 0x8C000000},
            new float[]{0.42f, 0.64f, 0.84f, 1f},
            Shader.TileMode.CLAMP
        ));
        c.drawRect(0, 0, bw, bh, vignettePaint);

        bmp.setHasAlpha(false);
        cachedBackdrop = bmp;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (cachedBackdrop != null) {
            canvas.drawBitmap(cachedBackdrop, null, dstRect, bitmapPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (cachedBackdrop != null) {
            cachedBackdrop.recycle();
            cachedBackdrop = null;
        }
    }

    @Override
    public boolean isOpaque() {
        return true;
    }
}
