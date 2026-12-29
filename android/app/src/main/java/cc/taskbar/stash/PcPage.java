package cc.taskbar.stash;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.Arrays;
import java.util.function.Consumer;

/** The PC this phone is in step with, or how to link one. */
final class PcPage extends Page {
    private static boolean busy;

    /** What the PC showed, until the rest is there too. */
    private String code;
    private byte[] letter;
    private EditText field;
    /** It's linked, but the PC has a new code, or someone wants to start over. */
    private boolean anew;

    PcPage(MainActivity app, String code) {
        super(app);
        this.code = code;
        if (code != null) scanned(code); else again();
    }

    void scanned(String text) {
        code = text;
        // The file is most likely still the same one.
        Uri known = InStep.file(app);
        if (known != null && letter == null) chosen(known);
        again();
    }

    @Override void again() {
        Object heard = Core.ask("linked");
        removeAllViews();
        LinearLayout all = whole();
        head(all, "Your PC");
        LinearLayout in = scroll(all);
        boolean linked = heard != null, file = InStep.on(app), well = linked && file && InStep.trouble == null && !anew && code == null;
        anew |= linked && (code != null || InStep.newCode());

        Both both = new Both(well);
        both.setBackground(well ? Look.slope(0xFF2F8F4E, 0xFF1B3D29, 20) : Look.slope(0xFF3A3F44, 0xFF24272A, 20));
        Look.margins(Look.add(in, both, -1, 170), 0, 0, 0, 12);

        if (well) {
            LinearLayout card = card(in);
            long when = ((Number) heard).longValue();
            option(card, Sign.CHECK, busy ? "Looking" : "In step", when == 0 ? "" : Look.ago(when), null, this::look);
            option(card, Sign.FOLDER, "Google Drive", "Encrypted", null, null);
            TextView off = Look.text(app, "Unlink", 16, true, Look.RED);
            off.setGravity(Gravity.CENTER);
            off.setBackground(Look.round(0xFF2B2325, 16));
            Look.press(off, 16, () -> app.tried(() -> {
                Core.ask("unlink");
                InStep.off(app);
                again();
                app.say("Everything stays on both, but changes don't go across.");
            }));
            Look.margins(Look.add(in, off, -1, 54), 0, 6, 0, 0);
            return;
        }
        LinearLayout card = card(in);
        if (linked && !anew) {
            // Everything is there but the file, which was moved or thrown away.
            find(card, 1, uri -> app.tried(() -> {
                InStep.choose(app, uri);
                look();
            }));
            Look.margins(Look.add(in, Look.button(app, "Link it again", false, () -> {
                anew = true;
                again();
            }), -1, 52), 0, 0, 0, 8);
        } else {
            step(card, 1, code != null, linked ? "Scan the new code on your PC" : "Scan the code on your PC", "Stash, Settings, Phone", () -> app.go(new ScanPage(app, null)));
            if (code != null && letter == null) find(card, 2, this::chosen);
            else step(card, 2, letter != null, "Choose the file in Google Drive", "Stash phone.step", code == null ? null : () -> app.chooseFile(this::chosen));
            step(card, 3, false, "Type your PC's master password", "Only this once", null);
            field = null;
            if (code != null && letter != null) {
                LinearLayout box = Look.card(app);
                field = Look.field(app, "Master password from your PC", true);
                Look.pad(field, 18, 0, 18, 0);
                field.setOnEditorActionListener((view, what, key) -> {
                    link();
                    return true;
                });
                Look.add(box, field, -1, 58);
                Look.margins(Look.add(in, box, -1, 0), 0, 0, 0, 12);
                Look.add(in, Look.button(app, busy ? "Linking" : "Link", true, this::link), -1, 52);
            }
        }
        if (InStep.trouble != null) {
            TextView why = Look.words(app, InStep.trouble, 14.5f, Look.AMBER);
            why.setGravity(Gravity.CENTER);
            Look.margins(Look.add(in, why, -1, 0), 12, 8, 12, 0);
        }
    }

    private Uri file;

    private void chosen(Uri uri) {
        InStep.work.execute(() -> {
            byte[] read = null;
            try {
                read = InStep.read(app.getContentResolver(), uri);
            } catch (IOException e) {
                // The one from before may be gone. Then it's chosen by hand.
                if (!uri.equals(InStep.file(app))) app.main.post(() -> app.say("That file couldn't be opened."));
            }
            byte[] found = read;
            if (found != null) later(() -> {
                letter = found;
                file = uri;
                again();
                if (field != null) app.showKeys(field);
            });
        });
    }

