package io.evgeny.darkside;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Draws one black, click-through layer over the whole screen.
 *
 * It is an accessibility service only because Android treats accessibility overlays as trusted:
 * they cover the status bar and lock screen, and touches still pass through above 80% opacity.
 */
public class DimService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static DimService instance;

    private DimState state;
    private WindowManager windowManager;
    private View layer;
    private DimNotification notification;
    private Boolean shownOn;

    /**
     * Notification buttons, plus the clock for the schedule. The minute tick only comes while the
     * phone is awake and SCREEN_ON covers waking up, so no alarms or extra permissions are needed.
     */
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = String.valueOf(intent.getAction());
            switch (action) {
                case DimNotification.TOGGLE -> state.setOn(!state.isOn());
                case DimNotification.LIGHTER -> state.setLevel(state.level() - DimNotification.STEP);
                case DimNotification.DARKER -> state.setLevel(state.level() + DimNotification.STEP);
                default -> update();
            }
        }
    };

    static boolean isRunning() {
        return instance != null;
    }

    /** Shows the notification again, for example right after the permission was granted. */
    static void refresh() {
        if (instance != null) {
            instance.update();
        }
    }

    @Override
    protected void onServiceConnected() {
        state = new DimState(this);
        windowManager = getSystemService(WindowManager.class);
        state.prefs.registerOnSharedPreferenceChangeListener(this);
        notification = new DimNotification(this);
        IntentFilter filter = new IntentFilter();
        filter.addAction(DimNotification.TOGGLE);
        filter.addAction(DimNotification.LIGHTER);
        filter.addAction(DimNotification.DARKER);
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        instance = this;
        update();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        update();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (layer != null) {
            windowManager.updateViewLayout(layer, layerParams());
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        if (state != null) {
            unregisterReceiver(receiver);
            notification.cancel();
            state.prefs.unregisterOnSharedPreferenceChangeListener(this);
        }
        removeLayer();
        DimTile.refresh(this);
        return super.onUnbind(intent);
    }

    private void update() {
        boolean on = state.isOn();
        if (state.wantsNotification()) {
            notification.show(on, state.level());
        } else {
            notification.cancel();
        }
        if (shownOn == null || shownOn != on) {
            shownOn = on;
            DimTile.refresh(this);
        }
        if (!on || state.level() == 0) {
            removeLayer();
            return;
        }
        int color = Color.argb(Math.round(state.level() * 255 / 100f), 0, 0, 0);
        if (layer == null) {
            layer = new View(this);
            layer.setBackgroundColor(color);
            windowManager.addView(layer, layerParams());
        } else {
            layer.setBackgroundColor(color);
        }
    }

    private void removeLayer() {
        if (layer != null) {
            windowManager.removeView(layer);
            layer = null;
        }
    }

    private WindowManager.LayoutParams layerParams() {
        // A square with the longer side leaves no bright strip while the screen rotates.
        Rect screen = windowManager.getMaximumWindowMetrics().getBounds();
        int side = Math.max(screen.width(), screen.height());
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                side, side,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setFitInsetsTypes(0);
        params.setTitle("Dark Side");
        return params;
    }

    /** Never called: the service subscribes to no events. */
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {}
}
