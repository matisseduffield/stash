package cc.taskbar.stash;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Gets new versions of Stash from its own page on GitHub, and does nothing at all until that's switched on. Nothing goes in without a press. This is the only
 * part of the app that ever goes online. It asks for one small text a day and for the app itself, and sends nothing: GitHub sees
 * the name Stash and an address, as with any download. What comes back only goes in if it's signed with the very key this app is, or with a new one that key has signed for.
 */
final class Renew {
    /** Not in the one for the Play Store: there the store renews it, and app/src/store has a Renew that does nothing. */
    static final boolean HERE = true;
    /** Says which version is the newest. It's changed last, once the app itself can be downloaded. */
    static String text = "https://raw.githubusercontent.com/matisseduffield/stash/main/android/newest.json";
    static String place = "https://github.com/matisseduffield/stash/releases/download/android-v%s/Stash.apk";
    private static final int MOST = 100 << 20;
    private static final long DAY = 20 * 3600_000L;
    static final ExecutorService work = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    /** The windows of Stash that can be seen. It never goes in under someone's hands. */
    static int seen;
    /** Whoever shows how it stands. */
    static Runnable changed = () -> {};
    /** Goes up with every change, so a window that wasn't in front then knows it has something to draw again. */
    static int changes;

    private static void tell() {
        changes++;
        changed.run();
    }
    private static volatile boolean busy;
    /** What went wrong after a press, until someone has seen it. */
    private static volatile String wrong;
    /** Someone changed their mind. That counts until Android has it. */
    private static volatile boolean stop, sent;
    /** What it's doing, for under the bar. */
    private static volatile String doing = "";
    private static long pressed;
    /** Android wants a press for it, and this shows what to press. */
    private static Intent ask;

    /** What there is to know, in the settings: on, when it last asked, and the version that was found. */
    static boolean on(Context context) { return Look.settings(context).getBoolean("renew", false); }
    static boolean asked(Context context) { return Look.settings(context).contains("renew"); }
    static boolean busy() { return busy; }
    static String wrong() { return wrong; }
    static String doing() { return doing; }

    /** Nothing is asked again for that long after a "Later". */
    private static final long LATER = 3 * 24 * 3600_000L;

    /** Is there something to ask or to tell without anyone having pressed for it? */
    static boolean news(Context context) {
        if (going() || wrong != null || came(context)) return true;
        SharedPreferences settings = Look.settings(context);
        long since = System.currentTimeMillis() - settings.getLong("newLater", 0);
        return !busy && found(context) != null && (settings.getInt("newLaterCode", 0) != settings.getInt("newCode", 0) || since > LATER || since < 0);
    }

    static void later(Context context) {
        wrong = null;
        Look.settings(context).edit().putInt("newLaterCode", Look.settings(context).getInt("newCode", 0)).putLong("newLater", System.currentTimeMillis()).apply();
        tell();
    }

    /** This one was the new version, and nobody has said "Done" to that yet. */
    static boolean came(Context context) {
        SharedPreferences settings = Look.settings(context);
        return on(context) && settings.getInt("newCode", 0) == code(context) && settings.getInt("newSeen", 0) != code(context);
    }

    static void seen(Context context) { Look.settings(context).edit().putInt("newSeen", code(context)).apply(); }

    /** How much there is still to download, in MB, or 0 if it's here already. */
    static int size(Context context) { return ready(context) ? 0 : (int) Math.round(Look.settings(context).getLong("newSize", 0) / 1e6); }

    /** Back to how it was, as long as Android doesn't have it yet. */
    static void stop() {
        if (going() && !sent) stop = true;
    }

    static boolean stops() { return going() && !sent; }

    /** It was stopped. */
    private static final class Stopped extends RuntimeException {}

