package com.tvos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * App tile view for the home dock.
 * Pre-renders the smoked glass surface + rounded border into shared Bitmaps
 * and animates via hardware layers for locked 60fps on Mali-G31.
 */
public class AppCardView extends LinearLayout {

    public final String packageName;
    public final String label;
    public final String subtitle;

    private final FrameLayout cardContainer;
    private final BitmapDrawable normalBg;
    private final BitmapDrawable focusedBg;
    private final TextView titleView;
    private final View runningDot;
    private boolean isCurrentlyFocused = false;

    private static final DecelerateInterpolator FOCUS_INTERPOLATOR = new DecelerateInterpolator(1.7f);
    private static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Shared pre-rendered card bitmaps keyed by dimensions
    private static int cachedW = -1;
    private static int cachedH = -1;
    private static Bitmap cachedNormalBmp;
    private static Bitmap cachedFocusedBmp;

    public AppCardView(Context context, String packageName, String label, String subtitle,
                       Drawable icon, int cardWidthPx, int cardHeightPx) {
        super(context);
        this.packageName = packageName;
        this.label = label;
        this.subtitle = subtitle;

        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        setClipChildren(false);
        setClipToPadding(false);

        final float radius = dp(20);
        ensureCardBitmaps(cardWidthPx, cardHeightPx, radius);
        normalBg = new BitmapDrawable(getResources(), cachedNormalBmp);
        focusedBg = new BitmapDrawable(getResources(), cachedFocusedBmp);

        cardContainer = new FrameLayout(context);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(cardWidthPx, cardHeightPx);
        cardContainer.setLayoutParams(cardLp);
        cardContainer.setBackground(normalBg);
        cardContainer.setOutlineProvider(null);

        // Crisp centered borderless app icon
        int iconSize = (int) (cardHeightPx * 0.54f);
        if ("org.jellyfin.androidtv".equals(packageName)) {
            JellyfinGlyphView jfGlyph = new JellyfinGlyphView(context);
            FrameLayout.LayoutParams jfLp = new FrameLayout.LayoutParams(iconSize, iconSize);
            jfLp.gravity = Gravity.CENTER;
            jfGlyph.setLayoutParams(jfLp);
            cardContainer.addView(jfGlyph);
        } else if ("com.google.android.youtube.tv".equals(packageName)) {
            YouTubeGlyphView ytGlyph = new YouTubeGlyphView(context);
            FrameLayout.LayoutParams ytLp = new FrameLayout.LayoutParams(
                (int) (iconSize * 1.36f),
                (int) (iconSize * 0.94f)
            );
            ytLp.gravity = Gravity.CENTER;
            ytGlyph.setLayoutParams(ytLp);
            cardContainer.addView(ytGlyph);
        } else if ("com.android.tv.settings".equals(packageName)) {
            SettingsGlyphView settingsGlyph = new SettingsGlyphView(context);
            FrameLayout.LayoutParams stLp = new FrameLayout.LayoutParams(iconSize, iconSize);
            stLp.gravity = Gravity.CENTER;
            settingsGlyph.setLayoutParams(stLp);
            cardContainer.addView(settingsGlyph);
        } else if (icon != null) {
            ImageView iv = new ImageView(context);
            FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconSize, iconSize);
            iconLp.gravity = Gravity.CENTER;
            iv.setLayoutParams(iconLp);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageDrawable(icon);
            cardContainer.addView(iv);
        }

        addView(cardContainer);

        titleView = new TextView(context);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
            cardWidthPx,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        titleLp.topMargin = dp(13);
        titleView.setLayoutParams(titleLp);
        titleView.setText(label);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        titleView.setTypeface(SANS_MEDIUM);
        titleView.setTextColor(0x90FFFFFF);
        titleView.setLetterSpacing(0.02f);
        titleView.setGravity(Gravity.CENTER);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        addView(titleView);

