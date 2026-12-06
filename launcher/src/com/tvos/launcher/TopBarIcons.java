package com.tvos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Crisp zero-asset vector views for the OnyxTV top bar and telemetry HUD.
 */
final class TopBarIcons {

    private TopBarIcons() {}

    /**
     * Ultra-thin rounded progress bar for CPU/RAM/Storage telemetry and OTA progress.
     */
    static class MiniBarView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float progress = 0f;

        MiniBarView(Context context) {
            super(context);
            trackPaint.setColor(0x22FFFFFF);
            fillPaint.setColor(0xCCFFFFFF);
        }

        void setProgress(float p) {
            float clamped = Math.max(0f, Math.min(1f, p));
            if (Math.abs(clamped - progress) > 0.005f) {
                progress = clamped;
                if (progress >= 0.90f) {
                    fillPaint.setColor(0xE8E05A5A); // subtle coral at critical load
                } else if (progress >= 0.78f) {
                    fillPaint.setColor(0xE8E5B24B); // subtle warm amber at high load
                } else {
                    fillPaint.setColor(0xCCFFFFFF); // calm monochrome white
                }
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = h * 0.5f;
            rect.set(0, 0, w, h);
            canvas.drawRoundRect(rect, r, r, trackPaint);
            float fillW = Math.max(h, w * progress);
            if (progress > 0.005f) {
                rect.set(0, 0, Math.min(w, fillW), h);
                canvas.drawRoundRect(rect, r, r, fillPaint);
            }
        }
    }

    /**
     * Crisp vector Bluetooth rune icon.
     */
    static class BluetoothIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int baseColor = 0xEBFFFFFF;
        private boolean enabledVisual = true;

        BluetoothIconView(Context context) {
            super(context);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            applyColor();
        }

        void setTint(int color) {
            baseColor = color;
            applyColor();
            invalidate();
        }

        void setEnabledVisual(boolean enabled) {
            if (enabledVisual != enabled) {
                enabledVisual = enabled;
                applyColor();
                invalidate();
            }
        }

        private void applyColor() {
            if (enabledVisual) {
                paint.setColor(baseColor);
            } else {
                paint.setColor((baseColor & 0x00FFFFFF) | 0x55000000);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.48f;
            float stroke = Math.max(2.0f, h * 0.11f);
            paint.setStrokeWidth(stroke);

            path.reset();
            path.moveTo(w * 0.16f, h * 0.28f);
            path.lineTo(w * 0.84f, h * 0.72f);
            path.lineTo(cx, h * 0.92f);
            path.lineTo(cx, h * 0.08f);
            path.lineTo(w * 0.84f, h * 0.28f);
            path.lineTo(w * 0.16f, h * 0.72f);
            canvas.drawPath(path, paint);
        }
    }

    /**
     * Crisp vector Wi-Fi icon: full bright arcs when connected, dimmed with diagonal slash when disconnected.
     */
    static class WifiIconView extends View {
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint slashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private boolean connected = true;

        WifiIconView(Context context) {
            super(context);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            dimPaint.setStyle(Paint.Style.STROKE);
            dimPaint.setStrokeCap(Paint.Cap.ROUND);
            slashPaint.setStyle(Paint.Style.STROKE);
            slashPaint.setStrokeCap(Paint.Cap.ROUND);
            dotPaint.setStyle(Paint.Style.FILL);
            setTint(0xEBFFFFFF);
        }

        void setConnected(boolean isConnected) {
            if (this.connected != isConnected) {
                this.connected = isConnected;
                invalidate();
            }
        }

        void setTint(int color) {
            arcPaint.setColor(color);
            dotPaint.setColor(color);
            slashPaint.setColor(color);
            dimPaint.setColor((color & 0x00FFFFFF) | 0x45000000);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w * 0.5f;
            float cy = h * 0.84f;
            float stroke = Math.max(2.2f, h * 0.125f);
            arcPaint.setStrokeWidth(stroke);
            dimPaint.setStrokeWidth(stroke);
            slashPaint.setStrokeWidth(stroke);

            Paint activeArc = connected ? arcPaint : dimPaint;

            canvas.drawCircle(cx, cy, stroke * 0.65f, connected ? dotPaint : dimPaint);

            float[] radii = {h * 0.28f, h * 0.52f, h * 0.76f};
            for (float r : radii) {
                oval.set(cx - r, cy - r, cx + r, cy + r);
                canvas.drawArc(oval, -135f, 90f, false, activeArc);
            }

            if (!connected) {
                canvas.drawLine(w * 0.16f, h * 0.14f, w * 0.84f, h * 0.86f, slashPaint);
            }
        }
    }

    /**
     * Distinct horizontal sliders/tuning icon for OnyxTV Launcher Settings
     * (clearly differentiated from Android TV's gear icon) with a luminous blue
     * update dot when a newer GitHub release is available.
     */
    static class LauncherSettingsIconView extends View {
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean hasUpdate = false;
        private float dotCx, dotCy, dotR;

        LauncherSettingsIconView(Context context) {
            super(context);
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            knobPaint.setStyle(Paint.Style.FILL);
            dotHaloPaint.setStyle(Paint.Style.FILL);
            dotHaloPaint.setColor(0xFF14161D);
            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(0xFF4EA8FF);
            setTint(0xEBFFFFFF);
        }

        void setTint(int color) {
            linePaint.setColor(color);
            knobPaint.setColor(color);
            dotHaloPaint.setColor(color == Color.BLACK ? 0xF2FFFFFF : 0xFF14161D);
            invalidate();
        }

        void setHasUpdate(boolean available) {
            if (hasUpdate != available) {
                hasUpdate = available;
                invalidate();
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            dotCx = w * 0.84f;
            dotCy = h * 0.16f;
            dotR = Math.max(3.4f, w * 0.16f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float stroke = Math.max(1.9f, Math.min(w, h) * 0.10f);
            float knobR = Math.max(2.6f, Math.min(w, h) * 0.125f);
            linePaint.setStrokeWidth(stroke);

            float x1 = w * 0.15f;
            float x2 = w * 0.85f;
            float[] ys = {h * 0.25f, h * 0.50f, h * 0.75f};
            float[] knobs = {w * 0.34f, w * 0.66f, w * 0.42f};

            for (int i = 0; i < 3; i++) {
                canvas.drawLine(x1, ys[i], x2, ys[i], linePaint);
                canvas.drawCircle(knobs[i], ys[i], knobR, knobPaint);
            }

            if (hasUpdate) {
                canvas.drawCircle(dotCx, dotCy, dotR + 1.8f, dotHaloPaint);
                canvas.drawCircle(dotCx, dotCy, dotR, dotPaint);
            }
        }
    }
}
