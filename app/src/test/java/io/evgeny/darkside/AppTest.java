package io.evgeny.darkside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.widget.Button;
import android.widget.Switch;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowWindowManagerImpl;

/** The app as a whole: the screen, the black layer, the tile and the notification. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, qualifiers = "w411dp-h923dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AppTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2424;

    private MainActivity activity;
    private DimService service;
    private DimState state;
    private DialView dial;
    private Button pause;
    private int otherWindows;

    /** Every test starts with the service on and dimming at 40%. */
    @Before
    public void startDimming() {
        activity = Robolectric.setupActivity(MainActivity.class);
        dial = activity.findViewById(R.id.dial);
        pause = activity.findViewById(R.id.pause_button);
        state = new DimState(activity);
        assertEquals("no Pause before the service runs", View.GONE, pause.getVisibility());

        service = Robolectric.buildService(DimService.class).create().get();
        service.onServiceConnected();
        otherWindows = windows().size();
        activity.onWindowFocusChanged(true);
        assertEquals(activity.getString(R.string.resume), text(pause));
        pause.performClick();
        idle();
        layOut();
    }

    /** The running service is kept in a static field, which would leak into the next test. */
    @After
    public void stopService() {
        if (DimService.isRunning()) {
            service.onUnbind(null);
        }
    }

    @Test
    public void layerIsBlackAndLetsTouchesThrough() {
        assertEquals("Pause", text(pause));
        assertEquals(View.GONE, activity.findViewById(R.id.enable_box).getVisibility());
        assertEquals(0x66000000, layerColor());
        var params = (WindowManager.LayoutParams) layer().getLayoutParams();
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, params.type);
        assertTrue((params.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0);
        assertEquals("a square leaves no strip on rotation", params.width, params.height);

        state.setLevel(100);
        idle();
        assertEquals("85% at most", 217, Color.alpha(layerColor()));

        service.onUnbind(null);
        idle();
        assertFalse(dimmed());
        assertEquals(0, notifications().getActiveNotifications().length);
    }

    @Test
    public void rebootTurnsDimmingOff() {
        assertTrue(state.isOn());
        Settings.Global.putInt(activity.getContentResolver(), Settings.Global.BOOT_COUNT, 7);
        assertFalse(state.isOn());
    }

    @Test
    public void ringSetsTheStrength() {
        tapRing(0, -1);
        assertEquals(43, state.level());
        tapRing(-1, 0);
        assertEquals(14, state.level());

        state.setOn(false);
        idle();
        tapRing(0, 0);
        assertFalse("a touch off the ring keeps the pause", state.isOn());
        tapRing(0, -1);
        assertTrue("turning the ring ends the pause", state.isOn());
        assertTrue(dimmed());
    }

    @Test
    public void screenReadersSeeASlider() {
        dial.performAccessibilityAction(AccessibilityAction.ACTION_SCROLL_FORWARD.getId(), null);
        idle();
        assertEquals(45, state.level());
    }

    @Test
    public void moonIsASliderToo() {
        tapRing(-1, 0);
        settleMoon();
        tapRing(0, 0);
        assertEquals("a tap on the moon changes nothing", 14, state.level());

        float before = dial.moonShift();
        pullMoon(0.20f);
        assertTrue(state.level() > 14);
        dial.moveMoon(0.01f);
        assertTrue(dial.moonShift() < before);
        assertTrue("no jump at the start", before - dial.moonShift() < 0.15f);
        letGo();

        int middle = state.level();
        pullMoon(1.5f);
        letGo();
        assertEquals(85, state.level());
        settleMoon();
        pullMoon(-0.20f);
        letGo();
        assertTrue(state.level() < 85 && state.level() > middle);
        pullMoon(-1.5f);
        letGo();
        assertEquals(0, state.level());
        assertTrue(state.isOn());
    }

    @Test
    public void moonPulledOverTheSunEndsAPause() {
        state.setOn(false);
        idle();
        activity.onWindowFocusChanged(true);
        settleMoon();
        pullMoon(-0.3f);
        letGo();
        assertFalse(state.isOn());
        assertEquals(40, state.level());

        pullMoon(0.25f);
        letGo();
        assertTrue(state.isOn());
        assertTrue("starts from the moon's place", state.level() > 5 && state.level() < 40);
    }

    @Test
    public void tileToggles() {
        DimTile tile = Robolectric.buildService(DimTile.class).create().get();
        tile.onClick();
        idle();
        assertFalse(state.isOn());
        assertFalse(dimmed());
        assertEquals("Resume", text(pause));
        tile.onClick();
        idle();
        assertTrue(state.isOn());
        assertTrue(dimmed());
    }

    @Test
    public void notificationButtonsWork() throws Exception {
        state.setLevel(85);
        idle();
        Notification shown = notification();
        assertEquals("Dimming 85%", title(shown));
        assertEquals(3, shown.actions.length);
        assertEquals("Pause", shown.actions[0].title);
        press(shown.actions[1]);
        assertEquals("Lighter", 80, state.level());
        press(shown.actions[0]);
        assertFalse(state.isOn());

        shown = notification();
        assertEquals("Dimming paused", title(shown));
        assertEquals(1, shown.actions.length);
        assertEquals("Resume", shown.actions[0].title);
        press(shown.actions[0]);
        assertTrue(state.isOn());
    }

    @Test
    public void notificationCanBeHidden() {
        Switch toggle = activity.findViewById(R.id.notification_switch);
        assertTrue(toggle.isChecked());
        toggle.performClick();
        idle();
        assertEquals(0, notifications().getActiveNotifications().length);
        toggle.performClick();
        idle();
        assertEquals(1, notifications().getActiveNotifications().length);
    }

    /** Android drops updates that come too often, so the last value must still get through. */
    @Test
    public void fastChangesPostOnlyTheLastValue() {
        DimNotification fast = new DimNotification(activity);
        idle();
        fast.show(true, 10);
        assertEquals("Dimming 10%", title(notification()));
        for (int level = 11; level <= 50; level++) {
            fast.show(true, level);
        }
        assertEquals("Dimming 10%", title(notification()));
        idle();
        assertEquals("Dimming 50%", title(notification()));

        fast.show(true, 51);
        fast.cancel();
        idle();
        assertEquals(0, notifications().getActiveNotifications().length);
    }

    /** At first launch nothing is in the way: a hint, and a button that opens the settings. */
    @Test
    public void setupIsOneButton() {
        service.onUnbind(null);
        ShadowDialog.reset();
        activity = Robolectric.setupActivity(MainActivity.class);
        idle();
        assertNull(ShadowDialog.getLatestDialog());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.enable_box).getVisibility());
        activity.findViewById(R.id.enable_button).performClick();
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, nextScreen().getAction());
    }

    @Test
    public void helpLeadsToTheSettings() {
        service.onUnbind(null);
        Dialog help = open(R.id.about_link);
        help.findViewById(R.id.about_button).performClick();
        idle();
        assertFalse(help.isShowing());
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, nextScreen().getAction());
    }

    @Test
    public void linksOpenInTheBrowser() {
        Dialog help = open(R.id.help_button);
        help.findViewById(R.id.about_source).performClick();
        Intent page = nextScreen();
        assertEquals(Intent.ACTION_VIEW, page.getAction());
        assertEquals(activity.getString(R.string.source_url), page.getDataString());
        help.findViewById(R.id.privacy_link).performClick();
        assertEquals(activity.getString(R.string.privacy_url), nextScreen().getDataString());
    }

    @Test
    public void skyIsDrawnSmallerButCoversTheScreen() {
        View sky = activity.findViewById(R.id.sky);
        View screen = (View) sky.getParent();
        assertTrue(sky.getWidth() * sky.getScaleX() >= screen.getWidth());
        assertTrue(sky.getHeight() * sky.getScaleY() >= screen.getHeight());
        assertTrue(sky.getWidth() < screen.getWidth() * 0.62);
    }

    @Test
    public void iconHasAThemedVersion() {
        Application app = activity.getApplication();
        assertNotNull(((AdaptiveIconDrawable) app.getDrawable(R.drawable.ic_app)).getMonochrome());
    }

    @Test
    @Config(qualifiers = "+ru")
    public void speaksRussian() {
        assertEquals("Темнее", activity.getString(R.string.darker));
    }

    // The layer

    private List<View> windows() {
        WindowManager manager = service.getSystemService(WindowManager.class);
        return ((ShadowWindowManagerImpl) Shadow.extract(manager)).getViews();
    }

    private boolean dimmed() {
        return windows().size() == otherWindows + 1;
    }

    private View layer() {
        assertTrue(dimmed());
        return windows().get(otherWindows);
    }

    private int layerColor() {
        return ((ColorDrawable) layer().getBackground()).getColor();
    }

    // Panels and other screens

    private Dialog open(int button) {
        activity.findViewById(button).performClick();
        idle();
        Dialog panel = ShadowDialog.getLatestDialog();
        assertTrue(panel.isShowing());
        return panel;
    }

    private Intent nextScreen() {
        return Shadows.shadowOf(activity).getNextStartedActivity();
    }

    // The notification

    private NotificationManager notifications() {
        return activity.getSystemService(NotificationManager.class);
    }

    private Notification notification() {
        assertEquals(1, notifications().getActiveNotifications().length);
        return notifications().getActiveNotifications()[0].getNotification();
    }

    private static String title(Notification shown) {
        return shown.extras.getString(Notification.EXTRA_TITLE);
    }

    private static void press(Notification.Action button) throws PendingIntent.CanceledException {
        button.actionIntent.send();
        idle();
    }

    // Fingers on the dial. Distances are in ring radii.

    private void tapRing(float x, float y) {
        float atX = dial.getWidth() / 2f + x * dial.ringRadius();
        float atY = dial.centerY() + y * dial.ringRadius();
        touch(MotionEvent.ACTION_DOWN, atX, atY);
        touch(MotionEvent.ACTION_UP, atX, atY);
        idle();
    }

    /** Pulls the moon towards the sun, or off it when negative, in small steps. */
    private void pullMoon(float by) {
        float x = dial.getWidth() / 2f;
        float y = dial.centerY();
        float radius = dial.ringRadius();
        touch(MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= 40; i++) {
            float part = by * radius * i / 40;
            touch(MotionEvent.ACTION_MOVE, x + 0.74f * part, y - 0.67f * part);
        }
        idle();
    }

    private void letGo() {
        touch(MotionEvent.ACTION_UP, 0, 0);
        idle();
    }

    private void touch(int action, float x, float y) {
        dial.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, x, y, 0));
    }

    /** Lets the moon glide to where it belongs. */
    private void settleMoon() {
        for (int i = 0; i < 300; i++) {
            dial.moveMoon(0.05f);
        }
    }

    private void layOut() {
        View root = activity.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, WIDTH, HEIGHT);
    }

    private static String text(Button button) {
        return button.getText().toString();
    }

    private static void idle() {
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
    }
}
