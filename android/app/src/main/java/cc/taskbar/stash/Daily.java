package cc.taskbar.stash;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.util.Base64;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * A copy of the store somewhere else, every day, also while Stash is locked: it's copied just as it lies there, sealed with the master password, so nothing
 * has to be opened and no key is kept for it. Stash doesn't go online for this either. The place is another app's or a folder, and Android gives
 * Stash that one place and nothing beside it.
 * Google Drive has no folders to give, only a file, so there it's always the same file, and Drive itself keeps the ones from before. A folder gets a file a day.
 */
public final class Daily extends JobService {
    static final ExecutorService work = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final int JOB = 8, BOTH = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    /** Android looks in this often. Whatever has a copy from today already is left alone. */
    private static final long OFTEN = 12 * 3600_000L;
    /** Drive's own app can take a moment until it gives back what it was just given. */
    static long moment = 1500;
    static final String FILE = "Stash backup.vault";

    // What's kept in the settings: "daily", the place, "dailyFolder", whether that's a folder, "dailyName", what it's called, "dailyLast", when it was
    // last saved, "dailyTrouble", what's in the way, and "dailyTold", the day that was last said.

    static boolean on(Context context) { return Look.settings(context).contains("daily"); }
    static boolean folder(Context context) { return Look.settings(context).getBoolean("dailyFolder", false); }
    static String trouble(Context context) { return Look.settings(context).getString("dailyTrouble", null); }
    /** What the place is called, or nothing for a file that's just on this phone. */
    static String name(Context context) { return Look.settings(context).getString("dailyName", ""); }

    static LocalDate day(long when) { return Instant.ofEpochMilli(when).atZone(ZoneId.systemDefault()).toLocalDate(); }

    /** How many days ago the last one was saved. */
    private static long ago(Context context) { return ChronoUnit.DAYS.between(day(Look.settings(context).getLong("dailyLast", 0)), day(Core.now())); }

    /** One day without the internet is nothing to worry anyone about. */
    static boolean well(Context context) { return trouble(context) == null || Math.abs(ago(context)) <= 1; }

