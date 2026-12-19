package io.mininxd.nfsu2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import java.util.Random;

/**
 * Lightweight, transparent snowfall layer rendered by the launcher APK.
 * It does not read, extract, or modify any game asset.
 */
final class SnowfallOverlay extends View {
    private static final int FLAKE_COUNT = 72;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random(0x4E465355);
    private final float[] x = new float[FLAKE_COUNT];
    private final float[] y = new float[FLAKE_COUNT];
    private final float[] radius = new float[FLAKE_COUNT];
    private final float[] speed = new float[FLAKE_COUNT];
    private final float[] drift = new float[FLAKE_COUNT];
    private final int[] alpha = new int[FLAKE_COUNT];
    private boolean running = true;
    private long lastFrameNanos;

    SnowfallOverlay(Context context) {
        super(context);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setBackgroundColor(Color.TRANSPARENT);
        setClickable(false);
        setFocusable(false);
        paint.setColor(Color.WHITE);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < FLAKE_COUNT; i++) {
            radius[i] = 0.7f + random.nextFloat() * 1.8f;
            speed[i] = 34f + random.nextFloat() * 88f;
            drift[i] = -13f + random.nextFloat() * 26f;
            alpha[i] = 105 + random.nextInt(125);
        }
    }

    void setRunning(boolean active) {
        running = active;
        lastFrameNanos = 0L;
        if (active) postInvalidateOnAnimation();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        for (int i = 0; i < FLAKE_COUNT; i++) {
            x[i] = random.nextFloat() * Math.max(1, w);
            y[i] = random.nextFloat() * Math.max(1, h);
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!running || getWidth() <= 0 || getHeight() <= 0) return;

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f :
                Math.min(0.045f, Math.max(0.001f, (now - lastFrameNanos) / 1000000000f));
        lastFrameNanos = now;
        float w = getWidth();
        float h = getHeight();

        for (int i = 0; i < FLAKE_COUNT; i++) {
            paint.setAlpha(alpha[i]);
            canvas.drawCircle(x[i], y[i], radius[i], paint);
            y[i] += speed[i] * dt;
            x[i] += drift[i] * dt;
            if (y[i] > h + 4f) {
                y[i] = -4f - random.nextFloat() * 24f;
                x[i] = random.nextFloat() * w;
            }
            if (x[i] < -5f) x[i] = w + 4f;
            else if (x[i] > w + 5f) x[i] = -4f;
        }
        postInvalidateDelayed(33L);
    }
}
