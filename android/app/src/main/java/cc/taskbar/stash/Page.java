package cc.taskbar.stash;

import android.content.res.Configuration;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** One screen of the app. */
abstract class Page extends FrameLayout {
    final MainActivity app;
    private ScrollView scroller;
    /** What it was measured with. */
    private float dots = Look.density, letters;

    Page(MainActivity app) {
        super(app);
        this.app = app;
        letters = getResources().getConfiguration().fontScale;
        setBackgroundColor(Look.BACK);
        setClickable(true);
    }

    /** The letters, or everything on the screen, got another size in Android's settings. */
    @Override protected void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        float dots = getResources().getDisplayMetrics().density;
        if (dots == this.dots && now.fontScale == letters) return;
        this.dots = dots;
        letters = now.fontScale;
        Look.ready(app);
        if (!(this instanceof Door)) {
            app.main.post(() -> { if (app.pages.contains(this) && Core.open()) resized(); });
            return;
        }
        // At once, as it asks for a finger as soon as Stash is in front. What someone is typing on the door right now stays as it is.
        Runnable anew = () -> { if (!app.here && !Core.open() && app.pages.contains(this) && MainActivity.idle()) app.door(); };
        // With anything else on the screen Android isn't done telling, and may not find it gone.
        if (app.root.getChildCount() == 1) anew.run(); else app.main.post(anew);
    }

    /** Measures everything anew. Where something may be typed it stays as it was until that page is left. */
    void resized() { again(); }

    /** Another one of the same page takes its place. */
    void replace(Page by) {
        int at = app.pages.indexOf(this);
        by.setVisibility(getVisibility());
        app.pages.set(at, by);
        app.root.addView(by, app.root.indexOfChild(this), new LayoutParams(-1, -1));
        app.root.removeView(this);
    }

    /** Something may have changed, here or on the PC. */
    void again() {}

    /** Stash is on the screen again, so what was resting while it was away can go on. */
    void wake() {}

    /** For what comes back later, from Android or from off to the side: only if this page is still there, and Stash still open. */
    void later(Runnable what) { app.main.post(() -> now(what)); }

    void now(Runnable what) { if (app.pages.contains(this)) app.open(what); }

    /** One that's on its way out takes no more presses, or the last one would count twice. */
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent touch) { return !isEnabled() || super.dispatchTouchEvent(touch); }

    /** Back was pressed. True if the page did something with it itself. */
    boolean back() { return false; }

    /** The bar at the top: an arrow back, a title and whatever goes on the right. */
    LinearLayout head(LinearLayout to, String title, View... right) {
        LinearLayout bar = Look.row(app);
        Look.pad(bar, 6, 4, 8, 4);
        Look.add(bar, Look.button(app, Sign.BACK, 26, 0xFFD5D8DA, "Back", app::onBackPressed), 48, 48);
        TextView name = Look.text(app, title, 18, true, Look.TEXT);
        name.setGravity(Gravity.CENTER);
        Look.pad(name, 10, 0, 10, 0);
        Look.fill(bar, name);
        if (right.length == 0) Look.add(bar, new View(app), 48, 48);
        float room = Look.across(app) - 14 - 48 - 20 - (right.length == 0 ? 48 : 0);
        for (View one : right) {
            Look.margins(Look.add(bar, one, one instanceof ImageView ? 48 : 0, one instanceof ImageView ? 48 : 40), 0, 0, one instanceof ImageView ? 0 : 6, 0);
            room -= one instanceof TextView words ? Look.wide(words) + (words.getPaddingLeft() + words.getPaddingRight()) / Look.density + 6 : 48;
        }
        // Smaller letters rather than half a title.
        float wide = Look.wide(name);
        if (Look.tight(app) && wide > room) name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, name.getTextSize() * Math.max(.4f, (room - 1) / wide));
        Look.reach(bar);
        // In the middle of the page, however wide the things beside it are.
        name.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float spare = Math.max(0, (r - l - name.getPaint().measureText(name.getText().toString())) / 2 - Look.dp(10)), off = bar.getWidth() / 2f - (l + r) / 2f;
            name.setTranslationX(Math.max(-spare, Math.min(spare, off)));
        });
        Look.add(to, bar, -1, 56);
        return bar;
    }

    /** A column that scrolls, and what's in it. */
    LinearLayout scroll(LinearLayout to) {
        ScrollView scroll = new ScrollView(app);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout inside = Look.column(app);
        Look.pad(inside, 14, 8, 14, 24);
        scroll.addView(inside);
        Look.fill(to, scroll);
        // Drawn again, it stays where it was.
        int before = scroller == null ? 0 : scroller.getScrollY();
        scroller = scroll;
        if (before > 0) scroll.addOnLayoutChangeListener(new OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                view.removeOnLayoutChangeListener(this);
                view.scrollTo(0, before);
            }
        });
        return inside;
    }

    /** The way to the copies that Kit makes on the PC. */
    void way(LinearLayout to, String title) {
        LinearLayout card = Look.card(app);
        Look.pad(card, 16, 18, 16, 18);
        TextView name = Look.words(app, title, 15.5f, Look.TEXT);
        name.setTypeface(Look.bold);
        Look.margins(Look.add(card, name, -1, 0), 0, 0, 0, 14);
        Look.add(card, new Way(app, "Kit Backup", "Kit Backup"), -1, 0);
        Look.margins(Look.add(card, Look.words(app, "In there: your PC, Stash, the newest day, vault.dat", 14, Look.QUIET), -1, 0), 0, 12, 0, 0);
        Look.margins(Look.add(to, card, -1, 0), 0, 0, 0, 12);
    }

    LinearLayout whole() {
        LinearLayout out = Look.column(app);
        addView(out, new LayoutParams(-1, -1));
        return out;
    }

    /** A line in the settings: a drawing, what it is, and something on the right. */
    LinearLayout option(LinearLayout card, String sign, String name, String more, View right, Runnable action) { return option(card, sign, Look.TEXT, name, more, right, action); }

    LinearLayout option(LinearLayout card, String sign, int colour, String name, String more, View right, Runnable action) {
        if (card.getChildCount() > 0) Look.rule(card, 62);
        LinearLayout line = Look.row(app);
        Look.pad(line, 16, 0, 16, 0);
        Look.margins(Look.add(line, Look.tile(app, sign, 19, 9, colour), 32, 32), 0, 0, 14, 0);
        Look.fill(line, Look.whole(Look.text(app, name, 16, true, Look.TEXT), 3));
        if (right != null) Look.margins(Look.add(line, right, 0, 0), 12, 0, 0, 0);
        if (more != null) value(line, more);
        if (action != null) Look.press(line, 16, action);
        high(card, line, 60);
        return line;
    }

    /** What it's set to, before what's on the right. Where that and the name don't fit beside each other it goes under the name. */
    void value(LinearLayout line, String what) { value(line, what, Look.QUIET); }

    void value(LinearLayout line, String what, int colour) {
        TextView name = (TextView) line.getChildAt(1), value = Look.whole(Look.text(app, what, 14.5f, false, colour), 3);
        View right = line.getChildAt(2);
        if (right != null) right.measure(0, 0);
        float room = Look.across(app) - 28 - 32 - 46 - (right == null ? 0 : 12 + right.getMeasuredWidth() / Look.density);
        if (!Look.tight(app) || Look.wide(name) + 10 + Look.wide(value) <= room - 1) {
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-2, -2);
            at.leftMargin = Look.dp(10);
            line.addView(value, 2, at);
            return;
        }
        LinearLayout words = Look.column(app);
        line.removeView(name);
        Look.add(words, name, -1, 0);
        Look.margins(Look.add(words, value, -1, 0), 0, 4, 0, 0);
        line.addView(words, 1, new LinearLayout.LayoutParams(0, -2, 1));
    }

    /** A line that's as high as that, or higher if what's in it goes on to another line. */
    static void high(LinearLayout card, LinearLayout line, float high) {
        boolean grows = Look.tight(card.getContext());
        if (grows) {
            // The low ones have no more room than that around what's on their right.
            int edge = Look.dp(high < 60 ? 5 : 10);
            line.setMinimumHeight(Look.dp(high));
            line.setPadding(line.getPaddingLeft(), edge, line.getPaddingRight(), edge);
        }
        Look.add(card, line, -1, grows ? 0 : high);
    }

    View go() {
        ImageView out = Look.sign(app, "M9.4 5.6 L15.6 12 L9.4 18.4", 18, Look.FAINT);
        out.setLayoutParams(new LinearLayout.LayoutParams(Look.dp(18), Look.dp(18)));
        return out;
    }

    interface Turned { void turned(boolean on); }

    void toggle(LinearLayout card, String sign, String name, boolean on, Turned then) { toggle(card, sign, Look.TEXT, name, on, then); }

    void toggle(LinearLayout card, String sign, int colour, String name, boolean on, Turned then) {
        Look.Toggle toggle = new Look.Toggle(app, on);
        LinearLayout line = option(card, sign, colour, name, null, toggle, null);
        Look.press(line, 16, () -> {
            toggle.turn(!toggle.on());
            // Said right after the press, so it has to be true by then.
            line.setContentDescription(name + (toggle.on() ? ", on" : ", off"));
            then.turned(toggle.on());
        });
        line.setContentDescription(name + (on ? ", on" : ", off"));
    }

    /** The large card at the top, with the button that locks. What else belongs in it can be added under that. */
    LinearLayout hero(LinearLayout to, View mark, String name, String more, String lock) {
        LinearLayout all = Look.column(app), out = Look.row(app), words = Look.column(app);
        all.setBackground(Look.round(Look.CARD, 18));
        Look.pad(out, 16, 0, 16, 0);
        Look.margins(Look.add(out, mark, 50, 50), 0, 0, 16, 0);
        TextView first = Look.whole(Look.text(app, name, 18, true, Look.TEXT), 2), second = Look.whole(Look.text(app, more, 14, false, Look.QUIET), 3);
        // One thing on each line, where there are two to tell.
        int lines = more.split("\n").length;
        if (lines > 1) {
            second.setSingleLine(false);
            second.setMaxLines(lines + 1);
            second.setText(more);
            second.setLineSpacing(Look.dp(2.5f), 1);
        }
        Look.add(words, first, 0, 0);
        Look.margins(Look.add(words, second, 0, 0), 0, 5, 0, 0);
        Look.fill(out, words);
        TextView now = Look.button(app, lock, true, app::lock);
        now.setTextSize(15);
        Look.pad(now, 18, 0, 18, 0);
        // With large letters the button has a line of its own, like the one for a new version.
        float room = Look.across(app) - 28 - 32 - 66 - 36 - Look.wide(now);
        boolean beside = !Look.tight(app) || Look.wide(first) < room && Look.wide(second) < room * (lines > 1 ? 1 : 1.8f);
        if (beside) Look.add(out, now, 0, 42);
        high(all, out, 86 + (lines - 1) * 12);
        if (!beside) Look.margins(Look.add(all, now, -1, Math.max(42, Look.sp(15) / Look.density * 1.9f)), 16, 0, 16, 16);
        Look.reach(beside ? out : all);
        Look.margins(Look.add(to, all, -1, 0), 0, 0, 0, 12);
        return all;
    }

    /** Goes round what there is to choose from with every press. */
    void choice(LinearLayout card, String sign, String name, String kept, int usual, int[] values, String[] names) {
        int now = Look.settings(app).getInt(kept, usual), at = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == now) at = i;
        int next = (at + 1) % values.length;
        ImageView both = Look.sign(app, "M8 9.6 L12 5.4 L16 9.6 M8 14.4 L12 18.6 L16 14.4", 17, Look.QUIET);
        LinearLayout line = option(card, sign, name, names[at], both, () -> {
            Look.settings(app).edit().putInt(kept, values[next]).apply();
            again();
        });
        line.setContentDescription(name + ", " + names[at]);
    }

    /** What the card under it is about. */
    void caption(LinearLayout to, String what) { Look.margins(Look.add(to, Look.text(app, what, 13.5f, true, Look.QUIET), 0, 0), 6, 6, 0, 9); }

    /** Once a switch has moved. */
    void soon(Runnable what) { app.main.postDelayed(() -> { if (isAttachedToWindow() && Core.open()) what.run(); }, Look.QUICK); }

    LinearLayout card(LinearLayout to) {
        LinearLayout out = Look.card(app);
        Look.margins(Look.add(to, out, -1, 0), 0, 0, 0, 12);
        return out;
    }

    static void swap(View old, View now) {
        ViewGroup in = (ViewGroup) old.getParent();
        int at = in.indexOfChild(old);
        in.removeViewAt(at);
        in.addView(now, at, old.getLayoutParams());
    }
}
