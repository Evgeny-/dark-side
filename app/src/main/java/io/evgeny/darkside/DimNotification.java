package io.evgeny.darkside;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Silent notification: tap opens the app, buttons pause, resume and change the strength. */
final class DimNotification {
    static final String TOGGLE = "io.evgeny.darkside.TOGGLE";
    static final String LIGHTER = "io.evgeny.darkside.LIGHTER";
    static final String DARKER = "io.evgeny.darkside.DARKER";
    static final int STEP = 5;

    private static final String CHANNEL = "controls";
    private static final int ID = 1;
    /** Android drops updates above five a second, so a drag on the dial is thinned out. */
    private static final long PAUSE_MS = 400;

    private final Context context;
    private final NotificationManager manager;
    private String shown;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long postedAt;

    DimNotification(Context context) {
        this.context = context;
        manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL,
                context.getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    void show(boolean on, int level) {
        // A newer state replaces a waiting one, so the last value always gets posted.
        handler.removeCallbacksAndMessages(null);
        long wait = postedAt + PAUSE_MS - SystemClock.uptimeMillis();
        if (wait > 0) {
            handler.postDelayed(() -> post(on, level), wait);
        } else {
            post(on, level);
        }
    }

    private void post(boolean on, int level) {
        if (!manager.areNotificationsEnabled()) {
            shown = null;
            return;
        }
        // Called every minute by the clock; post only when something changed.
        String now = on + ":" + level + ":" + context.getString(R.string.darker);
        if (now.equals(shown)) {
            return;
        }
        shown = now;
        postedAt = SystemClock.uptimeMillis();
        Notification.Builder builder = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(on ? context.getString(R.string.notification_on, level)
                        : context.getString(R.string.notification_off))
                .setContentIntent(PendingIntent.getActivity(context, 0,
                        new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .addAction(button(on ? R.string.pause : R.string.resume, broadcast(TOGGLE)))
                .setOngoing(true)
                .setShowWhen(false);
        if (on) {
            builder.addAction(button(R.string.lighter, broadcast(LIGHTER)));
            builder.addAction(button(R.string.darker, broadcast(DARKER)));
        }
        manager.notify(ID, builder.build());
    }

    void cancel() {
        handler.removeCallbacksAndMessages(null);
        manager.cancel(ID);
        shown = null;
    }

    private PendingIntent broadcast(String action) {
        return PendingIntent.getBroadcast(context, 0,
                new Intent(action).setPackage(context.getPackageName()), PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Action button(int label, PendingIntent intent) {
        return new Notification.Action.Builder(
                Icon.createWithResource(context, R.drawable.ic_tile), context.getString(label), intent)
                .build();
    }
}