    static String title(Context context) {
        long ago = ago(context), last = Look.settings(context).getLong("dailyLast", 0);
        if (last == 0) return "Not saved yet";
        if (ago == 0) return "Saved today";
        if (ago == 1) return "Saved yesterday";
        LocalDate day = day(last);
        String when = ago > 1 && ago < 7 ? day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) : day.getDayOfMonth() + " " + day.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        return (trouble(context) == null ? "Saved on " : "Not saved since ") + when;
    }

    static String more(Context context) {
        if (!well(context)) return trouble(context);
        String name = name(context);
        return android.text.format.DateFormat.getTimeFormat(context).format(new java.util.Date(Look.settings(context).getLong("dailyLast", 0))) + (name.isEmpty() ? ", on this phone" : ", in " + name);
    }

    /** Android took the place back, as the file or the folder was moved or thrown away. Then it has to be chosen again. */
    static boolean gone(Context context) {
        String kept = Look.settings(context).getString("daily", null);
        if (kept == null) return false;
        for (UriPermission one : context.getContentResolver().getPersistedUriPermissions()) if (one.isWritePermission() && one.getUri().toString().equals(kept)) return false;
        return true;
    }

    /** From now on it goes there. Only once the first one is there, so nobody thinks they have a copy when they don't. `done` hears why not. */
    static void choose(Context context, Uri place, boolean folder, Consumer<String> done) {
        Context app = context.getApplicationContext();
        work.execute(() -> {
            ContentResolver files = app.getContentResolver();
            SharedPreferences settings = Look.settings(app);
            String before = settings.getString("daily", null), why = null;
            boolean same = place.toString().equals(before);
            try {
                files.takePersistableUriPermission(place, BOTH);
                byte[] sealed = Core.sealed();
                if (sealed == null) throw new IllegalStateException("Stash was locked meanwhile. Open it and try again.");
                save(files, place, folder, sealed);
                String name = called(app, place, folder);
                settings.edit().putString("daily", place.toString()).putBoolean("dailyFolder", folder).putString("dailyName", name).putLong("dailyLast", Core.now()).remove("dailyTrouble").apply();
                plan(app);
                if (before != null && !same) release(files, Uri.parse(before));
            } catch (SecurityException e) {
                why = "Stash can't keep using that place. Choose another one.";
            } catch (IOException e) {
                why = "It couldn't be saved there.";
            } catch (IllegalStateException e) {
                why = e.getMessage();
            }
            if (why != null && !same) {
                if (!folder) InStep.dropEmpty(files, place);
                release(files, place);
            }
            String say = why;
            main.post(() -> done.accept(say));
        });
    }

    /** What's there already stays there. */
    static void off(Context context) {
        String kept = Look.settings(context).getString("daily", null);
        Look.settings(context).edit().remove("daily").remove("dailyFolder").remove("dailyName").remove("dailyLast").remove("dailyTrouble").remove("dailyTold").apply();
        context.getSystemService(JobScheduler.class).cancel(JOB);
        if (kept != null) release(context.getContentResolver(), Uri.parse(kept));
    }

    private static void release(ContentResolver files, Uri place) {
        try {
            files.releasePersistableUriPermission(place, BOTH);
        } catch (SecurityException gone) {
            // It was taken back already.
        }
    }

    private static void plan(Context context) {
        context.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(JOB, new ComponentName(context, Daily.class)).setPeriodic(OFTEN).setPersisted(true).build());
    }

    static boolean due(Context context) { return on(context) && (ago(context) != 0 || trouble(context) != null); }

    /** Stash was opened. What Android didn't get round to is done now, and what's in the way is said, once a day. */
    static void look(MainActivity app) {
        if (!on(app)) return;
        if (app.getSystemService(JobScheduler.class).getPendingJob(JOB) == null) plan(app);
        if (due(app)) now(app, why -> {
            app.daily();
            String today = day(Core.now()).toString();
            if (!on(app) || well(app) || today.equals(Look.settings(app).getString("dailyTold", null)) || !Core.open()) return;
            Look.settings(app).edit().putString("dailyTold", today).apply();
            app.say(title(app).replace("Not saved", "No backup") + ". Look in Settings, Backup.");
        });
    }

    /** Saves one now. `done` hears what's in the way, or nothing. */
    static void now(Context context, Consumer<String> done) {
        Context app = context.getApplicationContext();
        work.execute(() -> {
            SharedPreferences settings = Look.settings(app);
            String kept = settings.getString("daily", null), why = null;
            boolean saved = false;
            if (kept != null) try {
                byte[] sealed = Core.sealed();
                // Otherwise it can't be told for sure that it's whole while it's locked. Once it's open again it can.
                if (sealed != null) {
                    save(app.getContentResolver(), Uri.parse(kept), settings.getBoolean("dailyFolder", false), sealed);
                    saved = true;
                }
            } catch (IOException e) {
                String what = folder(app) ? "The folder" : "The file", name = name(app);
                why = gone(app) ? what + " was moved or removed" : (folder(app) || name.isEmpty() ? what : name) + " can't be reached";
            } catch (IllegalStateException e) {
                why = e.getMessage();
            }
            // Only if it's still about the same place.
            if (kept != null && kept.equals(settings.getString("daily", null))) {
                if (saved) settings.edit().putLong("dailyLast", Core.now()).remove("dailyTrouble").remove("dailyTold").commit();
                else if (why != null) settings.edit().putString("dailyTrouble", why).commit();
            }
            String say = why;
            main.post(() -> done.accept(say));
        });
    }

    // ------------------------------------------------------------ Android's side

    @Override public boolean onStartJob(JobParameters job) {
        Core.start(this);
        if (!due(this)) return false;
        // If it didn't work Android tries again before the next time, each time a while later.
        now(this, why -> jobFinished(job, why != null));
        return true;
    }

    @Override public boolean onStopJob(JobParameters job) { return true; }

    // ------------------------------------------------------------ writing

    private static void save(ContentResolver files, Uri place, boolean folder, byte[] sealed) throws IOException {
        if (folder) into(files, place, sealed); else over(files, place, sealed);
    }

    /** Always the same file. Only one that has nothing in it, or a copy from this phone, is ever written over. */
    private static void over(ContentResolver files, Uri file, byte[] sealed) throws IOException {
        byte[] there = InStep.read(files, file);
        if (Arrays.equals(there, sealed)) return;
        switch (Core.<String>ask("whose", "start", Base64.encodeToString(there, 0, Math.min(START, there.length), Base64.NO_WRAP))) {
            case "theirs" -> throw new IllegalStateException("Another Stash saves in that file");
            case "other" -> throw new IllegalStateException("Something else is in that file");
            default -> InStep.write(files, file, sealed, 0);
        }
        kept(files, file, sealed);
    }

    /** How much of a file tells whose it is. */
    private static final int START = 24;

    /** Read back, as only what's really there counts. */
    private static void kept(ContentResolver files, Uri file, byte[] sealed) throws IOException {
        for (int i = 0; ; i++) {
            if (Arrays.equals(sealed, InStep.read(files, file))) return;
            if (i == 3) throw new IOException();
            android.os.SystemClock.sleep(moment);
        }
    }

    /** A new file for today. Only once that's surely there do an earlier one of today and the ones that are too many go, and only those from this phone. */
    private static void into(ContentResolver files, Uri tree, byte[] sealed) throws IOException {
        List<Uri> all = new ArrayList<>();
        JSONArray about = new JSONArray();
        JSONObject plan;
        Uri made = null;
        try {
            String root = DocumentsContract.getTreeDocumentId(tree);
            try (Cursor list = files.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, root), new String[] {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (list == null) throw new IOException();
                while (list.moveToNext()) {
                    String name = list.getString(1);
                    if (name == null || !name.startsWith("Stash copy ")) continue;
                    Uri file = DocumentsContract.buildDocumentUriUsingTree(tree, list.getString(0));
                    all.add(file);
                    about.put(new JSONObject().put("name", name).put("start", start(files, file)));
                }
            }
            plan = Core.ask("copies", "day", day(Core.now()).toString(), "files", about);
            JSONArray today = plan.getJSONArray("today");
            boolean there = false;
            for (int i = 0; i < today.length() && !there; i++) there = same(files, all.get(today.getInt(i)), sealed);
            if (!there) {
                made = DocumentsContract.createDocument(files, DocumentsContract.buildDocumentUriUsingTree(tree, root), "application/octet-stream", plan.getString("name"));
                if (made == null) throw new IOException();
                InStep.write(files, made, sealed, 0);
                kept(files, made, sealed);
                made = null;
                for (int i = 0; i < today.length(); i++) remove(files, all.get(today.getInt(i)));
            }
            JSONArray old = plan.getJSONArray("old");
            for (int i = 0; i < old.length(); i++) remove(files, all.get(old.getInt(i)));
        } catch (JSONException | RuntimeException e) {
            // Whatever goes wrong in another app comes out as one thing.
            throw new IOException(e);
        } finally {
            // Half of one is no copy.
            if (made != null) remove(files, made);
        }
    }

    private static boolean same(ContentResolver files, Uri file, byte[] sealed) {
        try {
            return Arrays.equals(sealed, InStep.read(files, file));
        } catch (IOException e) {
            return false;
        }
    }

    private static Object start(ContentResolver files, Uri file) {
        try (InputStream in = files.openInputStream(file)) {
            if (in == null) return JSONObject.NULL;
            // Bit by bit, as "readNBytes" is only there from Android 13 on.
            byte[] out = new byte[START];
            int much = 0;
            for (int n; much < START && (n = in.read(out, much, START - much)) > 0; ) much += n;
            return Base64.encodeToString(out, 0, much, Base64.NO_WRAP);
        } catch (IOException | RuntimeException e) {
            return JSONObject.NULL;
        }
    }

    private static void remove(ContentResolver files, Uri file) {
        try {
            DocumentsContract.deleteDocument(files, file);
        } catch (FileNotFoundException | RuntimeException e) {
            // Then it stays, and goes another day.
        }
    }

    /** The name of the folder, or of the app the file is in. */
    private static String called(Context context, Uri place, boolean folder) {
        String at = String.valueOf(place.getAuthority());
        if (folder) try (Cursor one = context.getContentResolver().query(DocumentsContract.buildDocumentUriUsingTree(place, DocumentsContract.getTreeDocumentId(place)), new String[] {Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (one != null && one.moveToFirst() && one.getString(0) != null && !one.getString(0).isBlank()) return one.getString(0).strip();
        } catch (RuntimeException e) {
            return "your folder";
        }
        if (folder) return "your folder";
        if (at.startsWith("com.google.android.apps.docs")) return "Google Drive";
        if (at.startsWith("com.android.")) return "";
        ProviderInfo app = context.getPackageManager().resolveContentProvider(at, 0);
        return app == null ? "the file you chose" : app.applicationInfo.loadLabel(context.getPackageManager()).toString();
    }
}
