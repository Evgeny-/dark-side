package io.evgeny.darkside;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.widget.SeekBar;
import java.util.function.IntConsumer;

/** Sets the strength by the ring around the eclipse or by the moon itself; the number is below. */
public class DialView extends View {
    private static final float START = 135;
    private static final float SWEEP = 270;
    private static final int STEP = 5;

    // The number, in ring radii: its size and how far below the middle it sits.
    private static final float NUMBER = 0.36f;
    private static final float NUMBER_AT = 1.135f;
    private static final float CAP = 0.716f;
    private static final float PERCENT = 0.42f;
    private static final float BELOW = NUMBER_AT + 0.16f;

    // How far the moon stands from the middle of the sun, in sun radii: at full strength, at 0%
    // and on pause. The last keeps it inside the ring.
    private static final float COVERED = 0.03f;
    private static final float OPEN = 0.44f;
    private static final float PAUSED = 0.47f;
    // The way it slides, as AWAY in eclipse.agsl.
    private static final float AWAY_X = -0.74f;
    private static final float AWAY_Y = 0.67f;
    // The moon's whole way is short, so the finger goes further than the moon for finer control.
    private static final float GEAR = 1.6f;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint number = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int level;
    private boolean on;
    private float shift = 0.9f;
    private boolean dragging;
    private boolean moonGrabbed;
    private boolean moonMoved;
    private boolean wasOn;
    private float grabX;
    private float grabY;
    private float grabShift;
    private float held = Float.NaN;    // where the finger holds the moon
    private IntConsumer listener = value -> {};

    public DialView(Context context, AttributeSet attrs) {
        super(context, attrs);
        int light = context.getColor(R.color.light);
        for (Paint line : new Paint[] {track, arc}) {
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeWidth(dp(6));
        }
        track.setColor(0x33FFFFFF);
        arc.setColor(light);
        arc.setShadowLayer(dp(10), 0, 0, 0x99FF9A6B);
        knob.setColor(0xFFFFF8EF);
        knob.setShadowLayer(dp(12), 0, 0, 0xCCFFB27A);
        number.setColor(0xFFFFF6EC);
        number.setTypeface(getResources().getFont(R.font.digits));
        number.setFontFeatureSettings("tnum");
        // Keeps stars from cluttering the digits.
        number.setShadowLayer(dp(9), 0, 0, 0x80000000);
        setFocusable(true);
        setContentDescription(context.getString(R.string.strength));
    }

    void setOnLevelChanged(IntConsumer listener) {
        this.listener = listener;
    }

    void show(boolean on, int level) {
        this.on = on;
        this.level = level;
        invalidate();
    }

    /** Eases the moon towards its place; returns whether it is still moving. */
    boolean moveMoon(float seconds) {
        if (!Float.isNaN(held)) {
            shift = held;
            return true;
        }
        float target = place();
        float step = (target - shift) * (1 - (float) Math.exp(-4 * seconds));
        shift += step;
        return Math.abs(step) > 0.0001f;
    }

    /** Where the moon belongs at this strength. */
    private float place() {
        return on ? OPEN - (OPEN - COVERED) * level / DimState.MAX_LEVEL : PAUSED;
    }

    float moonShift() {
        return shift;
    }

    float ringRadius() {
        return Math.min(getWidth() / 2f - dp(22),
                Math.min((getHeight() - dp(22)) / (1 + BELOW), dp(158)));
    }

    /** The middle of the view, or higher when the number needs the room. */
    float centerY() {
        return Math.min(getHeight() / 2f, getHeight() - ringRadius() * BELOW);
    }

