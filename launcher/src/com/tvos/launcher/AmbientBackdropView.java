package com.tvos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * Pure, calm Onyx minimalist dark backdrop (Apple tvOS-style neutral dark obsidian).
 * Dithered multi-stop gradients eliminate 8-bit dark-mode color banding on 1080p/4K TVs.
 */
public class AmbientBackdropView extends View {

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint topGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint vignettePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

    public AmbientBackdropView(Context context) {
        super(context);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;

        basePaint.setShader(new LinearGradient(
            0, 0, w * 0.38f, h,
            new int[]{0xFF0A0B0F, 0xFF0E1015, 0xFF111319, 0xFF0A0B0F, 0xFF060709},
            new float[]{0f, 0.28f, 0.52f, 0.78f, 1f},
            Shader.TileMode.CLAMP
        ));

        topGlowPaint.setShader(new RadialGradient(
            w * 0.24f, h * 0.14f, Math.max(w, h) * 0.64f,
            new int[]{0x15FFFFFF, 0x0BFFFFFF, 0x04FFFFFF, 0x00000000},
            new float[]{0f, 0.32f, 0.66f, 1f},
            Shader.TileMode.CLAMP
        ));

        vignettePaint.setShader(new RadialGradient(
            w * 0.5f, h * 0.44f, Math.max(w, h) * 0.76f,
            new int[]{0x00000000, 0x1E000000, 0x52000000, 0x8C000000},
            new float[]{0.42f, 0.64f, 0.84f, 1f},
            Shader.TileMode.CLAMP
        ));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        canvas.drawRect(0, 0, w, h, basePaint);
        canvas.drawRect(0, 0, w, h, topGlowPaint);
        canvas.drawRect(0, 0, w, h, vignettePaint);
    }
}
