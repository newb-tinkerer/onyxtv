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
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * App tile view for the home dock.
 * Pre-renders smoked-glass surfaces into shared Bitmaps and uses pre-rasterized
 * glyphs for smooth 60fps transitions on Mali-G31.
 */
public class AppCardView extends LinearLayout {

    public final String packageName;
    public final String label;
    public final String subtitle;

    private static final float UNFOCUSED_TITLE_ALPHA = 0.54f;

    private final FrameLayout cardContainer;
    private final int cardWidthPx;
    private final int cardHeightPx;
    private final float cardRadius;
    private final BitmapDrawable normalBg;
    private final BitmapDrawable focusedBg;
    private BitmapDrawable grabbedBg;
    private final TextView titleView;
    private final View runningDot;
    private boolean isCurrentlyFocused = false;
    private boolean isCurrentlyGrabbed = false;

    private static final Interpolator FOCUS_INTERPOLATOR = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Shared pre-rendered card bitmaps keyed by dimensions (grabbed built lazily on rearrange)
    private static int cachedW = -1;
    private static int cachedH = -1;
    private static Bitmap cachedNormalBmp;
    private static Bitmap cachedFocusedBmp;
    private static Bitmap cachedGrabbedBmp;

    public AppCardView(Context context, String packageName, String label, String subtitle,
                       Drawable icon, int cardWidthPx, int cardHeightPx) {
        super(context);
        this.packageName = packageName;
        this.label = label;
        this.subtitle = subtitle;
        this.cardWidthPx = cardWidthPx;
        this.cardHeightPx = cardHeightPx;
        this.cardRadius = dp(20);

        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        setClipChildren(false);
        setClipToPadding(false);
        setOutlineProvider(null);

        ensureCardBitmaps(cardWidthPx, cardHeightPx, cardRadius);
        normalBg = new BitmapDrawable(getResources(), cachedNormalBmp);
        focusedBg = new BitmapDrawable(getResources(), cachedFocusedBmp);

        cardContainer = new FrameLayout(context);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(cardWidthPx, cardHeightPx);
        cardContainer.setLayoutParams(cardLp);
        cardContainer.setBackground(normalBg);
        cardContainer.setOutlineProvider(null);

        // Crisp centered borderless app icon (cached pre-rendered glyph or downscaled app icon)
        int iconSize = (int) (cardHeightPx * 0.54f);
        View customGlyph = AppGlyphs.createGlyphView(context, packageName, iconSize);
        if (customGlyph != null) {
            cardContainer.addView(customGlyph);
        } else if (icon != null) {
            ImageView iv = new ImageView(context);
            FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconSize, iconSize);
            iconLp.gravity = Gravity.CENTER;
            iv.setLayoutParams(iconLp);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageDrawable(icon);
            cardContainer.addView(iv);
        } else {
            View fallbackGlyph = AppGlyphs.createFallbackGlyphView(context, packageName, iconSize);
            if (fallbackGlyph != null) {
                cardContainer.addView(fallbackGlyph);
            }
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
        titleView.setTextColor(Color.WHITE);
        titleView.setAlpha(UNFOCUSED_TITLE_ALPHA);
        titleView.setLetterSpacing(0.02f);
        titleView.setGravity(Gravity.CENTER);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        addView(titleView);

        // macOS-style subtle frosted-white indicator dot when app is active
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
        cachedNormalBmp = renderGlassCardBitmap(w, h, radius, 0);
        cachedFocusedBmp = renderGlassCardBitmap(w, h, radius, 1);
        cachedGrabbedBmp = null; // built lazily only when Rearrange Mode grabs a card
    }

    private BitmapDrawable getGrabbedBg() {
        if (grabbedBg == null) {
            if (cachedW != cardWidthPx || cachedH != cardHeightPx
                    || cachedGrabbedBmp == null || cachedGrabbedBmp.isRecycled()) {
                cachedGrabbedBmp = renderGlassCardBitmap(cardWidthPx, cardHeightPx, cardRadius, 2);
            }
            grabbedBg = new BitmapDrawable(getResources(), cachedGrabbedBmp);
        }
        return grabbedBg;
    }

