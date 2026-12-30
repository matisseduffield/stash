package cc.taskbar.stash;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/** All groups, or for one login the ones it's in. */
final class GroupsPage extends Page {
    private static final int LONGEST = 24;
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
            ImageView mark = Look.tile(app, Sign.GROUPS, 38, 22, Look.TEXT);
            Look.margins(Look.add(middle, mark, 80, 80), 0, 60, 0, 20);
            Look.margins(Look.add(middle, Look.text(app, "No groups yet", 19, true, Look.TEXT), 0, 0), 0, 0, 0, 22);
            Look.add(in, middle, -1, 0);
            Look.margins(Look.add(in, Look.button(app, "Make them for me", true, this::sort), -1, 52), 14, 0, 14, 10);
            Look.margins(Look.add(in, Look.button(app, "New group", false, () -> app.go(new One(app, null, of))), -1, 52), 14, 0, 14, 0);
            return;
        }
        if (of == null) {
            folders(in, groups);
            return;
        }
        LinearLayout card = card(in);
        for (int i = 0; i < groups.length(); i++) {
            JSONObject group = groups.optJSONObject(i);
            String name = group.optString("name");
            int colour = colour(group.optJSONArray("rgb"));
            toggle(card, Sign.GROUPS, colour, name, group.optBoolean("has"), on -> {
                boolean done = app.tried(() -> {
                    Core.ask("member", "key", of, "name", name, "on", on);
                    // The switch has shown it already.
                    mine = true;
                    app.changed();
                });
                mine = false;
                // It wasn't kept, so the switch goes back.
                if (!done) again();
            });
        }
    }

    /** Two beside each other, in their own colour, with the first four that are in them. */
    private void folders(LinearLayout in, JSONArray groups) {
        int many = groups.length();
        LinearLayout line = null;
        for (int i = 0; i < many + many % 2; i++) {
            if (i % 2 == 0) {
                line = Look.row(app);
                line.setBaselineAligned(false);
                Look.margins(Look.add(in, line, -1, 0), 0, 0, 0, 12);
            }
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, -1, 1);
            at.leftMargin = i % 2 == 0 ? 0 : Look.dp(12);
            line.addView(i < many ? folder(groups.optJSONObject(i)) : rest(true), at);
        }
        if (many % 2 == 0) Look.add(in, rest(false), -1, 64);
    }

    private View folder(JSONObject group) {
        String name = group.optString("name");
        int colour = colour(group.optJSONArray("rgb")), inside = group.optInt("many");
        LinearLayout out = Look.column(app);
        out.setMinimumHeight(Look.dp(156));
        Look.pad(out, 14, 14, 14, 14);
        out.setBackground(Look.slope(Look.mix(0xFF1B1D1F, colour, .46f), Look.mix(0xFF202325, colour, .13f), 22));
        JSONArray first = group.optJSONArray("first");
        for (int row = 0; row < 2; row++) {
            LinearLayout line = Look.row(app);
            for (int i = 0; i < 2; i++) {
                JSONObject one = first == null ? null : first.optJSONObject(row * 2 + i);
                View box = one == null ? new View(app) : Look.logo(app, one, 27, 44, 13, 0x990D0F10);
                if (one == null) box.setBackground(Look.round(0x300D0F10, 13));
                LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, Look.dp(44), 1);
                at.leftMargin = i == 0 ? 0 : Look.dp(8);
                line.addView(box, at);
            }
            Look.margins(Look.add(out, line, -1, 0), 0, row == 0 ? 0 : 8, 0, 0);
        }
        LinearLayout foot = Look.row(app);
        // Smaller letters rather than a word that's broken in two.
        TextView called = Look.whole(Look.text(app, name, 16, true, Look.TEXT), 2);
        float room = (Look.across(app) - 28 - 12) / 2 - 28 - 8 - Look.wide(Look.text(app, "" + inside, 14.5f, false, Look.TEXT)) - 1, longest = 0;
        for (String word : name.split(" ")) longest = Math.max(longest, called.getPaint().measureText(word) / Look.density);
        if (longest > room) called.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, called.getTextSize() * Math.max(.6f, room / longest));
        Look.fill(foot, called);
        Look.margins(Look.add(foot, Look.text(app, "" + inside, 14.5f, false, 0xB0FFFFFF), 0, 0), 8, 0, 0, 0);
        Look.margins(Look.add(out, foot, -1, 0), 0, 13, 0, 0);
        out.setContentDescription(name + ", " + inside);
        Look.press(out, 22, () -> app.go(new One(app, group, null)));
        return out;
    }

    /** Sorts what isn't in any group yet. As a tile where there's room for one, or else as a wide one under them. */
    private View rest(boolean tile) {
        LinearLayout out = tile ? Look.column(app) : Look.row(app);
        out.setGravity(Gravity.CENTER);
        GradientDrawable edge = Look.round(0, 22);
        edge.setStroke(Look.dp(1.5f), 0xFF34383B);
        out.setBackground(edge);
        Look.margins(Look.add(out, Look.sign(app, Sign.GROUPS, 28, 0xFFB4B8BC), 30, 30), 0, 0, tile ? 0 : 12, tile ? 12 : 0);
        TextView words = Look.whole(Look.text(app, "Sort the rest", 15, true, 0xFFB4B8BC), 2);
        words.setGravity(Gravity.CENTER);
        Look.add(out, words, 0, 0);
        out.setContentDescription("Sort the rest");
        Look.press(out, 22, this::sort);
        return out;
    }

    private void sort() {
        app.tried(() -> {
            int made = Core.<Integer>ask("sort");
            app.changed();
            app.say(made == 0 ? "Nothing more to sort. Stash only knows the well-known sites." : "Sorted into " + made + (made == 1 ? " group." : " groups."));
        });
    }

    /** The group that's called that by now, or null if it's gone. */
    private static JSONObject called(String name) {
        JSONArray groups = Core.ask("groups");
        for (int i = 0; i < groups.length(); i++) if (groups.optJSONObject(i).optString("name").equalsIgnoreCase(name)) return groups.optJSONObject(i);
        return null;
    }

    /** One group: what it's called, its colour and what's in it. */
    static final class One extends Page {
        private String was;
        private View remove;
        private final EditText name;
        /** What's in it, and what was ticked and unticked in here. Only those two are saved, so nothing that came in from the PC since is undone. */
        private final Set<String> in = new HashSet<>(), put = new HashSet<>(), out = new HashSet<>();
        private int colour;
        private final LinearLayout dots;
        private final Members members;
        private JSONArray rows;
        private boolean touched, warned, picked;

        One(MainActivity app, JSONObject group, String with) { this(app, group, with, null); }

        /** What was half made when Stash was left. If the group was removed on the PC meanwhile, it's a new one. */
        One(MainActivity app, JSONObject draft) { this(app, called(draft.optString("was")), null, draft); }

        private One(MainActivity app, JSONObject group, String with, JSONObject draft) {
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
            if (with != null) put.add(with);
            if (draft != null) {
                touched = true;
                picked = draft.optBoolean("picked");
                if (picked || group == null) colour = draft.optInt("colour");
                if (group == null) add(draft, "in", put);
                add(draft, "put", put);
                add(draft, "out", out);
                if (group == null) put.removeAll(out);
            }

            LinearLayout first = card(page);
            name = Look.field(app, "Name", false);
            name.setTextSize(17);
            name.setText(draft == null || draft.optString("name").equals(draft.optString("was")) && group != null ? was : draft.optString("name"));
            Look.pad(name, 18, 0, 18, 0);
            // No more than is kept of it.
            name.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(LONGEST)});
            name.setContentDescription("Name");
            Look.add(first, name, -1, 58);
            Look.rule(first, 18);
            dots = Look.row(app);
            Look.pad(dots, 10, 0, 10, 0);
            Look.add(first, dots, -1, 62);
            dots();

            members = new Members((ScrollView) page.getParent());
            Look.margins(Look.add(page, members, -1, 0), 0, 0, 0, 12);
            again();
            if (group != null) {
                TextView gone = Look.text(app, "Remove the group", 16, true, Look.RED);
                remove = gone;
                gone.setGravity(Gravity.CENTER);
                remove.setBackground(Look.round(0xFF2B2325, 16));
                Look.press(remove, 16, () -> {
                    if (app.pages.contains(this)) app.tried(() -> {
                        Core.ask("ungroup", "name", was);
                        left();
                        app.changed();
                        app.say("The group is gone. What was in it is still here.");
                    });
                });
                Look.add(page, remove, -1, 54);
            }
            name.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void afterTextChanged(android.text.Editable now) { touch(); }
            });
            if (group == null && draft == null) app.main.postDelayed(() -> { if (isAttachedToWindow()) app.showKeys(name); }, Look.SMOOTH);
        }

        private static void add(JSONObject draft, String what, Set<String> to) {
            JSONArray keys = draft.optJSONArray(what);
            for (int i = 0; keys != null && i < keys.length(); i++) to.add(keys.optString(i));
        }

        /** The logos may have other numbers now, and the group may have more in it. */
        @Override void again() {
            rows = Core.rows("", "");
            // Asked for a group that's gone, it would be all there is.
            if (!was.isEmpty() && called(was) != null) {
                in.clear();
                JSONArray has = Core.ask("rows", "search", "", "only", "", "group", was);
                for (int i = 0; i < has.length(); i++) in.add(has.optJSONObject(i).optString("key"));
            } else if (!was.isEmpty()) {
                // Removed on the PC, or called something else there. What's in here is saved as a new one, like a draft of it.
                put.addAll(in);
                put.removeAll(out);
                in.clear();
                out.clear();
                was = "";
                touched = true;
                remove.setVisibility(GONE);
                app.say("This group is gone on your PC. Save to keep it.");
            }
            members.show(true);
        }

        private void touch() {
            touched = true;
            warned = false;
        }

        private boolean has(String key) { return put.contains(key) || in.contains(key) && !out.contains(key); }

        /** The card with everything that can be in it. Only the lines near the screen are there, and move along: thousands at once take seconds. */
        private final class Members extends FrameLayout {
            /** From the top of one line to the next, with what's drawn between them. */
            private final int between = Math.max(1, Look.dp(.7f)), step = Look.dp(58) + between;
            private final ScrollView page;
            private final List<Line> lines = new ArrayList<>();
            private int from, to;

            Members(ScrollView page) {
                super(app);
                this.page = page;
                setBackground(Look.round(Look.CARD, 16));
                setClipToOutline(true);
                page.setOnScrollChangeListener((view, x, y, oldX, oldY) -> show(false));
                // Turned on its side, or with the keyboard gone.
                page.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> post(() -> show(false)));
            }

            @Override protected void onMeasure(int width, int height) {
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(Math.max(0, rows.length() * step - between), MeasureSpec.EXACTLY));
            }

            /** Has the lines that can be seen, and half a screen more on both sides. */
            void show(boolean anew) {
                int screen = getResources().getDisplayMetrics().heightPixels, top = page.getScrollY() - getTop(), many = rows.length();
                int first = Math.min(many, Math.max(0, (top - screen / 2) / step)), end = Math.min(many, Math.max(0, (top + screen * 3 / 2) / step + 1));
                if (!anew && first == from && end == to) return;
                from = first;
                to = end;
                Set<Integer> there = new HashSet<>();
                List<Line> free = new ArrayList<>();
                for (Line line : lines) {
                    if (line.at >= from && line.at < to) there.add(line.at); else free.add(line);
                    if (anew) line.show(line.at);
                }
                for (int at = from; at < to; at++) if (!there.contains(at)) (free.isEmpty() ? new Line() : free.remove(free.size() - 1)).show(at);
                if (!anew) return;
                setVisibility(many == 0 ? GONE : VISIBLE);
                requestLayout();
            }

            private final class Line extends LinearLayout {
                private final LinearLayout line = Look.row(app);
                private final ImageView logo = new ImageView(app), tick = Look.sign(app, Sign.CHECK, 16, 0xFFFFFFFF);
                private final TextView words = Look.text(app, "", 16, true, Look.TEXT);
                private String key;
                private int at;

                Line() {
                    super(app);
                    setOrientation(VERTICAL);
                    Look.rule(this, 64);
                    Look.pad(line, 16, 0, 18, 0);
                    Look.margins(Look.add(line, logo, 32, 32), 0, 0, 16, 0);
                    Look.fill(line, words);
                    Look.add(line, tick, 26, 26);
                    Look.press(line, 16, () -> {
                        if (has(key)) { if (!put.remove(key) || in.contains(key)) out.add(key); }
                        else if (!out.remove(key) || !in.contains(key)) put.add(key);
                        touch();
                        tick();
                    });
                    Look.add(this, line, -1, 58);
                    lines.add(this);
                    Members.this.addView(this, new FrameLayout.LayoutParams(-1, step));
                }

                void show(int at) {
                    this.at = at;
                    JSONObject row = rows.optJSONObject(at);
                    // Fewer than there were.
                    setVisibility(row == null ? GONE : VISIBLE);
                    if (row == null) return;
                    key = row.optString("key");
                    words.setText(row.optString("name"));
                    logo.setImageDrawable(Look.logo(row.isNull("icon") ? null : row.optInt("icon"), row.optString("name"), 32));
                    FrameLayout.LayoutParams place = (FrameLayout.LayoutParams) getLayoutParams();
                    // What's drawn above the first one lies outside the card.
                    place.topMargin = at * step - between;
                    setLayoutParams(place);
                    tick();
                }

                private void tick() {
                    boolean on = has(key);
                    tick.getDrawable().setAlpha(on ? 255 : 0);
                    GradientDrawable back = Look.round(on ? Look.BLUE : 0, 13);
                    if (!on) back.setStroke(Look.dp(1.5f), 0xFF5A5E61);
                    tick.setBackground(back);
                    line.setContentDescription(words.getText() + (on ? ", in it" : ", not in it"));
                }
            }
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
                    picked = true;
                    touch();
                    dots();
                });
                dots.addView(box, new LinearLayout.LayoutParams(0, -1, 1));
            }
        }

        /** Puts it away sealed, for when Stash is opened again. */
        void keep() {
            if (touched) Core.ask("keep draft", "draft", new JSONObject(java.util.Map.of("group", true, "was", was, "name", name.getText().toString(), "colour", colour, "picked", picked, "in", in, "put", put, "out", out)));
        }

        /** Saved or gone, so there's nothing left to keep. */
        private void left() {
            Core.ask("drop draft");
            touched = false;
            app.close(this);
        }

        private void save() {
            // It's on its way out already.
            if (!app.pages.contains(this)) return;
            String now = name.getText().toString();
            boolean fresh = was.isEmpty();
            app.tried(() -> {
                Core.ask("group", "was", was, "name", fresh || !now.equals(was) ? now : null, "colour", fresh || picked ? colour : null, "put", new JSONArray(put), "out", new JSONArray(out));
                left();
                app.changed();
            });
        }

        @Override boolean back() {
            if (!touched || warned) {
                app.tried(() -> Core.ask("drop draft"));
                return false;
            }
            warned = true;
            app.say("Not saved yet. Back again to leave it.");
            return true;
        }
    }
}
