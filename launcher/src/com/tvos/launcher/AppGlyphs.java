package com.tvos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Built-in crisp vector glyphs for popular Android TV / Google TV apps.
 * Keeps tiles razor-sharp and borderless on smoked glass without external assets.
 */
public final class AppGlyphs {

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
                return true;
            default:
                return false;
        }
    }

    public static View createGlyphView(Context ctx, String pkg, int iconSize) {
        if (pkg == null) return null;
        View v = null;
        int w = iconSize;
        int h = iconSize;

        switch (pkg) {
            case "org.jellyfin.androidtv":
                v = new JellyfinGlyphView(ctx);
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
            default:
                return null;
        }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.gravity = Gravity.CENTER;
        v.setLayoutParams(lp);
        return v;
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
}
