package cc.taskbar.stash;

import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** What's put away, by hand or every day, what comes in and what was removed. */
final class BackupPage extends Page {
    private Drawn.Into into;
    private Drawn.Sent sent;
    /** One is on its way right now. */
    private boolean busy;
    /** It was just saved, so the mark comes up once more. */
    private boolean fresh;
    private Where where;

    BackupPage(MainActivity app) {
        super(app);
        setClipChildren(false);
        again();
    }

    @Override void again() {
        Where open = where;
        removeAllViews();
        into = null;
        sent = null;
        LinearLayout all = whole();
        head(all, "Backup");
        LinearLayout in = scroll(all);
        if (Daily.on(app)) sent(in); else chest(in);
        toggle(card(in), Sign.TIMER, "Every day", Daily.on(app), on -> {
            if (on) {
                where();
                return;
            }
            Daily.off(app);
            // The settings under this page say it too.
            soon(app::daily);
            app.say("The copies you have stay where they are.");
        });

        LinearLayout bring = card(in);
        Look.pad(bring, 18, 18, 18, 18);
        Look.add(bring, Look.whole(Look.text(app, "Bring passwords in", 16, true, Look.TEXT), 2), 0, 0);
        LinearLayout from = Look.row(app);
        float room = Look.across(app) - 28 - 36, box = Math.min(50, (room - 5 * 8) / 6);
        List<JSONObject> others = Drawn.named("bitwarden", "1password", "googlechrome", "brave", "keepassxc", "protonpass");
        for (int i = 0; i < others.size(); i++) {
            if (i > 0) from.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1));
            Look.add(from, Look.logo(app, others.get(i), box * .6f, box, box * .3f, 0xFF2D3134), box, box);
        }
        Look.margins(Look.add(bring, from, -1, 0), 0, 16, 0, 0);
        bring.setContentDescription("Bring passwords in");
        Look.press(bring, 16, () -> app.go(new BringPage(app)));

        JSONArray bin = Core.ask("bin");
        List<JSONObject> gone = new ArrayList<>();
        for (int i = 0; i < Math.min(3, bin.length()); i++) gone.add(bin.optJSONObject(i));
        LinearLayout right = Look.row(app);
        right.setClipChildren(false);
        if (!gone.isEmpty()) {
            Look.margins(Look.add(right, Look.stack(app, gone, 3, 20, 34, 17, 9, 0xFF121415, Look.CARD), 0, 0), 0, 0, 14, 0);
            right.addView(go());
        }
        LinearLayout removed = option(card(in), Sign.BIN, "Recently removed", gone.isEmpty() ? "None" : null, gone.isEmpty() ? null : right, gone.isEmpty() ? null : () -> app.go(new SettingsPage.BinPage(app)));
        removed.setContentDescription("Recently removed, " + (gone.isEmpty() ? "none" : "" + bin.length()));
        // Something else on the page changed while it was being asked.
        if (open != null) {
            where = null;
            where();
        }
    }

    private float button() { return Math.max(52, Look.sp(16) / Look.density * 2.2f); }

    /** Nothing goes by itself yet: the open chest, and one press for a copy. */
    private void chest(LinearLayout in) {
        FrameLayout top = new FrameLayout(app);
        top.setBackground(Look.shine(0xFF7B5A24, 0xFF25231F, 200, .48f, 24));
        top.setClipToOutline(true);
        // Someone's own logos, each once.
        List<JSONObject> own = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        JSONArray rows = Core.rows("", "");
        for (int i = 0; i < rows.length() && own.size() < 5; i++) if (!rows.optJSONObject(i).isNull("icon") && seen.add(rows.optJSONObject(i).optInt("icon"))) own.add(rows.optJSONObject(i));
        into = new Drawn.Into(app, own);
        top.addView(into, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams foot = Look.at(-1, button(), Gravity.BOTTOM);
        Look.margins(foot, 16, 0, 16, 16);
        top.addView(Look.button(app, "Save a backup", true, this::save), foot);
        Look.margins(Look.add(in, top, -1, 340), 0, 0, 0, 12);
    }

    /** Where the copies go, and whether today's is there. */
    private void sent(LinearLayout in) {
        boolean well = Daily.well(app), gone = !well && Daily.gone(app);
        LinearLayout top = Look.column(app);
        top.setBackground(Look.shine(well ? 0xFF1F6B41 : 0xFF7A4D1C, well ? 0xFF1C2722 : 0xFF29241E, 200, .42f, 24));
        top.setClipToOutline(true);
        List<JSONObject> logo = Daily.folder(app) || Daily.name(app).isEmpty() ? List.of() : Drawn.named(Daily.name(app).toLowerCase(java.util.Locale.ENGLISH).replace(" ", ""));
        sent = new Drawn.Sent(app, logo.isEmpty() ? null : Core.picture(logo.get(0).optInt("icon")), well);
        sent.setContentDescription("Change where it goes");
        Look.press(sent, 24, this::where);
        Look.add(top, sent, -1, 158);
        TextView title = Look.words(app, Daily.title(app), 20, Look.TEXT), more = Look.words(app, Daily.more(app), 14.5f, well ? 0xFFC2D3C9 : 0xFFDCC9A8);
        title.setTypeface(Look.bold);
        title.setGravity(Gravity.CENTER);
        more.setGravity(Gravity.CENTER);
        Look.margins(Look.add(top, title, -1, 0), 16, 8, 16, 0);
        Look.margins(Look.add(top, more, -1, 0), 16, 6, 16, 0);
        TextView now = Look.button(app, gone ? "Choose again" : well ? "Save one now" : "Try again", !well, gone ? this::where : this::now);
        if (well) now.setBackground(Look.round(0x1CFFFFFF, 14));
        Look.margins(Look.add(top, now, -1, button()), 16, 20, 16, 16);
        Look.margins(Look.add(in, top, -1, 0), 0, 0, 0, 12);
        if (busy) sent.goes(); else if (fresh) sent.came();
        fresh = false;
    }

    private void now() {
        if (busy) return;
        busy = true;
        if (sent != null) sent.goes();
        Daily.now(app, why -> {
            busy = false;
            fresh = why == null;
            now(() -> {
                app.daily();
                if (why != null) app.say(why + ".");
            });
        });
    }

    /** Something was saved by itself meanwhile. */
    void daily() { if (!busy && where == null) again(); }

    // ------------------------------------------------------------ where to

    private void where() {
        if (busy || where != null) return;
        where = new Where();
        LayoutParams at = new LayoutParams(-1, -1);
        // Behind Android's bars as well.
        at.setMargins(-app.root.getPaddingLeft(), -app.root.getPaddingTop(), -app.root.getPaddingRight(), -app.root.getPaddingBottom());
        addView(where, at);
        getChildAt(0).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    @Override boolean back() {
        if (where == null) return false;
        if (where.second) where.first(); else leave();
        return true;
    }

    /** Nothing was chosen, so the switch goes back too. */
    private void leave() {
        if (where == null) return;
        where = null;
        again();
    }

    /** The two kinds of places, on a sheet from below. */
    private final class Where extends FrameLayout {
        /** What can scroll on a small phone, and under that what always stays in sight. */
        private final LinearLayout panel = Look.column(app), foot = Look.column(app);
        private boolean second;

        Where() {
            super(app);
            setClickable(true);
            View shade = new View(app);
            shade.setBackgroundColor(0xB0090A0B);
            shade.setOnClickListener(v -> leave());
            shade.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(shade, new LayoutParams(-1, -1));
            android.graphics.drawable.GradientDrawable back = Look.round(Look.CARD, 0);
            float round = Look.dp(28);
            back.setCornerRadii(new float[] {round, round, round, round, 0, 0, 0, 0});
            LinearLayout sheet = Look.column(app);
            sheet.setBackground(back);
            sheet.setClickable(true);
            android.widget.ScrollView scroll = new android.widget.ScrollView(app);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setVerticalFadingEdgeEnabled(true);
            scroll.setFadingEdgeLength(Look.dp(20));
            scroll.addView(panel);
            sheet.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            Look.add(sheet, foot, -1, 0);
            LayoutParams at = new LayoutParams(Look.across(app) > 520 ? Look.dp(480) : -1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            at.topMargin = app.root.getPaddingTop() + Look.dp(24);
            addView(sheet, at);
            first();
            shade.setAlpha(0);
            shade.animate().alpha(1).setDuration(Look.SMOOTH);
            sheet.setTranslationY(Look.dp(320));
            sheet.animate().translationY(0).setInterpolator(Look.EASE).setDuration(300);
        }

        private void begin(String what) {
            panel.removeAllViews();
            foot.removeAllViews();
            Look.pad(panel, 16, 26, 16, 0);
            Look.pad(foot, 16, 0, 16, 20);
            foot.setPadding(foot.getPaddingLeft(), 0, foot.getPaddingRight(), foot.getPaddingBottom() + app.root.getPaddingBottom());
            TextView title = Look.words(app, what, 20, Look.TEXT);
            title.setTypeface(Look.bold);
            title.setGravity(Gravity.CENTER);
            title.setAccessibilityHeading(true);
            Look.margins(Look.add(panel, title, -1, 0), 0, 0, 0, 22);
        }

        void first() {
            second = false;
            begin("Where should it go?");
            LinearLayout both = Look.row(app);
            List<JSONObject> drive = Drawn.named("googledrive");
            android.widget.ImageView logo = new android.widget.ImageView(app);
            if (!drive.isEmpty()) logo.setImageDrawable(Look.logo(drive.get(0).optInt("icon"), "", 50));
            both.addView(place(logo, "Google Drive", this::second), new LinearLayout.LayoutParams(0, -1, 1));
            LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -1, 1);
            right.leftMargin = Look.dp(12);
            both.addView(place(Look.sign(app, Sign.FOLDER, 50, Look.AMBER), "A folder", () -> app.chooseFolder(BackupPage.this::folder)), right);
            Look.add(panel, both, -1, 0);
        }

        private View place(View mark, String name, Runnable action) {
            LinearLayout out = Look.column(app);
            out.setGravity(Gravity.CENTER);
            out.setBackground(Look.round(0xFF2A2E31, 20));
            Look.pad(out, 8, 26, 8, 22);
            Look.add(out, mark, 50, 50);
            TextView words = Look.words(app, name, 15.5f, Look.TEXT);
            words.setTypeface(Look.bold);
            words.setGravity(Gravity.CENTER);
            Look.margins(Look.add(out, words, -1, 0), 0, 14, 0, 0);
            out.setContentDescription(name);
            Look.press(out, 20, action);
            return out;
        }

        /** Android's own list opens anywhere but in Google Drive, so the way there comes first. */
        void second() {
            second = true;
            begin("Save it in Google Drive");
            Look.add(panel, new Way.Save(app), -1, 0);
            Look.margins(Look.add(foot, Look.button(app, "Choose the place", true, () -> app.newFile(Daily.FILE, BackupPage.this::file)), -1, button()), 0, 16, 0, 0);
        }
    }

    private void file(Uri file) { chosen(file, false); }

    private void folder(Uri folder) { chosen(folder, true); }

    private void chosen(Uri place, boolean folder) {
        where = null;
        busy = true;
        again();
        app.say("Saving the first one");
        Daily.choose(app, place, folder, why -> {
            busy = false;
            fresh = why == null;
            now(() -> {
                app.daily();
                app.say(why == null ? "Saved. It opens with your master password." : why);
            });
        });
    }

    /** A copy of the sealed file, wherever the phone can put one. It opens with the master password it has now. */
    private void save() {
        app.newFile("Stash backup " + java.time.LocalDate.now() + ".vault", to -> InStep.work.execute(() -> {
            String said;
            try {
                // Made before the file is touched, and read back after.
                byte[] sealed = Core.backup();
                InStep.write(app.getContentResolver(), to, sealed, 0);
                boolean kept = Arrays.equals(sealed, InStep.read(app.getContentResolver(), to));
                if (kept) app.main.post(() -> { if (into != null && into.isAttachedToWindow()) into.shut(); });
                said = kept ? "Saved. It opens with your master password." : "It wasn't kept there as it should be. Try another place.";
            } catch (java.io.IOException e) {
                said = "It couldn't be saved there.";
            } catch (IllegalStateException e) {
                said = e.getMessage();
            }
            String what = said;
            app.main.post(() -> app.say(what));
        }));
    }
}