    private void link() {
        if (busy || field == null || field.length() == 0) return;
        busy = true;
        byte[] password = Core.typed(field.getText());
        field.getText().clear();
        InStep.work.execute(() -> {
            String why = null;
            Core.slow = true;
            try {
                if (!Core.link(code, password, called(), letter)) why = "It didn't open. Check the password, and that it's the file from this PC.";
            } catch (IllegalStateException e) {
                why = e.getMessage();
            } finally {
                Core.slow = false;
                Arrays.fill(password, (byte) 0);
            }
            String say = why;
            app.main.post(() -> {
                busy = false;
                if (say != null) {
                    // If it's locked by now, there's nothing to say about it.
                    now(() -> app.say(say));
                    return;
                }
                // It's linked, so the file belongs with it even if Stash was left right after.
                if (!file.equals(InStep.file(app))) app.tried(() -> InStep.choose(app, file));
                now(this::linked);
            });
        });
    }

    private void linked() {
        code = null;
        letter = null;
        anew = false;
        InStep.trouble = null;
        app.hideKeys();
        app.quiet();
        look();
    }

    /** What this phone goes by, for the PC to show. */
    private String called() {
        String name = Settings.Global.getString(app.getContentResolver(), Settings.Global.DEVICE_NAME);
        return name == null || name.isBlank() ? Build.MODEL : name.strip();
    }

    private void step(LinearLayout card, int number, boolean done, String name, String more, Runnable action) {
        if (card.getChildCount() > 0) Look.rule(card, 66);
        LinearLayout line = Look.row(app);
        Look.pad(line, 16, 0, 16, 0);
        View mark;
        if (done) mark = Look.sign(app, Sign.CHECK, 18, 0xFFFFFFFF);
        else {
            TextView text = Look.text(app, "" + number, 16, true, 0xFFFFFFFF);
            text.setGravity(Gravity.CENTER);
            mark = text;
        }
        mark.setBackground(Look.round(done ? Look.GREEN : action == null ? 0xFF45494D : Look.BLUE, 17));
        Look.margins(Look.add(line, mark, 34, 34), 0, 0, 16, 0);
        LinearLayout words = Look.column(app);
        Look.add(words, Look.text(app, name, 16, true, action == null ? Look.QUIET : Look.TEXT), 0, 0);
        Look.margins(Look.add(words, Look.text(app, more, 13.5f, false, Look.QUIET), 0, 0), 0, 5, 0, 0);
        Look.fill(line, words);
        if (action != null) Look.press(line, 16, action);
        Look.add(card, line, -1, 74);
    }

    /** The step that's done in Android's own list of files, which opens anywhere but where the file is. So it shows the way first. */
    private void find(LinearLayout card, int number, Consumer<Uri> then) {
        step(card, number, false, "Choose the file in Google Drive", "This is where it is", () -> app.chooseFile(then));
        Look.margins(Look.add(card, new Way(app, "Stash phone.step", "The file"), -1, 0), 16, 2, 16, 12);
        Look.margins(Look.add(card, Look.button(app, "Choose the file", true, () -> app.chooseFile(then)), -1, 50), 16, 0, 16, 16);
    }

    private void look() {
        busy = true;
        again();
        InStep.now(app, changed -> {
            busy = false;
            app.again();
            app.both();
        });
    }

    /** The two of them, drawn, with what's between them. */
    private final class Both extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean well;

        Both(boolean well) {
            super(PcPage.this.app);
            this.well = well;
        }

        @Override protected void onDraw(Canvas canvas) {
            float d = Look.density, x = getWidth() / 2f + 12 * d, y = getHeight() / 2f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.2f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFFFFFFFF);
            canvas.drawRoundRect(x - 122 * d, y - 36 * d, x - 38 * d, y + 18 * d, 8 * d, 8 * d, paint);
            canvas.drawLine(x - 80 * d, y + 18 * d, x - 80 * d, y + 33 * d, paint);
            canvas.drawLine(x - 94 * d, y + 33 * d, x - 66 * d, y + 33 * d, paint);
            canvas.drawRoundRect(x + 62 * d, y - 36 * d, x + 98 * d, y + 34 * d, 9 * d, 9 * d, paint);
            canvas.drawLine(x + 75 * d, y + 24 * d, x + 85 * d, y + 24 * d, paint);
            paint.setAlpha(130);
            canvas.drawLine(x - 22 * d, y, x - 10 * d, y, paint);
            canvas.drawLine(x + 34 * d, y, x + 46 * d, y, paint);
            Sign mark = new Sign(well ? Sign.CHECK : Sign.PLUS, 26, 0xFFFFFFFF, 2.6f);
            mark.setBounds((int) (x - 1 * d), (int) (y - 13 * d), (int) (x + 25 * d), (int) (y + 13 * d));
            mark.draw(canvas);
        }
    }
}
