package cc.taskbar.stash;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.LinkedHashMap;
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

    @Override void again() {
        JSONObject found = known();
        if (found == null) {
            if (getChildCount() == 0) head(whole(), "Check-up");
            look(this, this::again);
            return;
        }
        removeAllViews();
        LinearLayout all = whole();
        head(all, "Check-up");
        LinearLayout in = scroll(all);
        JSONArray reused = found.optJSONArray("reused"), few = found.optJSONArray("short"), easy = found.optJSONArray("easy");
        LinearLayout tiles = tiles(app, found, null);
        Look.margins(Look.add(in, tiles, -1, 0), 0, 0, 0, 18);
        for (int i = 0; i < reused.length(); i++) list(in, i == 0 ? "The same password" : null, reused.optJSONArray(i));
        if (few.length() > 0) list(in, "Short", few);
        if (easy.length() > 0) list(in, "Easy to guess", easy);
        if (many(found) > 0) return;
        LinearLayout middle = Look.column(app);
        middle.setGravity(Gravity.CENTER_HORIZONTAL);
        Look.margins(Look.add(middle, Look.text(app, "All good", 19, true, Look.TEXT), 0, 0), 0, 26, 0, 22);
        Look.add(in, middle, -1, 0);
        Look.margins(Look.add(in, Look.button(app, "Done", false, () -> app.close(this)), -1, 52), 14, 0, 14, 0);
    }

    private void list(LinearLayout in, String title, JSONArray rows) {
        if (title != null) Look.margins(Look.add(in, Look.text(app, title, 14, true, Look.QUIET), 0, 0), 6, 4, 0, 10);
        LinearLayout card = card(in);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            String name = row.optString("name"), key = row.optString("key");
            if (i > 0) Look.rule(card, 64);
            LinearLayout line = Look.row(app);
            Look.pad(line, 16, 0, 16, 0);
            ImageView logo = new ImageView(app);
            logo.setImageDrawable(Look.logo(row.isNull("icon") ? null : row.optInt("icon"), name, 32));
            Look.margins(Look.add(line, logo, 32, 32), 0, 0, 16, 0);
            Look.fill(line, Look.text(app, name, 16, true, Look.TEXT));
            line.addView(go());
            line.setContentDescription(name);
            Look.press(line, 16, () -> app.go(new EntryPage(app, key)));
            Look.add(card, line, -1, 58);
        }
    }
}