    /** Someone pressed for it, and until when that counts: Android ends Stash once it's in, or says why not. */
    private static volatile long until;
    private static volatile float part;
    static boolean going() { return SystemClock.elapsedRealtime() < until; }
    /** How far that is, from 0 to 1. The very last bit is Android's own, which doesn't say how far it is. */
    static float part() { return part; }

    private static void over(Context app) {
        until = 0;
        part = 0;
        sent = stop = false;
        Look.settings(app).edit().remove("newTell").apply();
    }

    /** The newer version that was found, or null. */
    static String found(Context context) {
        SharedPreferences settings = Look.settings(context);
        return on(context) && settings.getInt("newCode", 0) > code(context) ? settings.getString("newName", null) : null;
    }

    /** It's here, looked over, and waits to go in. */
    static boolean ready(Context context) { return found(context) != null && !busy && file(context).exists(); }

    private static File file(Context context) { return new File(context.getNoBackupFilesDir(), "new.apk"); }

    static void turn(Context context, boolean on, Runnable then) {
        wrong = null;
        Look.settings(context).edit().putBoolean("renew", on).remove("newCode").remove("newName").remove("newLaterCode").remove("newLooked").apply();
        File file = file(context);
        if (!on) work.execute(file::delete);
        else look(context, true, then);
    }

    /** Asks once a day, while Stash is open. */
    static void look(Context context) {
        long last = Look.settings(context).getLong("newLooked", 0);
        // It's in now, so the file it came in can go.
        if (!busy && found(context) == null) work.execute(file(context)::delete);
        if (on(context) && !busy && Math.abs(System.currentTimeMillis() - last) > DAY) look(context, false, () -> {});
    }

    private static String trouble;

    /** What came of looking, in a few words. */
    static String how(Context context) {
        String found = found(context);
        return trouble != null ? trouble : found == null ? "This is the newest one." : ready(context) ? "Stash " + found + " is ready." : "Stash " + found + " is out.";
    }

    private static void look(Context context, boolean pressed, Runnable then) {
        Context app = context.getApplicationContext();
        if (busy) return;
        busy = true;
        work.execute(() -> {
            trouble = null;
            try {
                JSONObject now = new JSONObject(new String(get(text, 1 << 14), StandardCharsets.UTF_8));
                String name = now.getString("version");
                int code = now.getInt("code");
                if (!name.matches("[0-9]{1,4}(\\.[0-9]{1,4}){1,3}")) throw new IOException();
                SharedPreferences settings = Look.settings(app);
                if (code != settings.getInt("newCode", 0)) {
                    Files.deleteIfExists(file(app).toPath());
                    // It's the newest one already, and wasn't put in from here.
                    if (code == code(app)) seen(app);
                }
                settings.edit().putInt("newCode", code).putString("newName", name).putLong("newSize", now.optLong("size")).putLong("newLooked", System.currentTimeMillis()).apply();
                if (code <= code(app)) Files.deleteIfExists(file(app).toPath());
                // Not on someone's mobile data without asking.
                else if (!file(app).exists() && !app.getSystemService(ConnectivityManager.class).isActiveNetworkMetered()) fetch(app, now, 0);
            } catch (IOException | JSONException | RuntimeException | PackageManager.NameNotFoundException e) {
                trouble = "GitHub can't be reached just now.";
            } catch (Wrong e) {
                trouble = "The new version isn't right, so it was thrown away.";
            } finally {
                busy = false;
                main.post(() -> {
                    then.run();
                    tell();
                });
            }
        });
    }

    /** Pressed. Stash can't open itself again afterwards, only a press on a notice can, so the first time Android asks about those. */
    static void now(MainActivity by) {
        if (busy || going()) return;
        String notices = "android.permission.POST_NOTIFICATIONS";
        if (Build.VERSION.SDK_INT < 33 || Look.settings(by).getBoolean("newAsked", false) || by.checkSelfPermission(notices) == PackageManager.PERMISSION_GRANTED) {
            pressed(by);
            return;
        }
        Look.settings(by).edit().putBoolean("newAsked", true).apply();
        by.allow(notices, whatever -> pressed(by));
    }

