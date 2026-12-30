package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Passwords that would be better changed. All of it is worked out on the phone. */
final class CheckPage extends Page {
    /** What was found last, and after how many changes that was. Only the main thread comes near these. */
    private static JSONObject known;
    private static int when;
    /** What's looking right now, and who waits for it. */
    private static Object looking;
    private static final Map<Page, Runnable> waiting = new LinkedHashMap<>();
    private static final Handler main = new Handler(Looper.getMainLooper());

    CheckPage(MainActivity app) {
        super(app);
        again();
    }

    /** What there is to look at, if nothing changed since that was worked out. */
    static JSONObject known() { return when == Core.changes ? known : null; }

    static boolean looking() { return looking != null; }

    /** It's at it right now, so whoever asks for anything else has to wait. Not while it waits itself, as for a picture from Google Drive. */
    static volatile boolean busy;

    /** Works it out off to the side, as with many passwords that takes a while. `then` runs once it's known, if that page is still there and Stash still open. */
    static void look(Page page, Runnable then) {
        waiting.put(page, then);
        if (looking == null) look();
    }

    private static void look() {
        Object mine = looking = new Object();
        // Not before the page is there, as it asks for things too and would have to wait.
        main.post(() -> {
            int was = Core.changes;
            Core.aside.execute(() -> {
                JSONObject[] found = {null};
                busy = true;
                try {
                    found[0] = Core.ask("checkup");
                } catch (IllegalStateException locked) {
                    // Then nobody gets to see it either.
                } finally {
                    busy = false;
                }
                main.post(() -> found(mine, was, found[0]));
            });
        });
    }

    private static void found(Object mine, int was, JSONObject found) {
        // Locked meanwhile, or everything is being drawn anew.
        if (mine != looking) return;
        looking = null;
        if (Core.open() && was != Core.changes) {
            look();
            return;
        }
        Map<Page, Runnable> all = new LinkedHashMap<>(waiting);
        waiting.clear();
        if (found == null || !Core.open()) return;
        known = found;
        when = was;
        all.forEach(Page::now);
    }

    /** Names are in it, so it goes when Stash locks. */
    static void forget() {
        known = null;
        looking = null;
        waiting.clear();
    }

    /** How many there are to look at. */
    static int many(JSONObject found) { return many(found.optJSONArray("reused")) + found.optJSONArray("short").length() + found.optJSONArray("easy").length(); }

    private static int many(JSONArray sets) {
        int out = 0;
        for (int i = 0; i < sets.length(); i++) out += sets.optJSONArray(i).length();
        return out;
    }

