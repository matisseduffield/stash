package cc.taskbar.stash;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** All groups, or for one login the ones it's in. */
final class GroupsPage extends Page {
    private final String of;
    private boolean mine;

    /** `of` is the key of a login to put in groups, or null for the page in the settings. */
    GroupsPage(MainActivity app, String of) {
        super(app);
        this.of = of;
        again();
    }

    static int colour(JSONArray rgb) { return 0xFF000000 | rgb.optInt(0) << 16 | rgb.optInt(1) << 8 | rgb.optInt(2); }

    @Override void again() {
        if (mine) return;
        JSONArray[] all = {null};
        try {
            all[0] = of == null ? Core.ask("groups") : Core.ask("groups", "key", of);
        } catch (IllegalStateException gone) {
            app.main.post(() -> app.close(this));
            return;
        }
        removeAllViews();
        LinearLayout whole = whole();
        head(whole, "Groups", Look.button(app, Sign.PLUS, 24, 0xFFD5D8DA, "New group", () -> app.go(new One(app, null, of))));
        LinearLayout in = scroll(whole);
        JSONArray groups = all[0];
        if (groups.length() == 0) {
            LinearLayout middle = Look.column(app);
            middle.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView mark = Look.sign(app, Sign.GROUPS, 38, 0xFFFFFFFF);
            mark.setBackground(Look.round(Look.PURPLE, 22));
            Look.margins(Look.add(middle, mark, 80, 80), 0, 60, 0, 20);
            Look.margins(Look.add(middle, Look.text(app, "No groups yet", 19, true, Look.TEXT), 0, 0), 0, 0, 0, 22);
            Look.add(in, middle, -1, 0);
            Look.margins(Look.add(in, Look.button(app, "Make them for me", true, this::sort), -1, 52), 14, 0, 14, 10);
            Look.margins(Look.add(in, Look.button(app, "New group", false, () -> app.go(new One(app, null, of))), -1, 52), 14, 0, 14, 0);
            return;
        }
        LinearLayout card = card(in);
        for (int i = 0; i < groups.length(); i++) {
            JSONObject group = groups.optJSONObject(i);
            String name = group.optString("name");
            int colour = Look.mix(colour(group.optJSONArray("rgb")), 0xFF16181A, .18f);
            if (of == null) option(card, Sign.GROUPS, colour, name, "" + group.optInt("many"), go(), () -> app.go(new One(app, group, null)));
            else toggle(card, Sign.GROUPS, colour, name, group.optBoolean("has"), on -> app.tried(() -> {
                Core.ask("member", "key", of, "name", name, "on", on);
                // The switch has shown it already.
                mine = true;
                app.changed();
                mine = false;
            }));
        }
        if (of == null) Look.margins(Look.add(in, Look.button(app, "Sort the rest for me", false, this::sort), -1, 52), 0, 2, 0, 0);
    }

    private void sort() {
        app.tried(() -> {
            int made = Core.<Integer>ask("sort");
            app.changed();
            app.say(made == 0 ? "Nothing more to sort. Stash only knows the well-known sites." : "Sorted into " + made + (made == 1 ? " group." : " groups."));
        });
    }

    /** One group: what it's called, its colour and what's in it. */
    static final class One extends Page {
        private final String was;
        private final EditText name;
        private final Set<String> in = new HashSet<>();
        private int colour;
        private final LinearLayout dots;
        private boolean touched, warned;