    /** Gets it if it isn't here yet, and puts it in. */
    private static void pressed(MainActivity by) {
        if (busy || going()) return;
        Context app = by.getApplicationContext();
        busy = true;
        part = 0;
        wrong = null;
        stop = sent = false;
        pressed = SystemClock.elapsedRealtime();
        until = pressed + LONG;
        doing = file(app).exists() ? "Getting it ready" : "Downloading";
        tell();
        work.execute(() -> {
            try {
                boolean here = file(app).exists();
                if (!here) fetch(app, new JSONObject(new String(get(text, 1 << 14), StandardCharsets.UTF_8)), .8f);
                doing = "Getting it ready";
                int id = write(app, here ? 0 : .8f);
                // It may all have been here already. Stash closes at the end, so there's a moment to see that coming.
                main.postDelayed(() -> last(app, id), Math.max(0, pressed + 1200 - SystemClock.elapsedRealtime()));
            } catch (Stopped e) {
                stopped(app);
            } catch (IOException | JSONException | RuntimeException | PackageManager.NameNotFoundException e) {
                failed(app, app.getSystemService(ConnectivityManager.class).getActiveNetwork() == null ? "There's no internet just now." : "It couldn't be downloaded.");
            } catch (Wrong e) {
                file(app).delete();
                failed(app, "The file wasn't right, so it was thrown away.");
            }
        });
    }

    private static final long LONG = 10 * 60_000;

    private static void failed(Context app, String why) {
        busy = false;
        over(app);
        wrong = why;
        main.post(() -> {
            tell();
            if (front != null && !front.asks()) front.say(why);
        });
    }

    private static void stopped(Context app) {
        busy = false;
        over(app);
        main.post(Renew::tell);
    }

    /** Nothing of it stays with Android either. */
    private static void drop(Context app, int id) {
        try {
            app.getPackageManager().getPackageInstaller().abandonSession(id);
        } catch (SecurityException gone) {
            // It ended by itself.
        }
    }

    /** From here on Android ends Stash. So not while something is typed, and nothing copied stays behind. */
    private static void last(Context app, int id) {
        if (stop) {
            drop(app, id);
            stopped(app);
            return;
        }
        until = SystemClock.elapsedRealtime() + LONG;
        if (!MainActivity.idle()) {
            main.postDelayed(() -> last(app, id), 1000);
            return;
        }
        // What's still being saved for the PC goes first. If its file doesn't answer, this ends here, and can be pressed again later.
        boolean[] over = {false};
        main.postDelayed(() -> {
            if (over[0]) return;
            over[0] = true;
            failed(app, "The file for your PC doesn't answer.");
        }, 30_000);
        InStep.work.execute(() -> main.post(() -> {
            if (over[0]) return;
            over[0] = true;
            if (stop || !MainActivity.idle()) {
                last(app, id);
                return;
            }
            sent = true;
            doing = "Putting it in";
            tell();
            Clip.wipe(app);
            Look.settings(app).edit().putBoolean("newTell", true).commit();
            until = SystemClock.elapsedRealtime() + 60_000;
            // If Android says nothing at all, the button comes back.
            main.postDelayed(() -> {
                if (until == 0 || going()) return;
                over(app);
                tell();
            }, 61_000);
            work.execute(() -> {
                try {
                    commit(app, id);
                    busy = false;
                } catch (IOException | RuntimeException e) {
                    failed(app, "Android didn't take the new version.");
                }
            });
        }));
    }

    // ------------------------------------------------------------ getting it

    /** It isn't what it should be. */
    private static final class Wrong extends Exception {}

