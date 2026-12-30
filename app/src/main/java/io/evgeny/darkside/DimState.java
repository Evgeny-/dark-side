package io.evgeny.darkside;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Whether to dim and how strongly. Everything runs in one process, so preferences are the shared
 * state.
 *
 * The latest event wins: a manual switch, or the schedule's last start or end. Events from before
 * the last reboot do not count, so rebooting always gives a bright screen back.
 */
final class DimState {
    /** Percent of black. Capped so the screen always stays readable in a dark room. */
    static final int MAX_LEVEL = 85;
    private static final int DEFAULT_LEVEL = 40;

    private static final String ON = "on";
    private static final String ON_AT = "on_at";
    private static final String BOOT = "boot";
    private static final String LEVEL = "level";
    private static final String SCHEDULED = "scheduled";
    private static final String START = "start";
    private static final String END = "end";
    private static final String NOTIFY = "notify";
    private static final String ASKED = "asked_notifications";
    private static final String CONSENT_ASKED = "asked_consent";

    private final Context context;
    final SharedPreferences prefs;

    DimState(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("dim", Context.MODE_PRIVATE);
    }

    boolean isOn() {
        long now = System.currentTimeMillis();
        return isOn(now, now - SystemClock.elapsedRealtime(), ZoneId.systemDefault());
    }

    boolean isOn(long now, long bootedAt, ZoneId zone) {
        boolean manualCounts = prefs.getInt(BOOT, -1) == bootCount();
        if (scheduled() && !start().equals(end())) {
            long started = latest(start(), now, zone);
            long ended = latest(end(), now, zone);
            long edge = Math.max(started, ended);
            if (edge > bootedAt && (!manualCounts || edge > prefs.getLong(ON_AT, 0))) {
                return started > ended;
            }
        }
        return manualCounts && prefs.getBoolean(ON, false);
    }

    /** The last moment, up to now, when the clock showed this time. */
    private static long latest(LocalTime time, long now, ZoneId zone) {
        ZonedDateTime today = Instant.ofEpochMilli(now).atZone(zone).with(time);
        long at = today.toInstant().toEpochMilli();
        return at <= now ? at : today.minusDays(1).toInstant().toEpochMilli();
    }

    void setOn(boolean on) {
        prefs.edit().putBoolean(ON, on).putLong(ON_AT, System.currentTimeMillis())
                .putInt(BOOT, bootCount()).apply();
    }

    /** Applies at once when the current time is inside the new schedule; never switches off now. */
    void setSchedule(boolean enabled, LocalTime start, LocalTime end) {
        boolean wasOn = isOn();
        prefs.edit().putBoolean(SCHEDULED, enabled)
                .putInt(START, start.toSecondOfDay() / 60).putInt(END, end.toSecondOfDay() / 60)
                .apply();
        long now = System.currentTimeMillis();
        ZoneId zone = ZoneId.systemDefault();
        boolean inside = enabled && latest(start, now, zone) > latest(end, now, zone);
        setOn(wasOn || inside);
    }

    boolean scheduled() {
        return prefs.getBoolean(SCHEDULED, false);
    }

    LocalTime start() {
        return LocalTime.ofSecondOfDay(prefs.getInt(START, 22 * 60) * 60L);
    }

    LocalTime end() {
        return LocalTime.ofSecondOfDay(prefs.getInt(END, 7 * 60) * 60L);
    }

    int level() {
        return clamp(prefs.getInt(LEVEL, DEFAULT_LEVEL));
    }

    void setLevel(int level) {
        prefs.edit().putInt(LEVEL, clamp(level)).apply();
    }

    boolean wantsNotification() {
        return prefs.getBoolean(NOTIFY, true);
    }

    void setNotify(boolean notify) {
        prefs.edit().putBoolean(NOTIFY, notify).apply();
    }

    /** Whether the consent was answered, either way: it comes up by itself only until then. */
    boolean consentAsked() {
        return prefs.getBoolean(CONSENT_ASKED, false);
    }

    void setConsentAsked() {
        prefs.edit().putBoolean(CONSENT_ASKED, true).apply();
    }

    /** True once: the system dialog about notifications is offered a single time. */
    boolean firstNotificationAsk() {
        boolean first = !prefs.getBoolean(ASKED, false);
        prefs.edit().putBoolean(ASKED, true).apply();
        return first;
    }

    private static int clamp(int level) {
        return Math.max(0, Math.min(MAX_LEVEL, level));
    }

    private int bootCount() {
        return Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }
}
