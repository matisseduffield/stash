package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.Arrays;
import java.util.function.Consumer;

/** The way in: the master password or a finger, and on a new phone where to start from. */
final class Door extends Page {
    private Look.Chest chest;
    private EditText field, second;
    private TextView wrong;
    private View finger;
    private boolean busy;
    private LinearLayout column;
    private float top;
    private byte[] copy;
    private static int misses;

    Door(MainActivity app) {
        super(app);
        first();
    }

    private void first() {
        switch (Core.state()) {
            case "locked" -> locked();
            case "missing" -> copies("The file with your passwords is gone, but copies of it are still here.");
            case "damaged" -> copies("The file with your passwords is damaged, but copies of it are still here.");
            default -> welcome();
        }
    }

    /** With the phone on its side, or the keyboard up, there's far less room. */
    @Override protected void onMeasure(int width, int height) {
        int wide = MeasureSpec.getSize(width), high = MeasureSpec.getSize(height);
        boolean low = high < Look.dp(480);
        if (column != null) {
            chest.setVisibility(high < Look.dp(280) ? GONE : VISIBLE);
            LayoutParams at = (LayoutParams) column.getLayoutParams();
            at.width = Math.min(wide, Look.dp(440));
            column.measure(MeasureSpec.makeMeasureSpec(at.width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            at.topMargin = low ? Math.max(Look.dp(8), (high - column.getMeasuredHeight()) / 2) : Look.dp(top);
        }
        if (finger != null) {
            LayoutParams at = (LayoutParams) finger.getLayoutParams();
            at.gravity = low ? Gravity.CENTER_VERTICAL | Gravity.RIGHT : Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            at.bottomMargin = low ? 0 : Look.dp(64);
            at.rightMargin = low ? Look.dp(40) : 0;
        }
        super.onMeasure(width, height);
    }

    private LinearLayout middle(float top) {
        this.top = top;
        removeAllViews();
        LinearLayout out = Look.column(app);
        out.setGravity(Gravity.CENTER_HORIZONTAL);
        Look.pad(out, 28, 0, 28, 0);
        FrameLayout.LayoutParams at = Look.at(-1, 0, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        Look.margins(at, 0, top, 0, 0);
        addView(out, at);
        column = out;
        chest = new Look.Chest(app);
        Look.margins(Look.add(out, chest, 104, 96), 0, 0, 0, 34);
        return out;
    }

    // ------------------------------------------------------------ a new phone

    private void welcome() {
        LinearLayout all = middle(96);
        Look.margins(Look.add(all, Look.text(app, "Stash", 30, true, Look.TEXT), 0, 0), 0, 0, 0, 34);
        big(all, Sign.PC, Look.BLUE, "Open a copy from my PC", "From Google Drive or a file", this::where);
        big(all, Sign.PLUS, Look.GREEN, "Start fresh", "Or link your PC after this", () -> password("Choose a master password", null));
    }

    private void big(LinearLayout to, String sign, int colour, String name, String more, Runnable action) {
        LinearLayout tile = Look.row(app);
        tile.setBackground(Look.round(Look.CARD, 18));
        Look.pad(tile, 16, 0, 16, 0);
        ImageView mark = Look.sign(app, sign, 25, 0xFFFFFFFF);
        mark.setBackground(Look.round(colour, 13));
        Look.margins(Look.add(tile, mark, 48, 48), 0, 0, 16, 0);
        LinearLayout words = Look.column(app);
        Look.add(words, Look.text(app, name, 17, true, Look.TEXT), 0, 0);
        Look.margins(Look.add(words, Look.text(app, more, 14, false, Look.QUIET), 0, 0), 0, 5, 0, 0);
        Look.fill(tile, words);
        Look.press(tile, 18, action);
        Look.margins(Look.add(to, tile, -1, 84), 0, 0, 0, 12);
    }

    /** Android's own list of files opens anywhere but where the copies are, so this shows the way first. */
    private void where() {
        removeAllViews();
        column = null;
        LinearLayout all = whole();
        head(all, "A copy from my PC");
        LinearLayout in = scroll(all);
        way(in, "Kit keeps copies in Google Drive");
        Look.add(in, Look.button(app, "Choose the file", true, () -> app.chooseFile(this::fromCopy)), -1, 54);
    }

    private void fromCopy(Uri file) {
        InStep.work.execute(() -> {
            byte[] read = null;
            try {
                read = InStep.read(app.getContentResolver(), file);
            } catch (IOException e) {
                app.main.post(() -> app.say("That file couldn't be opened."));
            }
            byte[] found = read;
            if (found != null) app.main.post(() -> { if (app.pages.contains(this) && !Core.open()) password("Master password from your PC", found); });
        });
    }

    /** Asks for the password of a copy, or for a new one twice. */
    void password(String title, byte[] of) {
        copy = of;
        LinearLayout all = middle(96);
        TextView name = Look.words(app, title, 20, Look.TEXT);
        name.setTypeface(Look.bold);
        name.setGravity(Gravity.CENTER);
        Look.margins(Look.add(all, name, -1, 0), 0, 0, 0, 22);
        field = box(all, "Master password", of != null, this::begin);
        if (of == null) {
            second = box(all, "Once more", true, this::begin);
            field.setImeOptions(field.getImeOptions() & ~EditorInfo.IME_MASK_ACTION | EditorInfo.IME_ACTION_NEXT);
        }
        wrong(all);
        app.showKeys(field);
    }

    private void begin() {
        if (busy) return;
        if (copy == null && !android.text.TextUtils.equals(field.getText(), second.getText())) {
            miss("Those aren't the same.");
            return;
        }
        if (copy == null && field.length() < 8) {
            miss("Use at least 8 characters.");
            return;
        }
        byte[] from = copy;
        open(password -> {
            if (from != null) Core.take(from, password, Core.now()); else Core.create(password, Core.now());
            return true;
        });
    }

    /** The store is gone or damaged. Nothing is thrown away: a damaged one is set aside. */
    private void copies(String why) {
        field = second = null;
        finger = null;
        copy = null;
        last = false;
        LinearLayout all = middle(96);
        TextView words = Look.words(app, why, 17, Look.TEXT);
        words.setGravity(Gravity.CENTER);
        Look.margins(Look.add(all, words, -1, 0), 0, 0, 0, 24);
        big(all, Sign.CLOCK, Look.GREEN, "Open the last copy", "Kept on this phone", this::last);
        big(all, Sign.PC, Look.BLUE, "Open a copy from my PC", "From Google Drive or a file", this::where);
    }

    private void last() {
        last = true;
        LinearLayout all = middle(96);
        TextView name = Look.words(app, "Type your master password", 20, Look.TEXT);
        name.setTypeface(Look.bold);
        name.setGravity(Gravity.CENTER);
        Look.margins(Look.add(all, name, -1, 0), 0, 0, 0, 22);
        field = box(all, "Master password", true, () -> open(password -> {
            long when = Core.rescue(password, Core.now());
            if (when > 0) from = when;
            return when > 0;
        }));
        wrong(all);
        app.showKeys(field);
    }

    /** The newest copy is what's asked for, and when that was saved. */
    private boolean last;
    private volatile long from;

    // ------------------------------------------------------------ locked

    private void locked() {
        LinearLayout all = middle(150);
        field = box(all, "Master password", true, () -> open(Core::unlock));
        wrong(all);
        if (Finger.enough(app)) {
            ImageView round = Look.sign(app, Sign.FINGER, 56, Look.BLUE);
            round.setContentDescription("Use your finger");
            round.setBackground(Look.round(0xFF1D2A40, 52));
            Look.press(round, 52, this::finger);
            FrameLayout.LayoutParams at = Look.at(104, 104, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            Look.margins(at, 0, 0, 0, 64);
            addView(round, at);
            finger = round;
        } else if (Finger.on(app)) wrong.setText("Your master password is asked for once a week and after a restart.");
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        finger();
    }

    void finger() {
        if (busy || !app.here || app.isFinishing() || !Finger.enough(app) || !isAttachedToWindow() || finger == null) return;
        busy = true;
        Finger.unlock(app, (open, why) -> {
            busy = false;
            // The same as after a password: someone may have left meanwhile.
            if (open && app.gone()) {
                app.lock();
                return;
            }
            if (open) opened();
            else if (why != null) miss(why);
            if (finger != null && !Finger.enough(app)) finger.setVisibility(GONE);
        });
    }

    // ------------------------------------------------------------ both

    private EditText box(LinearLayout to, String hint, boolean go, Runnable action) {
        LinearLayout box = Look.row(app);
        android.graphics.drawable.GradientDrawable back = Look.round(Look.CARD, 16);
        back.setStroke(Look.dp(1), 0xFF33373A);
        box.setBackground(back);
        Look.pad(box, 19, 0, 8, 0);
        EditText out = Look.field(app, hint, true);
        out.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        out.setTypeface(Look.medium);
        out.setOnEditorActionListener((view, what, key) -> {
            if (what == EditorInfo.IME_ACTION_NEXT) return false;
            action.run();
            return true;
        });
        Look.fill(box, out);
        if (go) {
            ImageView arrow = Look.button(app, Sign.ARROW, 20, 0xFFD5D8DA, "Open", action);
            arrow.setBackground(Look.round(0xFF33373A, 20));
            Look.add(box, arrow, 42, 42);
            Look.reach(box);
        }
        Look.margins(Look.add(to, box, -1, 58), 0, 0, 0, 12);
        return out;
    }

    private void wrong(LinearLayout to) {
        wrong = Look.words(app, "", 14.5f, Look.QUIET);
        wrong.setGravity(Gravity.CENTER);
        Look.margins(Look.add(to, wrong, -1, 0), 8, 4, 8, 0);
    }

    private void miss(String why) {
        wrong.setText(why);
        wrong.setTextColor(Look.RED);
        ValueAnimator shake = ValueAnimator.ofFloat(0, 1).setDuration(320);
        shake.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            chest.setTranslationX((float) Math.sin(t * Math.PI * 5) * (1 - t) * Look.dp(9));
        });
        shake.start();
    }

    private interface Opens { boolean open(byte[] password); }

    private void open(Opens how) {
        if (busy || field.length() == 0) return;
        busy = true;
        byte[] password = Core.typed(field.getText());
        // Making the key from a password takes a moment on purpose, and longer after every few misses.
        long wait = misses < 5 ? 0 : Math.min(30_000, 1000L << Math.min(5, misses - 5));
        if (wait > 0) {
            wrong.setText("One moment. After so many tries it takes " + wait / 1000 + " seconds.");
            wrong.setTextColor(Look.QUIET);
        }
        chest.animate().scaleX(.94f).scaleY(.94f).setDuration(Look.SMOOTH);
        InStep.work.execute(() -> {
            boolean open = false;
            String why = null;
            try {
                if (wait > 0) Thread.sleep(wait);
                Core.slow = true;
                open = how.open(password);
            } catch (IllegalStateException e) {
                why = e.getMessage();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                Core.slow = false;
                Arrays.fill(password, (byte) 0);
            }
            boolean done = open;
            String say = why;
            app.main.post(() -> {
                if (done && app.gone()) {
                    Core.close();
                    app.door();
                    return;
                }
                busy = false;
                chest.animate().scaleX(1).scaleY(1).setDuration(Look.QUICK);
                field.getText().clear();
                if (!done && !last && copy == null && Core.state().equals("damaged")) {
                    app.hideKeys();
                    first();
                    return;
                }
                if (!done) {
                    misses++;
                    miss(say == null ? "That password isn't right." : say);
                    return;
                }
                if (second != null) second.getText().clear();
                misses = 0;
                Finger.typed(app);
                opened();
            });
        });
    }

    private void opened() {
        app.hideKeys();
        ValueAnimator lid = ValueAnimator.ofFloat(0, 1).setDuration(Look.QUICK);
        lid.addUpdateListener(a -> {
            chest.open = (float) a.getAnimatedValue();
            chest.invalidate();
        });
        lid.start();
        app.main.postDelayed(() -> {
            app.entered();
            if (from > 0 && Core.open()) app.say("This is the copy from " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(new java.util.Date(from * 1000)) + ".");
        }, 160);
    }

    /** What was typed doesn't wait for whoever comes next. */
    boolean forget() {
        if (field != null) field.getText().clear();
        if (second != null) second.getText().clear();
        return true;
    }

    @Override boolean back() {
        if (copy == null && second == null && !last && column != null || busy) return false;
        copy = null;
        second = null;
        last = false;
        app.hideKeys();
        first();
        return true;
    }
}