    private static HttpURLConnection open(String from) throws IOException {
        HttpURLConnection out = (HttpURLConnection) new URL(from).openConnection();
        out.setConnectTimeout(15_000);
        out.setReadTimeout(30_000);
        out.setUseCaches(false);
        // Otherwise Android tells which phone this is.
        out.setRequestProperty("User-Agent", "Stash");
        if (out.getResponseCode() != 200) {
            out.disconnect();
            throw new IOException();
        }
        return out;
    }

    private static byte[] get(String from, int most) throws IOException {
        HttpURLConnection there = open(from);
        try (InputStream in = there.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            for (int n; (n = in.read(part)) > 0; ) {
                out.write(part, 0, n);
                if (out.size() > most) throw new IOException();
            }
            return out.toByteArray();
        } finally {
            there.disconnect();
        }
    }

    /** Much is how far along that is once it's here. */
    private static void fetch(Context app, JSONObject now, float much) throws IOException, JSONException, Wrong, PackageManager.NameNotFoundException {
        long size = now.getLong("size");
        String name = now.getString("version");
        if (size <= 0 || size > MOST || !name.matches("[0-9.]+")) throw new Wrong();
        File part = new File(app.getNoBackupFilesDir(), "new.part");
        try {
            MessageDigest sum = MessageDigest.getInstance("SHA-256");
            HttpURLConnection there = open(String.format(java.util.Locale.ROOT, place, name));
            long got = 0;
            try (InputStream in = there.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] some = new byte[1 << 16];
                for (int n; (n = in.read(some)) > 0; ) {
                    got += n;
                    if (got > size) throw new Wrong();
                    sum.update(some, 0, n);
                    out.write(some, 0, n);
                    if (much > 0) Renew.part = much * got / size;
                    if (much > 0 && stop) throw new Stopped();
                }
            } finally {
                there.disconnect();
            }
            if (got < size) throw new IOException();
            StringBuilder told = new StringBuilder();
            for (byte b : sum.digest()) told.append(String.format("%02x", b));
            if (!told.toString().equals(now.getString("sha256"))) throw new Wrong();
            right(app, part);
            if (!part.renameTo(file(app))) throw new IOException();
        } catch (NoSuchAlgorithmException never) {
            throw new IllegalStateException(never);
        } finally {
            part.delete();
        }
    }

    /** Stash itself, newer than this one, and signed with the same key, or a new one that key has signed for. Android looks at that again when it goes in. */
    private static void right(Context app, File file) throws Wrong, PackageManager.NameNotFoundException {
        PackageManager packages = app.getPackageManager();
        PackageInfo there = packages.getPackageArchiveInfo(file.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo here = packages.getPackageInfo(app.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (there == null || !app.getPackageName().equals(there.packageName) || there.getLongVersionCode() <= here.getLongVersionCode()) throw new Wrong();
        Set<android.content.pm.Signature> mine = signers(here);
        if (mine.isEmpty() || !mine.equals(signers(there)) && !handed(mine, there)) throw new Wrong();
    }

    /** A key can hand over to a new one: then this app's own key signed for that, and Android has checked it. The other way round it never goes. */
    private static boolean handed(Set<android.content.pm.Signature> mine, PackageInfo there) {
        if (mine.size() != 1 || there.signingInfo == null || there.signingInfo.hasMultipleSigners() || !there.signingInfo.hasPastSigningCertificates()) return false;
        android.content.pm.Signature[] keys = there.signingInfo.getSigningCertificateHistory();
        return keys != null && Arrays.asList(keys).containsAll(mine);
    }

    private static Set<android.content.pm.Signature> signers(PackageInfo of) {
        return of.signingInfo == null || of.signingInfo.getApkContentsSigners() == null ? new HashSet<>() : new HashSet<>(Arrays.asList(of.signingInfo.getApkContentsSigners()));
    }

    static int code(Context context) {
        try {
            return (int) context.getPackageManager().getPackageInfo(context.getPackageName(), 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException never) {
            return Integer.MAX_VALUE;
        }
    }

    // ------------------------------------------------------------ putting it in

    /** Hands it to Android, which waits with it until it's told to go on. */
    private static int write(Context app, float from) throws IOException, Wrong, PackageManager.NameNotFoundException {
        File file = file(app);
        right(app, file);
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        // What Android still says about those doesn't count any more.
        mine = 0;
        for (PackageInstaller.SessionInfo old : installer.getMySessions()) {
            try {
                installer.abandonSession(old.getSessionId());
            } catch (SecurityException gone) {
                // It ended by itself.
            }
        }
        PackageInstaller.SessionParams how = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        how.setAppPackageName(app.getPackageName());
        how.setSize(file.length());
        // An app may renew itself without a press, if the phone agrees.
        if (Build.VERSION.SDK_INT >= 31) how.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(how);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            long size = file.length(), gone = 0;
            try (InputStream in = Files.newInputStream(file.toPath()); OutputStream out = session.openWrite("stash", 0, size)) {
                byte[] some = new byte[1 << 16];
                for (int n; (n = in.read(some)) > 0; ) {
                    out.write(some, 0, n);
                    gone += n;
                    part = from + (.9f - from) * gone / size;
                    if (stop) throw new Stopped();
                }
                session.fsync(out);
            }
            return id;
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    private static void commit(Context app, int id) throws IOException {
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        try (PackageInstaller.Session session = installer.openSession(id)) {
            mine = id;
            Intent back = new Intent(app, Answer.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(app, id, back, flags).getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(id);
            throw e;
        }
    }

    /** Android's own question, once Stash is in front to be asked. */
    static void show(MainActivity by) {
        Intent now = ask;
        ask = null;
        if (now != null) by.visit(now);
    }

    static MainActivity front;
    /** The one Android was last told to go on with. */
    private static volatile int mine = -1;

    /** What Android says about it. When all went well there's nobody left here to hear it. */
    public static final class Answer extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent answer) {
            if (!answer.hasExtra(PackageInstaller.EXTRA_STATUS)) return;
            // One that was given up for a newer one still says so, and that means nothing.
            if (mine != -1 && answer.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, mine) != mine) return;
            int how = answer.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (how == PackageInstaller.STATUS_SUCCESS) return;
            until = 0;
            // After Android's own question it can still go in.
            if (how != PackageInstaller.STATUS_PENDING_USER_ACTION) over(context);
            if (how == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                @SuppressWarnings("deprecation") Intent question = answer.getParcelableExtra(Intent.EXTRA_INTENT);
                // Pressed for, it's asked as soon as Stash is in front again. By itself it only waits for a press.
                if (question != null && (front != null || Look.settings(context).getBoolean("newTell", false))) ask = question;
                if (front != null) show(front);
            } else if (how != PackageInstaller.STATUS_FAILURE_ABORTED) {
                file(context).delete();
                failed(context, "Android didn't take the new version.");
                return;
            }
            tell();
        }
    }

    /** The new one is in, and this is it. Android has closed Stash for that, so whoever pressed gets a way back. */
    public static final class Here extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
            Clip.left(context);
            SharedPreferences settings = Look.settings(context);
            boolean tell = settings.getBoolean("newTell", false);
            settings.edit().remove("newTell").apply();
            if (!tell || seen > 0) return;
            NotificationManager notices = context.getSystemService(NotificationManager.class);
            NotificationChannel channel = new NotificationChannel("new", "Updates", NotificationManager.IMPORTANCE_HIGH);
            channel.setSound(null, null);
            channel.setShowBadge(false);
            notices.createNotificationChannel(channel);
            Intent open = new Intent(context, MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            notices.notify(NOTICE, new Notification.Builder(context, "new").setSmallIcon(R.drawable.mark).setColor(Look.BLUE).setContentTitle("Stash is updated").setContentText("Press to open")
                .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).setTimeoutAfter(10 * 60_000).build());
        }
    }

    static final int NOTICE = 2;

    private Renew() {}
}
