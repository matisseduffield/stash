package cc.taskbar.stash;

import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;

/** The passwords a login had before, the newest first. */
final class EarlierPage extends Page {
    private final String key;

    EarlierPage(MainActivity app, String key) {
        super(app);
        this.key = key;
        again();
    }

    @Override void again() {
        JSONArray all;
        try {
            all = Core.ask("earlier", "key", key);
        } catch (IllegalStateException gone) {
            app.main.post(() -> app.close(this));
            return;
        }
        removeAllViews();
        for (Secret one : secrets) one.show(false);
        secrets.clear();
        LinearLayout whole = whole();
        head(whole, "Earlier passwords");
        LinearLayout card = card(scroll(whole));
        for (int i = 0; i < all.length(); i++) {
            int at = i;
            if (i > 0) Look.rule(card, 18);
            LinearLayout line = Look.row(app);
            line.setMinimumHeight(Look.dp(74));
            Look.pad(line, 18, 12, 12, 12);
            LinearLayout words = Look.column(app);
            String until = "until " + Look.since(all.optLong(i));
            Look.add(words, Look.whole(Look.text(app, "U" + until.substring(1), 13.5f, false, Look.QUIET), 2), 0, 0);
            TextView shown = Look.text(app, DOTS, 17, true, Look.TEXT);
            Look.margins(Look.add(words, shown, -1, 0), 0, 6, 0, 0);
            Look.fill(line, words);
            Secret secret = new Secret(at, until, line, shown);
            secrets.add(secret);
            Look.add(line, secret.eye, 46, 46);
            ImageView copy = Look.sign(app, Sign.COPY, 21, 0xFFFFFFFF);
            copy.setBackground(Look.round(0xFF2D3134, 13));
            Look.margins(Look.add(line, copy, 46, 46), 6, 0, 0, 0);
            Look.does(line, "Copy", null);
            Look.press(line, 16, () -> app.tried(() -> {
                Clip.copy(app, Core.earlierOf(key, at));
                app.say("Password copied");
            }));
            Look.add(card, line, -1, 0);
        }
    }

    private static final String DOTS = "••••••••••";
    private final List<Secret> secrets = new ArrayList<>();

    /** One of them, covered until someone wants to see it, and again half a minute later. */
    private final class Secret {
        private final int at;
        private final String until;
        private final LinearLayout line;
        private final TextView words;
        private final ImageView eye;
        private boolean seen;
        private final Runnable cover = () -> show(false);

        Secret(int at, String until, LinearLayout line, TextView words) {
            this.at = at;
            this.until = until;
            this.line = line;
            this.words = words;
            eye = Look.button(app, Sign.EYE, 22, Look.QUIET, "", () -> app.tried(() -> show(!seen)));
            said();
        }

        void show(boolean on) {
            removeCallbacks(cover);
            if (on == seen) return;
            words.setText(on ? Core.earlierOf(key, at) : DOTS);
            seen = on;
            words.setSingleLine(!on);
            eye.setImageDrawable(new Sign(on ? Sign.SHUT : Sign.EYE, 22, Look.QUIET));
            said();
            if (on) postDelayed(cover, 30_000);
        }

        private void said() {
            eye.setContentDescription(seen ? "Hide password" : "Show password");
            line.setContentDescription("Password " + until + ", " + (seen ? words.getText() : "hidden"));
        }
    }

    /** Another page is on top, or Stash was left. */
    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible) for (Secret one : secrets) one.show(false);
    }

    @Override protected void onDetachedFromWindow() {
        for (Secret one : secrets) one.show(false);
        super.onDetachedFromWindow();
    }
}

/** What new passwords are made of. */
final class MakerPage extends Page {
    private final TextView shown, length;

    static int length(android.content.Context context) { return Look.settings(context).getInt("length", 20); }
    static boolean symbols(android.content.Context context) { return Look.settings(context).getBoolean("symbols", true); }
    static String make(android.content.Context context) { return Core.ask("make", "length", length(context), "symbols", symbols(context)); }

    MakerPage(MainActivity app) {
        super(app);
        LinearLayout all = whole();
        head(all, "New passwords");
        LinearLayout in = scroll(all);
        LinearLayout hero = Look.column(app);
        hero.setGravity(Gravity.CENTER);
        hero.setBackground(Look.slope(0xFF5E4FC0, 0xFF29264A, 20));
        Look.pad(hero, 20, 16, 20, 16);
        shown = Look.words(app, "", 20, Look.TEXT);
        shown.setTypeface(Look.bold);
        shown.setGravity(Gravity.CENTER);
        Look.add(hero, shown, -1, 0);
        Look.margins(Look.add(hero, Look.sign(app, Sign.AGAIN, 20, 0xFFCFC8FF), 22, 22), 0, 14, 0, 0);
        Look.press(hero, 20, this::again);
        hero.setContentDescription("Make another one");
        // With large letters a long one needs more room.
        if (Look.tight(app)) hero.setMinimumHeight(Look.dp(132));
        Look.margins(Look.add(in, hero, -1, Look.tight(app) ? 0 : 132), 0, 0, 0, 12);

        LinearLayout card = card(in);
        LinearLayout line = Look.column(app);
        Look.pad(line, 18, 16, 18, 10);
        LinearLayout top = Look.row(app);
        Look.fill(top, Look.text(app, "Length", 16, true, Look.TEXT));
        length = Look.text(app, "", 16, true, Look.TEXT);
        Look.add(top, length, 0, 0);
        Look.margins(Look.add(line, top, -1, 0), 0, 0, 0, 8);
        SeekBar slide = new SeekBar(app);
        slide.setMin(8);
        slide.setMax(64);
        slide.setProgress(length(app));
        slide.setProgressTintList(ColorStateList.valueOf(Look.BLUE));
        slide.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF6B7075));
        slide.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        slide.setSplitTrack(false);
        slide.setContentDescription("Length");
        slide.setStateDescription("" + length(app));
        slide.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int now, boolean byHand) {
                if (byHand) keep(app, edit -> edit.putInt("length", now));
                bar.setStateDescription("" + now);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        Look.add(line, slide, -1, 44);
        Look.add(card, line, -1, 0);
        toggle(card, Sign.PLUS, "Symbols", symbols(app), on -> keep(app, edit -> edit.putBoolean("symbols", on)));
        again();
    }

    private void keep(MainActivity app, java.util.function.Consumer<SharedPreferences.Editor> what) {
        SharedPreferences.Editor edit = Look.settings(app).edit();
        what.accept(edit);
        edit.apply();
        again();
    }

    @Override void resized() { replace(new MakerPage(app)); }

    @Override void again() {
        length.setText("" + length(app));
        app.tried(() -> shown.setText(make(app)));
    }
}