    float sunRadius() {
        return ringRadius() * 0.66f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float x = getWidth() / 2f;
        float y = centerY();
        float r = ringRadius();
        float swept = SWEEP * level / DimState.MAX_LEVEL;
        int alpha = on ? 255 : 110;
        arc.setAlpha(alpha);
        canvas.drawArc(x - r, y - r, x + r, y + r, START, SWEEP, false, track);
        canvas.drawArc(x - r, y - r, x + r, y + r, START, swept, false, arc);
        double angle = Math.toRadians(START + swept);
        canvas.drawCircle(x + r * (float) Math.cos(angle), y + r * (float) Math.sin(angle),
                dp(dragging ? 17 : 14), knob);

        number.setAlpha(alpha);
        float size = r * NUMBER;
        float baseline = y + r * NUMBER_AT + size * CAP / 2;
        String digits = String.valueOf(level);
        number.setTextSize(size * PERCENT);
        float percentWidth = number.measureText("%");
        number.setTextSize(size);
        float digitsWidth = number.measureText(digits) + size * 0.05f;
        float left = x - (digitsWidth + percentWidth) / 2;
        canvas.drawText(digits, left, baseline, number);
        number.setTextSize(size * PERCENT);
        canvas.drawText("%", left + digitsWidth, baseline - size * CAP * (1 - PERCENT), number);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float dx = event.getX() - getWidth() / 2f;
        float dy = event.getY() - centerY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                float distance = (float) Math.hypot(dx, dy) / ringRadius();
                boolean onRing = distance >= 0.78f && distance <= 1.25f;
                moonGrabbed = !onRing && onMoon(dx, dy);
                // Elsewhere the page should scroll.
                if (!onRing && !moonGrabbed) {
                    return false;
                }
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                if (moonGrabbed) {
                    moonMoved = false;
                    grabX = dx;
                    grabY = dy;
                    invalidate();
                } else {
                    turnTo(dx, dy, true);
                }
            }
            case MotionEvent.ACTION_MOVE -> {
                if (moonGrabbed) {
                    pullMoon(dx, dy);
                } else {
                    turnTo(dx, dy, false);
                }
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false;
                moonGrabbed = false;
                held = Float.NaN;
                invalidate();
            }
            default -> { }
        }
        return true;
    }

    private boolean onMoon(float dx, float dy) {
        float sun = sunRadius();
        return Math.hypot(dx - AWAY_X * shift * sun, dy - AWAY_Y * shift * sun) < sun;
    }

    private void pullMoon(float dx, float dy) {
        float along = (dx - grabX) * AWAY_X + (dy - grabY) * AWAY_Y;
        if (!moonMoved) {
            if (Math.abs(along) < ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                return;
            }
            // Count from here, so that the moon does not jump.
            moonMoved = true;
            wasOn = on;
            grabX = dx;
            grabY = dy;
            grabShift = place();
            along = 0;
        }
        float wanted = grabShift + along / (sunRadius() * GEAR);
        held = Math.max(COVERED, Math.min(wasOn ? OPEN : PAUSED, wanted));
        // On pause, only pulling the moon over the sun starts dimming again.
        if (wasOn || held < OPEN) {
            wasOn = true;
            change(Math.round((OPEN - held) / (OPEN - COVERED) * DimState.MAX_LEVEL));
        }
    }

    private void turnTo(float dx, float dy, boolean jump) {
        float angle = ((float) Math.toDegrees(Math.atan2(dy, dx)) - START + 720) % 360;
        if (angle > SWEEP) {
            // In the gap at the bottom: the nearer end.
            angle = angle < (SWEEP + 360) / 2 ? SWEEP : 0;
        }
        int value = Math.round(angle / SWEEP * DimState.MAX_LEVEL);
        // Dragging past one end must not leap to the other.
        if (jump || Math.abs(value - level) < DimState.MAX_LEVEL / 2) {
            change(value);
        }
    }

    private void change(int value) {
        int next = Math.max(0, Math.min(DimState.MAX_LEVEL, value));
        if (next == level && (on || !moonGrabbed)) {
            return;
        }
        if (next / STEP != level / STEP) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        level = next;
        invalidate();
        listener.accept(level);
    }

    /** Screen readers see an ordinary slider. */
    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(SeekBar.class.getName());
        info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, DimState.MAX_LEVEL, level));
        info.setStateDescription(level + "%");
        info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.addAction(AccessibilityAction.ACTION_SET_PROGRESS);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityAction.ACTION_SCROLL_FORWARD.getId()) {
            change(level + STEP);
        } else if (action == AccessibilityAction.ACTION_SCROLL_BACKWARD.getId()) {
            change(level - STEP);
        } else if (action == AccessibilityAction.ACTION_SET_PROGRESS.getId() && arguments != null) {
            change(Math.round(arguments.getFloat(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)));
        } else {
            return super.performAccessibilityAction(action, arguments);
        }
        return true;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
