package com.tvos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.HashMap;
import java.util.Map;

/**
 * Built-in crisp vector glyphs for popular Android TV / Google TV apps.
 * Rasterized once at 1.1x into cached Bitmaps so Mali-G31 never re-tessellates
 * Bezier paths, gradients, or stencil-and-cover passes during animations.
 */
public final class AppGlyphs {

    private static final Typeface SANS_BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    private static final Map<String, Bitmap> BITMAP_CACHE = new HashMap<>();
    private static int cachedIconSize = -1;

    private AppGlyphs() {}

    public static boolean hasCustomGlyph(String pkg) {
        if (pkg == null) return false;
        switch (pkg) {
            case "org.jellyfin.androidtv":
            case "com.google.android.youtube.tv":
            case "com.liskovsoft.smarttubetv.beta":
            case "com.teamsmart.videomanager.tv":
            case "com.android.tv.settings":
            case "com.netflix.ninja":
            case "tv.twitch.android.app":
            case "com.plexapp.android":
            case "com.spotify.tv.android":
            case "com.stremio.one":
            case "org.xbmc.kodi":
            case "com.disney.disneyplus":
            case "com.amazon.amazonvideo.livingroom":
            case "org.videolan.vlc":
            case "com.apple.atve.androidtv.appletv":
            case "com.wbd.stream":
            case "com.hbo.hbonow":
            case "tv.emby.embyatv":
            case "com.limelight":
            case "com.limelight.noir":
            case "ar.tvplayer.tv":
            case "com.crunchyroll.crunchyroid":
                return true;
            default:
                return false;
        }
    }

    public static View createGlyphView(Context ctx, String pkg, int iconSize) {
        return createGlyphView(ctx, pkg, iconSize, false);
    }

    public static View createFallbackGlyphView(Context ctx, String pkg, int iconSize) {
        return createGlyphView(ctx, pkg, iconSize, true);
    }

