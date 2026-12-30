package cc.taskbar.stash;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PersistableBundle;

/** Copies, and clears that again a little later. It's a service because Android puts apps to sleep moments after someone leaves them. */
public final class Clip extends Service {
    private final Handler later = new Handler(Looper.getMainLooper());
    /** Something is still to be cleared, so Stash can't be renewed just now. */
    static boolean waits;
    private final Runnable clear = () -> {
        clear(this);
        Look.settings(this).edit().remove("copied").apply();
        stopSelf();
    };

    /** Something else that was copied since stays, as far as Android lets Stash see that: only while it's in front. */
    private static void clear(Context context) {
        ClipboardManager board = context.getSystemService(ClipboardManager.class);
        ClipDescription there = board.getPrimaryClipDescription();
        if (there != null && (there.getExtras() == null || !there.getExtras().getBoolean("android.content.extra.IS_SENSITIVE"))) return;
        board.clearPrimaryClip();
    }

    static int after(Context context) { return Look.settings(context).getInt("clear", 30); }

    static void copy(Context context, String what) {
        ClipData clip = ClipData.newPlainText("", what);
        // Keeps it out of the preview Android shows, and tells keyboards not to remember it.
        PersistableBundle marks = new PersistableBundle();
        marks.putBoolean(Build.VERSION.SDK_INT >= 33 ? ClipDescription.EXTRA_IS_SENSITIVE : "android.content.extra.IS_SENSITIVE", true);
        clip.getDescription().setExtras(marks);
        context.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
        waits = true;
        // When, and never what. Written down at once, as Android may be about to end Stash.
        Look.settings(context).edit().putLong("copied", System.currentTimeMillis()).commit();
        context.startForegroundService(new Intent(context, Clip.class));
    }

    /** Clears it at once, as Android is about to end Stash. The service stays: stopped too soon after it started, it would take Stash down with it. */
    static void wipe(Context context) {
        if (!waits) return;
        clear(context);
        Look.settings(context).edit().remove("copied").commit();
    }

    /** A new version just went in while something copied was waiting. What waited for it is gone, so this one clears it. */
    static void left(Context context) {
        long when = Look.settings(context).getLong("copied", 0);
        if (when == 0) return;
        Look.settings(context).edit().remove("copied").apply();
        if (Math.abs(System.currentTimeMillis() - when) < 10 * 60_000) clear(context);
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        NotificationManager notices = getSystemService(NotificationManager.class);
        NotificationChannel quiet = new NotificationChannel("copied", "Copied", NotificationManager.IMPORTANCE_MIN);
        notices.createNotificationChannel(quiet);
        Intent now = new Intent(this, Clip.class).setAction("clear");
        int after = after(this);
        Notification notice = new Notification.Builder(this, "copied").setSmallIcon(R.drawable.mark).setColor(Look.BLUE).setContentTitle("Copied")
            .setContentText("Cleared in " + after + " seconds. Tap to clear now.").setContentIntent(PendingIntent.getService(this, 0, now, PendingIntent.FLAG_IMMUTABLE)).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        else startForeground(1, notice);
        later.removeCallbacks(clear);
        if (intent != null && "clear".equals(intent.getAction())) clear.run();
        else later.postDelayed(clear, after * 1000L);
        return START_NOT_STICKY;
    }

    /** Android's own limit for this kind of service is far longer, but if it comes, better too early than never. */
    @Override public void onTimeout(int id) { clear.run(); }

    @Override public void onDestroy() {
        waits = false;
        Renew.left(this);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
