package io.evgeny.darkside;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Dialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.Switch;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class MainActivity extends Activity
        implements SharedPreferences.OnSharedPreferenceChangeListener {

    private DimState state;
    private DialView dial;
    private Button pauseButton;
    private View enableBox;
    private Switch scheduleSwitch;
    private Button startButton;
    private Button endButton;
    private Switch notificationSwitch;
    private Dialog panel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);
        state = new DimState(this);
        dial = findViewById(R.id.dial);
        pauseButton = findViewById(R.id.pause_button);
        this.<SkyView>findViewById(R.id.sky).follow(dial, findViewById(R.id.enable_box),
                findViewById(R.id.schedule_card), findViewById(R.id.notification_card));
        dial.setOnLevelChanged(level -> {
            state.setLevel(level);
            // Turning the dial means wanting to see the result, so it ends a pause.
            if (DimService.isRunning() && !state.isOn()) {
                state.setOn(true);
            }
        });
        pauseButton.setOnClickListener(v -> state.setOn(!state.isOn()));
        findViewById(R.id.content).setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        findViewById(R.id.help_button).setOnClickListener(v -> explain());
        findViewById(R.id.about_link).setOnClickListener(v -> explain());
        enableBox = findViewById(R.id.enable_box);

        findViewById(R.id.enable_button).setOnClickListener(v -> askConsent());

        scheduleSwitch = findViewById(R.id.schedule_switch);
        startButton = findViewById(R.id.start_button);
        endButton = findViewById(R.id.end_button);
        scheduleSwitch.setOnClickListener(v -> state.setSchedule(
                scheduleSwitch.isChecked(), state.start(), state.end()));
        startButton.setOnClickListener(v -> pickTime(state.start(),
                time -> state.setSchedule(state.scheduled(), time, state.end())));
        endButton.setOnClickListener(v -> pickTime(state.end(),
                time -> state.setSchedule(state.scheduled(), state.start(), time)));

        notificationSwitch = findViewById(R.id.notification_switch);
        notificationSwitch.setOnClickListener(v -> {
            state.setNotify(notificationSwitch.isChecked());
            if (notificationSwitch.isChecked() && !notificationsAllowed() && !askForNotifications()) {
                // Refused before: Android shows no dialog any more, only its settings page helps.
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            }
            show();
        });
    }

    /**
     * Says what the accessibility access is for and asks to agree. This is the only way from the app
     * to the system's accessibility settings, as Google Play requires.
     */
    private void askConsent() {
        Dialog dialog = openPanel(R.layout.consent);
        // Only the button agrees: a tap outside does nothing and Back means "not now".
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(d -> state.setConsentAsked());
        dialog.findViewById(R.id.consent_agree).setOnClickListener(v -> {
            state.setConsentAsked();
            dialog.dismiss();
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        dialog.findViewById(R.id.consent_later).setOnClickListener(v -> dialog.cancel());
    }

    /** What the app does with its access. Before the access is given, it leads to the consent. */
    private void explain() {
        boolean running = DimService.isRunning();
        Dialog dialog = openPanel(R.layout.about);
        dialog.setCanceledOnTouchOutside(true);
        Button button = dialog.findViewById(R.id.about_button);
        button.setText(running ? android.R.string.ok : R.string.enable_button);
        button.setOnClickListener(v -> {
            dialog.dismiss();
            if (!running) {
                askConsent();
            }
        });
        String policy = getString(R.string.privacy_url);
        View link = dialog.findViewById(R.id.privacy_link);
        link.setVisibility(policy.isEmpty() ? View.GONE : View.VISIBLE);
        link.setOnClickListener(v -> openPage(policy));
        dialog.findViewById(R.id.about_source).setOnClickListener(
                v -> openPage(getString(R.string.source_url)));
    }

    /** One panel at a time, at the bottom of the screen. */
    private Dialog openPanel(int layout) {
        closePanel();
        panel = new Dialog(this, R.style.AboutDialog);
        panel.setContentView(layout);
        Window window = panel.getWindow();
        window.setBackgroundDrawableResource(R.drawable.panel_inset);
        window.setGravity(Gravity.BOTTOM);
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        panel.show();
        return panel;
    }

    private void closePanel() {
        if (panel != null) {
            panel.dismiss();
            panel = null;
        }
    }

    /** Opens in the browser; the app itself has no internet access. */
    private void openPage(String address) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)));
        } catch (ActivityNotFoundException e) {
            // No browser on the phone: there is nothing to open it with.
        }
    }

    /** Unlike DimService.isRunning(), also true while the service is still starting. */
    private boolean accessGiven() {
        return DimService.isRunning() || getSystemService(AccessibilityManager.class)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).stream()
                .anyMatch(info -> getPackageName().equals(
                        info.getResolveInfo().serviceInfo.packageName));
    }

    @Override
    protected void onDestroy() {
        closePanel();
        super.onDestroy();
    }

    @Override
    protected void onStart() {
        super.onStart();
        state.prefs.registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    protected void onStop() {
        state.prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onStop();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Back from system settings: the service may have just been switched on or off.
        show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
        DimService.refresh();
        if (DimService.isRunning() && state.wantsNotification() && !notificationsAllowed()) {
            askForNotifications();
        }
        if (!state.consentAsked() && !accessGiven() && (panel == null || !panel.isShowing())) {
            askConsent();
        }
    }

    /** Shows the system dialog the first time only; returns whether it was shown. */
    private boolean askForNotifications() {
        if (!state.firstNotificationAsk()) {
            return false;
        }
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 0);
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        show();
        DimService.refresh();
    }

    private boolean notificationsAllowed() {
        return getSystemService(NotificationManager.class).areNotificationsEnabled();
    }

    private String clock(LocalTime time) {
        return time.format(DateTimeFormatter.ofPattern(
                DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm a"));
    }

    private void pickTime(LocalTime current, java.util.function.Consumer<LocalTime> onPicked) {
        new TimePickerDialog(this, (view, hour, minute) -> onPicked.accept(LocalTime.of(hour, minute)),
                current.getHour(), current.getMinute(), DateFormat.is24HourFormat(this)).show();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        show();
    }

    private void show() {
        boolean running = DimService.isRunning();
        enableBox.setVisibility(running ? View.GONE : View.VISIBLE);
        boolean on = running && state.isOn();
        dial.show(on, state.level());
        pauseButton.setVisibility(running ? View.VISIBLE : View.GONE);
        pauseButton.setText(on ? R.string.pause : R.string.resume);
        scheduleSwitch.setChecked(state.scheduled());
        startButton.setText(getString(R.string.schedule_start, clock(state.start())));
        endButton.setText(getString(R.string.schedule_end, clock(state.end())));
        notificationSwitch.setEnabled(running);
        notificationSwitch.setChecked(state.wantsNotification() && notificationsAllowed());
    }
}