        // macOS-style subtle frosted-white indicator dot when app is active in memory
        runningDot = new View(context);
        int dotSize = dp(4);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dotSize, dotSize);
        dotLp.topMargin = dp(5);
        runningDot.setLayoutParams(dotLp);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xD9FFFFFF);
        runningDot.setBackground(dotBg);
        runningDot.setAlpha(0f);
        addView(runningDot);
    }

    private void ensureCardBitmaps(int w, int h, float radius) {
        if (w <= 0 || h <= 0) return;
        if (cachedW == w && cachedH == h
                && cachedNormalBmp != null && !cachedNormalBmp.isRecycled()
                && cachedFocusedBmp != null && !cachedFocusedBmp.isRecycled()) {
            return;
        }
        cachedW = w;
        cachedH = h;
        cachedNormalBmp = renderGlassCardBitmap(w, h, radius, false);
        cachedFocusedBmp = renderGlassCardBitmap(w, h, radius, true);
    }

    private Bitmap renderGlassCardBitmap(int w, int h, float radius, boolean highlighted) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        Path clipPath = new Path();
        RectF fullRect = new RectF(0, 0, w, h);
        clipPath.addRoundRect(fullRect, radius, radius, Path.Direction.CW);

        canvas.save();
        canvas.clipPath(clipPath);

        // 1. Neutral smoked dark-glass gradient
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int top = highlighted ? 0xFF232630 : 0xFF171920;
        int bot = highlighted ? 0xFF13151B : 0xFF0D0F14;
        bgPaint.setShader(new LinearGradient(
            0, 0, w * 0.25f, h,
            new int[]{top, bot},
            null,
            Shader.TileMode.CLAMP
        ));
        canvas.drawRect(fullRect, bgPaint);

        // 2. Top specular sheen
        Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int sheenTop = highlighted ? 0x16FFFFFF : 0x0BFFFFFF;
        int sheenMid = highlighted ? 0x06FFFFFF : 0x03FFFFFF;
        sheenPaint.setShader(new LinearGradient(
            0, 0, 0, h * 0.36f,
            new int[]{sheenTop, sheenMid, 0x00FFFFFF},
            new float[]{0f, 0.45f, 1f},
            Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, 0, w, h * 0.36f, sheenPaint);

        // 3. Subtle top glass rim
        Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(Math.max(1.5f, h * 0.012f));
        rimPaint.setShader(new LinearGradient(
            w * 0.12f, 0, w * 0.88f, 0,
            new int[]{0x00FFFFFF, highlighted ? 0x36FFFFFF : 0x16FFFFFF, 0x00FFFFFF},
            new float[]{0f, 0.5f, 1f},
            Shader.TileMode.CLAMP
        ));
        canvas.drawLine(w * 0.12f, 1f, w * 0.88f, 1f, rimPaint);

        canvas.restore();

        // 4. Crisp focus / ambient border ring
        float strokeW = highlighted ? dp(1.6f) : dp(1f);
        Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(strokeW);
        borderPaint.setColor(highlighted ? 0xE6FFFFFF : 0x1CFFFFFF);
        float halfStroke = strokeW * 0.5f;
        RectF strokeRect = new RectF(halfStroke, halfStroke, w - halfStroke, h - halfStroke);
        canvas.drawRoundRect(strokeRect, Math.max(0f, radius - halfStroke), Math.max(0f, radius - halfStroke), borderPaint);

        return bmp;
    }

    public void setRunning(boolean running) {
        float target = running ? 1f : 0f;
        if (Math.abs(runningDot.getAlpha() - target) > 0.01f) {
            runningDot.animate()
                .alpha(target)
                .setDuration(180)
                .start();
        }
    }

    public void setFocusedVisual(boolean focused) {
        if (isCurrentlyFocused == focused && cardContainer.getBackground() == (focused ? focusedBg : normalBg)) {
            return;
        }
        isCurrentlyFocused = focused;
        cardContainer.setBackground(focused ? focusedBg : normalBg);

        float scale = focused ? 1.075f : 1.0f;
        float liftY = focused ? -dp(3) : 0f;

        cardContainer.animate().cancel();
        cardContainer.animate()
            .scaleX(scale)
            .scaleY(scale)
            .translationY(liftY)
            .setDuration(170)
            .setInterpolator(FOCUS_INTERPOLATOR)
            .start();

        setTranslationZ(focused ? dp(4) : 0f);
        titleView.setTextColor(focused ? Color.WHITE : 0x8AFFFFFF);
        titleView.animate().cancel();
        titleView.animate()
            .alpha(focused ? 1.0f : 0.72f)
            .setDuration(160)
            .start();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                && event.getRepeatCount() == 0) {
            cardContainer.animate()
                .scaleX(1.02f)
                .scaleY(1.02f)
                .setDuration(75)
                .setInterpolator(FOCUS_INTERPOLATOR)
                .start();
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            float target = isCurrentlyFocused ? 1.075f : 1.0f;
            cardContainer.animate()
                .scaleX(target)
                .scaleY(target)
                .setDuration(130)
                .setInterpolator(FOCUS_INTERPOLATOR)
                .start();
        }
        return super.onKeyUp(keyCode, event);
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
        ));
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

    /**
     * Sleek Apple/tvOS-inspired brushed-silver vector gear icon for Settings.
     */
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
}
