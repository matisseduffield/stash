package cc.taskbar.stash;

import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.autofill.AutofillManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** The settings: a short list, where everything has a page of its own, the same ones as on the PC. */
final class SettingsPage extends Page {
    SettingsPage(MainActivity app) {
        super(app);
        again();
    }

    @Override void again() {
        removeAllViews();
        LinearLayout all = whole();
        head(all, "Settings");
        LinearLayout in = scroll(all);
        JSONObject counts = Core.ask("counts");
        FrameLayout chest = new FrameLayout(app);
        chest.setBackground(Look.round(Look.INK, 14));
        chest.addView(new Look.Chest(app), Look.at(33, 31, Gravity.CENTER));
        LinearLayout top = hero(in, chest, "Stash", BringPage.both(counts.optInt("passwords"), counts.optInt("codes")).replace(" and ", "\n"), "Lock");

        Object heard = Core.ask("linked");
        boolean pc = heard != null && InStep.on(app);
        LinearLayout first = card(in);
        if (pc) linked(top, ((Number) heard).longValue());
        else option(first, Sign.PC, "Your PC", "Not linked", go(), () -> app.go(new PcPage(app, null)));
        AutofillManager fill = app.getSystemService(AutofillManager.class);
        if (fill != null && fill.isAutofillSupported()) option(first, Sign.FILL, "Fill in passwords", FillPage.on(fill, app) ? "On" : "Off", go(), () -> app.go(new FillPage(app, fill)));

        // With the PC in the card at the top, filling in would stand all alone: it goes with these.
        LinearLayout second = pc ? first : card(in);
        int groups = Core.<org.json.JSONArray>ask("groups").length();
        option(second, Sign.GROUPS, "Groups", groups == 0 ? "None" : "" + groups, go(), () -> app.go(new GroupsPage(app, null)));
        LinearLayout security = option(second, Sign.LOCK, "Security", null, go(), () -> app.go(new SecurityPage(app)));
        if (CheckPage.known() != null) wrong(security); else CheckPage.look(this, () -> wrong(security));
        option(second, Sign.DOWN, "Backup", null, go(), () -> app.go(new BackupPage(app)));

        option(card(in), Sign.INFO, "About", Renew.found(app) != null ? "New version" : version(app), go(), () -> app.go(new AboutPage(app)));
    }

    /** The PC in the card at the top: green while changes go across, and amber when something's in the way. */
    private void linked(LinearLayout to, long heard) {
        boolean well = InStep.trouble == null;
        String how = well ? "Linked with your PC" : InStep.newCode() ? "Link your PC again" : "Your PC isn't reached", when = heard == 0 ? null : "Synced " + Look.since(heard);
        LinearLayout strip = Look.row(app), words = Look.column(app);
        strip.setBackground(Look.slope(well ? 0xFF1F5535 : 0xFF5A4120, well ? 0xFF1D2F25 : 0xFF2E281F, 14));
        Look.pad(strip, 12, 10, 12, 10);
        // The mark hangs over the corner of the tile.
        FrameLayout tile = new FrameLayout(app);
        tile.addView(Look.tile(app, Sign.PC, 24, 13, Look.TEXT), Look.at(42, 42, Gravity.TOP | Gravity.LEFT));
        ImageView mark = Look.sign(app, well ? Sign.CHECK : "M12 5.4 V13 M12 18.2 V18.3", 13, well ? 0xFFFFFFFF : Look.INK);
        android.graphics.drawable.GradientDrawable round = Look.round(well ? Look.GREEN : Look.AMBER, 11.5f);
        round.setStroke(Look.dp(2.5f), well ? 0xFF1F4F33 : 0xFF543D20);
        mark.setBackground(round);
        tile.addView(mark, Look.at(23, 23, Gravity.BOTTOM | Gravity.RIGHT));
        Look.margins(Look.add(strip, tile, 49, 46), 0, 0, 10, 0);
        Look.add(words, Look.whole(Look.text(app, how, 16, true, Look.TEXT), 3), 0, 0);
        if (when != null) Look.margins(Look.add(words, Look.whole(Look.text(app, when, 14, false, well ? 0xFFB5C2BA : 0xFFCBBFAE), 3), 0, 0), 0, 4, 0, 0);
        Look.fill(strip, words);
        Look.margins(Look.add(strip, go(), 18, 18), 8, 0, 0, 0);
        strip.setMinimumHeight(Look.dp(66));
        Look.press(strip, 14, () -> app.go(new PcPage(app, null)));
        strip.setContentDescription(how + (when == null ? "" : ", " + when));
        Look.margins(Look.add(to, strip, -1, 0), 10, 0, 10, 10);
    }

    private void wrong(LinearLayout security) {
        int wrong = CheckPage.many(CheckPage.known());
        if (wrong > 0) value(security, wrong + " to look at");
    }