    /** Three in a row: how many of each there are, or a tick. */
    static LinearLayout tiles(MainActivity app, JSONObject found, Runnable action) {
        // While it's still being worked out they're there already, only empty.
        int[] many = found == null ? new int[3] : new int[] {many(found.optJSONArray("reused")), found.optJSONArray("short").length(), found.optJSONArray("easy").length()};
        boolean grows = Look.tight(app);
        String[] names = {"Reused", "Short", "Easy to guess"}, none = {"None reused", "None short", "None easy"};
        LinearLayout tiles = Look.row(app);
        for (int i = 0; i < 3; i++) {
            LinearLayout tile = Look.column(app);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(Look.round(Look.CARD, 16));
            if (many[i] == 0) Look.add(tile, Look.sign(app, found == null ? "" : Sign.CHECK, 26, Look.GREEN), 28, 28);
            else Look.add(tile, Look.text(app, "" + many[i], 24, true, Look.AMBER), 0, Look.sp(24) > Look.dp(24) ? Look.sp(24) / Look.density * 1.25f : 28);
            TextView words = Look.whole(Look.text(app, found == null ? "" : many[i] == 0 ? none[i] : names[i], 12.5f, false, Look.QUIET), 3);
            words.setGravity(Gravity.CENTER);
            Look.margins(Look.add(tile, words, 0, 0), 0, 6, 0, 0);
            tile.setContentDescription(names[i] + (found == null ? "" : ": " + many[i]));
            if (action != null) Look.press(tile, 16, action);
            if (grows) {
                tile.setMinimumHeight(Look.dp(98));
                Look.pad(tile, 4, 10, 4, 10);
            }
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, grows ? -1 : Look.dp(98), 1);
            at.leftMargin = i == 0 ? 0 : Look.dp(10);
            tiles.addView(tile, at);
        }
        return tiles;
    }

    /** So many lines at first, as with an old store there can be hundreds. */
    private static final int FIRST = 40;
    private boolean all;
    /** Which of the ones with the same password is opened up. */
    private String opened = "";
    private boolean drawn;

    @Override void again() {
        JSONObject found = known();
        if (found == null) {
            if (getChildCount() == 0) head(whole(), "Check-up");
            look(this, this::again);
            return;
        }
        removeAllViews();
        LinearLayout whole = whole();
        head(whole, "Check-up");
        LinearLayout in = scroll(whole);
        List<Fix> fixes = new ArrayList<>();
        java.util.Set<String> keys = new java.util.HashSet<>();
        JSONArray reused = found.optJSONArray("reused");
        for (int i = 0; i < reused.length(); i++) fixes.add(new Fix(list(reused.optJSONArray(i)), "Same password"));
        for (JSONObject one : list(found.optJSONArray("short"))) fixes.add(new Fix(List.of(one), "Too short"));
        for (JSONObject one : list(found.optJSONArray("easy"))) fixes.add(new Fix(List.of(one), "Easy to guess"));
        for (Fix fix : fixes) for (JSONObject one : fix.those) keys.add(one.optString("key"));
        int many = found.optInt("all"), good = Math.max(0, many - keys.size());
        FrameLayout top = new FrameLayout(app);
        top.setBackground(Look.shine(many == 0 ? 0xFF2A2F34 : good * 2 >= many ? 0xFF1E4A31 : 0xFF54401D, many == 0 ? 0xFF1F2224 : good * 2 >= many ? 0xFF1D2422 : 0xFF24221E, 190, .45f, 22));
        Ring ring = new Ring(app, good, many, !drawn && Look.moves(app));
        drawn = true;
        top.addView(ring, Look.at(220, 220, Gravity.CENTER));
        Look.margins(Look.add(in, top, -1, 262), 0, 0, 0, 12);
        if (fixes.isEmpty()) {
            Look.margins(Look.add(in, Look.button(app, "Done", false, () -> app.close(this)), -1, 52), 0, 4, 0, 0);
            return;
        }
        LinearLayout card = card(in);
        int shown = all ? fixes.size() : Math.min(FIRST, fixes.size());
        // If the button doesn't fit beside one of them it's under the words for all, and stays there when one is opened up.
        TextView change = change("Change");
        boolean under = false;
        for (int i = 0; i < shown && Look.tight(app); i++) {
            float room = Look.across(app) - 28 - 32 - 58 - 10 - 28 - Look.wide(change);
            under |= Look.wide(Look.text(app, fixes.get(i).why, 13.5f, false, Look.AMBER)) > room || Look.wide(Look.text(app, names(fixes.get(i).those), 16, true, Look.TEXT)) > room * 2;
        }
        for (int i = 0; i < shown; i++) line(card, fixes.get(i), under);
        if (shown < fixes.size()) Look.margins(Look.add(in, Look.button(app, "Show all " + fixes.size(), false, () -> {
            all = true;
            again();
        }), -1, 52), 0, 0, 0, 12);
    }

    /** What's to change, and why. */
    private record Fix(List<JSONObject> those, String why) {}

    private static List<JSONObject> list(JSONArray from) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < from.length(); i++) out.add(from.optJSONObject(i));
        return out;
    }

    private static String names(List<JSONObject> those) {
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < Math.min(2, those.size()); i++) names.append(i == 0 ? "" : ", ").append(those.get(i).optString("name"));
        if (those.size() > 2) names.append(" and ").append(those.size() - 2).append(" more");
        return names.toString();
    }

    /** Only looks like a button: the whole line is one. */
    private TextView change(String what) {
        TextView out = Look.text(app, what, 14, true, Look.TEXT);
        out.setGravity(Gravity.CENTER);
        out.setBackground(Look.round(0xFF2D3134, 12));
        out.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Look.pad(out, 14, 0, 14, 0);
        return out;
    }

    private void line(LinearLayout card, Fix fix, boolean low) {
        if (card.getChildCount() > 0) Look.rule(card, 74);
        List<JSONObject> those = fix.those;
        String names = names(those);
        String key = those.get(0).optString("key");
        boolean several = those.size() > 1, open = several && opened.equals(key);
        LinearLayout line = Look.row(app);
        Look.pad(line, 16, 0, 16, 0);
        Look.margins(Look.add(line, Look.pair(app, those, 0xFF0F1112, Look.CARD), 44, 44), 0, 0, 14, 0);
        line.setClipToPadding(false);
        LinearLayout words = Look.column(app);
        TextView name = Look.whole(Look.text(app, names, 16, true, Look.TEXT), 3), why = Look.whole(Look.text(app, fix.why, 13.5f, false, Look.AMBER), 2);
        Look.add(words, name, 0, 0);
        Look.margins(Look.add(words, why, 0, 0), 0, 4, 0, 0);
        Look.fill(line, words);
        Runnable go = several ? () -> {
            opened = open ? "" : key;
            again();
        } : () -> app.go(new EntryPage(app, key));
        TextView change = change(open ? "Close" : "Change");
        float high = Math.max(36, Look.sp(14) / Look.density * 1.9f);
        if (low) Look.margins(Look.add(words, change, 0, high), 0, 10, 0, 0);
        else Look.margins(Look.add(line, change, 0, high), 10, 0, 0, 0);
        line.setContentDescription(names + ", " + fix.why);
        Look.press(line, 16, go);
        high(card, line, 74);
        // The ones that share it: each is changed on its own.
        if (open) for (JSONObject one : those) {
            Look.rule(card, 74);
            LinearLayout under = Look.row(app);
            Look.pad(under, 16, 0, 16, 0);
            LinearLayout spot = Look.row(app);
            spot.setGravity(Gravity.CENTER);
            Look.add(spot, Look.logo(app, one, 22, 34, 11, 0xFF0F1112), 34, 34);
            Look.margins(Look.add(under, spot, 44, 0), 0, 0, 14, 0);
            String user = one.optString("user");
            LinearLayout said = Look.column(app);
            Look.add(said, Look.whole(Look.text(app, one.optString("name"), 15.5f, true, Look.TEXT), 2), 0, 0);
            if (!user.isEmpty()) Look.margins(Look.add(said, Look.whole(Look.text(app, user, 13, false, Look.QUIET), 2), 0, 0), 0, 3, 0, 0);
            Look.fill(under, said);
            under.addView(go());
            under.setContentDescription(one.optString("name") + (user.isEmpty() ? "" : ", " + user));
            Look.press(under, 16, () -> app.go(new EntryPage(app, one.optString("key"))));
            high(card, under, 60);
        }
    }

    /** A piece for every password, the good ones green. With many of them a piece stands for several. */
    private static final class Ring extends View {
        private static final int MOST = 30;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint letters = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final int good, many, pieces, green;
        private float much = 1;

        Ring(MainActivity app, int good, int many, boolean moves) {
            super(app);
            this.good = good;
            this.many = many;
            pieces = Math.max(8, Math.min(MOST, many));
            // One that isn't good is always seen, and so is one that is.
            green = many == 0 ? 0 : good == many ? pieces : good == 0 ? 0 : Math.max(1, Math.min(pieces - 1, Math.round(pieces * (float) good / many)));
            setContentDescription(many == 0 ? "No passwords yet" : good == many ? "All " + many + " are good" : good + " of " + many + " are good");
            if (!moves) return;
            much = 0;
            ValueAnimator fills = ValueAnimator.ofFloat(0, 1).setDuration(620);
            fills.setStartDelay(120);
            fills.setInterpolator(Look.EASE);
            fills.addUpdateListener(a -> {
                much = (float) a.getAnimatedValue();
                invalidate();
            });
            fills.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            float middle = getWidth() / 2f, radius = Look.dp(92), thick = Look.dp(13);
            float step = 360f / pieces, cap = (float) Math.toDegrees(thick / 2 / radius), gap = Math.max(2.4f, Math.min(4, step * .16f));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(thick);
            for (int i = 0; i < pieces; i++) {
                float there = Math.max(0, Math.min(1, much * pieces - i));
                paint.setColor(Look.mix(0x16FFFFFF, many == 0 ? 0x26FFFFFF : i < green ? Look.GREEN : Look.AMBER, there));
                float from = i * step - 90 + gap / 2 + cap;
                canvas.drawArc(middle - radius, middle - radius, middle + radius, middle + radius, from, Math.max(.1f, step - gap - 2 * cap), false, paint);
            }
            letters.setTextAlign(Paint.Align.CENTER);
            letters.setTypeface(Look.bold);
            letters.setColor(Look.TEXT);
            fit(canvas, "" + Math.round(good * much), 52, middle, middle + Look.dp(7), Look.dp(130));
            letters.setTypeface(Look.medium);
            letters.setColor(0xFFC4C8CB);
            fit(canvas, many == 0 ? "No passwords yet" : good == many ? "All good" : "of " + many + " are good", 14.5f * Math.min(1.5f, Look.sp(1) / Look.density), middle, middle + Look.dp(33), Look.dp(132));
        }

        private void fit(Canvas canvas, String what, float size, float x, float y, float room) {
            letters.setTextSize(Look.dp(size));
            letters.setTextSize(letters.getTextSize() * Math.min(1, room / letters.measureText(what)));
            canvas.drawText(what, x, y, letters);
        }
    }
}
