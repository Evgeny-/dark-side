package io.evgeny.darkside;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Full-screen animated sky with the eclipse, placed behind the {@link DialView}. */
public class SkyView extends View {
    /**
     * The sky is drawn smaller and stretched by the GPU: a third of the pixels to compute, and a
     * soft picture does not show it. The number and the ring are drawn sharp on top.
     */
    private static final float SCALE = 0.6f;
    private static final int TABLE = 256;

    private final RuntimeShader shader;
    private final Paint paint = new Paint();
    private final int[] here = new int[2];
    private final int[] there = new int[2];
    private final long startedAt = SystemClock.uptimeMillis();
    // Every launch shows another moment of the sky.
    private final float startTime = (float) (Math.random() * 600);
    private long lastFrame = startedAt;
    private final float[] rects = new float[12];
    private DialView dial;
    private View[] cards = {};

    public SkyView(Context context, AttributeSet attrs) {
        super(context, attrs);
        try (InputStream in = getResources().openRawResource(R.raw.eclipse)) {
            shader = new RuntimeShader(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        shader.setInputBuffer("uFog", fog());
        shader.setInputBuffer("uDots", dots());
        shader.setInputBuffer("uMoon", moon());
        shader.setFloatUniform("uStars", 1f);
        paint.setShader(shader);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        setPivotX(0);
        setPivotY(0);
        setScaleX(1 / SCALE);
        setScaleY(1 / SCALE);
        if (Build.VERSION.SDK_INT >= 35) {
            // The sky moves slowly: no need to wake the display to 120 Hz for it.
            setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_NORMAL);
        }
    }

    private BitmapShader moon() {
        Bitmap map = BitmapFactory.decodeResource(getResources(), R.drawable.moon);
        BitmapShader shader = new BitmapShader(map, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP);
        shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return shader;
    }

    /** The generator behind both pictures: the same numbers on every phone. */
    private static byte[] bytes(int seed, int count) {
        byte[] out = new byte[count];
        int state = seed;
        for (int i = 0; i < count; i++) {
            state = state * 1664525 + 1013904223;
            out[i] = (byte) (state >>> 24);
        }
        return out;
    }

    /** 256 x 256 random bytes in red, green and blue: where the stars are, and the grain. */
    private static BitmapShader dots() {
        byte[] value = bytes(7, TABLE * TABLE * 3);
        int[] pixels = new int[TABLE * TABLE];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = Color.rgb(value[3 * i] & 255, value[3 * i + 1] & 255, value[3 * i + 2] & 255);
        }
        return table(pixels, BitmapShader.FILTER_MODE_NEAREST);
    }

    /**
     * 256 x 256 soft clouds that tile, three unrelated fields in red, green and blue. The shader
     * reads the nebula and the corona out of this picture, so it needs no noise arithmetic.
     */
    private static BitmapShader fog() {
        int[] pixels = new int[TABLE * TABLE];
        double[] field = new double[TABLE * TABLE];
        for (int channel = 0; channel < 3; channel++) {
            Arrays.fill(field, 0);
            double amp = 0.5;
            for (int cells = 2; cells <= 16; cells *= 2) {
                byte[] grid = bytes(101 + 17 * channel + cells, cells * cells);
                double step = (double) TABLE / cells;
                for (int y = 0; y < TABLE; y++) {
                    int y0 = (int) (y / step);
                    int y1 = (y0 + 1) % cells;
                    double fy = y / step - y0;
                    fy = fy * fy * (3 - 2 * fy);
                    for (int x = 0; x < TABLE; x++) {
                        int x0 = (int) (x / step);
                        int x1 = (x0 + 1) % cells;
                        double fx = x / step - x0;
                        fx = fx * fx * (3 - 2 * fx);
                        double top = (grid[y0 * cells + x0] & 255) * (1 - fx)
                                + (grid[y0 * cells + x1] & 255) * fx;
                        double bottom = (grid[y1 * cells + x0] & 255) * (1 - fx)
                                + (grid[y1 * cells + x1] & 255) * fx;
                        field[y * TABLE + x] += amp * (top * (1 - fy) + bottom * fy);
                    }
                }
                amp *= 0.5;
            }
            double low = Double.MAX_VALUE;
            double high = -Double.MAX_VALUE;
            for (double v : field) {
                low = Math.min(low, v);
                high = Math.max(high, v);
            }
            for (int i = 0; i < pixels.length; i++) {
                int level = (int) Math.round(255 * (field[i] - low) / (high - low));
                pixels[i] |= 0xFF000000 | level << (16 - 8 * channel);
            }
        }
        return table(pixels, BitmapShader.FILTER_MODE_LINEAR);
    }

    private static BitmapShader table(int[] pixels, int filter) {
        Bitmap bitmap = Bitmap.createBitmap(pixels, TABLE, TABLE, Bitmap.Config.ARGB_8888);
        BitmapShader table = new BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        table.setFilterMode(filter);
        return table;
    }

    /** The views to draw behind: the dial, and at most three cards that get a frosted panel. */
    void follow(DialView dial, View... cards) {
        this.dial = dial;
        this.cards = cards;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension((int) Math.ceil(MeasureSpec.getSize(widthSpec) * SCALE),
                (int) Math.ceil(MeasureSpec.getSize(heightSpec) * SCALE));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (dial == null) {
            return;
        }
        // "Remove animations" in system settings gives a still picture that only follows the dial.
        boolean animate = ValueAnimator.areAnimatorsEnabled();
        long now = SystemClock.uptimeMillis();
        boolean moving = dial.moveMoon(animate ? Math.min(now - lastFrame, 50) / 1000f : 1000f);
        lastFrame = now;

        getLocationInWindow(here);
        dial.getLocationInWindow(there);
        shader.setFloatUniform("uSize", getWidth(), getHeight());
        shader.setFloatUniform("uSun", SCALE * (there[0] - here[0] + dial.getWidth() / 2f),
                SCALE * (there[1] - here[1] + dial.centerY()));
        shader.setFloatUniform("uR", SCALE * dial.sunRadius());
        shader.setFloatUniform("uTime", animate ? startTime + (now - startedAt) / 1000f : 10f);
        shader.setFloatUniform("uShift", dial.moonShift());
        for (int i = 0; i < cards.length; i++) {
            cards[i].getLocationInWindow(there);
            boolean shown = cards[i].isShown();
            rects[4 * i] = SCALE * (there[0] - here[0]);
            rects[4 * i + 1] = SCALE * (there[1] - here[1]);
            rects[4 * i + 2] = rects[4 * i] + (shown ? SCALE * cards[i].getWidth() : 0);
            rects[4 * i + 3] = rects[4 * i + 1] + (shown ? SCALE * cards[i].getHeight() : 0);
        }
        shader.setFloatUniform("uCards", rects);
        shader.setFloatUniform("uCorner", SCALE * 28 * getResources().getDisplayMetrics().density);
        canvas.drawPaint(paint);
        if (moving) {
            dial.invalidate();
        }
        if (moving) {
            postInvalidateOnAnimation();
        } else if (animate) {
            // The sky alone drifts slowly: about 30 frames a second halve the GPU's work.
            postInvalidateDelayed(25);
        }
    }
}
