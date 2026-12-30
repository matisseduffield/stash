package cc.taskbar.stash;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Reads the one file the PC and this phone share, joins it with what's here, and writes it back. Stash doesn't go online for it: Google Drive's own app carries the file. */
final class InStep {
    static final ExecutorService work = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final int MOST = 32 << 20;
    static volatile String trouble;
    private static boolean waiting;

    static boolean on(Context context) { return Look.settings(context).contains("letter"); }

    static Uri file(Context context) {
        String kept = Look.settings(context).getString("letter", null);
        return kept == null ? null : Uri.parse(kept);
    }

    /** The PC has another master password or code since, and this phone is out until it's linked again. */
    static boolean newCode() { return trouble != null && trouble.contains("new code"); }

    static void choose(Context context, Uri file) {
        try {
            context.getContentResolver().takePersistableUriPermission(file, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException e) {
            throw new IllegalStateException("Stash may not keep using that file. Choose it in Google Drive.");
        }
        Look.settings(context).edit().putString("letter", file.toString()).apply();
    }

    static void off(Context context) {
        String kept = Look.settings(context).getString("letter", null);
        Look.settings(context).edit().remove("letter").remove("writing").apply();
        trouble = null;
        if (kept == null) return;
        try {
            context.getContentResolver().releasePersistableUriPermission(Uri.parse(kept), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException gone) {
            // It was taken back already.
        }
    }

    /** Several changes in a row go together. */
    static void soon(Context context, Runnable after) {
        if (!on(context) || waiting) return;
        waiting = true;
        main.postDelayed(() -> {
            waiting = false;
            now(context, changed -> after.run());
        }, 1200);
    }

    /** `done` hears whether something here changed. */
    static void now(Context context, Consumer<Boolean> done) {
        Context app = context.getApplicationContext();
        work.execute(() -> {
            boolean changed = false;
            String kept = Look.settings(app).getString("letter", null);
            try {
                if (kept == null || !Core.open()) return;
                Uri file = Uri.parse(kept);
                byte[] there = read(app.getContentResolver(), file);
                SharedPreferences settings = Look.settings(app);
                byte[] answer;
                try {
                    answer = Core.step(there.length == 0 ? null : there, Core.now());
                } catch (IllegalStateException e) {
                    // Only if this phone was cut off while it wrote the file last time. All that was in it is here too.
                    if (!half(there, settings.getString("writing", ""))) throw e;
                    answer = Core.step(null, Core.now());
                }
                changed = answer[0] != 0;
                if (changed) Core.changes++;
                if (answer.length > 1) {
                    settings.edit().putString("writing", Base64.encodeToString(answer, 1, Math.min(START, answer.length - 1), Base64.NO_WRAP)).commit();
                    write(app.getContentResolver(), file, answer, 1);
                    settings.edit().remove("writing").apply();
                }
                trouble = null;
            } catch (IOException e) {
                trouble(app, kept, "The file in Google Drive can't be reached.");
            } catch (IllegalStateException e) {
                // Locked meanwhile isn't trouble.
                trouble(app, kept, "Stash is locked.".equals(e.getMessage()) ? null : e.getMessage());
            } finally {
                boolean out = changed;
                main.post(() -> done.accept(out));
            }
        });
    }

    /** Only if it's still about the same file: it may have been unlinked meanwhile. */
    private static void trouble(Context app, String about, String what) {
        if (java.util.Objects.equals(about, Look.settings(app).getString("letter", null))) trouble = what;
    }

    /** How much of a letter tells it from all others: what it is, and what's random in it. */
    private static final int START = 32;

    /** Is this the start of what this phone was writing, and not one the PC wrote since? */
    private static boolean half(byte[] there, String writing) {
        byte[] ours = Base64.decode(writing, Base64.NO_WRAP);
        int much = Math.min(there.length, ours.length);
        return ours.length > 0 && Arrays.equals(there, 0, much, ours, 0, much);
    }

    /** Whatever goes wrong in another app's file comes out as one thing: it can't be reached. Android passes on all kinds. */
    static void write(ContentResolver to, Uri file, byte[] what, int from) throws IOException {
        // "wt": without the t some apps leave the end of a longer file from before.
        try (OutputStream out = to.openOutputStream(file, "wt")) {
            if (out == null) throw new IOException();
            out.write(what, from, what.length - from);
        } catch (RuntimeException e) {
            throw new IOException(e);
        }
    }

    /** Takes away a file that was only just made, and only if it's surely empty: its size has to be known, and reading it has to agree. */
    static void dropEmpty(ContentResolver from, Uri file) {
        try (Cursor about = from.query(file, new String[] {OpenableColumns.SIZE}, null, null, null)) {
            if (about == null || !about.moveToFirst() || about.isNull(0) || about.getLong(0) != 0) return;
            if (read(from, file).length == 0) DocumentsContract.deleteDocument(from, file);
        } catch (IOException | RuntimeException e) {
            // Then it stays.
        }
    }

    static byte[] read(ContentResolver from, Uri file) throws IOException {
        try (InputStream in = from.openInputStream(file)) {
            if (in == null) throw new IOException();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[1 << 16];
            for (int n; (n = in.read(part)) > 0; ) {
                out.write(part, 0, n);
                if (out.size() > MOST) throw new IOException();
            }
            return out.toByteArray();
        } catch (RuntimeException e) {
            throw new IOException(e);
        }
    }

    private InStep() {}
}
