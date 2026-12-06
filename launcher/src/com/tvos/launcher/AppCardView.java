package com.tvos.launcher;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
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
import android.view.animation.AccelerateDecelerateInterpolator;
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
    private final BitmapDrawable grabbedBg;
    private final TextView titleView;
    private final View runningDot;
    private boolean isCurrentlyFocused = false;
    private boolean isCurrentlyGrabbed = false;
    private ObjectAnimator wiggleAnim;

    private static final DecelerateInterpolator FOCUS_INTERPOLATOR = new DecelerateInterpolator(1.7f);
    private static final AccelerateDecelerateInterpolator WIGGLE_INTERPOLATOR = new AccelerateDecelerateInterpolator();
    private static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // Shared pre-rendered card bitmaps keyed by dimensions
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
        grabbedBg = new BitmapDrawable(getResources(), cachedGrabbedBmp);

        cardContainer = new FrameLayout(context);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(cardWidthPx, cardHeightPx);
        cardContainer.setLayoutParams(cardLp);
        cardContainer.setBackground(normalBg);
        cardContainer.setOutlineProvider(null);

        // Crisp centered borderless app icon (built-in vector glyph or app drawable)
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
                && cachedFocusedBmp != null && !cachedFocusedBmp.isRecycled()
                && cachedGrabbedBmp != null && !cachedGrabbedBmp.isRecycled()) {
            return;
        }
        cachedW = w;
        cachedH = h;
        cachedNormalBmp = renderGlassCardBitmap(w, h, radius, 0);
        cachedFocusedBmp = renderGlassCardBitmap(w, h, radius, 1);
        cachedGrabbedBmp = renderGlassCardBitmap(w, h, radius, 2);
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
            runningDot.animate()
                .alpha(target)
                .setDuration(180)
                .start();
        }
    }

    public void setWiggling(boolean wiggling, long phaseOffsetMs) {
        if (wiggling) {
            if (wiggleAnim != null && wiggleAnim.isRunning()) return;
            cardContainer.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            wiggleAnim = ObjectAnimator.ofFloat(cardContainer, "rotation", -1.25f, 1.25f);
            wiggleAnim.setDuration(260);
            wiggleAnim.setRepeatMode(ValueAnimator.REVERSE);
            wiggleAnim.setRepeatCount(ValueAnimator.INFINITE);
            wiggleAnim.setInterpolator(WIGGLE_INTERPOLATOR);
            wiggleAnim.setCurrentPlayTime(phaseOffsetMs % 520L);
            wiggleAnim.start();
        } else {
            if (wiggleAnim != null) {
                wiggleAnim.cancel();
                wiggleAnim = null;
            }
            cardContainer.animate()
                .rotation(0f)
                .setDuration(120)
                .withEndAction(() -> cardContainer.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (wiggleAnim != null) {
            wiggleAnim.cancel();
            wiggleAnim = null;
        }
    }

    public void setGrabbedVisual(boolean grabbed) {
        if (isCurrentlyGrabbed == grabbed) return;
        isCurrentlyGrabbed = grabbed;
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

        cardContainer.setBackground(grabbed ? grabbedBg : (focused ? focusedBg : normalBg));

        float scale = grabbed ? 1.10f : (focused ? 1.075f : 1.0f);
        float liftY = grabbed ? -dp(11) : (focused ? -dp(3) : 0f);

        cardContainer.animate().cancel();
        cardContainer.animate()
            .scaleX(scale)
            .scaleY(scale)
            .translationY(liftY)
            .setDuration(160)
            .setInterpolator(FOCUS_INTERPOLATOR)
            .start();

        setTranslationZ(grabbed ? dp(8) : (focused ? dp(4) : 0f));
        titleView.setText(grabbed ? ("◀  " + label + "  ▶") : label);
        titleView.setTextColor(grabbed ? 0xFF7CB8FF : (focused ? Color.WHITE : 0x8AFFFFFF));
        titleView.animate().cancel();
        titleView.animate()
            .alpha((grabbed || focused) ? 1.0f : 0.72f)
            .setDuration(150)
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
}
