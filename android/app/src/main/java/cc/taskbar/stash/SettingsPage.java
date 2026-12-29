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
import java.util.Arrays;
import org.json.JSONObject;

/** Everything there is to choose. */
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

        LinearLayout safe = Look.row(app);
        safe.setBackground(Look.slope(0xFF2F8F4E, 0xFF1B3D29, 18));
        Look.pad(safe, 18, 0, 16, 0);
        ImageView lock = Look.sign(app, Sign.LOCK, 26, 0xFF8FF0B4);
        lock.setBackground(Look.round(0xFF163524, 14));
        Look.margins(Look.add(safe, lock, 52, 52), 0, 0, 16, 0);
        LinearLayout words = Look.column(app);
        Look.add(words, Look.text(app, "Encrypted", 18, true, Look.TEXT), 0, 0);
        JSONObject counts = Core.ask("counts");
        Look.margins(Look.add(words, Look.text(app, counts.optInt("passwords") + " passwords, " + counts.optInt("codes") + " codes", 14, false, 0xFFC9E8D4), 0, 0), 0, 5, 0, 0);
        Look.fill(safe, words);
        TextView now = Look.button(app, "Lock", true, app::lock);
        now.setTextSize(15);
        Look.pad(now, 18, 0, 18, 0);
        Look.add(safe, now, 0, 42);
        Look.margins(Look.add(in, safe, -1, 92), 0, 0, 0, 12);

        LinearLayout first = card(in);
        boolean linked = InStep.on(app) && Core.ask("linked") != null;
        option(first, Sign.PC, Look.BLUE, "Your PC", linked ? InStep.trouble == null ? "In step" : InStep.newCode() ? "Link again" : "Not reached" : "Not linked", go(), () -> app.go(new PcPage(app, null)));
        AutofillManager fill = app.getSystemService(AutofillManager.class);
        boolean fills = fill != null && fill.hasEnabledAutofillServices();
        if (fill != null && fill.isAutofillSupported()) toggle(first, Sign.FILL, Look.PURPLE, "Fill in passwords", fills, on -> {
            if (on) app.visit(new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + app.getPackageName())));
            else {
                fill.disableAutofillServices();
                app.say("Stash won't fill anything in now.");
            }
        });
        if (fills) option(first, Sign.OUT, Look.ORANGE, "In Brave and Chrome", null, go(), () -> app.go(new BrowserPage(app)));

        LinearLayout tidy = card(in);
        int wrong = counts.optInt("passwords") == 0 ? 0 : CheckPage.many(Core.ask("checkup"));
        option(tidy, Sign.SHIELD, wrong == 0 ? Look.GREEN : Look.ORANGE, "Password check-up", wrong == 0 ? "All good" : "" + wrong, go(), () -> app.go(new CheckPage(app)));
        int groups = Core.<org.json.JSONArray>ask("groups").length();
        option(tidy, Sign.GROUPS, Look.PURPLE, "Groups", groups == 0 ? "None" : "" + groups, go(), () -> app.go(new GroupsPage(app, null)));
        option(tidy, Sign.AGAIN, Look.TEAL, "New passwords", MakerPage.length(app) + " long", go(), () -> app.go(new MakerPage(app)));

        LinearLayout second = card(in);
        if (Finger.possible(app)) toggle(second, Sign.FINGER, Look.PINK, "Unlock with a finger", Finger.on(app), on -> {
            if (!on) Finger.off(app);
            else Finger.turnOn(app, why -> {
                app.say(why);
                again();
            });
        });
        choice(second, Sign.TIMER, Look.ORANGE, "Lock", "lock", 0, new int[] {0, 60, 300}, new String[] {"When I leave", "After 1 minute", "After 5 minutes"});
        choice(second, Sign.COPY, Look.PINK, "Clear what was copied", "clear", 30, new int[] {15, 30, 60}, new String[] {"15 s", "30 s", "60 s"});
        option(second, Sign.KEY, Look.PURPLE, "Master password", "Change", go(), () -> app.go(new MasterPage(app)));

        int bin = counts.optInt("bin");
        LinearLayout third = card(in);
        option(third, Sign.DOWN, Look.BLUE, "Bring passwords in", null, go(), () -> app.go(new BringPage(app)));
        option(third, Sign.UP, Look.TEAL, "Save a backup", null, go(), this::backup);
        option(third, Sign.SCAN, Look.GREEN, "Scan a code", null, go(), () -> app.go(new ScanPage(app, null)));
        option(third, Sign.BIN, Look.GREY, "Recently removed", bin == 0 ? "None" : "" + bin, bin == 0 ? null : go(), bin == 0 ? null : () -> app.go(new BinPage(app)));

        LinearLayout fourth = card(in);
        toggle(fourth, Sign.AGAIN, Look.BLUE, "Update by itself", Renew.on(app), on -> {
            Renew.turn(app, on, () -> app.say(Renew.how(app)));
            again();
        });
        String found = Renew.found(app);
        if (found != null) option(fourth, Sign.DOWN, Look.GREEN, "Stash " + found, Renew.busy() ? "One moment" : "Update", Renew.busy() ? null : go(), Renew.busy() ? null : () -> Renew.now(app));

        TextView version = Look.text(app, "Stash " + version(), 13.5f, false, Look.FAINT);
        version.setGravity(Gravity.CENTER);
        Look.margins(Look.add(in, version, -1, 0), 0, 8, 0, 0);
    }

    /** A copy of the sealed file, wherever the phone can put one. It opens with the master password it has now. */
    private void backup() {
        app.newFile("Stash backup " + java.time.LocalDate.now() + ".vault", to -> InStep.work.execute(() -> {
            String said;
            try (java.io.OutputStream out = app.getContentResolver().openOutputStream(to, "wt")) {
                if (out == null) throw new java.io.IOException();
                out.write(Core.backup());
                said = "Saved. It opens with your master password.";
            } catch (java.io.IOException | SecurityException e) {
                said = "It couldn't be saved there.";
            } catch (IllegalStateException e) {
                said = e.getMessage();
            }
            String what = said;
            app.main.post(() -> app.say(what));
        }));
    }

    private String version() {
        try {
            return app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException never) {
            return "";
        }
    }

    /** Goes round what there is to choose from with every press. */
    private void choice(LinearLayout card, String sign, int colour, String name, String kept, int usual, int[] values, String[] names) {
        int now = Look.settings(app).getInt(kept, usual), at = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == now) at = i;
        int next = (at + 1) % values.length;
        ImageView both = Look.sign(app, "M8 9.6 L12 5.4 L16 9.6 M8 14.4 L12 18.6 L16 14.4", 17, Look.QUIET);
        TextView[] shown = {null};
        LinearLayout line = option(card, sign, colour, name, names[at], both, () -> {
            Look.settings(app).edit().putInt(kept, values[next]).apply();
            again();
        });
        line.setContentDescription(name + ", " + names[at]);
    }

    /** What to press in Brave, which has a setting of its own for this. */
    static final class BrowserPage extends Page {
        BrowserPage(MainActivity app) {
            super(app);
            LinearLayout all = whole();
            head(all, "In Brave and Chrome");
            LinearLayout in = scroll(all);
            LinearLayout card = card(in);
            String[] steps = {"Open Brave's settings", "Press \"Autofill services\"", "Choose \"another service\"", "Start Brave again"};
            for (int i = 0; i < steps.length; i++) {
                if (i > 0) Look.rule(card, 62);
                LinearLayout line = Look.row(app);
                Look.pad(line, 16, 0, 16, 0);
                TextView number = Look.text(app, "" + (i + 1), 15, true, 0xFFFFFFFF);
                number.setGravity(Gravity.CENTER);
                number.setBackground(Look.round(Look.BLUE, 16));
                Look.margins(Look.add(line, number, 32, 32), 0, 0, 14, 0);
                Look.fill(line, Look.text(app, steps[i], 16, true, Look.TEXT));
                Look.add(card, line, -1, 60);
            }
            for (String[] one : new String[][] {{"Brave", "com.brave.browser"}, {"Chrome", "com.android.chrome"}}) {
                Intent open = app.getPackageManager().getLaunchIntentForPackage(one[1]);
                if (open != null) Look.margins(Look.add(in, Look.button(app, "Open " + one[0], in.getChildCount() == 1, () -> app.visit(open)), -1, 52), 0, 0, 0, 10);
            }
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
                try {
                    done = Core.change(was, now, Core.now());
                } catch (IllegalStateException e) {
                    why = e.getMessage();
                } finally {
                    Arrays.fill(was, (byte) 0);
                    Arrays.fill(now, (byte) 0);
                }
                boolean changed = done;
                String say = why;
                app.main.post(() -> {
                    busy = false;
                    if (!changed) { app.say(say); return; }
                    for (EditText one : new EditText[] {old, first, second}) one.getText().clear();
                    Finger.typed(app);
                    // What a finger opened was the old one's.
                    boolean finger = Finger.on(app);
                    Finger.off(app);
                    app.close(this);
                    app.again();
                    if (finger) Finger.turnOn(app, problem -> app.again());
                    else app.say("Changed.");
                });
            });
        }
    }

    /** What was removed, and can come back. */
    static final class BinPage extends Page {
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
                Look.add(words, Look.text(app, one.optString("name"), 16, true, Look.TEXT), 0, 0);
                String user = one.optString("user");
                Look.margins(Look.add(words, Look.text(app, user.isEmpty() ? one.optBoolean("code") ? "Code" : "Password" : user, 13.5f, false, Look.QUIET), 0, 0), 0, 4, 0, 0);
                Look.fill(line, words);
                TextView back = Look.button(app, "Put back", false, () -> app.tried(() -> {
                    Core.ask("restore", "at", one.optInt("at"), "code", one.optBoolean("code"));
                    app.changed();
                    app.say(one.optString("name") + " is back.");
                }));
                back.setTextSize(14);
                Look.pad(back, 14, 0, 14, 0);
                Look.add(line, back, 0, 38);
                Look.add(card, line, -1, 66);
            }
        }
    }
}
