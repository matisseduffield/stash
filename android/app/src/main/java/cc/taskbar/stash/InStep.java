package cc.taskbar.stash;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Reads the one file the PC and this phone share, joins it with what's here, and writes it back. Stash can't reach the internet itself: Google Drive's own app carries the file. */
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
        context.getContentResolver().takePersistableUriPermission(file, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        Look.settings(context).edit().putString("letter", file.toString()).apply();
    }

    static void off(Context context) {
        String kept = Look.settings(context).getString("letter", null);
        Look.settings(context).edit().remove("letter").remove("half").apply();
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
                    if (!settings.getBoolean("half", false)) throw e;
                    answer = Core.step(null, Core.now());
                }
                changed = answer[0] != 0;
                if (changed) Core.changes++;
                if (answer.length > 1) {
                    settings.edit().putBoolean("half", true).commit();
                    // "wt": without the t some apps leave the end of a longer file from before.
                    try (OutputStream out = app.getContentResolver().openOutputStream(file, "wt")) {
                        if (out == null) throw new IOException();
                        out.write(answer, 1, answer.length - 1);
                    }
                    settings.edit().remove("half").apply();
                }
                trouble = null;
            } catch (IOException | SecurityException e) {
                trouble = "The file in Google Drive can't be reached.";
            } catch (IllegalStateException e) {
                // Locked meanwhile isn't trouble.
                trouble = "Stash is locked.".equals(e.getMessage()) ? null : e.getMessage();
            } finally {
                boolean out = changed;
                main.post(() -> done.accept(out));
            }
        });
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
        }
    }

    private InStep() {}
}
