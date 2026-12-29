package cc.taskbar.stash;

import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;

/** Brings passwords in from a copy of Stash or from another app. What's in the file is shown first, and nothing is kept until "Add" is pressed. */
final class BringPage extends Page {
    private String name;
    private byte[] file;
    private JSONObject found;
    private EditText password;
    private boolean busy, replace, group;

    BringPage(MainActivity app) {
        super(app);
        draw();
    }

    private LinearLayout fresh(String title) {
        removeAllViews();
        password = null;
        LinearLayout all = whole();
        head(all, title);
        return scroll(all);
    }

    private void draw() {
        if (found == null) choose();
        else if (found.optBoolean("locked")) locked();
        else review();
    }

    private void choose() {
        LinearLayout in = fresh("Bring passwords in");
        for (int i = 0; i < 2; i++) {
            LinearLayout tile = Look.column(app);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(Look.slope(i == 0 ? 0xFF2E5FAE : 0xFF6A5BC4, i == 0 ? 0xFF1D2F4E : 0xFF2B2748, 20));
            Look.margins(Look.add(tile, Look.sign(app, i == 0 ? Sign.PC : Sign.DOWN, 44, 0xFFFFFFFF), 60, 52), 0, 0, 0, 12);
            Look.add(tile, Look.text(app, i == 0 ? "A copy from my PC" : "Another app", 18, true, Look.TEXT), 0, 0);
            Look.margins(Look.add(tile, Look.text(app, i == 0 ? "Google Drive or a file" : "Bitwarden, Chrome, KeePass and more", 14, false, 0xFFC9D3E4), 0, 0), 0, 6, 0, 0);
            Look.press(tile, 20, () -> app.chooseFile(this::read));
            Look.margins(Look.add(in, tile, -1, 164), 0, 0, 0, 12);
        }
        TextView where = Look.words(app, "Kit keeps copies in Google Drive:\nKit Backup, your PC, Stash, the newest day, vault.dat", 14, Look.FAINT);
        where.setGravity(Gravity.CENTER);
        Look.margins(Look.add(in, where, -1, 0), 12, 8, 12, 0);
    }