    static String version(MainActivity app) {
        try {
            return app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException never) {
            return "";
        }
    }

    /** How it's locked, and how good the passwords are. */
    static final class SecurityPage extends Page {
        private boolean more;

        SecurityPage(MainActivity app) {
            super(app);
            again();
        }

        @Override void again() {
            removeAllViews();
            LinearLayout all = whole();
            head(all, "Security");
            LinearLayout in = scroll(all);
            hero(in, Look.tile(app, Sign.LOCK, 26, 14, Look.TEXT), "Encrypted", "Only on this phone", "Lock now");
            Runnable check = () -> app.go(new CheckPage(app));
            LinearLayout tiles = CheckPage.tiles(app, CheckPage.known(), check);
            Look.margins(Look.add(in, tiles, -1, 0), 0, 0, 0, 12);
            if (CheckPage.known() == null) CheckPage.look(this, () -> swap(tiles, CheckPage.tiles(app, CheckPage.known(), check)));

            LinearLayout first = card(in);
            if (Finger.possible(app)) toggle(first, Sign.FINGER, "Unlock with a finger", Finger.on(app), on -> {
                if (!on) Finger.off(app);
                else Finger.turnOn(app, why -> now(() -> {
                    app.say(why);
                    again();
                }));
            });
            toggle(first, Sign.FAST, "Skip the chest opening", Look.settings(app).getBoolean("straight", false), on -> Look.settings(app).edit().putBoolean("straight", on).apply());
            choice(first, Sign.TIMER, "Lock", "lock", 0, new int[] {0, 60, 300}, new String[] {"When I leave", "After 1 minute", "After 5 minutes"});
            option(first, Sign.KEY, "Master password", "Change", go(), () -> app.go(new MasterPage(app)));
            LinearLayout second = card(in);
            choice(second, Sign.COPY, "Clear what was copied", "clear", 30, new int[] {15, 30, 60}, new String[] {"15 s", "30 s", "60 s"});
            option(second, Sign.AGAIN, "New passwords", MakerPage.length(app) + " long", go(), () -> app.go(new MakerPage(app)));
            if (!Finger.on(app)) return;
            LinearLayout third = card(in);
            toggle(third, Sign.GEAR, "Advanced options", more, on -> {
                more = on;
                soon(this::again);
            });
            if (more) option(third, Sign.FINGER, "Move the lock", Spot.own(app) ? "Moved" : null, go(), () -> app.go(new MovePage(app)));
        }
    }

    /** What comes in, what's put away and what was removed. */
    static final class BackupPage extends Page {
        BackupPage(MainActivity app) {
            super(app);
            again();
        }

        @Override void again() {
            removeAllViews();
            LinearLayout all = whole();
            head(all, "Backup");
            LinearLayout in = scroll(all);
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
            FrameLayout.LayoutParams foot = Look.at(-1, Math.max(52, Look.sp(16) / Look.density * 2.2f), Gravity.BOTTOM);
            Look.margins(foot, 16, 0, 16, 16);
            top.addView(Look.button(app, "Save a backup", true, this::save), foot);
            Look.margins(Look.add(in, top, -1, 340), 0, 0, 0, 12);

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
            LinearLayout removed = option(card(in), Sign.BIN, "Recently removed", gone.isEmpty() ? "None" : null, gone.isEmpty() ? null : right, gone.isEmpty() ? null : () -> app.go(new BinPage(app)));
            removed.setContentDescription("Recently removed, " + (gone.isEmpty() ? "none" : "" + bin.length()));
        }

        private Drawn.Into into;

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

    /** Which one this is, and new ones. */
    static final class AboutPage extends Page {
        AboutPage(MainActivity app) {
            super(app);
            again();
        }

