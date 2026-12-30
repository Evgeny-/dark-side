package io.evgeny.darkside;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.provider.Settings;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Who wins when a manual switch, the schedule (22:00 to 7:00) and a reboot disagree. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class ScheduleTest {
    private static final ZoneId ZONE = ZoneId.of("Europe/London");
    private static final long BOOT = at("2026-12-01T00:00");

    private final Application app = RuntimeEnvironment.getApplication();
    private DimState state;

    @Before
    public void turnScheduleOn() {
        state = new DimState(app);
        state.prefs.edit().putBoolean("scheduled", true).commit();
    }

    @Test
    public void followsTheClock() {
        assertFalse(isOn("2026-12-30T21:59"));
        assertTrue(isOn("2026-12-30T22:00"));
        assertTrue(isOn("2026-12-31T06:59"));
        assertFalse(isOn("2026-12-31T07:00"));
    }

    @Test
    public void switchedOffByHandStaysOffUntilTheNextEvening() {
        switchByHand(false, "2026-12-29T23:00");
        assertFalse(isOn("2026-12-29T23:30"));
        assertFalse(isOn("2026-12-30T12:00"));
        assertTrue(isOn("2026-12-30T22:30"));
    }

    @Test
    public void switchedOnByHandEndsWithTheSchedule() {
        switchByHand(true, "2026-12-30T12:00");
        assertTrue(isOn("2026-12-30T13:00"));
        assertFalse(isOn("2026-12-31T08:00"));
    }

    @Test
    public void rebootAtNightGivesABrightScreenUntilTheNextEvening() {
        switchByHand(true, "2026-12-30T12:00");
        long rebooted = at("2026-12-30T23:30");
        setBootCount(bootCount() + 1);
        assertFalse(state.isOn(at("2026-12-30T23:40"), rebooted, ZONE));
        assertTrue(state.isOn(at("2026-12-31T22:01"), rebooted, ZONE));
    }

    @Test
    public void sameStartAndEndMeansNoSchedule() {
        state.prefs.edit().putInt("start", 60).putInt("end", 60).commit();
        assertFalse(isOn("2026-12-30T23:40"));
    }

    @Test
    public void strengthIsCapped() {
        state.setLevel(100);
        assertEquals(DimState.MAX_LEVEL, state.level());
        state.setLevel(-5);
        assertEquals(0, state.level());
    }

    private boolean isOn(String time) {
        return state.isOn(at(time), BOOT, ZONE);
    }

    private void switchByHand(boolean on, String time) {
        state.prefs.edit().putBoolean("on", on).putInt("boot", bootCount())
                .putLong("on_at", at(time)).commit();
    }

    private int bootCount() {
        return Settings.Global.getInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    private void setBootCount(int count) {
        Settings.Global.putInt(app.getContentResolver(), Settings.Global.BOOT_COUNT, count);
    }

    private static long at(String time) {
        return LocalDateTime.parse(time).atZone(ZONE).toInstant().toEpochMilli();
    }
}
