package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/** One login: its code, its name and its password, each to copy with one press. */
final class EntryPage extends Page {
    private final String key;
    private JSONObject entry;
    private View hero;
    private TextView secret;
    private ImageView eye;
    private boolean seen;
    private float copied;
    private long turn = -1;
    private final Runnable tick = this::tick;
    private final Runnable cover = () -> { if (seen) see(); };

    EntryPage(MainActivity app, String key) {
        super(app);
        this.key = key;
        again();
    }

    @Override void again() {
        try {
            entry = Core.ask("entry", "key", key);
        } catch (IllegalStateException gone) {
            // Removed meanwhile, here or on the PC.
            app.main.post(() -> app.close(this));
            return;
        }
        removeAllViews();
        seen = false;
        LinearLayout all = whole();
        head(all, "", Look.button(app, Sign.PENCIL, 23, 0xFFB4B8BC, "Change", () -> app.go(new EditPage(app, entry, ""))));
        LinearLayout in = scroll(all);

        in.addView(new Hero(), new LinearLayout.LayoutParams(-1, Look.dp(entry.has("code") ? 236 : 152)));
        ((LinearLayout.LayoutParams) in.getChildAt(0).getLayoutParams()).bottomMargin = Look.dp(12);

        String user = entry.optString("username");
        boolean login = entry.optBoolean("login");
        if (login || !user.isEmpty()) {
            LinearLayout card = card(in);
            if (!user.isEmpty()) field(card, "Username", user, false, () -> { Clip.copy(app, user); app.say("Username copied"); });
            if (login) {
                eye = Look.button(app, Sign.EYE, 23, Look.QUIET, "Show password", this::see);
                secret = field(card, "Password", DOTS, true, this::copyPassword, eye);
            }
        }
        if (login) {
            LinearLayout card = Look.card(app);
            if (!entry.isNull("page")) plain(card, "Website", entry.optString("site"), Sign.OUT, () -> app.visit(new Intent(Intent.ACTION_VIEW, Uri.parse(entry.optString("page")))));
            String notes = entry.optString("notes");
            if (!notes.trim().isEmpty()) {
                if (card.getChildCount() > 0) Look.rule(card, 18);
                LinearLayout more = Look.column(app);
                Look.pad(more, 18, 15, 18, 16);
                Look.margins(Look.add(more, Look.text(app, "Notes", 13.5f, false, Look.QUIET), 0, 0), 0, 0, 0, 8);
                Look.add(more, Look.words(app, notes, 15.5f, Look.TEXT), -1, 0);
                Look.add(card, more, -1, 0);
            }
            if (card.getChildCount() > 0) Look.margins(Look.add(in, card, -1, 0), 0, 0, 0, 12);
            strength(in);
        }
        LinearLayout more = card(in);
        int before = entry.optInt("earlier");
        if (before > 0) option(more, Sign.CLOCK, "Earlier passwords", "" + before, go(), () -> app.go(new EarlierPage(app, key)));
        JSONArray groups = entry.optJSONArray("groups");
        int many = groups == null ? 0 : groups.length();
        option(more, Sign.GROUPS, "Groups", many == 0 ? "None" : many == 1 ? groups.optJSONObject(0).optString("name") : "" + many, go(), () -> app.go(new GroupsPage(app, key)));
        option(more, Sign.PICTURE, "Logo", null, go(), () -> app.go(new LogosPage(app, key)));
        turn = -1;
        removeCallbacks(tick);
        if (entry.has("code")) tick();
    }

    private static final String DOTS = "••••••••••";

    /** What it's called above what it is, and a large button to copy it. The whole line does the same. */
    private TextView field(LinearLayout card, String name, String what, boolean main, Runnable action, View... right) {
        if (card.getChildCount() > 0) Look.rule(card, 18);
        LinearLayout line = Look.row(app);
        line.setMinimumHeight(Look.dp(74));
        Look.pad(line, 18, 12, 12, 12);
        LinearLayout words = Look.column(app);
        Look.add(words, Look.text(app, name, 13.5f, false, Look.QUIET), 0, 0);
        TextView value = Look.text(app, what, 17, true, Look.TEXT);
        value.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        Look.margins(Look.add(words, value, -1, 0), 0, 6, 0, 0);
        Look.fill(line, words);
        for (View one : right) Look.add(line, one, 46, 46);
        ImageView copy = Look.sign(app, Sign.COPY, 21, 0xFFFFFFFF);
        copy.setBackground(Look.round(main ? Look.BLUE : 0xFF2D3134, 13));
        Look.margins(Look.add(line, copy, 46, 46), 6, 0, 0, 0);
        Look.press(line, 16, action);
        line.setContentDescription("Copy " + name.toLowerCase(java.util.Locale.ROOT));
        Look.add(card, line, -1, 0);
        return value;
    }

    private void plain(LinearLayout card, String name, String what, String sign, Runnable action) {
        LinearLayout line = Look.row(app);
        Look.pad(line, 18, 0, 12, 0);
        Look.margins(Look.add(line, Look.text(app, name, 15, false, Look.QUIET), 78, 0), 0, 0, 14, 0);
        Look.fill(line, Look.text(app, what, 15.5f, true, Look.TEXT));
        Look.add(line, Look.sign(app, sign, 21, Look.QUIET), 46, 46);
        Look.press(line, 16, action);
        line.setContentDescription("Open " + what);
        Look.add(card, line, -1, 58);
    }

    /** The large card: whose it is, on that one's own colour, and the code. Pressing it copies the code. */
    private final class Hero extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint letters = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Integer icon = entry.isNull("icon") ? null : entry.optInt("icon");
        private final String name = entry.optString("name");
        private final Drawable logo = Look.logo(icon, name, 60);

