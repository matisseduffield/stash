package cc.taskbar.stash;

import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Another logo for what's being changed: one of the known ones, a plain drawing in a colour, or a picture of one's own. The form has it right away, but it's only kept once that is saved. */
final class LogosPage extends Page {
    private static final int PICTURE = 256;
    private static final String[] TABS = {"Logos", "Drawings", "Yours"};
    /** Stands for the logo that goes with the name, which comes first among the logos. */
    private static final int NAMED = -1;
    /** Stand for the colours, and for a list without anything of one's own. */
    private static final Object COLOURS = new Object(), NONE = new Object();
    private final EditPage form;
    private final EditText search;
    private final ListView list;
    /** From top to bottom: a title, a line of logos, the colours, or nothing yet. */
    private final List<Object> lines = new ArrayList<>();
    private final ImageView big, small;
    private final View glow, top, bar;
    private final TextView name;
    private final LinearLayout tabs, box;
    private int tab, colour, across = 5;
    /** What's removed with one more press is kept as this. Only for as long as it says so. */
    private String sure;
    private final Runnable calm = this::calm;
    private boolean looking, passed;

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return lines.size(); }
        @Override public Object getItem(int at) { return lines.get(at); }
        @Override public long getItemId(int at) { return at; }
        @Override public boolean isEnabled(int at) { return false; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int at) { return lines.get(at) instanceof int[] ? 0 : 1; }
        @Override public View getView(int at, View old, ViewGroup in) {
            Object line = lines.get(at);
            if (line instanceof int[] some) return logos(old instanceof LinearLayout row ? row : Look.row(app), some);
            return line instanceof String title ? title(title) : line == COLOURS ? colours() : none();
        }
    };

    LogosPage(MainActivity app, EditPage form) {
        super(app);
        this.form = form;
        glow = new View(app);
        addView(glow, Look.at(320, 236, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        LinearLayout whole = whole();
        TextView done = Look.button(app, "Done", true, () -> app.close(this));
        Look.pad(done, 17, 0, 17, 0);
        small = new ImageView(app);
        small.setScaleType(ImageView.ScaleType.CENTER);
        small.setAlpha(0f);
        small.setVisibility(GONE);
        LinearLayout head = head(whole, "Logo", done);
        head.addView(small, 2, new LinearLayout.LayoutParams(Look.dp(36), Look.dp(36)));
        ((LinearLayout.LayoutParams) small.getLayoutParams()).rightMargin = Look.dp(10);

        LinearLayout first = Look.column(app);
        Look.reach(first);
        big = new ImageView(app);
        big.setScaleType(ImageView.ScaleType.CENTER);
        Look.margins(Look.add(first, big, 108, 108), 0, 8, 0, 15);
        name = Look.text(app, "", 20, true, Look.TEXT);
        name.setGravity(Gravity.CENTER);
        Look.add(first, name, -1, 0);
        first.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout mine = Look.row(app);
        mine.setBackground(Look.round(Look.TILE, 13));
        Look.pad(mine, 14, 12, 16, 12);
        Look.margins(Look.add(mine, Look.sign(app, Sign.PICTURE, 19, Look.TEXT), 19, 19), 0, 0, 9, 0);
        TextView use = Look.text(app, "Use my own picture", 14.5f, true, Look.TEXT);
        small(use);
        Look.add(mine, use, 0, 0);
        mine.setContentDescription("Use my own picture");
        Look.press(mine, 13, () -> app.choosePicture(this::picture));
        Look.margins(Look.add(first, mine, 0, 0), 0, 16, 0, 12);
        top = first;
        FrameLayout holder = new FrameLayout(app);
        holder.addView(first, new FrameLayout.LayoutParams(-1, -2));
        View room = new View(app);
        room.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, Look.dp(64)));

        list = new ListView(app);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        Look.pad(list, 14, 0, 14, 24);
        list.addHeaderView(holder, null, false);
        list.addHeaderView(room, null, false);
        list.setAdapter(adapter);

        // The tabs move along with the list until they reach the top, and stay there.
        FrameLayout pinned = new FrameLayout(app);
        pinned.setBackgroundColor(Look.BACK);
        pinned.setClickable(true);
        Look.pad(pinned, 14, 8, 14, 10);
        bar = pinned;
        tabs = Look.row(app);
        tabs.setBackground(Look.round(Look.CARD, 14));
        Look.pad(tabs, 4, 4, 4, 4);
        Look.reach(tabs);
        for (int i = 0; i < TABS.length; i++) tabs.addView(tab(i), new LinearLayout.LayoutParams(0, -1, 1));
        Look.add(tabs, Look.button(app, Sign.SEARCH, 20, Look.QUIET, "Search logos", () -> look(true)), 46, -1);
        pinned.addView(tabs, new FrameLayout.LayoutParams(-1, -1));
        box = Look.row(app);
        Look.reach(box);
        box.setBackground(Look.round(Look.TILE, 14));
        Look.pad(box, 14, 0, 4, 0);
        Look.margins(Look.add(box, Look.sign(app, Sign.SEARCH, 20, Look.QUIET), 20, 20), 0, 0, 12, 0);
        search = Look.field(app, "Search", false);
        Look.fill(box, search);
        Look.add(box, Look.button(app, Sign.CLOSE, 19, Look.QUIET, "Stop searching", () -> look(false)), 42, 42);
        box.setOnClickListener(v -> app.showKeys(search));
        box.setVisibility(GONE);
        pinned.addView(box, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout under = new FrameLayout(app);
        under.addView(list, new FrameLayout.LayoutParams(-1, -1));
        under.addView(pinned, new FrameLayout.LayoutParams(-1, Look.dp(64)));
        Look.fill(whole, under);
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {}
            @Override public void onScroll(android.widget.AbsListView view, int from, int many, int all) { follow(); }
        });
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable now) {
                again();
                list.setSelection(0);
            }
        });
        again();
    }

    /** Large letters stop growing where the words would no longer fit. */
    private static void small(TextView words) { words.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(words.getTextSize(), Look.dp(16.5f))); }

    private View tab(int which) {
        FrameLayout out = new FrameLayout(app);
        View lit = new View(app);
        lit.setBackground(Look.round(0xFF33373A, 11));
        out.addView(lit, new FrameLayout.LayoutParams(-1, -1));
        TextView words = Look.text(app, TABS[which], 14.5f, true, Look.QUIET);
        small(words);
        words.setGravity(Gravity.CENTER);
        out.addView(words, new FrameLayout.LayoutParams(-1, -1));
        out.setContentDescription(TABS[which]);
        Look.press(out, 11, () -> {
            if (tab == which) return;
            calm();
            tab = which;
            light(true);
            again();
            if (passed) list.setSelectionFromTop(1, 0);
        });
        return out;
    }

    /** The one that's on lights up from its middle. */
    private void light(boolean moves) {
        for (int i = 0; i < TABS.length; i++) {
            FrameLayout one = (FrameLayout) tabs.getChildAt(i);
            View lit = one.getChildAt(0);
            lit.animate().cancel();
            lit.setAlpha(i == tab ? 1 : 0);
            lit.setScaleX(1);
            one.setSelected(i == tab);
            ((TextView) one.getChildAt(1)).setTextColor(i == tab ? Look.TEXT : Look.QUIET);
            if (i != tab || !moves || !Look.moves(app)) continue;
            lit.setAlpha(0);
            lit.setScaleX(.5f);
            lit.animate().alpha(1).scaleX(1).setDuration(Look.QUICK).setInterpolator(Look.EASE);
        }
    }

    private void look(boolean on) {
        if (looking == on) return;
        calm();
        looking = on;
        box.setVisibility(on ? VISIBLE : GONE);
        tabs.setVisibility(on ? GONE : VISIBLE);
        // While the keyboard is there the room is for what's found.
        top.setVisibility(on ? GONE : VISIBLE);
        if (on) app.showKeys(search);
        else {
            app.hideKeys();
            search.setText("");
        }
        again();
        list.setSelection(0);
    }

    private void follow() {
        View first = list.getFirstVisiblePosition() == 0 ? list.getChildAt(0) : null;
        int above = first == null || looking ? 0 : Math.max(0, first.getBottom());
        bar.setTranslationY(above);
        glow.setTranslationY(first == null ? -Look.dp(300) : first.getTop());
        glow.setVisibility(looking ? INVISIBLE : VISIBLE);
        boolean now = above < Look.dp(150);
        if (now == passed) return;
        passed = now;
        // It only takes room beside the title while it's there.
        if (now) small.setVisibility(VISIBLE);
        small.animate().alpha(now ? 1 : 0).setDuration(Look.moves(app) ? Look.QUICK : 0).withEndAction(() -> { if (!passed) small.setVisibility(GONE); });
    }

    @Override void again() {
        JSONObject[] found = {null};
        if (!app.tried(() -> found[0] = Core.ask("logos", "search", search.getText().toString(), "colour", colour))) return;
        lines.clear();
        List<Integer> own = numbers(found[0].optJSONArray("own")), logos = numbers(found[0].optJSONArray("logos")), plain = numbers(found[0].optJSONArray("plain"));
        if (looking) {
            boolean looked = !search.getText().toString().trim().isEmpty();
            section("Yours", own);
            section("Logos", logos);
            if (looked) section("Drawings", plain);
            if (lines.isEmpty()) lines.add("Nothing called that");
        } else if (tab == 0) {
            Integer goes = form.goes();
            logos.remove(goes);
            if (goes != null || !form.name().isEmpty() || !form.named) logos.add(0, NAMED);
            section(null, logos);
        } else if (tab == 1) {
            drawings = plain;
            lines.add(COLOURS);
            section(null, plain);
        } else if (own.isEmpty()) lines.add(NONE);
        else {
            section(null, own);
            lines.add("Hold one to remove it");
        }
        light(false);
        shown();
        adapter.notifyDataSetChanged();
    }

    /** What it looks like now. */
    private void shown() {
        form.show(big, 70, 29);
        form.show(small, 24, 11);
        name.setText(form.name().isEmpty() ? "No name yet" : form.name());
        int colour = form.tint() & 0xFFFFFF;
        GradientDrawable light = new GradientDrawable();
        light.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        light.setGradientRadius(Look.dp(118));
        light.setColors(new int[] {0xB0000000 | colour, 0x48000000 | colour, colour});
        light.setDither(true);
        glow.setBackground(light);
    }

    private static List<Integer> numbers(JSONArray of) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; of != null && i < of.length(); i++) out.add(of.optInt(i));
        return out;
    }

    private void section(String title, List<Integer> icons) {
        if (icons.isEmpty()) return;
        if (title != null) lines.add(title);
        for (int i = 0; i < icons.size(); i += across) lines.add(icons.subList(i, Math.min(icons.size(), i + across)).stream().mapToInt(one -> one).toArray());
    }

    private View title(String title) {
        TextView out = Look.text(app, title, 14, true, Look.QUIET);
        Look.pad(out, 6, 10, 0, 10);
        return out;
    }

    /** Nothing of one's own yet, so there's something to press. */
    private View none() {
        LinearLayout out = Look.column(app);
        out.setGravity(Gravity.CENTER_HORIZONTAL);
        out.setBackground(Look.round(Look.CARD, 16));
        Look.pad(out, 20, 24, 20, 20);
        Look.margins(Look.add(out, Look.tile(app, Sign.PICTURE, 28, 16, Look.TEXT), 56, 56), 0, 0, 0, 14);
        TextView words = Look.whole(Look.text(app, "Your own logos end up here", 15.5f, true, Look.TEXT), 3);
        words.setGravity(Gravity.CENTER);
        Look.margins(Look.add(out, words, 0, 0), 0, 0, 0, 18);
        TextView choose = Look.button(app, "Choose a picture", true, () -> app.choosePicture(this::picture));
        boolean wider = Look.tight(app) && Look.wide(choose) > 200 - 28;
        Look.add(out, choose, wider ? -1 : 200, 46);
        return out;
    }

    private View colours() {
        LinearLayout out = Look.row(app);
        JSONArray colours = Core.ask("colours");
        for (int i = 0; i < colours.length(); i++) {
            int at = i;
            GradientDrawable round = Look.round(GroupsPage.colour(colours.optJSONArray(i)), 20);
            ImageView dot = Look.sign(app, i == colour ? Sign.CHECK : "", 16, 0xFF16181A);
            dot.setBackground(new InsetDrawable(round, Look.dp(i == colour ? 0 : 3)));
            LinearLayout box = Look.row(app);
            box.setGravity(Gravity.CENTER);
            Look.add(box, dot, 30, 30);
            box.setContentDescription("Colour " + (i + 1));
            box.setSelected(i == colour);
            Look.press(box, 20, () -> {
                // A drawing that's picked gets the colour too.
                int which = form.fresh() || form.icon == null ? -1 : drawings.indexOf(form.icon);
                colour = at;
                again();
                if (which >= 0 && which < drawings.size()) app.tried(() -> picked(Core.ask("kept", "icon", drawings.get(which)), null));
            });
            out.addView(box, new LinearLayout.LayoutParams(0, Look.dp(48), 1));
        }
        return out;
    }

    private View logos(LinearLayout line, int[] icons) {
        // In the middle, the room below them would push them out at the top.
        line.setGravity(Gravity.TOP);
        while (line.getChildCount() > across) line.removeViewAt(across);
        while (line.getChildCount() < across) {
            ImageView tile = new ImageView(app);
            tile.setScaleType(ImageView.ScaleType.CENTER);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, Look.dp(64), 1);
            at.setMargins(line.getChildCount() == 0 ? 0 : Look.dp(8), 0, 0, Look.dp(8));
            line.addView(tile, at);
        }
        for (int i = 0; i < across; i++) {
            ImageView tile = (ImageView) line.getChildAt(i);
            tile.setVisibility(i < icons.length ? VISIBLE : INVISIBLE);
            if (i >= icons.length) continue;
            int icon = icons[i];
            tile.setOnLongClickListener(null);
            tile.setLongClickable(false);
            GradientDrawable back = Look.round(Look.CARD, 15);
            // Picked by hand or not, it's the same logo.
            boolean on = !form.fresh() && java.util.Objects.equals(form.icon, icon == NAMED ? form.goes() : (Integer) icon);
            if (on) back.setStroke(Look.dp(2), Look.BLUE);
            tile.setSelected(on);
            tile.setBackground(back);
            if (icon == NAMED) {
                Integer goes = form.goes();
                tile.setImageDrawable(goes == null && form.name().isEmpty() ? new Sign(Sign.PICTURE, 24, Look.QUIET) : Look.logo(goes, form.name(), 34));
                tile.setContentDescription("The one for this name");
                Look.press(tile, 15, () -> picked("", null));
                continue;
            }
            tile.setImageDrawable(Look.logo(icon, "", 34));
            tile.setContentDescription(Core.ask("label", "icon", icon));
            Look.press(tile, 15, () -> app.tried(() -> {
                String kept = Core.ask("kept", "icon", icon);
                if (kept.equals(sure)) drop(icon); else picked(kept, null);
            }));
            // Someone's own can go again.
            if (icon >= 40_000 && icon < 50_000) tile.setOnLongClickListener(v -> {
                drop(icon);
                return true;
            });
        }
        return line;
    }

    private void picked(String kept, byte[] picture) {
        if (!app.pages.contains(this)) return;
        calm();
        form.picked(kept, picture);
        shown();
        adapter.notifyDataSetChanged();
        if (!Look.moves(app)) return;
        for (View one : new View[] {big, small}) {
            one.setScaleX(.9f);
            one.setScaleY(.9f);
            one.animate().scaleX(1).scaleY(1).setDuration(Look.QUICK).setInterpolator(Look.EASE);
        }
    }

    /** The drawings as they're shown, in the colour that's on. */
    private List<Integer> drawings = new ArrayList<>();

    private void calm() {
        sure = null;
        app.main.removeCallbacks(calm);
    }

    /** The first time it only says what would change. Their numbers move up when one goes, so the second time it's what it's kept as that counts. */
    private void drop(int icon) {
        app.tried(() -> {
            String kept = Core.ask("kept", "icon", icon);
            boolean yes = kept.equals(sure);
            calm();
            if (yes) {
                app.quiet();
                Core.ask("drop logo", "icon", icon);
                app.changed();
                return;
            }
            int many = Core.<Integer>ask("worn", "icon", icon);
            sure = kept;
            app.main.postDelayed(calm, 3000);
            app.say((many == 0 ? "" : many == 1 ? "1 entry uses it. " : many + " entries use it. ") + "Press again to remove it.");
        });
    }

    /** Android reads the picture, whatever kind it is, and only a small square of it is kept. */
    private void picture(Uri from) {
        form.reading = true;
        app.main.postDelayed(slow, 500);
        // Not where Google Drive is waited for.
        Core.aside.execute(() -> {
            String why = null;
            byte[] made = null;
            try {
                Bitmap read = small(from);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                read.compress(Bitmap.CompressFormat.PNG, 100, out);
                made = out.toByteArray();
                // One that can't be a logo says so now.
                Core.preview(made);
            } catch (IOException e) {
                why = "That picture couldn't be opened.";
            } catch (IllegalStateException e) {
                why = e.getMessage();
            }
            String say = why;
            byte[] picture = made;
            app.main.post(() -> {
                form.reading = false;
                app.main.removeCallbacks(slow);
                // This page may be closed by now. It's the form that wants it.
                if (Core.open() && app.pages.contains(form)) app.tried(() -> {
                    if (say != null) app.say(say);
                    else if (app.pages.contains(this)) picked("", picture);
                    else form.picked("", picture);
                });
            });
        });
    }

    private final Runnable slow = () -> { if (app.pages.contains(this)) app.say("Reading the picture."); };

    private Bitmap small(Uri from) throws IOException {
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.getContentResolver(), from), (decoder, info, source) -> {
                int wide = info.getSize().getWidth(), high = info.getSize().getHeight();
                float much = Math.min(1, PICTURE / (float) Math.max(wide, high));
                decoder.setTargetSize(Math.max(1, Math.round(wide * much)), Math.max(1, Math.round(high * much)));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        } catch (RuntimeException e) {
            throw new IOException(e);
        }
    }

    @Override protected void onSizeChanged(int width, int height, int before, int was) {
        super.onSizeChanged(width, height, before, was);
        int now = Math.max(5, Math.round(width / Look.density / 82));
        if (now == across) return;
        across = now;
        post(() -> { if (Core.open()) again(); });
    }

    @Override void resized() {
        LogosPage now = new LogosPage(app, form);
        now.tab = tab;
        now.colour = colour;
        replace(now);
        now.again();
    }

    @Override boolean back() {
        if (!looking) return false;
        look(false);
        return true;
    }
}
