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
 * Pre-computes geometry in onSizeChanged() so onDraw() performs zero allocations.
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
            if (baseColor != color) {
                baseColor = color;
                applyColor();
                invalidate();
            }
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
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            float cx = w * 0.48f;
            paint.setStrokeWidth(Math.max(2.0f, h * 0.11f));

            path.reset();
            path.moveTo(w * 0.16f, h * 0.28f);
            path.lineTo(w * 0.84f, h * 0.72f);
            path.lineTo(cx, h * 0.92f);
            path.lineTo(cx, h * 0.08f);
            path.lineTo(w * 0.84f, h * 0.28f);
            path.lineTo(w * 0.16f, h * 0.72f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(path, paint);
        }
    }

    /**
     * Crisp vector Wi-Fi / Ethernet icon:
     * - Wi-Fi connected: bright arcs
     * - Ethernet connected: crisp wired RJ-45 / network port glyph
     * - Offline: dimmed Wi-Fi arcs with diagonal slash
     */
    static class WifiIconView extends View {
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint slashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval0 = new RectF();
        private final RectF oval1 = new RectF();
        private final RectF oval2 = new RectF();
        private final RectF ethOuter = new RectF();
        private float cx, cy, dotR;
        private float ethCorner, ethPinTop, ethPinBot, ethPin1, ethPin2, ethPin3;
        private float slashX1, slashY1, slashX2, slashY2;
        private boolean connected = true;
        private boolean ethernet = false;
        private int currentTint = 0xEBFFFFFF;

        WifiIconView(Context context) {
            super(context);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setStrokeJoin(Paint.Join.ROUND);
            dimPaint.setStyle(Paint.Style.STROKE);
            dimPaint.setStrokeCap(Paint.Cap.ROUND);
            slashPaint.setStyle(Paint.Style.STROKE);
            slashPaint.setStrokeCap(Paint.Cap.ROUND);
            dotPaint.setStyle(Paint.Style.FILL);
            applyTint(currentTint);
        }

        void setNetworkState(boolean isConnected, boolean isEthernet) {
            if (this.connected != isConnected || this.ethernet != isEthernet) {
                this.connected = isConnected;
                this.ethernet = isEthernet;
                invalidate();
            }
        }

        void setTint(int color) {
            if (currentTint != color) {
                currentTint = color;
                applyTint(color);
                invalidate();
            }
        }

        private void applyTint(int color) {
            arcPaint.setColor(color);
            dotPaint.setColor(color);
            slashPaint.setColor(color);
            dimPaint.setColor((color & 0x00FFFFFF) | 0x45000000);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            cx = w * 0.5f;
            cy = h * 0.84f;
            float stroke = Math.max(2.2f, h * 0.125f);
            arcPaint.setStrokeWidth(stroke);
            dimPaint.setStrokeWidth(stroke);
            slashPaint.setStrokeWidth(stroke);
            dotR = stroke * 0.65f;

            float r0 = h * 0.28f;
            float r1 = h * 0.52f;
            float r2 = h * 0.76f;
            oval0.set(cx - r0, cy - r0, cx + r0, cy + r0);
            oval1.set(cx - r1, cy - r1, cx + r1, cy + r1);
            oval2.set(cx - r2, cy - r2, cx + r2, cy + r2);

            slashX1 = w * 0.16f;
            slashY1 = h * 0.14f;
            slashX2 = w * 0.84f;
            slashY2 = h * 0.86f;

            // Ethernet port silhouette
            float padX = w * 0.14f;
            float padY = h * 0.12f;
            ethOuter.set(padX, padY, w - padX, h - padY);
            ethCorner = Math.max(2.5f, h * 0.15f);
            ethPinTop = padY + stroke * 0.6f;
            ethPinBot = h * 0.48f;
            ethPin1 = w * 0.34f;
            ethPin2 = w * 0.50f;
            ethPin3 = w * 0.66f;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (connected && ethernet) {
                canvas.drawRoundRect(ethOuter, ethCorner, ethCorner, arcPaint);
                canvas.drawLine(ethPin1, ethPinTop, ethPin1, ethPinBot, arcPaint);
                canvas.drawLine(ethPin2, ethPinTop, ethPin2, ethPinBot, arcPaint);
                canvas.drawLine(ethPin3, ethPinTop, ethPin3, ethPinBot, arcPaint);
                return;
            }

            Paint activeArc = connected ? arcPaint : dimPaint;
            canvas.drawCircle(cx, cy, dotR, connected ? dotPaint : dimPaint);
            canvas.drawArc(oval0, -135f, 90f, false, activeArc);
            canvas.drawArc(oval1, -135f, 90f, false, activeArc);
            canvas.drawArc(oval2, -135f, 90f, false, activeArc);

            if (!connected) {
                canvas.drawLine(slashX1, slashY1, slashX2, slashY2, slashPaint);
            }
        }
    }

    /**
     * Distinct horizontal sliders/tuning icon for OnyxTV Launcher Settings
     * with a luminous blue update dot when a newer GitHub release is available.
     */
    static class LauncherSettingsIconView extends View {
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean hasUpdate = false;
        private int currentTint = 0xEBFFFFFF;
        private float x1, x2, knobR;
        private float y0, y1, y2;
        private float k0, k1, k2;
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
            applyTint(currentTint);
        }

        void setTint(int color) {
            if (currentTint != color) {
                currentTint = color;
                applyTint(color);
                invalidate();
            }
        }

        private void applyTint(int color) {
            linePaint.setColor(color);
            knobPaint.setColor(color);
            dotHaloPaint.setColor(color == Color.BLACK ? 0xF2FFFFFF : 0xFF14161D);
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
            float stroke = Math.max(1.9f, Math.min(w, h) * 0.10f);
            knobR = Math.max(2.6f, Math.min(w, h) * 0.125f);
            linePaint.setStrokeWidth(stroke);

            x1 = w * 0.15f;
            x2 = w * 0.85f;
            y0 = h * 0.25f;
            y1 = h * 0.50f;
            y2 = h * 0.75f;
            k0 = w * 0.34f;
            k1 = w * 0.66f;
            k2 = w * 0.42f;

            dotCx = w * 0.84f;
            dotCy = h * 0.16f;
            dotR = Math.max(3.4f, w * 0.16f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawLine(x1, y0, x2, y0, linePaint);
            canvas.drawCircle(k0, y0, knobR, knobPaint);
            canvas.drawLine(x1, y1, x2, y1, linePaint);
            canvas.drawCircle(k1, y1, knobR, knobPaint);
            canvas.drawLine(x1, y2, x2, y2, linePaint);
            canvas.drawCircle(k2, y2, knobR, knobPaint);

            if (hasUpdate) {
                canvas.drawCircle(dotCx, dotCy, dotR + 1.8f, dotHaloPaint);
                canvas.drawCircle(dotCx, dotCy, dotR, dotPaint);
            }
        }
    }
}