        One(MainActivity app, JSONObject group, String with) {
            super(app);
            was = group == null ? "" : group.optString("name");
            LinearLayout all = whole();
            TextView save = Look.button(app, "Save", true, this::save);
            save.setTextSize(15);
            Look.pad(save, 16, 0, 16, 0);
            head(all, group == null ? "New group" : "Group", save);
            LinearLayout page = scroll(all);
            JSONArray groups = Core.ask("groups");
            // The first colour nobody has yet.
            Set<Integer> used = new HashSet<>();
            for (int i = 0; i < groups.length(); i++) used.add(groups.optJSONObject(i).optInt("colour"));
            if (group != null) colour = group.optInt("colour");
            else while (used.contains(colour) && colour < 7) colour++;

            LinearLayout first = card(page);
            name = Look.field(app, "Name", false);
            name.setTextSize(17);
            name.setText(was);
            Look.pad(name, 18, 0, 18, 0);
            name.setContentDescription("Name");
            Look.add(first, name, -1, 58);
            Look.rule(first, 18);
            dots = Look.row(app);
            Look.pad(dots, 10, 0, 10, 0);
            Look.add(first, dots, -1, 62);
            dots();

            JSONArray rows = Core.rows("", "");
            if (!was.isEmpty()) {
                JSONArray has = Core.ask("rows", "search", "", "only", "", "group", was);
                for (int i = 0; i < has.length(); i++) in.add(has.optJSONObject(i).optString("key"));
            }
            if (with != null) in.add(with);
            if (rows.length() > 0) {
                LinearLayout card = card(page);
                for (int i = 0; i < rows.length(); i++) member(card, rows.optJSONObject(i), i);
            }
            if (group != null) {
                TextView remove = Look.text(app, "Remove the group", 16, true, Look.RED);
                remove.setGravity(Gravity.CENTER);
                remove.setBackground(Look.round(0xFF2B2325, 16));
                Look.press(remove, 16, () -> app.tried(() -> {
                    Core.ask("ungroup", "name", was);
                    touched = false;
                    app.close(this);
                    app.changed();
                    app.say("The group is gone. What was in it is still here.");
                }));
                Look.add(page, remove, -1, 54);
            }
            name.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void afterTextChanged(android.text.Editable now) { touch(); }
            });
            if (group == null) app.main.postDelayed(() -> { if (isAttachedToWindow()) app.showKeys(name); }, Look.SMOOTH);
        }

        private void touch() {
            touched = true;
            warned = false;
        }

        private void member(LinearLayout card, JSONObject row, int at) {
            String key = row.optString("key"), called = row.optString("name");
            if (at > 0) Look.rule(card, 64);
            LinearLayout line = Look.row(app);
            Look.pad(line, 16, 0, 18, 0);
            ImageView logo = new ImageView(app);
            logo.setImageDrawable(Look.logo(row.isNull("icon") ? null : row.optInt("icon"), called, 32));
            Look.margins(Look.add(line, logo, 32, 32), 0, 0, 16, 0);
            Look.fill(line, Look.text(app, called, 16, true, Look.TEXT));
            ImageView tick = Look.sign(app, Sign.CHECK, 16, 0xFFFFFFFF);
            Look.add(line, tick, 26, 26);
            Runnable show = () -> {
                boolean on = in.contains(key);
                tick.getDrawable().setAlpha(on ? 255 : 0);
                GradientDrawable back = Look.round(on ? Look.BLUE : 0, 13);
                if (!on) back.setStroke(Look.dp(1.5f), 0xFF5A5E61);
                tick.setBackground(back);
                line.setContentDescription(called + (on ? ", in it" : ", not in it"));
            };
            show.run();
            Look.press(line, 16, () -> {
                if (!in.remove(key)) in.add(key);
                touch();
                show.run();
            });
            Look.add(card, line, -1, 58);
        }

        private void dots() {
            dots.removeAllViews();
            JSONArray colours = Core.ask("colours");
            for (int i = 0; i < colours.length(); i++) {
                int at = i;
                View dot = new View(app);
                GradientDrawable round = Look.round(colour(colours.optJSONArray(i)), 20);
                dot.setBackground(new android.graphics.drawable.InsetDrawable(round, Look.dp(i == colour ? 0 : 4)));
                LinearLayout box = Look.row(app);
                box.setGravity(Gravity.CENTER);
                if (i == colour) {
                    ImageView tick = Look.sign(app, Sign.CHECK, 17, 0xFF16181A);
                    tick.setBackground(round);
                    Look.add(box, tick, 32, 32);
                } else Look.add(box, dot, 30, 30);
                box.setContentDescription("Colour " + (i + 1));
                Look.press(box, 20, () -> {
                    colour = at;
                    touch();
                    dots();
                });
                dots.addView(box, new LinearLayout.LayoutParams(0, -1, 1));
            }
        }

        private void save() {
            app.tried(() -> {
                Core.ask("group", "was", was, "name", name.getText().toString(), "colour", colour, "members", new JSONArray(in));
                touched = false;
                app.close(this);
                app.changed();
            });
        }

        @Override boolean back() {
            if (!touched || warned) return false;
            warned = true;
            app.say("Not saved yet. Back again to leave it.");
            return true;
        }
    }
}
