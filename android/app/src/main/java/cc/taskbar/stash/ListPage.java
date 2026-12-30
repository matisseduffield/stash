package cc.taskbar.stash;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The main page, with two tabs whose names are its title: codes to copy on coloured cards, and a tile for every login, or a line with whose it is for
 * those who'd rather have that. Passwords are never on it, only inside, and usernames only in that list and on the codes.
 */
final class ListPage extends Page {
    private final EditText search;
    private final ListView list;
    private final LinearLayout empty;
    /** With large letters or on a small phone what's on an empty page doesn't fit either. */
    private final ScrollView around;
    private final LinearLayout all;
    private final Name codes, logins;
    private final Glass glass;
    private final ImageView plus, way, clear;
    private final LinearLayout strip;
    /** The groups, to see only one of them. */
    private final HorizontalScrollView groups;
    private final LinearLayout chips;
    private String group = "";
    /** The tab that's open, and how far down each one was. */
    private boolean onLogins;
    /** Lines with usernames instead of tiles. */
    private boolean inLines;
    private final int[] first = new int[2], down = new int[2];
    private float startX, startY;
    private boolean swiping;
    /** What's on the page from top to bottom: a line of cards, a line of tiles or one login. */
    private final List<Object> lines = new ArrayList<>();
    /** All of them are as tall as the ones with a line for whose they are, if there's any with that. */
    private record Cards(List<Item> items, boolean tall) {}
    private record Tiles(List<Item> items, int across) {}
    private record Line(Item item, boolean first, boolean last) {}
    /** With what tells it from another with the same name, mostly whose it is. */
    private record Item(JSONObject row, String name, String apart) {
        String key() { return row.optString("key"); }
        String user() { return row.optString("user"); }
        /** Whose it is, for the line under the name. If that's the same for two, also what does tell them apart. */
        String under() { return user().isEmpty() || apart().isEmpty() || apart().equals(user()) ? user() + (user().isEmpty() ? apart() : "") : user() + ", " + apart(); }
        String said() { return under().isEmpty() ? name : name + ", " + under(); }
        Integer icon() { return row.isNull("icon") ? null : row.optInt("icon"); }
    }
    private String copied;
    private float copiedMuch;
    private final Runnable over = () -> copied(0);
    private long second = -1;
    private int tilesAcross = 3, cardsAcross = 1;
    private final Runnable tick = this::tick;

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return lines.size(); }
        @Override public Object getItem(int at) { return lines.get(at); }
        @Override public long getItemId(int at) { return at; }
        @Override public int getViewTypeCount() { return 4; }
        @Override public int getItemViewType(int at) { return lines.get(at) instanceof Cards cards ? cards.tall ? 3 : 0 : lines.get(at) instanceof Tiles ? 1 : 2; }
        @Override public boolean isEnabled(int at) { return false; }
        @Override public View getView(int at, View old, ViewGroup in) {
            Object line = lines.get(at);
            if (line instanceof Line one) {
                Slip slip = old instanceof Slip there ? there : new Slip(app);
                slip.show(one);
                return slip;
            }
            LinearLayout out = old instanceof LinearLayout row ? row : Look.row(app);
            if (line instanceof Cards cards) fill(out, cards.items, cardsAcross, 10, (Look.sp(14.5f) + Look.sp(29) + (cards.tall ? Look.sp(14) : 0)) / Look.density + (cards.tall ? 50 : 44.5f), () -> new Card(app));
            else if (line instanceof Tiles tiles) fill(out, tiles.items, tilesAcross, 10, 114, () -> new Tile(app));
            return out;
        }
    };

    private interface Makes { Box make(); }

    private void fill(LinearLayout line, List<Item> items, int across, float gap, float high, Makes makes) {
        // The gap is below each one, so in the middle they'd be cut off at the top.
        line.setGravity(Gravity.TOP);
        while (line.getChildCount() < across) {
            Box box = makes.make();
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, Look.dp(high), 1);
            at.setMargins(line.getChildCount() == 0 ? 0 : Look.dp(gap), 0, 0, Look.dp(gap));
            line.addView(box, at);
        }
        for (int i = 0; i < across; i++) {
            Box box = (Box) line.getChildAt(i);
            box.setVisibility(i < items.size() ? VISIBLE : INVISIBLE);
            if (i < items.size()) box.show(items.get(i));
        }
    }

    ListPage(MainActivity app) {
        super(app);
        all = whole();
        // Or the search would have the cursor from the start.
        all.setFocusableInTouchMode(true);
        all.setDefaultFocusHighlightEnabled(false);
        all.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        onLogins = Look.settings(app).getBoolean("logins", false);
        inLines = Look.settings(app).getBoolean("lines", false);
        LinearLayout top = Look.row(app);
        Look.pad(top, 14, 0, 8, 0);
        codes = new Name(app, "Codes", () -> turn(false));
        logins = new Name(app, "Passwords", () -> turn(true));
        Look.add(top, codes, 0, 48);
        Look.add(top, logins, 0, 48);
        top.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1));
        way = Look.button(app, Sign.LINES, 24, 0xFFB4B8BC, "", this::otherWay);
        Look.add(top, way, 48, 48);
        Look.add(top, Look.button(app, Sign.GEAR, 24, 0xFFB4B8BC, "Settings", () -> app.go(new SettingsPage(app))), 48, 48);
        Look.add(all, top, -1, 66);

        strip = Look.column(app);
        Look.pad(strip, 14, 4, 14, 6);
        Look.add(all, strip, -1, 0);
        groups = new HorizontalScrollView(app);
        groups.setHorizontalScrollBarEnabled(false);
        chips = Look.row(app);
        // On the row itself, or the last one would end at the edge.
        Look.pad(chips, 14, 2, 14, 8);
        Look.reach(chips);
        groups.addView(chips);
        Look.add(all, groups, -1, 0);
        FrameLayout middle = new FrameLayout(app);
        list = new ListView(app);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        Look.pad(list, 14, 4, 14, 84);
        list.setAdapter(adapter);
        middle.addView(list, new FrameLayout.LayoutParams(-1, -1));
        empty = Look.column(app);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        around = new ScrollView(app);
        around.setVerticalScrollBarEnabled(false);
        around.setClipToPadding(false);
        // The search lies over the foot of it.
        Look.pad(around, 28, 84, 28, 84);
        around.addView(empty);
        middle.addView(around, new FrameLayout.LayoutParams(-1, -1));

        View fade = new View(app);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x0016181A, Look.BACK}));
        middle.addView(fade, Look.at(-1, 76, Gravity.BOTTOM));
        glass = new Glass(app, list);
        Look.pad(glass, 17, 0, 1, 0);
        Look.margins(Look.add(glass, Look.sign(app, Sign.SEARCH, 20, 0xFFC3C7CA), 20, 20), 0, 0, 11, 0);
        search = Look.field(app, "Search", false);
        search.setHintTextColor(0xFFC3C7CA);
        search.setImeOptions(search.getImeOptions() & ~android.view.inputmethod.EditorInfo.IME_MASK_ACTION | android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        Look.fill(glass, search);
        clear = Look.button(app, "M7 7 L17 17 M17 7 L7 17", 20, 0xFFC3C7CA, "Clear", this::enough);
        Look.add(glass, clear, 42, 48);
        View line = new View(app);
        line.setBackgroundColor(0x2AFFFFFF);
        Look.add(glass, line, 1, 22);
        plus = Look.button(app, Sign.PLUS, 23, Look.TEXT, "New", this::add);
        plus.setForeground(new Look.Grow(plus, Look.dp(23)));
        Look.add(glass, plus, 50, 48);
        Look.reach(glass);
        glass.setOnClickListener(v -> app.showKeys(search));
        middle.addView(glass, place(0));
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) {}
            @Override public void onScroll(AbsListView view, int first, int seen, int all) { glass.invalidate(); }
        });
        Look.fill(all, middle);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable now) {
                again();
                list.setSelection(0);
            }
        });
        codes.set(!onLogins, false);
        logins.set(onLogins, false);
        again();
    }

    /** The search has done what it was for. */
    private void enough() {
        search.setText("");
        all.requestFocus();
        app.hideKeys();
    }

    /** At the foot, where a thumb is. On a tablet or on its side it would be far too wide. */
    private FrameLayout.LayoutParams place(int width) {
        FrameLayout.LayoutParams out = new FrameLayout.LayoutParams(width == 0 ? -1 : Math.min(width - Look.dp(28), Look.dp(480)), Look.dp(48), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        out.setMargins(0, 0, 0, Look.dp(12));
        return out;
    }

    private void add() {
        String name = search.getText().toString();
        app.go(onLogins ? new EditPage(app, null, name) : new ScanPage(app, null));
    }

    /** Opens the other tab, where it was left. */
    private void turn(boolean to) {
        if (to == onLogins) {
            list.smoothScrollToPosition(0);
            return;
        }
        int was = onLogins ? 1 : 0, now = to ? 1 : 0;
        first[was] = list.getFirstVisiblePosition();
        down[was] = top();
        onLogins = to;
        Look.settings(app).edit().putBoolean("logins", to).apply();
        codes.set(!to, true);
        logins.set(to, true);
        again();
        list.setSelectionFromTop(first[now], down[now]);
        for (View one : new View[] {list, empty}) {
            one.animate().cancel();
            one.setAlpha(0);
            one.setScaleX(.97f);
            one.setScaleY(.97f);
            one.animate().alpha(1).scaleX(1).scaleY(1).setInterpolator(Look.EASE).setDuration(Look.SMOOTH);
        }
    }

    /** From tiles to lines with usernames and back, with the same ones on the screen. */
    private void otherWay() {
        int at = list.getFirstVisiblePosition() * (inLines ? 1 : tilesAcross);
        inLines = !inLines;
        Look.settings(app).edit().putBoolean("lines", inLines).apply();
        again();
        list.setSelection(at / (inLines ? 1 : tilesAcross));
        list.animate().cancel();
        list.setAlpha(0);
        list.setScaleX(.97f);
        list.setScaleY(.97f);
        list.animate().alpha(1).scaleX(1).scaleY(1).setInterpolator(Look.EASE).setDuration(Look.SMOOTH);
    }

    /** Large letters or a small phone leave less room for the two names. */
    private void fit() {
        if (getWidth() == 0) return;
        codes.setTextSize(25);
        logins.setTextSize(25);
        float room = getWidth() - Look.dp(14 + 8 + 2 * 48), wide = codes.wide() + logins.wide(), edges = Look.dp(4 * 8);
        if (wide + edges <= room) return;
        // In pixels, as Android doesn't make all letters larger by as much.
        float size = codes.getTextSize() * (room - edges - 2) / wide;
        codes.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        logins.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
    }

    /** A swipe to the side opens the other tab too. */
    @Override public boolean onInterceptTouchEvent(MotionEvent touch) {
        switch (touch.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                startX = touch.getX();
                startY = touch.getY();
                swiping = false;
                if (android.os.SystemClock.uptimeMillis() - came < 400) return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                float side = Math.abs(touch.getX() - startX);
                // The groups go to the side themselves.
                boolean onGroups = groups.getVisibility() == VISIBLE && startY >= groups.getTop() && startY < groups.getBottom();
                swiping = !onGroups && side > Look.dp(24) && side > 2 * Math.abs(touch.getY() - startY);
            }
            default -> {}
        }
        return swiping;
    }

    @Override public boolean onTouchEvent(MotionEvent touch) {
        if (!swiping) return super.onTouchEvent(touch);
        float side = touch.getX() - startX;
        if (touch.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(side) > Look.dp(48) && side < 0 != onLogins) turn(side < 0);
        return true;
    }

    @Override void again() {
        if (list == null) return;
        plus.setContentDescription(onLogins ? "New password" : "New code");
        groups();
        JSONArray[] found = {new JSONArray()};
        app.tried(() -> found[0] = rows(onLogins));
        lines.clear();
        List<Item> items = named(found[0], !onLogins || inLines);
        if (onLogins && inLines) for (int i = 0; i < items.size(); i++) lines.add(new Line(items.get(i), i == 0, i == items.size() - 1));
        else split(items, onLogins ? tilesAcross : cardsAcross, !onLogins);
        way.setVisibility(onLogins && !(lines.isEmpty() && group.isEmpty()) ? VISIBLE : GONE);
        way.setImageDrawable(new Sign(inLines ? Sign.GROUPS : Sign.LINES, 24, 0xFFB4B8BC));
        way.setContentDescription(inLines ? "Show tiles" : "Show a list with usernames");
        clear.setVisibility(search.length() > 0 ? VISIBLE : GONE);
        glass.invalidate();
        adapter.notifyDataSetChanged();
        empty.removeAllViews();
        renewed();
        list.setVisibility(lines.isEmpty() ? GONE : VISIBLE);
        around.setVisibility(lines.isEmpty() ? VISIBLE : GONE);
        if (lines.isEmpty()) nothing();
    }

    /** The question whether Stash may renew itself, once, and later the new version. Nobody has to press that: left alone it goes in once Stash is left. */
    private void renewed() {
        boolean was = strip.getVisibility() == VISIBLE;
        strip.removeAllViews();
        String found = Renew.found(app);
        boolean first = !Renew.asked(app) && !lines.isEmpty(), going = Renew.going();
        strip.setVisibility((first || found != null && (going || !Renew.busy())) && search.length() == 0 ? VISIBLE : GONE);
        if (strip.getVisibility() == GONE) return;
        LinearLayout card = Look.row(app);
        card.setBackground(Look.round(Look.CARD, 18));
        card.setMinimumHeight(Look.dp(74));
        Look.pad(card, 14, 10, first ? 4 : 14, 10);
        if (first) {
            ImageView mark = Look.sign(app, Sign.AGAIN, 21, 0xFFFFFFFF);
            mark.setBackground(Look.round(Look.BLUE, 11));
            Look.margins(Look.add(card, mark, 38, 38), 0, 0, 14, 0);
        } else Look.margins(Look.add(card, new Coming(app), 44, 44), 0, 0, 13, 0);
        LinearLayout words = Look.column(app);
        TextView name = Look.whole(Look.text(app, first ? "Update by itself?" : "Stash " + found, 15.5f, true, Look.TEXT), 3);
        TextView more = Look.words(app, first ? "Asks GitHub once a day" : going ? "Updating. Closes for a moment" : "A new version is out", 13, Look.QUIET);
        Look.add(words, name, 0, 0);
        Look.margins(Look.add(words, more, 0, 0), 0, 4, 0, 0);
        Look.fill(card, words);
        View no = !first ? null : Look.button(app, "M7 7 L17 17 M17 7 L7 17", 19, Look.QUIET, "Not now", () -> {
            Renew.turn(app, false, null);
            again();
        });
        if (!going) {
            TextView yes = Look.button(app, first ? "Turn on" : "Update", true, () -> {
                if (first) Renew.turn(app, true, () -> app.say(Renew.how(app))); else Renew.now(app);
                again();
            });
            if (!first) {
                yes.setBackground(Look.round(Look.BLUE, 12));
                yes.setTextColor(0xFFFFFFFF);
            }
            yes.setTextSize(14.5f);
            Look.pad(yes, 15, 0, 15, 0);
            // With very large letters the button has a line of its own.
            float left = getResources().getDisplayMetrics().widthPixels - Look.dp(28 + 28 + 57 + 10 + 30 + (first ? 32 : 0)) - yes.getPaint().measureText(yes.getText().toString());
            float high = Math.max(38, Look.sp(14.5f) / Look.density * 1.9f);
            if (Math.max(name.getPaint().measureText(name.getText().toString()), more.getPaint().measureText(more.getText().toString())) <= left) Look.margins(Look.add(card, yes, 0, high), 10, 0, 0, 0);
            else {
                if (no != null) Look.add(card, no, 42, 48);
                Look.reach(card);
                LinearLayout both = Look.column(app);
                both.setBackground(card.getBackground());
                card.setBackground(null);
                Look.add(both, card, -1, 0);
                Look.margins(Look.add(both, yes, -1, high), 14, 0, 14, 14);
                no = null;
                card = both;
            }
        }
        if (no != null) Look.add(card, no, 42, 48);
        Look.reach(card);
        Look.add(strip, card, -1, 0);
        if (was || !isLaidOut()) return;
        // It pushes the codes down, so nobody should press the wrong one just then.
        came = android.os.SystemClock.uptimeMillis();
        strip.setAlpha(0);
        strip.animate().alpha(1).setInterpolator(Look.EASE).setDuration(Look.SMOOTH);
    }

    private long came;

    /** The chest, and around it how far the new version is. */
    private static final class Coming extends FrameLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean going = Renew.going();
        private float shown = Renew.part();
        private long last;

        Coming(MainActivity app) {
            super(app);
            setWillNotDraw(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            if (!going) setBackground(Look.round(0xFF0B0C0D, 12));
            addView(new Look.Chest(app), Look.at(going ? 21 : 28, going ? 19.6f : 26.2f, Gravity.CENTER));
        }

        @Override protected void onDraw(Canvas canvas) {
            if (!going) return;
            long now = android.os.SystemClock.uptimeMillis();
            // Android's own part at the end takes a few seconds and says nothing, so the ring slows down there instead of standing still.
            float to = Renew.part() >= .9f ? .985f : Renew.part(), wait = Renew.part() >= .9f ? 2200 : 160;
            if (last != 0) shown += (to - shown) * (1 - (float) Math.exp((last - now) / wait));
            last = now;
            float half = Look.dp(1.5f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(half * 2);
            paint.setColor(0x1CFFFFFF);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f - half, paint);
            paint.setColor(Look.BLUE);
            if (shown > .004f) canvas.drawArc(half, half, getWidth() - half, getHeight() - half, -90, 360 * shown, false, paint);
            if (Renew.going()) postInvalidateOnAnimation();
        }
    }

    private JSONArray rows(boolean logins) {
        String looked = search.getText().toString();
        return group.isEmpty() ? Core.rows(looked, logins ? "passwords" : "codes") : Core.ask("rows", "search", looked, "only", logins ? "passwords" : "codes", "group", group);
    }

    /** While something is looked for it's looked for everywhere. */
    private void groups() {
        JSONArray[] all = {new JSONArray()};
        app.tried(() -> all[0] = Core.ask("groups"));
        List<String> names = new ArrayList<>(List.of(""));
        List<Integer> colours = new ArrayList<>(List.of(0xFFD5D8DA));
        for (int i = 0; i < all[0].length(); i++) {
            JSONObject one = all[0].optJSONObject(i);
            if (one.optInt("many") == 0) continue;
            names.add(one.optString("name"));
            colours.add(GroupsPage.colour(one.optJSONArray("rgb")));
        }
        boolean looked = search.length() > 0;
        if (looked || !names.contains(group)) group = "";
        groups.setVisibility(looked || names.size() == 1 ? GONE : VISIBLE);
        boolean same = chips.getChildCount() == names.size();
        for (int i = 0; same && i < names.size(); i++) same = ((Chip) chips.getChildAt(i)).is(names.get(i), colours.get(i));
        if (!same) chips.removeAllViews();
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (!same) Look.margins(Look.add(chips, new Chip(app, name, colours.get(i), () -> only(name)), 0, 40), i == 0 ? 0 : 8, 0, 0, 0);
            ((Chip) chips.getChildAt(i)).set(name.equals(group), same);
        }
    }

    private void only(String name) {
        group = name.equals(group) ? "" : name;
        again();
        list.setSelection(0);
        for (View one : new View[] {list, empty}) {
            one.animate().cancel();
            one.setAlpha(0);
            one.animate().alpha(1).setDuration(Look.QUICK);
        }
    }

    private void split(List<Item> items, int across, boolean cards) {
        boolean tall = cards && items.stream().anyMatch(one -> !one.under().isEmpty());
        for (int i = 0; i < items.size(); i += across) {
            List<Item> some = items.subList(i, Math.min(items.size(), i + across));
            lines.add(cards ? new Cards(some, tall) : new Tiles(some, across));
        }
    }

    /** Two with the same name get a number, if nothing else tells them apart. The tiles don't say whose they are, that's only told inside. */
    private static List<Item> named(JSONArray rows, boolean tells) {
        Map<String, Integer> many = new HashMap<>(), so = new HashMap<>();
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            out.add(new Item(row, row.optString("name"), tells ? row.optString("apart") : ""));
            if (out.get(i).apart.isEmpty()) many.merge(out.get(i).name, 1, Integer::sum);
        }
        out.replaceAll(one -> !one.apart.isEmpty() || many.get(one.name) == 1 ? one : new Item(one.row, one.name + " " + so.merge(one.name, 1, Integer::sum), ""));
        return out;
    }

    /** An empty page has something to press. */
    private void nothing() {
        String name = search.getText().toString().trim();
        boolean looked = !name.isEmpty();
        if (!group.isEmpty()) {
            Look.margins(Look.add(empty, title(onLogins ? "No passwords in " + group : "No codes in " + group), 0, 0), 0, 24, 0, 22);
            offer(onLogins ? "Look in Codes" : "Look in Passwords", true, () -> turn(!onLogins));
            offer("Show all", false, () -> only(""));
            return;
        }
        int[] other = {0};
        app.tried(() -> other[0] = rows(!onLogins).length());
        ImageView mark = Look.sign(app, looked ? Sign.SEARCH : onLogins ? Sign.KEY : Sign.CLOCK, 38, 0xFFFFFFFF);
        mark.setBackground(Look.round(looked ? Look.GREY : onLogins ? Look.BLUE : Look.ORANGE, 22));
        Look.margins(Look.add(empty, mark, 80, 80), 0, 0, 0, 20);
        Look.margins(Look.add(empty, title(looked ? "Not in here" : onLogins ? "No passwords yet" : "No codes yet"), 0, 0), 0, 0, 0, 22);
        if (looked && other[0] > 0) offer(onLogins ? "Look in Codes" : "Look in Passwords", true, () -> turn(!onLogins));
        else if (onLogins) offer(looked ? "Add \"" + name + "\"" : "Add a password", true, () -> app.go(new EditPage(app, null, name)));
        else offer("Scan a code", true, () -> app.go(new ScanPage(app, null)));
        if (!looked && other[0] == 0) offer("Bring passwords in", false, () -> app.go(new BringPage(app)));
        if (!looked && other[0] == 0) offer("Link my PC", false, () -> app.go(new PcPage(app, null)));
    }

    private TextView title(String words) {
        TextView out = Look.whole(Look.text(app, words, 19, true, Look.TEXT), 3);
        out.setGravity(Gravity.CENTER);
        return out;
    }

    private void offer(String words, boolean main, Runnable action) { Look.margins(Look.add(empty, Look.button(app, words, main, action), -1, 52), 0, 0, 0, 10); }

    private void open(Item item) { app.go(new EntryPage(app, item.key())); }

    private void copy(Item item) {
        app.tried(() -> {
            Clip.copy(app, item.row.optString("code"));
            // This one is used up with that.
            if (item.row.optLong("period") == 0) Core.ask("next", "key", item.key());
            if (item.row.optLong("period") == 0) fresh(item, Core.<JSONObject>ask("entry", "key", item.key()).optString("code"));
            Core.used(item.key());
            // It has no tile to open it with. Once is enough to know that.
            if (!item.row.optBoolean("login") && !Look.settings(app).getBoolean("held", false)) {
                Look.settings(app).edit().putBoolean("held", true).apply();
                app.say("Hold it to open it.");
            }
            copied = item.key();
            Look.tick(this, this::copied, over);
            announceForAccessibility("Code copied");
        });
    }

    private void copied(float much) {
        copiedMuch = much;
        touch();
    }

    private static void fresh(Item item, String code) {
        try {
            item.row.put("code", code);
        } catch (JSONException never) {
            throw new IllegalStateException(never);
        }
    }

    /** Draws the codes that can be seen again. */
    private void touch() {
        glass.invalidate();
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i) instanceof LinearLayout line && line.getChildCount() > 0 && line.getChildAt(0) instanceof Card) for (int j = 0; j < line.getChildCount(); j++) line.getChildAt(j).invalidate();
        }
    }

    private void tick() {
        // Nothing has to run while nobody can see it.
        if (!app.seen) return;
        if (Core.slow || CheckPage.busy) {
            postDelayed(tick, 100);
            return;
        }
        if (!Core.open()) return;
        long now = Core.now() / 1000;
        if (now != second) {
            boolean turned = false;
            for (Object line : lines) if (line instanceof Cards cards) for (Item item : cards.items) {
                long period = item.row.optLong("period");
                turned |= period > 0 && now / period != second / period;
            }
            second = now;
            // Only the numbers change, and nothing moves under a finger.
            if (turned) app.tried(() -> {
                JSONArray fresh = rows(false);
                Map<String, String> codes = new HashMap<>();
                for (int i = 0; i < fresh.length(); i++) codes.put(fresh.optJSONObject(i).optString("key"), fresh.optJSONObject(i).optString("code"));
                for (Object line : lines) if (line instanceof Cards cards) for (Item item : cards.items) {
                    if (codes.containsKey(item.key())) fresh(item, codes.get(item.key()));
                }
            });
        }
        if (!onLogins && !lines.isEmpty() && isShown()) touch();
        postDelayed(tick, 100);
    }

    @Override protected void onSizeChanged(int width, int height, int before, int was) {
        super.onSizeChanged(width, height, before, was);
        post(() -> {
            fit();
            glass.setLayoutParams(place(width));
        });
        // A tablet or a phone on its side has room for more.
        float room = width / Look.density;
        int tiles = tiles(room), cards = Math.max(1, Math.round(room / 410));
        if (tiles == tilesAcross && cards == cardsAcross) return;
        tilesAcross = tiles;
        cardsAcross = cards;
        post(() -> {
            int other = onLogins ? 0 : 1, seen = list.getFirstVisiblePosition(), top = top();
            boolean same = onLogins && inLines;
            int at = before(same ? seen : mostly(seen, top)), there = mostly(first[other], down[other]) * (onLogins ? cardsWere : tilesWere);
            // Lines made for another width can't be used again.
            list.setAdapter(adapter);
            if (!Core.open()) return;
            again();
            list.setSelectionFromTop(line(at), same ? top : 0);
            // The other tab too, for when that's opened again.
            if (onLogins || !inLines) {
                first[other] = there / (onLogins ? cardsAcross : tilesAcross);
                down[other] = 0;
            }
            cardsWere = cardsAcross;
            tilesWere = tilesAcross;
        });
    }

    /** How many tiles fit beside each other. Very large letters need wider ones, or little would be left of the names. */
    private static int tiles(float room) {
        int out = Math.max(3, Math.round(room / 137));
        float letter = Look.sp(13.5f) / Look.density;
        return letter < 13.5f * 1.4f ? out : Math.max(2, Math.min(out, (int) ((room - 28 + 10) / (letter * 5 + 12 + 10))));
    }

    /** How many were beside each other when the places in the two tabs were written down. */
    private int tilesWere = 3, cardsWere = 1;

    /** The first line that's really seen, as of the one above it there may only be the edge. */
    private static int mostly(int line, int top) { return top < -Look.dp(50) ? line + 1 : line; }

    /** How many logins or codes come before that line. */
    private int before(int line) {
        int out = 0;
        for (int i = 0; i < Math.min(line, lines.size()); i++) out += many(lines.get(i));
        return out;
    }

    /** The line that one is on. */
    private int line(int item) {
        for (int i = 0; i < lines.size(); i++) if ((item -= many(lines.get(i))) < 0) return i;
        return 0;
    }

    private static int many(Object line) { return line instanceof Cards cards ? cards.items.size() : line instanceof Tiles tiles ? tiles.items.size() : 1; }

    /** How far the first line that's seen is from where the list begins. */
    private int top() { return list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop() - list.getPaddingTop(); }

    /** Made anew with all it was on. */
    @Override void resized() {
        int at = before(mostly(list.getFirstVisiblePosition(), top()));
        ListPage now = new ListPage(app);
        replace(now);
        now.group = group;
        if (search.length() > 0) now.search.setText(search.getText()); else now.again();
        now.list.setSelection(now.line(at));
    }

    @Override void wake() {
        removeCallbacks(tick);
        post(tick);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        wake();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override boolean back() {
        if (search.length() == 0) return false;
        enough();
        return true;
    }

    private abstract static class Box extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint letters = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        Item item;
        Drawable logo;

        Box(Context context) { super(context); }

        abstract void show(Item item);

        void words(Canvas canvas, String what, float x, float y, float room, float size, boolean strong, int colour) {
            letters.setTypeface(strong ? Look.bold : Look.medium);
            letters.setTextSize(Look.sp(size));
            letters.setColor(colour);
            canvas.drawText(TextUtils.ellipsize(what, letters, room, TextUtils.TruncateAt.END).toString(), x, y, letters);
        }

        /** Cut in the middle if it's too long, as two of them often begin the same. */
        void under(Canvas canvas, float x, float y, float room) {
            letters.setTypeface(Look.medium);
            letters.setTextSize(Look.sp(14));
            letters.setColor(0xFFC3C7CA);
            canvas.drawText(TextUtils.ellipsize(item.under(), letters, room, TextUtils.TruncateAt.MIDDLE).toString(), x, y, letters);
        }
    }

    /** A code on the colour of whose it is. A press copies it, holding it opens the entry. */
    private final class Card extends Box {
        Card(Context context) {
            super(context);
            Look.press(this, 18, () -> copy(item));
            setOnLongClickListener(v -> {
                open(item);
                return true;
            });
        }

        @Override void show(Item now) {
            item = now;
            logo = Look.logo(now.icon(), now.name, 40);
            setBackground(Look.slope(Look.tint(now.icon(), now.row.optString("name")), 0xFF25282B, 18));
            setContentDescription("Copy the code for " + now.said());
            Look.does(this, "Copy", "Open");
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (item == null) return;
            float edge = Look.dp(20), left = Look.dp(78), much = item.key().equals(copied) ? copiedMuch : 0;
            int size = Look.dp(40), top = (getHeight() - size) / 2;
            logo.setBounds((int) edge, top, (int) edge + size, top + size);
            logo.draw(canvas);
            Look.ring(canvas, paint, letters, getWidth() - Look.dp(37), getHeight() / 2f, Look.dp(15), item.row.optLong("period"), much);
            float whose = item.under().isEmpty() ? 0 : Look.density * 5.5f + Look.sp(14), spare = getHeight() - (Look.density * 44.5f + Look.sp(14.5f) + Look.sp(29) + whose);
            float most = getWidth() - left - Look.dp(66), first = spare / 2 + Look.density * 17.5f + Look.sp(14.5f), second = first + whose + Look.density * 4 + Look.sp(29);
            if (much < 1) words(canvas, item.name, left, first, most, 14.5f, true, Look.mix(Look.TEXT, Look.TEXT & 0xFFFFFF, much));
            if (whose > 0) under(canvas, left, first + whose, most);
            if (much > 0) {
                letters.setTypeface(Look.medium);
                letters.setTextSize(Look.sp(14.5f));
                letters.setColor(Look.mix(0x007FE0A2, 0xFF7FE0A2, much));
                canvas.drawText("Copied", left, first, letters);
            }
            String code = Look.spaced(item.row.optString("code"));
            letters.setTypeface(Look.bold);
            letters.setTextSize(Look.sp(29));
            letters.setColor(Look.TEXT);
            letters.setLetterSpacing(.02f);
            float wide = letters.measureText(code);
            if (wide > most) letters.setTextSize(letters.getTextSize() * most / wide);
            canvas.drawText(code, left, second, letters);
            letters.setLetterSpacing(0);
        }
    }

    /** A login: its logo and its name, to open. */
    private final class Tile extends Box {
        Tile(Context context) {
            super(context);
            setBackground(Look.round(Look.CARD, 17));
            Look.press(this, 17, () -> open(item));
        }

        @Override void show(Item now) {
            item = now;
            logo = Look.logo(now.icon(), now.name, 42);
            setContentDescription(now.name);
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (item == null) return;
            int size = Look.dp(42), left = (getWidth() - size) / 2, top = Look.dp(22);
            logo.setBounds(left, top, left + size, top + size);
            logo.draw(canvas);
            letters.setTextAlign(Paint.Align.CENTER);
            words(canvas, item.name, getWidth() / 2f, Look.dp(91), getWidth() - Look.dp(12), 13.5f, true, 0xFFD5D8DA);
        }
    }

    /** A login with whose it is under its name, to open. All of them lie on one card, with a thin line in between. */
    private final class Slip extends Box {
        private final android.graphics.Path card = new android.graphics.Path();
        private boolean first, last;

        Slip(Context context) {
            super(context);
            // With the phone's largest letters two lines need more.
            setLayoutParams(new AbsListView.LayoutParams(-1, Math.max(Look.dp(66), Math.round(Look.sp(16.5f) + Look.sp(20.5f)) + Look.dp(28))));
            Look.press(this, 18, () -> open(item));
        }

        void show(Line line) {
            first = line.first;
            last = line.last;
            show(line.item);
        }

        @Override void show(Item now) {
            item = now;
            logo = Look.logo(now.icon(), now.name, 38);
            setContentDescription(now.said());
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (item == null) return;
            float wide = getWidth(), high = getHeight(), up = first ? Look.dp(18) : 0, low = last ? Look.dp(18) : 0, left = Look.dp(70);
            card.rewind();
            card.addRoundRect(0, 0, wide, high, new float[] {up, up, up, up, low, low, low, low}, android.graphics.Path.Direction.CW);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Look.CARD);
            canvas.drawPath(card, paint);
            if (!first) {
                paint.setColor(Look.LINE);
                canvas.drawRect(left, 0, wide, Math.max(1, Look.dp(1) / 2), paint);
            }
            int size = Look.dp(38), top = (int) (high - size) / 2;
            logo.setBounds(Look.dp(16), top, Look.dp(16) + size, top + size);
            logo.draw(canvas);
            float x = wide - Look.dp(22), y = high / 2;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Look.dp(2));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFF6D7277);
            canvas.drawLine(x - Look.dp(5), y - Look.dp(5), x, y, paint);
            canvas.drawLine(x - Look.dp(5), y + Look.dp(5), x, y, paint);
            float room = wide - left - Look.dp(42);
            boolean alone = item.under().isEmpty();
            float name = y + (alone ? Look.sp(16.5f) * .36f : -Look.sp(3.5f));
            words(canvas, item.name, left, name, room, 16.5f, true, Look.TEXT);
            if (!alone) words(canvas, item.under(), left, name + Look.sp(20.5f), room, 14, false, Look.QUIET);
        }
    }

    /** One group above the list, with a dot in its colour. The highlight grows from the middle. */
    private static final class Chip extends LinearLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String name;
        private final int colour;
        private final TextView words;
        private float much;
        private boolean on;

        Chip(Context context, String name, int colour, Runnable action) {
            super(context);
            this.name = name;
            this.colour = colour;
            setGravity(Gravity.CENTER);
            setWillNotDraw(false);
            setBackground(Look.round(Look.CARD, 13));
            Look.pad(this, name.isEmpty() ? 18 : 14, 0, name.isEmpty() ? 18 : 16, 0);
            if (!name.isEmpty()) {
                View dot = new View(context);
                dot.setBackground(Look.round(colour, 5));
                Look.margins(Look.add(this, dot, 10, 10), 0, 0, 9, 0);
            }
            words = Look.text(context, name.isEmpty() ? "All" : name, 14.5f, true, Look.QUIET);
            Look.add(this, words, 0, 0);
            words.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            setContentDescription(name.isEmpty() ? "All groups" : name + " group");
            Look.press(this, 13, action);
        }

        boolean is(String name, int colour) { return this.name.equals(name) && this.colour == colour; }

        void set(boolean to, boolean moves) {
            if (to == on && moves) return;
            on = to;
            setSelected(to);
            ValueAnimator moving = ValueAnimator.ofFloat(much, to ? 1 : 0).setDuration(moves ? Look.QUICK : 0);
            moving.setInterpolator(Look.EASE);
            moving.addUpdateListener(a -> {
                much = (float) a.getAnimatedValue();
                words.setTextColor(Look.mix(Look.QUIET, Look.TEXT, much));
                invalidate();
            });
            moving.start();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (much > 0) {
                float x = getWidth() * (1 - much) * .16f, y = getHeight() * (1 - much) * .16f, round = Look.dp(13);
                paint.setColor(Look.mix(0x003A3E42, 0xFF3A3E42, much));
                canvas.drawRoundRect(x, y, getWidth() - x, getHeight() - y, round, round, paint);
            }
            super.onDraw(canvas);
        }
    }

    /** One of the two names at the top. The one that's open is white. */
    private static final class Name extends TextView {
        private float much;
        private ValueAnimator moving;

        Name(Context context, String name, Runnable action) {
            super(context);
            setText(name);
            setTypeface(Look.bold);
            setTextSize(25);
            setIncludeFontPadding(false);
            setSingleLine();
            setGravity(Gravity.CENTER);
            Look.pad(this, 8, 0, 8, 0);
            setContentDescription(name + " tab");
            Look.press(this, 13, action);
        }

        float wide() { return getPaint().measureText(getText().toString()); }

        void set(boolean on, boolean moves) {
            setSelected(on);
            if (moving != null) moving.cancel();
            moving = ValueAnimator.ofFloat(much, on ? 1 : 0).setDuration(moves ? Look.SMOOTH : 0);
            moving.setInterpolator(Look.EASE);
            moving.addUpdateListener(a -> {
                much = (float) a.getAnimatedValue();
                setTextColor(Look.mix(0xFF70767B, Look.TEXT, much));
            });
            moving.start();
        }
    }

    /** A row of frosted glass over the list. What's under it is drawn once more, very small, blurred and made large again. */
    private static final class Glass extends LinearLayout {
        /** How many of the small picture's dots there are more on every side, for the blur. */
        private static final int EDGE = 9, FAR = 3;
        private final View under;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), tint = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix place = new Matrix();
        private Bitmap small;
        private BitmapShader shader;
        private int[] dots, more;

        Glass(Context context, View under) {
            super(context);
            this.under = under;
            setGravity(Gravity.CENTER_VERTICAL);
            setWillNotDraw(false);
            setElevation(Look.dp(6));
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline outline) { outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), view.getHeight() / 2f); }
            });
            ColorMatrix strong = new ColorMatrix();
            strong.setSaturation(1.7f);
            paint.setColorFilter(new ColorMatrixColorFilter(strong));
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(1, Look.dp(1)));
        }

        @Override protected void onSizeChanged(int width, int height, int before, int was) {
            super.onSizeChanged(width, height, before, was);
            if (width == 0 || height == 0) return;
            float step = Look.dp(3);
            small = Bitmap.createBitmap((int) Math.ceil(width / step) + 2 * EDGE, (int) Math.ceil(height / step) + 2 * EDGE, Bitmap.Config.ARGB_8888);
            dots = new int[small.getWidth() * small.getHeight()];
            more = new int[dots.length];
            shader = new BitmapShader(small, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            place.setScale(step, step);
            place.postTranslate(-EDGE * step, -EDGE * step);
            shader.setLocalMatrix(place);
            tint.setShader(new LinearGradient(0, 0, 0, height, 0xA83A3E41, 0xA82B2F32, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(0, 0, 0, height, 0x40FFFFFF, 0x1CFFFFFF, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas canvas) {
            if (small == null) return;
            float step = Look.dp(3), round = getHeight() / 2f, line = rim.getStrokeWidth() / 2;
            small.eraseColor(Look.BACK);
            if (under.getVisibility() == VISIBLE) {
                Canvas on = new Canvas(small);
                on.scale(1 / step, 1 / step);
                on.translate(EDGE * step - getLeft() + under.getLeft(), EDGE * step - getTop() + under.getTop());
                under.draw(on);
            }
            blur();
            // Told anew, or it would keep the picture from before.
            shader = new BitmapShader(small, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setLocalMatrix(place);
            paint.setShader(shader);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), round, round, paint);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), round, round, tint);
            canvas.drawRoundRect(line, line, getWidth() - line, getHeight() - line, round - line, round - line, rim);
        }

        /** Three times the middle of what's around looks like real frosted glass. */
        private void blur() {
            int wide = small.getWidth(), high = small.getHeight();
            small.getPixels(dots, 0, wide, 0, 0, wide, high);
            for (int i = 0; i < 3; i++) {
                along(dots, more, wide, high, 1, wide);
                along(more, dots, high, wide, wide, 1);
            }
            small.setPixels(dots, 0, wide, 0, 0, wide, high);
        }

        private static void along(int[] from, int[] to, int length, int lines, int next, int down) {
            int all = 2 * FAR + 1;
            for (int line = 0; line < lines; line++) {
                int start = line * down, red = 0, green = 0, blue = 0;
                for (int i = -FAR; i <= FAR; i++) {
                    int one = from[start + Math.max(0, Math.min(length - 1, i)) * next];
                    red += one >> 16 & 255;
                    green += one >> 8 & 255;
                    blue += one & 255;
                }
                for (int i = 0; i < length; i++) {
                    to[start + i * next] = 0xFF000000 | red / all << 16 | green / all << 8 | blue / all;
                    int come = from[start + Math.min(length - 1, i + FAR + 1) * next], go = from[start + Math.max(0, i - FAR) * next];
                    red += (come >> 16 & 255) - (go >> 16 & 255);
                    green += (come >> 8 & 255) - (go >> 8 & 255);
                    blue += (come & 255) - (go & 255);
                }
            }
        }
    }
}
