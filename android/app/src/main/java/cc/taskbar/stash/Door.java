package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.util.Arrays;
import java.util.function.Consumer;

/** The way in: the master password or a finger, and on a new phone where to start from. */
final class Door extends Page {
    /** On the pages before there's anything to open. */
    private Real.Small chest;
    /** Where it's locked. */
    private Stage stage;
    private EditText field, second;
    private TextView wrong;
    private View finger, use, other;
    /** The password is what's asked for now. */
    private boolean typing, keys, enough;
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
        if (column != null) {
            LayoutParams at = (LayoutParams) column.getLayoutParams();
            at.width = Math.min(wide, Look.dp(440));
            if (stage != null) stage.shape(high);
            column.measure(MeasureSpec.makeMeasureSpec(at.width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            if (stage != null) stage.fit(wide, high);
            else fit(high);
        }
        super.onMeasure(width, height);
    }

    /** The words come first: the chest gets smaller where they need the room, and goes where there's too little left for it. Whatever still doesn't fit can be scrolled to. */
    private void fit(int high) {
        LinearLayout.LayoutParams at = (LinearLayout.LayoutParams) chest.getLayoutParams();
        int words = column.getMeasuredHeight() - column.getPaddingTop() - column.getPaddingBottom() - (chest.getVisibility() == GONE ? 0 : at.height + at.bottomMargin);
        int edge = Look.dp(12), left = Math.min(Look.dp(128), high - 2 * edge - words - at.bottomMargin);
        boolean there = high >= Look.dp(280) && left >= Look.dp(64);
        if (there != (chest.getVisibility() == VISIBLE)) chest.setVisibility(there ? VISIBLE : GONE);
        if (there && at.height != left) {
            at.height = left;
            chest.setLayoutParams(at);
        }
        int all = words + (there ? left + at.bottomMargin : 0), middle = Math.max(edge, (high - all) / 2);
        column.setPadding(column.getPaddingLeft(), high < Look.dp(480) ? middle : Math.min(Look.dp(top), middle), column.getPaddingRight(), edge);
    }

    private LinearLayout middle(float top) {
        this.top = top;
        removeAllViews();
        stage = null;
        LinearLayout out = Look.column(app);
        out.setGravity(Gravity.CENTER_HORIZONTAL);
        Look.pad(out, 28, 0, 28, 0);
        ScrollView in = new ScrollView(app);
        in.setVerticalScrollBarEnabled(false);
        in.addView(out, Look.at(-1, 0, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        addView(in, new LayoutParams(-1, -1));
        column = out;
        if (app.seen) Real.ready(app);
        chest = new Real.Small(app);
        Look.margins(Look.add(out, chest, 150, 128), 0, 0, 0, 30);
        return out;
    }

    // ------------------------------------------------------------ a new phone

    private void welcome() {
        LinearLayout all = middle(72);
        Look.margins(Look.add(all, Look.text(app, "Stash", 30, true, Look.TEXT), 0, 0), 0, 0, 0, 34);
        big(all, Sign.PC, Look.BLUE, "Open a copy from my PC", "From Google Drive or a file", this::where);
        big(all, Sign.PLUS, Look.GREEN, "Start fresh", "Or link your PC after this", () -> password("Choose a master password", null));
    }

    private void big(LinearLayout to, String sign, int colour, String name, String more, Runnable action) {
        LinearLayout tile = Look.row(app);
        tile.setBackground(Look.round(Look.CARD, 18));
        tile.setMinimumHeight(Look.dp(84));
        Look.pad(tile, 16, 14, 16, 14);
        ImageView mark = Look.sign(app, sign, 25, 0xFFFFFFFF);
        mark.setBackground(Look.round(colour, 13));
        Look.margins(Look.add(tile, mark, 48, 48), 0, 0, 16, 0);
        LinearLayout words = Look.column(app);
        Look.add(words, Look.whole(Look.text(app, name, 17, true, Look.TEXT), 3), 0, 0);
        Look.margins(Look.add(words, Look.whole(Look.text(app, more, 14, false, Look.QUIET), 3), 0, 0), 0, 5, 0, 0);
        Look.fill(tile, words);
        Look.press(tile, 18, action);
        Look.margins(Look.add(to, tile, -1, 0), 0, 0, 0, 12);
    }

    /** Android's own list of files opens anywhere but where the copies are, so this shows the way first. */
    private void where() {
        removeAllViews();
        column = null;
        stage = null;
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
        LinearLayout all = middle(72);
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
        copy = null;
        last = false;
        LinearLayout all = middle(72);
        TextView words = Look.words(app, why, 17, Look.TEXT);
        words.setGravity(Gravity.CENTER);
        Look.margins(Look.add(all, words, -1, 0), 0, 0, 0, 24);
        big(all, Sign.CLOCK, Look.GREEN, "Open the last copy", "Kept on this phone", this::last);
        big(all, Sign.PC, Look.BLUE, "Open a copy from my PC", "From Google Drive or a file", this::where);
    }

    private void last() {
        last = true;
        LinearLayout all = middle(72);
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
        LinearLayout all = middle(0);
        // Here the chest is a view of its own, and moves the rest.
        removeAllViews();
        ((ViewGroup) all.getParent()).removeView(all);
        addView(all, Look.at(-1, 0, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        all.removeView(chest);
        chest = null;
        stage = new Stage();
        addView(stage, 0, new LayoutParams(-1, -1));
        setClipChildren(false);
        field = box(all, "Master password", true, () -> open(Core::unlock));
        wrong(all);
        enough = Finger.enough(app);
        if (!enough) {
            if (Finger.on(app)) wrong.setText("Your master password is asked for once a week and after a restart.");
            return;
        }
        other = quiet("Use your finger", this::finger);
        Look.margins(Look.add(all, other, 0, 48), 0, 2, 0, 0);
        // The chest itself is what's pressed.
        finger = new View(app);
        finger.setContentDescription("Use your finger");
        finger.setOnClickListener(v -> finger());
        addView(finger, new LayoutParams(0, 0));
        use = quiet("Use password", () -> type(true));
        addView(use, Look.at(0, 48, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }

    private TextView quiet(String words, Runnable action) {
        TextView out = Look.text(app, words, 15.5f, true, 0xFFD5D8DA);
        out.setGravity(Gravity.CENTER);
        Look.pad(out, 20, 0, 20, 0);
        Look.press(out, 14, action);
        return out;
    }

    /** The chest makes room for the field, or takes it back. */
    private void type(boolean to) {
        if (stage == null) return;
        typing = to;
        keys = to;
        requestLayout();
        if (!to) app.hideKeys(); else if (hasWindowFocus()) keys();
    }

    private void keys() {
        if (!keys || field == null || !app.here) return;
        keys = false;
        // It's only there once it was laid out.
        post(() -> { if (typing && isAttachedToWindow()) app.showKeys(field); });
    }

    /** Android's own window is only gone a moment after it said so. */
    @Override public void onWindowFocusChanged(boolean now) {
        super.onWindowFocusChanged(now);
        if (now) keys();
    }

    /**
     * The chest where Stash is locked, with the room it stands in. While a finger is enough its lock is exactly where the phone asks for
     * it. For the password it's smaller, above the field.
     */
    private final class Stage extends View {
        /** Where the lock is in the window and how large the chest is: now, and where it's going. */
        private final float[] now = new float[3], to = new float[3];
        private float dip, shake, squeeze;
        private ValueAnimator moves, press;
        private boolean big, was, placed;

        Stage() {
            super(app);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** What's there at all on a page that high, before it's measured. */
        void shape(int high) {
            big = enough && !typing && high >= Look.dp(440);
            column.setVisibility(big ? INVISIBLE : VISIBLE);
            if (finger == null) return;
            finger.setVisibility(big ? VISIBLE : GONE);
            use.setVisibility(big ? VISIBLE : GONE);
            other.setVisibility(enough ? VISIBLE : GONE);
        }

        /** Works out where everything goes. */
        void fit(int wide, int high) {
            // The bars, and at the foot perhaps the keyboard.
            int up = app.root.getPaddingTop(), left = app.root.getPaddingLeft(), all = wide + left + app.root.getPaddingRight(), tall = high + up + app.root.getPaddingBottom();
            float y, size;
            LayoutParams at = (LayoutParams) column.getLayoutParams();
            float before = at.topMargin + column.getTranslationY();
            if (big) {
                y = Spot.here(app, all, tall) ? Spot.down(app) * tall : up + high * .7f;
                float most = Math.min(all * .919f, Look.dp(400)), under = (up + high - Look.dp(60) - y) / Real.BELOW;
                boolean below = under >= most * .8f;
                // Where the phone wants the finger very low, the words go above the chest, and it may stand on the edge of the screen.
                size = below ? Math.min(most, under) : Math.max(most * .72f, Math.min(most, (tall + Look.dp(4) - y) / Real.BELOW));
                ((LayoutParams) use.getLayoutParams()).topMargin = Math.round(below ? y + Real.BELOW * size + Look.dp(6) - up : Math.max(0, y - Real.ABOVE * size - Look.dp(68) - up));
                LayoutParams press = (LayoutParams) finger.getLayoutParams();
                press.width = press.height = Math.round(Math.max(Look.dp(96), size * .34f));
                press.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                press.topMargin = Math.round(y - up - press.height / 2f);
                column.setAlpha(1);
            } else {
                int words = column.getMeasuredHeight(), gap = Look.dp(26);
                size = Math.min(Look.dp(250), (high - words - gap - Look.dp(24)) / (Real.ABOVE + Real.BELOW));
                if (size < Look.dp(72)) size = 0;
                float chest = size == 0 ? 0 : size * (Real.ABOVE + Real.BELOW) + gap, top = Math.max(Look.dp(8), (high - chest - words) * .42f);
                y = up + top + size * Real.ABOVE;
                at.topMargin = Math.round(top + chest);
            }
            go(left + wide / 2f, y, size, big ? 0 : before - at.topMargin);
        }

        private void go(float x, float y, float size, float slide) {
            if (to[0] == x && to[1] == y && to[2] == size && was == big) return;
            boolean came = was && !big;
            was = big;
            to[0] = x;
            to[1] = y;
            to[2] = size;
            if (moves != null) moves.cancel();
            column.setTranslationY(0);
            column.setAlpha(1);
            if (!placed || !Look.moves(app)) {
                System.arraycopy(to, 0, now, 0, 3);
                dip = big ? 1 : 0;
                invalidate();
                return;
            }
            float[] from = now.clone();
            float dipped = dip, slid = came ? Look.dp(24) : slide;
            moves = ValueAnimator.ofFloat(0, 1).setDuration(Look.SMOOTH);
            moves.setInterpolator(Look.EASE);
            moves.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                for (int i = 0; i < 3; i++) now[i] = from[i] + (to[i] - from[i]) * t;
                dip = dipped + ((big ? 1 : 0) - dipped) * t;
                column.setTranslationY(slid * (1 - t));
                if (came) column.setAlpha(t);
                invalidate();
            });
            moves.start();
        }

        /** Where it is in the window, how much of the dip there is and how far it's pressed in, for when it opens. Nowhere, if there was no room for it. */
        float[] at() { return now[2] < Look.dp(40) ? null : new float[] {now[0], now[1], now[2], dip, squeeze}; }

        void squeeze(boolean on) {
            // The one before may still be on its way.
            if (press != null) press.cancel();
            press = ValueAnimator.ofFloat(squeeze, on ? .05f : 0).setDuration(on ? Look.SMOOTH : Look.QUICK);
            press.addUpdateListener(a -> {
                squeeze = (float) a.getAnimatedValue();
                invalidate();
            });
            press.start();
        }

        void shake(float by) {
            shake = by;
            invalidate();
        }

        private final int[] mine = new int[2];

        @Override protected void onDraw(Canvas canvas) {
            placed = true;
            getLocationInWindow(mine);
            canvas.translate(-mine[0], -mine[1]);
            float wide = getWidth() + app.root.getPaddingLeft() + app.root.getPaddingRight(), high = getHeight() + app.root.getPaddingTop() + app.root.getPaddingBottom();
            if (now[2] < Look.dp(40)) {
                canvas.drawColor(Look.BACK);
                return;
            }
            Real.room(canvas, wide, high, now[0], now[1], now[2], 0);
            canvas.translate(shake, 0);
            canvas.scale(1 - squeeze, 1 - squeeze, now[0], now[1]);
            Real.chest(app, canvas, 0, now[0], now[1], now[2], 1);
            Real.dip(canvas, now[0], now[1], now[2], dip);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        finger();
    }

    /** They're let go of whenever nobody can see them. */
    @Override void wake() { if (column != null) Real.ready(app); }

    void finger() {
        if (busy || !app.here || app.isFinishing() || !isAttachedToWindow() || finger == null) return;
        enough = Finger.enough(app);
        // It may be the one of last time, left at the password.
        if (typing && field.length() == 0) type(false);
        requestLayout();
        if (!enough) return;
        busy = true;
        Finger.unlock(app, (open, why) -> {
            busy = false;
            // The same as after a password: someone may have left meanwhile.
            if (open && app.gone()) {
                app.lock();
                return;
            }
            if (open) {
                opened();
                return;
            }
            enough = Finger.enough(app);
            // Android doesn't tell a "Use password" from any other way of saying no, and it's what's left after all of them.
            type(true);
            if (why != null) miss(why);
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
            float by = (float) Math.sin(t * Math.PI * 5) * (1 - t) * Look.dp(9);
            if (stage != null) stage.shake(by); else chest.setTranslationX(by);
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
        squeeze(true);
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
                squeeze(false);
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

    private void squeeze(boolean on) {
        if (stage != null) stage.squeeze(on);
        else chest.animate().scaleX(on ? .94f : 1).scaleY(on ? .94f : 1).setDuration(on ? Look.SMOOTH : Look.QUICK);
    }

    private void opened() {
        app.hideKeys();
        float[] at = stage != null ? stage.at() : chest.getVisibility() == VISIBLE && chest.isLaidOut() ? chest.at() : null;
        if (at != null && stage == null) {
            int[] in = new int[2];
            chest.getLocationInWindow(in);
            float now = chest.getScaleX();
            at = new float[] {in[0] + at[0] * now, in[1] + at[1] * now, at[2], 0, 1 - now};
        }
        app.entered(at);
        if (from > 0 && Core.open()) app.say("This is the copy from " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(new java.util.Date(from * 1000)) + ".");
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