        @Override void again() {
            removeAllViews();
            LinearLayout all = whole();
            head(all, "About");
            LinearLayout in = scroll(all);
            LinearLayout top = card(in);
            top.setGravity(Gravity.CENTER_HORIZONTAL);
            Look.margins(Look.add(top, new Look.Chest(app), 78, 73), 0, 32, 0, 0);
            Look.margins(Look.add(top, Look.text(app, "Stash", 22, true, Look.TEXT), 0, 0), 0, 18, 0, 0);
            Look.margins(Look.add(top, Look.text(app, "Version " + version(app), 14.5f, false, Look.QUIET), 0, 0), 0, 7, 0, 28);
            LinearLayout card = card(in);
            String found = Renew.found(app);
            if (found != null) option(card, Sign.DOWN, "Stash " + found, Renew.going() ? "Updating" : Renew.busy() ? "One moment" : "Update", Renew.busy() && !Renew.going() ? null : go(), Renew.busy() && !Renew.going() ? null : () -> app.ask(true));
            if (Renew.HERE) toggle(card, Sign.AGAIN, "Look for updates", Renew.on(app), on -> {
                Renew.turn(app, on, () -> { if (Renew.found(app) == null) app.say(Renew.how(app)); else app.ask(true); });
                soon(this::again);
            });
            option(card, Sign.SHIELD, "Privacy", null, go(), () -> app.visit(new Intent(Intent.ACTION_VIEW, Uri.parse("https://taskbar.cc/stash/privacy/"))));
            // Someone who has it from the store shouldn't be led to another copy of it.
            if (Renew.HERE) option(card, Sign.OUT, "GitHub page", null, go(), () -> app.visit(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/matisseduffield/stash/tree/main/android"))));
        }
    }

    /** Filling in, and what to press in Brave and Chrome, which have a setting of their own for it. */
    static final class FillPage extends Page {
        private final AutofillManager fill;

        FillPage(MainActivity app, AutofillManager fill) {
            super(app);
            this.fill = fill;
            again();
        }

        /** Whether it's Stash that Android asks. */
        static boolean on(AutofillManager fill, MainActivity app) {
            android.content.ComponentName asked = fill.getAutofillServiceComponentName();
            return fill.hasEnabledAutofillServices() || asked != null && asked.getPackageName().equals(app.getPackageName());
        }

        @Override void again() {
            removeAllViews();
            LinearLayout all = whole();
            head(all, "Fill in passwords");
            LinearLayout in = scroll(all);
            boolean fills = on(fill, app);
            FrameLayout top = new FrameLayout(app);
            top.setBackground(Look.shine(0xFF274F96, 0xFF1A2030, 200, .4f, 24));
            top.setClipToOutline(true);
            top.addView(new Drawn.Filled(app, fills, (!drawn || fills && !filled) && Look.moves(app)), new FrameLayout.LayoutParams(-1, -1));
            drawn = true;
            filled = fills;
            Look.margins(Look.add(in, top, -1, 272), 0, 0, 0, 12);
            toggle(card(in), Sign.FILL, "In apps", fills, on -> {
                if (on) app.visit(new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + app.getPackageName())));
                else {
                    fill.disableAutofillServices();
                    app.say("Stash won't fill anything in now.");
                }
            });
            if (!fills) return;
            // The one that's on the phone, and the other one a press away. Without either it's still said how.
            Intent[] open = {app.getPackageManager().getLaunchIntentForPackage("com.brave.browser"), app.getPackageManager().getLaunchIntentForPackage("com.android.chrome")};
            if (which < 0) which = open[0] == null && open[1] != null ? 1 : 0;
            String[] names = {"Brave", "Chrome"};
            List<JSONObject> logos = Drawn.named("brave", "googlechrome");
            LinearLayout card = card(in);
            Look.pad(card, 16, 12, 16, 16);
            LinearLayout line = Look.row(app);
            Look.margins(Look.add(line, picture(logos.get(which), 24), 24, 24), 0, 0, 10, 0);
            Look.fill(line, Look.whole(Look.text(app, "In " + names[which], 16, true, Look.TEXT), 2));
            LinearLayout other = Look.row(app);
            Look.pad(other, 10, 0, 10, 0);
            Look.margins(Look.add(other, Look.text(app, "or", 14, false, Look.QUIET), 0, 0), 0, 0, 7, 0);
            Look.add(other, picture(logos.get(1 - which), 20), 20, 20);
            other.setContentDescription("In " + names[1 - which]);
            Look.press(other, 12, () -> {
                which = 1 - which;
                again();
            });
            Look.margins(Look.add(line, other, 0, 44), 0, 0, -10, 0);
            Look.margins(Look.add(card, line, -1, 0), 0, 0, 0, 12);
            Look.add(card, new Drawn.Steps(app, names[which], Core.picture(logos.get(which).optInt("icon"))), -1, 0);
            Intent go = open[which];
            if (go != null) Look.margins(Look.add(card, Look.button(app, "Open " + names[which], true, () -> app.visit(go)), -1, Math.max(52, Look.sp(16) / Look.density * 2.2f)), 0, 12, 0, 0);
        }

        private int which = -1;
        private boolean drawn, filled;

        private ImageView picture(JSONObject of, float size) {
            ImageView out = new ImageView(app);
            out.setImageDrawable(Look.logo(of.optInt("icon"), "", size));
            return out;
        }
    }

    /** A new master password. */
    static final class MasterPage extends Page {
        private final EditText old, first, second;
        private boolean busy;