    private static View createGlyphView(Context ctx, String pkg, int iconSize, boolean includeFallbacks) {
        if (pkg == null) return null;
        View v = null;
        int w = iconSize;
        int h = iconSize;

        switch (pkg) {
            case "org.jellyfin.androidtv":
                v = new JellyfinGlyphView(ctx);
                break;
            case "org.moonfin.androidtv":
                if (!includeFallbacks) return null;
                v = new MoonfinGlyphView(ctx);
                break;
            case "com.google.android.youtube.tv":
            case "com.liskovsoft.smarttubetv.beta":
            case "com.teamsmart.videomanager.tv":
                v = new YouTubeGlyphView(ctx);
                w = (int) (iconSize * 1.36f);
                h = (int) (iconSize * 0.94f);
                break;
            case "com.android.tv.settings":
                v = new SettingsGlyphView(ctx);
                break;
            case "com.netflix.ninja":
                v = new NetflixGlyphView(ctx);
                w = (int) (iconSize * 0.72f);
                h = iconSize;
                break;
            case "tv.twitch.android.app":
                v = new TwitchGlyphView(ctx);
                w = (int) (iconSize * 0.92f);
                h = iconSize;
                break;
            case "com.plexapp.android":
                v = new PlexGlyphView(ctx);
                w = (int) (iconSize * 0.78f);
                h = iconSize;
                break;
            case "com.spotify.tv.android":
                v = new SpotifyGlyphView(ctx);
                break;
            case "com.stremio.one":
                v = new StremioGlyphView(ctx);
                break;
            case "org.xbmc.kodi":
                v = new KodiGlyphView(ctx);
                break;
            case "com.disney.disneyplus":
                v = new DisneyPlusGlyphView(ctx);
                w = (int) (iconSize * 1.15f);
                h = iconSize;
                break;
            case "com.amazon.amazonvideo.livingroom":
                v = new PrimeVideoGlyphView(ctx);
                w = (int) (iconSize * 1.28f);
                h = (int) (iconSize * 0.85f);
                break;
            case "org.videolan.vlc":
                v = new VlcGlyphView(ctx);
                break;
            case "com.apple.atve.androidtv.appletv":
                v = new AppleTvGlyphView(ctx);
                w = (int) (iconSize * 1.24f);
                h = (int) (iconSize * 0.90f);
                break;
            case "com.wbd.stream":
            case "com.hbo.hbonow":
                v = new MaxGlyphView(ctx);
                w = (int) (iconSize * 1.38f);
                h = (int) (iconSize * 0.72f);
                break;
            case "tv.emby.embyatv":
                v = new EmbyGlyphView(ctx);
                break;
            case "com.limelight":
            case "com.limelight.noir":
                v = new MoonlightGlyphView(ctx);
                break;
            case "ar.tvplayer.tv":
                v = new TiviMateGlyphView(ctx);
                w = (int) (iconSize * 1.18f);
                h = (int) (iconSize * 0.92f);
                break;
            case "com.crunchyroll.crunchyroid":
                v = new CrunchyrollGlyphView(ctx);
                break;
            default:
                return null;
        }

        if (w <= 0 || h <= 0) return null;

        // Cache rasterized glyph bitmap at 1.1x so scaled-up focus/grab states stay razor-sharp
        if (cachedIconSize != iconSize) {
            BITMAP_CACHE.clear();
            cachedIconSize = iconSize;
        }
        Bitmap bmp = BITMAP_CACHE.get(pkg);
        if (bmp == null || bmp.isRecycled()) {
            int bw = Math.max(1, Math.round(w * 1.10f));
            int bh = Math.max(1, Math.round(h * 1.10f));
            v.measure(
                View.MeasureSpec.makeMeasureSpec(bw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(bh, View.MeasureSpec.EXACTLY)
            );
            v.layout(0, 0, bw, bh);
            bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            v.draw(c);
            BITMAP_CACHE.put(pkg, bmp);
        }

        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.gravity = Gravity.CENTER;
        iv.setLayoutParams(lp);
        return iv;
    }

    private static class JellyfinGlyphView extends View {
        private final Paint outerStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path outerPath = new Path();
        private final Path innerPath = new Path();

        JellyfinGlyphView(Context context) {
            super(context);
            outerStroke.setStyle(Paint.Style.STROKE);
            outerStroke.setStrokeJoin(Paint.Join.ROUND);
            outerStroke.setStrokeCap(Paint.Cap.ROUND);
            innerFill.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            Shader grad = new LinearGradient(
                0, 0, w, h,
                new int[]{0xFFAA5CC3, 0xFF6B7AE8, 0xFF00A4DC},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP
            );
            outerStroke.setShader(grad);
            outerStroke.setStrokeWidth(w * 0.145f);
            innerFill.setShader(grad);

            float cx = w * 0.5f;
            outerPath.reset();
            outerPath.moveTo(cx, h * 0.14f);
            outerPath.cubicTo(w * 0.66f, h * 0.14f, w * 0.90f, h * 0.66f, w * 0.85f, h * 0.79f);
            outerPath.cubicTo(w * 0.80f, h * 0.90f, w * 0.20f, h * 0.90f, w * 0.15f, h * 0.79f);
            outerPath.cubicTo(w * 0.10f, h * 0.66f, w * 0.34f, h * 0.14f, cx, h * 0.14f);
            outerPath.close();

            innerPath.reset();
            innerPath.moveTo(cx, h * 0.43f);
            innerPath.cubicTo(w * 0.57f, h * 0.43f, w * 0.67f, h * 0.65f, w * 0.64f, h * 0.71f);
            innerPath.cubicTo(w * 0.61f, h * 0.76f, w * 0.39f, h * 0.76f, w * 0.36f, h * 0.71f);
            innerPath.cubicTo(w * 0.33f, h * 0.65f, w * 0.43f, h * 0.43f, cx, h * 0.43f);
            innerPath.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(outerPath, outerStroke);
            canvas.drawPath(innerPath, innerFill);
        }
    }

    /** Moonfin: borderless crescent + dorsal fin + wave glyph matching its official vector mark. */
    private static class MoonfinGlyphView extends View {
        private final Paint topPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path topPath = new Path();
        private final Path wavePath = new Path();

        MoonfinGlyphView(Context context) {
            super(context);
            topPaint.setStyle(Paint.Style.FILL);
            wavePaint.setStyle(Paint.Style.FILL);
            wavePaint.setColor(0xFF00A4DC);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;

            topPath.reset();
            topPath.moveTo(580.593f, 137.312f);
            topPath.cubicTo(580.829f, 138.749f, 578.829f, 138.709f, 577.801f, 138.994f);
            topPath.cubicTo(568.109f, 141.681f, 557.691f, 143.164f, 547.834f, 146.037f);
            topPath.cubicTo(426.043f, 181.541f, 345.685f, 296.527f, 367.913f, 424.486f);
            topPath.cubicTo(380.340f, 496.026f, 422.961f, 543.693f, 500.362f, 521.565f);
            topPath.cubicTo(588.508f, 496.366f, 599.791f, 420.502f, 648.201f, 357.404f);
            topPath.cubicTo(668.496f, 330.951f, 693.025f, 307.831f, 719.683f, 287.886f);
            topPath.cubicTo(723.775f, 284.824f, 764.642f, 256.331f, 766.593f, 258.306f);
            topPath.cubicTo(761.619f, 277.183f, 753.968f, 295.232f, 748.882f, 314.084f);
            topPath.cubicTo(731.506f, 378.480f, 725.715f, 476.477f, 816.597f, 478.309f);
            topPath.lineTo(806.584f, 518.299f);
            topPath.cubicTo(790.138f, 510.682f, 773.009f, 505.037f, 754.954f, 502.442f);
            topPath.cubicTo(723.229f, 497.881f, 686.699f, 501.896f, 655.405f, 508.608f);
            topPath.cubicTo(574.322f, 525.999f, 505.481f, 580.024f, 423.607f, 597.810f);
            topPath.cubicTo(358.354f, 611.986f, 252.092f, 605.773f, 224.578f, 532.817f);
            topPath.cubicTo(191.721f, 445.694f, 207.449f, 335.923f, 259.374f, 259.578f);
            topPath.cubicTo(329.708f, 156.173f, 458.551f, 108.174f, 580.593f, 137.312f);
            topPath.close();

            wavePath.reset();
            wavePath.moveTo(796.599f, 546.311f);
            wavePath.cubicTo(787.816f, 568.955f, 776.284f, 590.608f, 761.995f, 610.220f);
            wavePath.cubicTo(745.082f, 603.185f, 726.287f, 601.266f, 708.056f, 602.261f);
            wavePath.cubicTo(606.785f, 607.784f, 524.263f, 698.113f, 419.602f, 691.313f);
            wavePath.lineTo(434.410f, 695.990f);
            wavePath.cubicTo(529.255f, 724.594f, 615.624f, 650.694f, 705.107f, 646.313f);
            wavePath.cubicTo(708.177f, 646.163f, 730.590f, 645.911f, 730.577f, 648.803f);
            wavePath.cubicTo(688.356f, 691.577f, 632.915f, 722.637f, 573.786f, 734.992f);
            wavePath.cubicTo(453.036f, 760.222f, 331.428f, 708.389f, 261.609f, 608.786f);
            wavePath.lineTo(262.093f, 607.308f);
            wavePath.cubicTo(287.377f, 627.048f, 319.671f, 640.737f, 351.390f, 646.011f);
            wavePath.cubicTo(485.755f, 668.356f, 560.708f, 568.262f, 680.412f, 543.617f);
            wavePath.cubicTo(719.682f, 535.531f, 757.934f, 534.758f, 796.599f, 546.311f);
            wavePath.close();

            RectF b1 = new RectF();
            RectF b2 = new RectF();
            topPath.computeBounds(b1, true);
            wavePath.computeBounds(b2, true);
            b1.union(b2);

            float pad = Math.min(w, h) * 0.06f;
            float availW = Math.max(1f, w - pad * 2f);
            float availH = Math.max(1f, h - pad * 2f);
            float scale = Math.min(availW / Math.max(1f, b1.width()), availH / Math.max(1f, b1.height()));
            float dx = (w - b1.width() * scale) * 0.5f - b1.left * scale;
            float dy = (h - b1.height() * scale) * 0.5f - b1.top * scale;

            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate(dx, dy);
            topPath.transform(m);
            wavePath.transform(m);

            float[] gradPts = {302.974f, 208.6414f, 709.6098f, 615.2772f};
            m.mapPoints(gradPts);
            topPaint.setShader(new LinearGradient(
                gradPts[0], gradPts[1], gradPts[2], gradPts[3],
                new int[]{0xFFAA5CC3, 0xFF9C62C5, 0xFF7672CB, 0xFF3A8CD4, 0xFF00A4DC},
                new float[]{0.10f, 0.2029f, 0.3988f, 0.6646f, 0.8944f},
                Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(topPath, topPaint);
            canvas.drawPath(wavePath, wavePaint);
        }
    }

    private static class YouTubeGlyphView extends View {
        private final Paint redPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint triPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path triPath = new Path();
        private final RectF rect = new RectF();
        private float cornerRadius = 0f;

        YouTubeGlyphView(Context context) {
            super(context);
            redPaint.setColor(0xFFFF1A1A);
            triPaint.setColor(Color.WHITE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            cornerRadius = h * 0.28f;
            rect.set(0, 0, w, h);

            triPath.reset();
            float cx = w * 0.52f;
            float cy = h * 0.5f;
            float tw = w * 0.24f;
            float th = h * 0.36f;
            triPath.moveTo(cx - tw * 0.45f, cy - th * 0.5f);
            triPath.lineTo(cx + tw * 0.65f, cy);
            triPath.lineTo(cx - tw * 0.45f, cy + th * 0.5f);
            triPath.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, redPaint);
            canvas.drawPath(triPath, triPaint);
        }
    }

    private static class SettingsGlyphView extends View {
        private final Paint gearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint holePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF toothRect = new RectF();
        private float cx, cy, outerR, toothCorner;

        SettingsGlyphView(Context context) {
            super(context);
            gearPaint.setStyle(Paint.Style.FILL);
            innerRingPaint.setStyle(Paint.Style.STROKE);
            holePaint.setStyle(Paint.Style.FILL);
            holePaint.setColor(0xFF14161D);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            gearPaint.setShader(new LinearGradient(
                0, 0, w, h,
                new int[]{0xFFE6EAF2, 0xFF9EA6B6, 0xFF7B8394},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP
            ));
            innerRingPaint.setStrokeWidth(Math.max(2f, w * 0.045f));
            innerRingPaint.setColor(0x55FFFFFF);

            cx = w * 0.5f;
            cy = h * 0.5f;
            float minDim = Math.min(w, h);
            outerR = minDim * 0.34f;
            float toothW = minDim * 0.145f;
            float toothH = minDim * 0.14f;
            toothCorner = toothW * 0.32f;
            toothRect.set(
                cx - toothW * 0.5f,
                cy - outerR - toothH * 0.65f,
                cx + toothW * 0.5f,
                cy - outerR + toothH * 0.55f
            );
        }

        @Override
        protected void onDraw(Canvas canvas) {
            for (int i = 0; i < 8; i++) {
                canvas.save();
                canvas.rotate(i * 45f, cx, cy);
                canvas.drawRoundRect(toothRect, toothCorner, toothCorner, gearPaint);
                canvas.restore();
            }
            canvas.drawCircle(cx, cy, outerR, gearPaint);
            canvas.drawCircle(cx, cy, outerR * 0.64f, innerRingPaint);
            canvas.drawCircle(cx, cy, outerR * 0.44f, holePaint);
        }
    }

    /** Bold Netflix N ribbon with dark side bars and luminous crimson diagonal. */
    private static class NetflixGlyphView extends View {
        private final Paint darkRed = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint brightRed = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path leftBar = new Path();
        private final Path rightBar = new Path();
        private final Path diagBar = new Path();

        NetflixGlyphView(Context context) {
            super(context);
            darkRed.setColor(0xFFB1060F);
            brightRed.setColor(0xFFE50914);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float barW = w * 0.31f;
            float padY = h * 0.06f;
            float botY = h * 0.94f;

            leftBar.reset();
            leftBar.moveTo(w * 0.08f, padY);
            leftBar.lineTo(w * 0.08f + barW, padY);
            leftBar.lineTo(w * 0.08f + barW, botY - h * 0.02f);
            leftBar.lineTo(w * 0.08f, botY);
            leftBar.close();

            rightBar.reset();
            rightBar.moveTo(w * 0.92f - barW, padY);
            rightBar.lineTo(w * 0.92f, padY);
            rightBar.lineTo(w * 0.92f, botY);
            rightBar.lineTo(w * 0.92f - barW, botY - h * 0.02f);
            rightBar.close();

            diagBar.reset();
            diagBar.moveTo(w * 0.08f, padY);
            diagBar.lineTo(w * 0.08f + barW, padY);
            diagBar.lineTo(w * 0.92f, botY);
            diagBar.lineTo(w * 0.92f - barW, botY - h * 0.02f);
            diagBar.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(leftBar, darkRed);
            canvas.drawPath(rightBar, darkRed);
            canvas.drawPath(diagBar, brightRed);
        }
    }

    /** Crisp Twitch glitch speech bubble with white face and purple eyes. */
    private static class TwitchGlyphView extends View {
        private final Paint purplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path outerPath = new Path();
        private final Path innerPath = new Path();
        private final RectF eye1 = new RectF();
        private final RectF eye2 = new RectF();

        TwitchGlyphView(Context context) {
            super(context);
            purplePaint.setColor(0xFF9146FF);
            whitePaint.setColor(Color.WHITE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;

            outerPath.reset();
            outerPath.moveTo(w * 0.22f, h * 0.06f);
            outerPath.lineTo(w * 0.94f, h * 0.06f);
            outerPath.lineTo(w * 0.94f, h * 0.62f);
            outerPath.lineTo(w * 0.72f, h * 0.82f);
            outerPath.lineTo(w * 0.50f, h * 0.82f);
            outerPath.lineTo(w * 0.34f, h * 0.95f);
            outerPath.lineTo(w * 0.34f, h * 0.82f);
            outerPath.lineTo(w * 0.08f, h * 0.82f);
            outerPath.lineTo(w * 0.08f, h * 0.22f);
            outerPath.close();

            innerPath.reset();
            innerPath.moveTo(w * 0.26f, h * 0.16f);
            innerPath.lineTo(w * 0.84f, h * 0.16f);
            innerPath.lineTo(w * 0.84f, h * 0.56f);
            innerPath.lineTo(w * 0.68f, h * 0.70f);
            innerPath.lineTo(w * 0.44f, h * 0.70f);
            innerPath.lineTo(w * 0.34f, h * 0.78f);
            innerPath.lineTo(w * 0.34f, h * 0.70f);
            innerPath.lineTo(w * 0.26f, h * 0.70f);
            innerPath.close();

            eye1.set(w * 0.46f, h * 0.28f, w * 0.55f, h * 0.50f);
            eye2.set(w * 0.66f, h * 0.28f, w * 0.75f, h * 0.50f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(outerPath, purplePaint);
            canvas.drawPath(innerPath, whitePaint);
            canvas.drawRoundRect(eye1, 2f, 2f, purplePaint);
            canvas.drawRoundRect(eye2, 2f, 2f, purplePaint);
        }
    }

    /** Warm amber-gold Plex chevron. */
    private static class PlexGlyphView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        PlexGlyphView(Context context) {
            super(context);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            paint.setShader(new LinearGradient(
                0, 0, w, h,
                new int[]{0xFFFFC133, 0xFFE5A00D},
                null,
                Shader.TileMode.CLAMP
            ));
            path.reset();
            path.moveTo(w * 0.12f, h * 0.08f);
            path.lineTo(w * 0.50f, h * 0.08f);
            path.lineTo(w * 0.90f, h * 0.50f);
            path.lineTo(w * 0.50f, h * 0.92f);
            path.lineTo(w * 0.12f, h * 0.92f);
            path.lineTo(w * 0.52f, h * 0.50f);
            path.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(path, paint);
        }
    }

    /** Spotify green disc with three curved sound waves. */
    private static class SpotifyGlyphView extends View {
        private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path w1 = new Path();
        private final Path w2 = new Path();
        private final Path w3 = new Path();
        private float cx, cy, r;

        SpotifyGlyphView(Context context) {
            super(context);
            discPaint.setColor(0xFF1DB954);
            wavePaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStrokeCap(Paint.Cap.ROUND);
            wavePaint.setColor(0xFF111318);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            cx = w * 0.5f;
            cy = h * 0.5f;
            r = Math.min(w, h) * 0.46f;
            wavePaint.setStrokeWidth(Math.max(3f, r * 0.165f));

            w1.reset();
            w1.moveTo(cx - r * 0.52f, cy - r * 0.18f);
            w1.quadTo(cx + r * 0.05f, cy - r * 0.36f, cx + r * 0.56f, cy - r * 0.10f);

            w2.reset();
            w2.moveTo(cx - r * 0.44f, cy + r * 0.08f);
            w2.quadTo(cx + r * 0.04f, cy - r * 0.08f, cx + r * 0.48f, cy + r * 0.14f);

            w3.reset();
            w3.moveTo(cx - r * 0.36f, cy + r * 0.32f);
            w3.quadTo(cx + r * 0.03f, cy + r * 0.20f, cx + r * 0.38f, cy + r * 0.36f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawCircle(cx, cy, r, discPaint);
            canvas.drawPath(w1, wavePaint);
            canvas.drawPath(w2, wavePaint);
            canvas.drawPath(w3, wavePaint);
        }
    }

    /** Stremio violet rounded diamond with white play triangle. */
    private static class StremioGlyphView extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint triPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path triPath = new Path();
        private final RectF box = new RectF();
        private float cx, cy, corner;

        StremioGlyphView(Context context) {
            super(context);
            triPaint.setColor(Color.WHITE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            cx = w * 0.5f;
            cy = h * 0.5f;
            float side = Math.min(w, h) * 0.62f;
            box.set(cx - side * 0.5f, cy - side * 0.5f, cx + side * 0.5f, cy + side * 0.5f);
            corner = side * 0.16f;
            bgPaint.setShader(new LinearGradient(
                0, 0, w, h,
                new int[]{0xFF8A5AAB, 0xFF5D3A9B},
                null,
                Shader.TileMode.CLAMP
            ));

            triPath.reset();
            float tw = side * 0.34f;
            float th = side * 0.40f;
            triPath.moveTo(cx - tw * 0.4f, cy - th * 0.5f);
            triPath.lineTo(cx + tw * 0.65f, cy);
            triPath.lineTo(cx - tw * 0.4f, cy + th * 0.5f);
            triPath.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.save();
            canvas.rotate(45f, cx, cy);
            canvas.drawRoundRect(box, corner, corner, bgPaint);
            canvas.restore();
            canvas.drawPath(triPath, triPaint);
        }
    }

    /** Kodi cyan split diamond glyph. */
    private static class KodiGlyphView extends View {
        private final Paint cyanPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cutPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float cx, cy, corner, side;

        KodiGlyphView(Context context) {
            super(context);
            cyanPaint.setColor(0xFF17B2E7);
            cutPaint.setStyle(Paint.Style.STROKE);
            cutPaint.setColor(0xFF14161D);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            cx = w * 0.5f;
            cy = h * 0.5f;
            side = Math.min(w, h) * 0.62f;
            box.set(cx - side * 0.5f, cy - side * 0.5f, cx + side * 0.5f, cy + side * 0.5f);
            corner = side * 0.15f;
            cutPaint.setStrokeWidth(side * 0.12f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.save();
            canvas.rotate(45f, cx, cy);
            canvas.drawRoundRect(box, corner, corner, cyanPaint);
            canvas.drawLine(cx - side * 0.1f, cy - side * 0.6f, cx - side * 0.1f, cy + side * 0.6f, cutPaint);
            canvas.drawLine(cx - side * 0.1f, cy, cx + side * 0.6f, cy, cutPaint);
            canvas.restore();
        }
    }

    /** Disney+ cyan arc + plus glyph. */
    private static class DisneyPlusGlyphView extends View {
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint plusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arcOval = new RectF();
        private float px, py, pr;

        DisneyPlusGlyphView(Context context) {
            super(context);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            plusPaint.setStyle(Paint.Style.STROKE);
            plusPaint.setStrokeCap(Paint.Cap.ROUND);
            plusPaint.setColor(0xFF56CCF2);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            arcPaint.setShader(new LinearGradient(
                0, h * 0.5f, w, h * 0.5f,
                new int[]{0xFF1D4ED8, 0xFF38BDF8, 0xFF93E5FF},
                null,
                Shader.TileMode.CLAMP
            ));
            float stroke = Math.max(3.5f, h * 0.085f);
            arcPaint.setStrokeWidth(stroke);
            plusPaint.setStrokeWidth(stroke);
            arcOval.set(w * 0.08f, h * 0.16f, w * 0.92f, h * 0.98f);
            px = w * 0.52f;
            py = h * 0.64f;
            pr = h * 0.20f;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawArc(arcOval, 195f, 150f, false, arcPaint);
            canvas.drawLine(px - pr, py, px + pr, py, plusPaint);
            canvas.drawLine(px, py - pr, px, py + pr, plusPaint);
        }
    }

    /** Prime Video cyan smile arrow glyph. */
    private static class PrimeVideoGlyphView extends View {
        private final Paint smilePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path smilePath = new Path();
        private final Path tipPath = new Path();

        PrimeVideoGlyphView(Context context) {
            super(context);
            smilePaint.setStyle(Paint.Style.STROKE);
            smilePaint.setStrokeCap(Paint.Cap.ROUND);
            smilePaint.setStrokeJoin(Paint.Join.ROUND);
            smilePaint.setColor(0xFF00A8E1);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            smilePaint.setStrokeWidth(Math.max(4f, h * 0.12f));

            smilePath.reset();
            smilePath.moveTo(w * 0.12f, h * 0.42f);
            smilePath.quadTo(w * 0.50f, h * 0.84f, w * 0.86f, h * 0.46f);

            tipPath.reset();
            tipPath.moveTo(w * 0.72f, h * 0.40f);
            tipPath.lineTo(w * 0.88f, h * 0.45f);
            tipPath.lineTo(w * 0.82f, h * 0.65f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(smilePath, smilePaint);
            canvas.drawPath(tipPath, smilePaint);
        }
    }

    /** Crisp VLC traffic cone glyph. */
    private static class VlcGlyphView extends View {
        private final Paint orangePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path conePath = new Path();
        private final Path stripe1 = new Path();
        private final Path stripe2 = new Path();
        private final RectF baseRect = new RectF();

        VlcGlyphView(Context context) {
            super(context);
            orangePaint.setColor(0xFFFF8800);
            whitePaint.setColor(Color.WHITE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;

            conePath.reset();
            conePath.moveTo(w * 0.43f, h * 0.12f);
            conePath.lineTo(w * 0.57f, h * 0.12f);
            conePath.lineTo(w * 0.78f, h * 0.82f);
            conePath.lineTo(w * 0.22f, h * 0.82f);
            conePath.close();

            stripe1.reset();
            stripe1.moveTo(w * 0.37f, h * 0.34f);
            stripe1.lineTo(w * 0.63f, h * 0.34f);
            stripe1.lineTo(w * 0.67f, h * 0.47f);
            stripe1.lineTo(w * 0.33f, h * 0.47f);
            stripe1.close();

            stripe2.reset();
            stripe2.moveTo(w * 0.29f, h * 0.60f);
            stripe2.lineTo(w * 0.71f, h * 0.60f);
            stripe2.lineTo(w * 0.75f, h * 0.73f);
            stripe2.lineTo(w * 0.25f, h * 0.73f);
            stripe2.close();

            baseRect.set(w * 0.12f, h * 0.78f, w * 0.88f, h * 0.90f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawRoundRect(baseRect, 6f, 6f, orangePaint);
            canvas.drawPath(conePath, orangePaint);
            canvas.drawPath(stripe1, whitePaint);
            canvas.drawPath(stripe2, whitePaint);
        }
    }

    /** Apple TV: minimalist crisp white "tv" emblem. */
    private static class AppleTvGlyphView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path vPath = new Path();

        AppleTvGlyphView(Context context) {
            super(context);
            paint.setColor(0xF5FFFFFF);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            paint.setStrokeWidth(Math.max(4f, h * 0.13f));
            vPath.reset();
            // 't'
            vPath.moveTo(w * 0.25f, h * 0.16f);
            vPath.lineTo(w * 0.25f, h * 0.74f);
            vPath.quadTo(w * 0.25f, h * 0.84f, w * 0.36f, h * 0.84f);
            vPath.moveTo(w * 0.14f, h * 0.36f);
            vPath.lineTo(w * 0.36f, h * 0.36f);
            // 'v'
            vPath.moveTo(w * 0.50f, h * 0.36f);
            vPath.lineTo(w * 0.68f, h * 0.84f);
            vPath.lineTo(w * 0.86f, h * 0.36f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(vPath, paint);
        }
    }

    /** Max: bold royal-blue to white gradient "max" wordmark with signature dot. */
    private static class MaxGlyphView extends View {
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        MaxGlyphView(Context context) {
            super(context);
            textPaint.setTypeface(SANS_BOLD);
            textPaint.setTextAlign(Paint.Align.CENTER);
            dotPaint.setColor(0xFF4EA8FF);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            textPaint.setTextSize(h * 0.84f);
            textPaint.setShader(new LinearGradient(
                0, 0, w, h,
                new int[]{0xFF3E7BFF, 0xFF7CB8FF, 0xFFFFFFFF},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float baseline = h * 0.78f;
            canvas.drawText("max", w * 0.5f, baseline, textPaint);
            canvas.drawCircle(w * 0.525f, h * 0.55f, Math.max(2.5f, h * 0.075f), dotPaint);
        }
    }

    /** Emby: signature emerald rounded diamond with crisp white play triangle. */
    private static class EmbyGlyphView extends View {
        private final Paint greenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path diamondPath = new Path();
        private final Path playPath = new Path();

        EmbyGlyphView(Context context) {
            super(context);
            greenPaint.setColor(0xFF52B54B);
            whitePaint.setColor(Color.WHITE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            diamondPath.reset();
            diamondPath.moveTo(w * 0.50f, h * 0.08f);
            diamondPath.lineTo(w * 0.92f, h * 0.50f);
            diamondPath.lineTo(w * 0.50f, h * 0.92f);
            diamondPath.lineTo(w * 0.08f, h * 0.50f);
            diamondPath.close();

            playPath.reset();
            playPath.moveTo(w * 0.42f, h * 0.34f);
            playPath.lineTo(w * 0.67f, h * 0.50f);
            playPath.lineTo(w * 0.42f, h * 0.66f);
            playPath.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(diamondPath, greenPaint);
            canvas.drawPath(playPath, whitePaint);
        }
    }

    /** Moonlight: luminous silver-blue crescent moon with subtle star. */
    private static class MoonlightGlyphView extends View {
        private final Paint moonPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path moonPath = new Path();

        MoonlightGlyphView(Context context) {
            super(context);
            starPaint.setColor(0xFFDCEBFF);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            moonPaint.setShader(new LinearGradient(
                0, 0, w, h,
                new int[]{0xFFE8F2FF, 0xFF7CB8FF},
                null,
                Shader.TileMode.CLAMP
            ));
            moonPath.reset();
            moonPath.setFillType(Path.FillType.EVEN_ODD);
            float r = Math.min(w, h) * 0.40f;
            moonPath.addCircle(w * 0.48f, h * 0.52f, r, Path.Direction.CW);
            moonPath.addCircle(w * 0.62f, h * 0.40f, r * 0.80f, Path.Direction.CCW);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(moonPath, moonPaint);
            canvas.drawCircle(getWidth() * 0.72f, getHeight() * 0.28f, Math.max(2.5f, getWidth() * 0.055f), starPaint);
        }
    }

    /** TiviMate: sleek cyan-blue rounded TV bezel with play triangle. */
    private static class TiviMateGlyphView extends View {
        private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tvRect = new RectF();
        private final Path playPath = new Path();

        TiviMateGlyphView(Context context) {
            super(context);
            framePaint.setStyle(Paint.Style.STROKE);
            framePaint.setStrokeCap(Paint.Cap.ROUND);
            playPaint.setColor(0xF5FFFFFF);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float stroke = Math.max(3.5f, h * 0.095f);
            framePaint.setStrokeWidth(stroke);
            framePaint.setShader(new LinearGradient(
                0, 0, w, h,
                new int[]{0xFF38BDF8, 0xFF2563EB},
                null,
                Shader.TileMode.CLAMP
            ));
            tvRect.set(w * 0.10f, h * 0.14f, w * 0.90f, h * 0.76f);

            playPath.reset();
            playPath.moveTo(w * 0.43f, h * 0.31f);
            playPath.lineTo(w * 0.64f, h * 0.45f);
            playPath.lineTo(w * 0.43f, h * 0.59f);
            playPath.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            canvas.drawRoundRect(tvRect, h * 0.12f, h * 0.12f, framePaint);
            canvas.drawLine(w * 0.32f, h * 0.88f, w * 0.68f, h * 0.88f, framePaint);
            canvas.drawPath(playPath, playPaint);
        }
    }

    /** Crunchyroll: signature vibrant orange crescent ring emblem. */
    private static class CrunchyrollGlyphView extends View {
        private final Paint orangePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path ringPath = new Path();

        CrunchyrollGlyphView(Context context) {
            super(context);
            orangePaint.setColor(0xFFF47521);
            whitePaint.setColor(0xFF14161D);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            ringPath.reset();
            ringPath.setFillType(Path.FillType.EVEN_ODD);
            float r = Math.min(w, h) * 0.42f;
            ringPath.addCircle(w * 0.50f, h * 0.50f, r, Path.Direction.CW);
            ringPath.addCircle(w * 0.56f, h * 0.54f, r * 0.64f, Path.Direction.CCW);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(ringPath, orangePaint);
            float r = Math.min(getWidth(), getHeight()) * 0.14f;
            canvas.drawCircle(getWidth() * 0.68f, getHeight() * 0.38f, r, whitePaint);
        }
    }
}
