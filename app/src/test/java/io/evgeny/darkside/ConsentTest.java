package io.evgeny.darkside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

/** Nothing leads to the accessibility settings until the person has read why and agreed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class ConsentTest {

    @Test
    public void comesUpByItselfOnce() {
        ActivityController<MainActivity> app = Robolectric.buildActivity(MainActivity.class).setup();
        Dialog consent = ShadowDialog.getLatestDialog();
        assertTrue(consent.isShowing());
        reopen(app);
        assertSame("not twice", consent, ShadowDialog.getLatestDialog());

        consent.onBackPressed();
        idle();
        assertFalse(consent.isShowing());
        assertNull("Back is not consent", settingsOpened(app.get()));
        reopen(app);
        assertFalse("does not nag", ShadowDialog.getLatestDialog().isShowing());
    }

    @Test
    public void onlyAgreeingOpensTheSettings() {
        MainActivity activity = Robolectric.setupActivity(MainActivity.class);
        press(activity, R.id.consent_later);
        assertNull(settingsOpened(activity));

        activity.findViewById(R.id.enable_button).performClick();
        idle();
        assertNull(settingsOpened(activity));
        press(activity, R.id.consent_agree);
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, settingsOpened(activity));
    }

    /** After an update the service may start later than the app. */
    @Test
    public void notAskedWhenTheAccessIsAlreadyGiven() {
        Application app = RuntimeEnvironment.getApplication();
        ResolveInfo resolved = new ResolveInfo();
        resolved.serviceInfo = new ServiceInfo();
        resolved.serviceInfo.packageName = app.getPackageName();
        resolved.serviceInfo.name = DimService.class.getName();
        AccessibilityServiceInfo enabled = new AccessibilityServiceInfo();
        ReflectionHelpers.setField(enabled, "mResolveInfo", resolved);
        Shadows.shadowOf(app.getSystemService(AccessibilityManager.class))
                .setEnabledAccessibilityServiceList(List.of(enabled));
        ShadowDialog.reset();

        Robolectric.setupActivity(MainActivity.class);
        idle();
        assertNull(ShadowDialog.getLatestDialog());
    }

    private static void reopen(ActivityController<MainActivity> app) {
        app.pause().resume();
        idle();
    }

    private static void press(MainActivity activity, int button) {
        Dialog consent = ShadowDialog.getLatestDialog();
        assertTrue(consent.isShowing());
        consent.findViewById(button).performClick();
        idle();
        assertFalse(consent.isShowing());
    }

    private static String settingsOpened(MainActivity activity) {
        Intent opened = Shadows.shadowOf(activity).getNextStartedActivity();
        return opened == null ? null : opened.getAction();
    }

    private static void idle() {
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
    }
}