        MasterPage(MainActivity app) {
            super(app);
            LinearLayout all = whole();
            head(all, "Master password");
            LinearLayout in = scroll(all);
            LinearLayout card = card(in);
            old = field(card, "The one now");
            LinearLayout fresh = card(in);
            first = field(fresh, "New one");
            second = field(fresh, "Once more");
            Look.margins(Look.add(in, Look.button(app, "Change it", true, this::change), -1, 52), 0, 4, 0, 16);
            TextView words = Look.words(app, "Only for this phone. Your PC keeps its own.", 14, Look.QUIET);
            words.setGravity(Gravity.CENTER);
            Look.add(in, words, -1, 0);
            app.main.postDelayed(() -> { if (isAttachedToWindow()) app.showKeys(old); }, Look.SMOOTH);
        }

        private EditText field(LinearLayout card, String hint) {
            if (card.getChildCount() > 0) Look.rule(card, 17);
            EditText out = Look.field(app, hint, true);
            Look.pad(out, 17, 0, 17, 0);
            Look.add(card, out, -1, 58);
            return out;
        }

        private void change() {
            if (busy) return;
            if (first.length() < 8) { app.say("Use at least 8 characters."); return; }
            if (!android.text.TextUtils.equals(first.getText(), second.getText())) { app.say("The new ones aren't the same."); return; }
            busy = true;
            byte[] was = Core.typed(old.getText()), now = Core.typed(first.getText());
            InStep.work.execute(() -> {
                String why = "That's not the one you have now.";
                boolean done = false;
                Core.slow = true;
                try {
                    done = Core.change(was, now, Core.now());
                } catch (IllegalStateException e) {
                    why = e.getMessage();
                } finally {
                    Core.slow = false;
                    Arrays.fill(was, (byte) 0);
                    Arrays.fill(now, (byte) 0);
                }
                boolean changed = done;
                String say = why;
                app.main.post(() -> {
                    busy = false;
                    if (!changed) { app.say(say); return; }
                    // What a finger opened was the old one's. Also if Stash was left meanwhile.
                    boolean finger = Finger.on(app);
                    Finger.typed(app);
                    Finger.off(app);
                    now(() -> {
                        for (EditText one : new EditText[] {old, first, second}) one.getText().clear();
                        app.close(this);
                        app.again();
                        if (finger) Finger.turnOn(app, problem -> app.again());
                        else app.say("Changed.");
                    });
                });
            });
        }
    }

    /** What was removed, and can come back. */
    static final class BinPage extends Page {
        /** When one was last put back. The rest moves up then, so the second press of a double one would land on another. */
        private long last = -1000;

        BinPage(MainActivity app) {
            super(app);
            again();
        }

        @Override void again() {
            org.json.JSONArray bin = Core.ask("bin");
            if (bin.length() == 0) {
                app.main.post(() -> app.close(this));
                return;
            }
            removeAllViews();
            LinearLayout all = whole();
            head(all, "Recently removed");
            LinearLayout card = card(scroll(all));
            for (int i = 0; i < bin.length(); i++) {
                JSONObject one = bin.optJSONObject(i);
                if (i > 0) Look.rule(card, 66);
                LinearLayout line = Look.row(app);
                Look.pad(line, 16, 0, 12, 0);
                ImageView logo = new ImageView(app);
                logo.setImageDrawable(Look.logo(one.isNull("icon") ? null : one.optInt("icon"), one.optString("name"), 34));
                Look.margins(Look.add(line, logo, 34, 34), 0, 0, 16, 0);
                LinearLayout words = Look.column(app);
                TextView name = Look.whole(Look.text(app, one.optString("name"), 16, true, Look.TEXT), 2);
                Look.add(words, name, 0, 0);
                String user = one.optString("user");
                TextView more = Look.whole(Look.text(app, user.isEmpty() ? one.optBoolean("code") ? "Code" : "Password" : user, 13.5f, false, Look.QUIET), 2);
                Look.margins(Look.add(words, more, 0, 0), 0, 4, 0, 0);
                Look.fill(line, words);
                TextView back = Look.button(app, "Put back", false, () -> {
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - last >= 500) app.tried(() -> {
                        Core.ask("restore", "at", one.optInt("at"), "id", one.optString("id"), "code", one.optBoolean("code"));
                        last = now;
                        app.changed();
                        app.say(one.optString("name") + " is back.");
                    });
                });
                back.setTextSize(14);
                Look.pad(back, 14, 0, 14, 0);
                float room = Look.across(app) - 28 - 28 - 50 - 28 - Look.wide(back);
                // With large letters it's under what it belongs to.
                boolean under = Look.tight(app) && Math.max(Look.wide(name), Look.wide(more)) > room;
                if (under) Look.margins(Look.add(words, back, 0, 38), 0, 10, 0, 0); else Look.margins(Look.add(line, back, 0, 38), Look.tight(app) ? 8 : 0, 0, 0, 0);
                Look.reach(under ? words : line);
                high(card, line, 66);
            }
        }
    }
}