        Hero() {
            super(EntryPage.this.app);
            int tint = Look.tint(icon, name);
            setBackground(Look.slope(Look.mix(tint, 0xFF2A2D30, .35f), 0xFF25282B, 22));
            hero = this;
            if (!entry.has("code")) return;
            Look.press(this, 22, EntryPage.this::copyCode);
            setContentDescription("Copy code");
        }

        @Override protected void onDraw(Canvas canvas) {
            float middle = getWidth() / 2f;
            int size = Look.dp(60), top = Look.dp(26);
            logo.setBounds((int) middle - size / 2, top, (int) middle + size / 2, top + size);
            logo.draw(canvas);
            letters.setTextAlign(Paint.Align.CENTER);
            letters.setTypeface(Look.bold);
            letters.setTextSize(Look.sp(23));
            letters.setColor(Look.TEXT);
            canvas.drawText(TextUtils.ellipsize(name, letters, getWidth() - Look.dp(40), TextUtils.TruncateAt.END).toString(), middle, Look.dp(119), letters);
            if (!entry.has("code")) return;
            String code = Look.spaced(entry.optString("code"));
            float room = Look.dp(52);
            letters.setTextSize(Look.sp(44));
            letters.setLetterSpacing(.02f);
            float wide = letters.measureText(code), most = getWidth() - Look.dp(40) - room;
            if (wide > most) {
                letters.setTextSize(letters.getTextSize() * most / wide);
                wide = most;
            }
            letters.setTextAlign(Paint.Align.LEFT);
            letters.setColor(Look.mix(Look.TEXT, 0xFF7FE0A2, copied));
            float left = middle - (wide + room) / 2, y = Look.dp(194);
            canvas.drawText(code, left, y, letters);
            letters.setLetterSpacing(0);
            Look.ring(canvas, paint, letters, left + wide + Look.dp(35), y - Look.dp(16), Look.dp(17), entry.optLong("period"), copied);
        }
    }

    /** How good the password is, as a bar, and what's wrong with it if something is. */
    private void strength(LinearLayout in) {
        int strong = entry.optInt("strength");
        if (strong == 0) return;
        LinearLayout card = card(in);
        LinearLayout line = Look.row(app);
        Look.pad(line, 18, 0, 18, 0);
        int again = entry.optInt("again");
        int colour = again > 0 || strong == 1 ? Look.RED : strong == 2 ? Look.AMBER : Look.GREEN;
        String[] words = {"", "Weak", "Fair", "Good", "Strong"};
        Look.fill(line, Look.text(app, again > 0 ? "Used on " + (again + 1) + " sites" : words[strong], 15, true, colour));
        for (int i = 1; i <= 4; i++) {
            View bar = new View(app);
            bar.setBackground(Look.round(i <= strong ? colour : 0xFF3A3E41, 2));
            Look.margins(Look.add(line, bar, 22, 4), 5, 0, 0, 0);
        }
        Look.add(card, line, -1, 48);
        long changed = entry.optLong("changed");
        if (changed > 0) {
            TextView when = Look.text(app, "Changed " + Look.ago(changed).toLowerCase(java.util.Locale.getDefault()), 13.5f, false, Look.FAINT);
            when.setGravity(Gravity.CENTER);
            Look.margins(Look.add(in, when, -1, 0), 0, 4, 0, 16);
        }
    }

    private void see() {
        removeCallbacks(cover);
        seen = !seen;
        if (!app.tried(() -> secret.setText(seen ? Core.passwordOf(key) : DOTS))) return;
        secret.setSingleLine(!seen);
        eye.setImageDrawable(new Sign(seen ? Sign.SHUT : Sign.EYE, 22, Look.QUIET));
        eye.setContentDescription(seen ? "Hide password" : "Show password");
        secret.requestLayout();
        // It covers itself again.
        if (seen) postDelayed(cover, 30_000);
    }

    private void copyPassword() {
        app.tried(() -> {
            Clip.copy(app, Core.passwordOf(key));
            Core.ask("used", "key", key);
            app.say("Password copied");
        });
    }

    private void copyCode() {
        app.tried(() -> {
            Clip.copy(app, entry.optString("code"));
            if (entry.optLong("period") == 0) Core.ask("next", "key", key);
            Core.ask("used", "key", key);
            // The one that was copied is used up, so the next press gives the one after it.
            if (entry.optLong("period") == 0) entry = Core.ask("entry", "key", key);
            ValueAnimator shown = ValueAnimator.ofFloat(0, 1, 1, 1, 1, 0).setDuration(1500);
            shown.addUpdateListener(a -> {
                copied = (float) a.getAnimatedValue();
                hero.invalidate();
            });
            shown.start();
        });
    }

    private void tick() {
        // Nothing has to run while nobody can see it.
        if (!app.seen) return;
        if (Core.slow) {
            if (isAttachedToWindow()) postDelayed(tick, 100);
            return;
        }
        if (!Core.open()) return;
        long period = entry.optLong("period"), now = Core.now() / 1000;
        if (period > 0 && now / period != turn) {
            turn = now / period;
            app.tried(() -> {
                JSONObject fresh = Core.ask("entry", "key", key);
                entry = fresh;
            });
        }
        hero.invalidate();
        if (isAttachedToWindow()) postDelayed(tick, 100);
    }

    @Override void wake() {
        removeCallbacks(tick);
        if (entry != null && entry.has("code")) post(tick);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        wake();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        removeCallbacks(cover);
        super.onDetachedFromWindow();
    }
}