    private static String called(MainActivity app, Uri file) {
        try (Cursor about = app.getContentResolver().query(file, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (about != null && about.moveToFirst() && about.getString(0) != null) return about.getString(0);
        } catch (RuntimeException e) {
            // Then its address has to do.
        }
        String last = file.getLastPathSegment();
        return last == null ? "file" : last;
    }

    void read(Uri from) {
        InStep.work.execute(() -> {
            byte[] read = null;
            String called = "";
            try {
                read = InStep.read(app.getContentResolver(), from);
                called = called(app, from);
            } catch (IOException | SecurityException e) {
                app.main.post(() -> app.say("That file couldn't be opened."));
            }
            byte[] bytes = read;
            String its = called;
            if (bytes != null) app.main.post(() -> {
                forget();
                file = bytes;
                name = its;
                open(null);
            });
        });
    }

    /** Reads it off to the side, as making the key from a password takes a moment. */
    private void open(byte[] word) {
        if (busy) return;
        busy = true;
        byte[] of = file;
        InStep.work.execute(() -> {
            JSONObject got = null;
            String why = null;
            try {
                got = Core.read(name, of, word);
            } catch (IllegalStateException e) {
                why = e.getMessage();
            } finally {
                if (word != null) Arrays.fill(word, (byte) 0);
            }
            JSONObject now = got;
            String say = why;
            app.main.post(() -> {
                busy = false;
                if (now == null) {
                    app.say(say);
                    if (found == null) forget();
                    return;
                }
                if (now.optBoolean("locked") && now.optBoolean("wrong") && password != null) {
                    app.say("That's not its password.");
                    password.selectAll();
                    return;
                }
                found = now;
                replace = false;
                // A copy's own groups come along. Another app's folders wait to be asked for.
                group = now.optBoolean("own");
                if (!now.optBoolean("locked")) wipe();
                app.hideKeys();
                app.quiet();
                draw();
            });
        });
    }

    private void locked() {
        boolean stash = found.optBoolean("stash");
        LinearLayout in = fresh(stash ? "A copy of Stash" : "Locked file");
        ImageView lock = Look.sign(app, Sign.LOCK, 38, 0xFFFFFFFF);
        lock.setBackground(Look.round(Look.BLUE, 22));
        LinearLayout middle = Look.column(app);
        middle.setGravity(Gravity.CENTER_HORIZONTAL);
        Look.margins(Look.add(middle, lock, 80, 80), 0, 30, 0, 20);
        TextView words = Look.words(app, stash ? "Type the master password it had" : "Type the password of this file", 17, Look.TEXT);
        words.setGravity(Gravity.CENTER);
        Look.margins(Look.add(middle, words, -1, 0), 0, 0, 0, 24);
        Look.add(in, middle, -1, 0);
        LinearLayout box = Look.card(app);
        password = Look.field(app, stash ? "Master password" : "Password", true);
        Look.pad(password, 18, 0, 18, 0);
        password.setOnEditorActionListener((view, what, key) -> {
            unlock();
            return true;
        });
        Look.add(box, password, -1, 58);
        Look.margins(Look.add(in, box, -1, 0), 0, 0, 0, 12);
        Look.add(in, Look.button(app, "Open", true, this::unlock), -1, 52);
        app.showKeys(password);
    }

    private void unlock() { if (password != null && password.length() > 0) open(Core.typed(password.getText())); }

    static String both(int passwords, int codes) {
        String one = passwords + (passwords == 1 ? " password" : " passwords"), two = codes + (codes == 1 ? " code" : " codes");
        return codes == 0 ? one : passwords == 0 ? two : one + " and " + two;
    }

    private void review() {
        LinearLayout in = fresh(found.optString("source"));
        int passwords = found.optInt("passwords"), codes = found.optInt("codes"), same = found.optInt("same"), fuller = found.optInt("fuller"), different = found.optInt("different"), fresh = found.optInt("fresh");
        LinearLayout tiles = Look.row(app);
        for (int i = 0; i < 2; i++) {
            LinearLayout tile = Look.column(app);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(i == 0 ? Look.slope(0xFF2E5FAE, 0xFF1D2F4E, 18) : Look.slope(0xFF9A6420, 0xFF3A2C1B, 18));
            Look.add(tile, Look.text(app, "" + (i == 0 ? passwords : codes), 34, true, Look.TEXT), 0, 0);
            Look.margins(Look.add(tile, Look.text(app, i == 0 ? "New passwords" : "New codes", 14, false, 0xFFD5D8DA), 0, 0), 0, 6, 0, 0);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, Look.dp(116), 1);
            at.leftMargin = i == 0 ? 0 : Look.dp(10);
            tiles.addView(tile, at);
        }
        Look.margins(Look.add(in, tiles, -1, 0), 0, 0, 0, 12);
        JSONArray icons = found.optJSONArray("icons");
        if (icons != null && icons.length() > 0) {
            LinearLayout logos = Look.row(app);
            logos.setGravity(Gravity.CENTER);
            for (int i = 0; i < Math.min(7, icons.length()); i++) {
                ImageView logo = new ImageView(app);
                logo.setImageDrawable(Look.logo(icons.optInt(i), "", 28));
                Look.margins(Look.add(logos, logo, 28, 28), 7, 0, 7, 0);
            }
            Look.margins(Look.add(in, logos, -1, 28), 0, 6, 0, 18);
        }
        LinearLayout card = Look.card(app);
        if (same > 0) option(card, Sign.CHECK, Look.GREEN, "Already here", "" + same, null, null);
        if (fuller > 0) option(card, Sign.PLUS, Look.BLUE, "Get what they lack", "" + fuller, null, null);
        if (different > 0) toggle(card, Sign.AGAIN, Look.ORANGE, different == 1 ? "Replace 1 that differs" : "Replace " + different + " that differ", replace, on -> {
            replace = on;
            turned();
        });
        JSONArray groups = found.optJSONArray("groups");
        if (groups != null && groups.length() > 0) toggle(card, Sign.GROUPS, Look.PURPLE, "Bring " + groups.length() + (groups.length() == 1 ? " group" : " groups"), group, on -> {
            group = on;
            turned();
        });
        if (card.getChildCount() > 0) Look.margins(Look.add(in, card, -1, 0), 0, 0, 0, 12);
        if (different > 0) note(in, found.optJSONArray("names"), replace ? "The ones here now are kept as earlier passwords:" : "These have another password here, and keep it:");
        JSONArray left = found.optJSONArray("left");
        if (left != null && left.length() > 0) note(in, left, "Can't be brought in:");

        int updated = fuller + (replace ? different : 0);
        boolean some = passwords + codes + updated > 0 || group && fresh > 0;
        String add = passwords + codes > 0 ? "Add " + both(passwords, codes) : updated > 0 ? "Update " + both(updated, 0) : "Add " + fresh + (fresh == 1 ? " group" : " groups");
        Look.margins(Look.add(in, Look.button(app, some ? add : "Nothing new in it", some, some ? this::add : () -> app.close(this)), -1, 54), 0, 4, 0, 0);
    }

    /** What the button says goes along, once the switch is over. */
    private void turned() {
        app.main.postDelayed(() -> { if (isAttachedToWindow() && found != null) draw(); }, Look.QUICK);
    }

    private void note(LinearLayout in, JSONArray names, String before) {
        StringBuilder all = new StringBuilder(before).append('\n');
        for (int i = 0; names != null && i < names.length(); i++) all.append(i == 0 ? "" : ", ").append(names.optString(i));
        Look.margins(Look.add(in, Look.words(app, all.toString(), 14, Look.QUIET), -1, 0), 8, 0, 8, 14);
    }

    private void add() {
        app.tried(() -> {
            JSONObject done = Core.ask("bring in", "replace", replace, "group", group);
            int passwords = done.optInt("passwords"), codes = done.optInt("codes"), updated = done.optInt("updated"), groups = done.optInt("groups");
            app.close(this);
            app.changed();
            app.say(passwords + codes > 0 ? both(passwords, codes) + " added." : updated > 0 ? both(updated, 0) + " updated." : groups + (groups == 1 ? " group added." : " groups added."));
        });
    }

    private void wipe() {
        if (file != null) Arrays.fill(file, (byte) 0);
        file = null;
    }

    private void forget() {
        wipe();
        found = null;
    }

    @Override protected void onDetachedFromWindow() {
        forget();
        if (Core.open()) Core.ask("leave");
        super.onDetachedFromWindow();
    }
}
