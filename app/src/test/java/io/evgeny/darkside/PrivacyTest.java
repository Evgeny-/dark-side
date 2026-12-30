package io.evgeny.darkside;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import android.Manifest;
import android.app.Application;
import android.content.pm.PackageManager;
import android.content.res.XmlResourceParser;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.xmlpull.v1.XmlPullParser;

/** Keeps the promises in the README: these fail if the app ever asks for more. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class PrivacyTest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";

    private final Application app = RuntimeEnvironment.getApplication();

    /** No internet, so nothing can be sent anywhere. */
    @Test
    public void onlyPermissionIsToShowNotifications() throws Exception {
        String[] asked = app.getPackageManager()
                .getPackageInfo(app.getPackageName(), PackageManager.GET_PERMISSIONS)
                .requestedPermissions;
        assertArrayEquals(new String[] {Manifest.permission.POST_NOTIFICATIONS}, asked);
    }

    /** The service may draw its layer, but Android gives it neither the screen nor any events. */
    @Test
    public void serviceCannotSeeTheScreen() throws Exception {
        try (XmlResourceParser xml = app.getResources().getXml(R.xml.dim_service)) {
            while (xml.next() != XmlPullParser.START_TAG) {
                // Skip to the only element.
            }
            assertEquals("accessibility-service", xml.getName());
            assertEquals("false", xml.getAttributeValue(ANDROID, "canRetrieveWindowContent"));
            for (String more : new String[] {"accessibilityEventTypes", "accessibilityFlags",
                    "canPerformGestures", "canRequestFilterKeyEvents", "canTakeScreenshot"}) {
                assertEquals(more, null, xml.getAttributeValue(ANDROID, more));
            }
        }
    }
}