    // state: 0 = normal, 1 = focused, 2 = grabbed (rearrange lock)
    private Bitmap renderGlassCardBitmap(int w, int h, float radius, int state) {
        boolean highlighted = state >= 1;
        boolean grabbed = state == 2;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        Path clipPath = new Path();
        RectF fullRect = new RectF(0, 0, w, h);
        clipPath.addRoundRect(fullRect, radius, radius, Path.Direction.CW);

        canvas.save();
        canvas.clipPath(clipPath);

        // 1. Neutral smoked dark-glass gradient
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int top = grabbed ? 0xFF222A3A : (highlighted ? 0xFF232630 : 0xFF171920);
        int bot = grabbed ? 0xFF131926 : (highlighted ? 0xFF13151B : 0xFF0D0F14);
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
            new int[]{0x00FFFFFF, grabbed ? 0x704EA8FF : (highlighted ? 0x36FFFFFF : 0x16FFFFFF), 0x00FFFFFF},
            new float[]{0f, 0.5f, 1f},
            Shader.TileMode.CLAMP
        ));
        canvas.drawLine(w * 0.12f, 1f, w * 0.88f, 1f, rimPaint);

        canvas.restore();

        // 4. Crisp focus / ambient / grabbed border ring
        float strokeW = grabbed ? dp(2.2f) : (highlighted ? dp(1.6f) : dp(1f));
        Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(strokeW);
        borderPaint.setColor(grabbed ? 0xFF4EA8FF : (highlighted ? 0xE6FFFFFF : 0x1CFFFFFF));
        float halfStroke = strokeW * 0.5f;
        RectF strokeRect = new RectF(halfStroke, halfStroke, w - halfStroke, h - halfStroke);
        canvas.drawRoundRect(strokeRect, Math.max(0f, radius - halfStroke), Math.max(0f, radius - halfStroke), borderPaint);

        return bmp;
    }

    public void setRunning(boolean running) {
        float target = running ? 1f : 0f;
        if (Math.abs(runningDot.getAlpha() - target) > 0.01f) {
            runningDot.animate().cancel();
            runningDot.animate()
                .alpha(target)
                .setDuration(OnyxPrefs.animDuration(200))
                .setInterpolator(FOCUS_INTERPOLATOR)
                .start();
        }
    }

    /**
     * Driven from a single shared ValueAnimator in MainActivity during Rearrange Mode.
     * Hardware layer flattens card glass + glyph into a single rotated texture quad on Mali-G31.
     */
    public void setWiggleLayerEnabled(boolean enabled) {
        int desired = enabled ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
        if (cardContainer.getLayerType() != desired) {
            cardContainer.setLayerType(desired, null);
        }
    }

    public void setWiggleRotation(float degrees) {
        cardContainer.setRotation(degrees);
    }

    public void resetWiggleSmoothly() {
        if (Math.abs(cardContainer.getRotation()) > 0.01f) {
            cardContainer.animate()
                .rotation(0f)
                .setDuration(OnyxPrefs.animDuration(150))
                .setInterpolator(FOCUS_INTERPOLATOR)
                .withEndAction(() -> setWiggleLayerEnabled(false))
                .start();
        } else {
            cardContainer.setRotation(0f);
            setWiggleLayerEnabled(false);
        }
    }

    public void setGrabbedVisual(boolean grabbed) {
        if (isCurrentlyGrabbed == grabbed) return;
        isCurrentlyGrabbed = grabbed;
        if (grabbed) {
            cardContainer.animate().cancel();
            cardContainer.setRotation(0f);
            setWiggleLayerEnabled(false);
        }
        applyVisualState();
    }

    public void setFocusedVisual(boolean focused) {
        if (isCurrentlyFocused == focused && !isCurrentlyGrabbed
                && cardContainer.getBackground() == (focused ? focusedBg : normalBg)) {
            return;
        }
        isCurrentlyFocused = focused;
        applyVisualState();
    }

    private void applyVisualState() {
        boolean grabbed = isCurrentlyGrabbed;
        boolean focused = isCurrentlyFocused;

        cardContainer.setBackground(grabbed ? getGrabbedBg() : (focused ? focusedBg : normalBg));

        float scale = grabbed ? 1.10f : (focused ? 1.075f : 1.0f);
        float liftY = grabbed ? -dp(11) : (focused ? -dp(3) : 0f);

        cardContainer.animate().cancel();
        cardContainer.animate()
            .scaleX(scale)
            .scaleY(scale)
            .translationY(liftY)
            .setDuration(OnyxPrefs.animDuration(190))
            .setInterpolator(FOCUS_INTERPOLATOR)
            .start();

        // Only elevate grabbed cards during rearrange; adjacent tiles never overlap on normal focus
        setTranslationZ(grabbed ? dp(8) : 0f);

        String desiredTitle = grabbed ? ("◀  " + label + "  ▶") : label;
        if (!desiredTitle.contentEquals(titleView.getText())) {
            titleView.setText(desiredTitle);
        }
        int desiredColor = grabbed ? 0xFF7CB8FF : Color.WHITE;
        if (titleView.getCurrentTextColor() != desiredColor) {
            titleView.setTextColor(desiredColor);
        }
        float desiredAlpha = (grabbed || focused) ? 1.0f : UNFOCUSED_TITLE_ALPHA;
        titleView.animate().cancel();
        titleView.animate()
            .alpha(desiredAlpha)
            .setDuration(OnyxPrefs.animDuration(180))
            .setInterpolator(FOCUS_INTERPOLATOR)
            .start();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                && event.getRepeatCount() == 0 && !isCurrentlyGrabbed) {
            cardContainer.animate().cancel();
            cardContainer.animate()
                .scaleX(1.02f)
                .scaleY(1.02f)
                .setDuration(OnyxPrefs.animDuration(90))
                .setInterpolator(FOCUS_INTERPOLATOR)
                .start();
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if ((keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                && !isCurrentlyGrabbed) {
            float target = isCurrentlyFocused ? 1.075f : 1.0f;
            cardContainer.animate().cancel();
            cardContainer.animate()
                .scaleX(target)
                .scaleY(target)
                .setDuration(OnyxPrefs.animDuration(150))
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
}
