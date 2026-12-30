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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** Another logo for what's being changed: one of the known ones, a plain drawing in a colour, or a picture of one's own. Nothing is kept until that is saved. */
final class LogosPage extends Page {
    private static final int PICTURE = 256;
    /** Stand for the places to press among the logos. */
    private static final int NAMED = -1, ADD = -2;
    /** Gets what the one that was picked is kept as, or nothing to go by the name, and a picture if it's a new one. */
    private final BiConsumer<String, byte[]> then;
    private final EditText search;
    private final ListView list;
    /** From top to bottom: a title, a line of logos, or the colours. */
    private final List<Object> lines = new ArrayList<>();
    private int colour, across = 5, sure = -1;
    private boolean all;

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
            return line instanceof String title ? title(title) : colours();
        }
    };

    LogosPage(MainActivity app, BiConsumer<String, byte[]> then) {
        super(app);
        this.then = then;
        LinearLayout whole = whole();
        head(whole, "Logo");
        LinearLayout box = Look.row(app);
        box.setBackground(Look.round(Look.TILE, 15));
        Look.pad(box, 15, 0, 15, 0);
        Look.margins(Look.add(box, Look.sign(app, Sign.SEARCH, 21, Look.QUIET), 21, 21), 0, 0, 12, 0);
        search = Look.field(app, "Search", false);
        Look.fill(box, search);
        box.setOnClickListener(v -> app.showKeys(search));
        Look.margins(Look.add(whole, box, -1, 48), 14, 6, 14, 8);
        list = new ListView(app);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        Look.pad(list, 14, 4, 14, 24);
        list.setAdapter(adapter);
        Look.fill(whole, list);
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

    @Override void again() {
        JSONObject[] found = {null};
        if (!app.tried(() -> found[0] = Core.ask("logos", "search", search.getText().toString(), "colour", colour))) return;
        boolean looked = !search.getText().toString().trim().isEmpty();
        lines.clear();
        List<Integer> own = new ArrayList<>();
        if (!looked) own.addAll(List.of(NAMED, ADD));
        own.addAll(numbers(found[0].optJSONArray("own")));
        section("Yours", own, 0);
        List<Integer> logos = numbers(found[0].optJSONArray("logos")), plain = numbers(found[0].optJSONArray("plain"));
        if (looked) section("Logos", logos, 0);
        if (!plain.isEmpty()) {
            section("Drawings", plain, looked || all ? 0 : 2);
            for (int i = 0; i < lines.size(); i++) if ("Drawings".equals(lines.get(i))) lines.add(i + 1, (Runnable) () -> {});
        }
        if (!looked) section("Logos", logos, 0);
        if (lines.isEmpty()) lines.add("Nothing called that");
        adapter.notifyDataSetChanged();
    }

    private static List<Integer> numbers(JSONArray of) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; of != null && i < of.length(); i++) out.add(of.optInt(i));
        return out;
    }

    private void section(String title, List<Integer> icons, int most) {
        if (icons.isEmpty()) return;
        lines.add(title);
        for (int i = 0, line = 0; i < icons.size() && (most == 0 || line < most); i += across, line++) lines.add(icons.subList(i, Math.min(icons.size(), i + across)).stream().mapToInt(one -> one).toArray());
    }

    private View title(String title) {
        LinearLayout out = Look.row(app);
        Look.pad(out, 6, 10, 0, 8);
        Look.fill(out, Look.text(app, title, 14, true, Look.QUIET));
        if (title.equals("Drawings") && !all && search.length() == 0) {
            android.widget.TextView more = Look.text(app, "Show all", 14, true, Look.QUIET);
            Look.pad(more, 12, 8, 12, 8);
            Look.press(more, 10, () -> {
                all = true;
                again();
            });
            Look.add(out, more, 0, 0);
        }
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
            Look.press(box, 20, () -> {
                colour = at;
                again();
            });
            out.addView(box, new LinearLayout.LayoutParams(0, Look.dp(48), 1));
        }
        return out;
    }

    private View logos(LinearLayout line, int[] icons) {
        while (line.getChildCount() > across) line.removeViewAt(across);
        while (line.getChildCount() < across) {
            ImageView tile = new ImageView(app);
            tile.setScaleType(ImageView.ScaleType.CENTER);
            tile.setBackground(Look.round(Look.CARD, 15));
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
            if (icon == NAMED || icon == ADD) {
                tile.setImageDrawable(new Sign(icon == ADD ? Sign.PLUS : Sign.AGAIN, 24, icon == ADD ? 0xFF7FB0FF : 0xFFD5D8DA));
                tile.setContentDescription(icon == ADD ? "A picture of mine" : "Pick it by the name");
                Look.press(tile, 15, icon == ADD ? () -> app.choosePicture(this::picture) : () -> picked("", null));
                continue;
            }
            tile.setImageDrawable(Look.logo(icon, "", 34));
            tile.setContentDescription(Core.ask("label", "icon", icon));
            Look.press(tile, 15, () -> app.tried(() -> picked(Core.ask("kept", "icon", icon), null)));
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
        app.close(this);
        then.accept(kept, picture);
    }

    private void drop(int icon) {
        if (sure != icon) {
            sure = icon;
            app.say("Hold it once more to remove it.");
            return;
        }
        sure = -1;
        app.tried(() -> {
            Core.ask("drop logo", "icon", icon);
            app.changed();
        });
    }

    /** Android reads the picture, whatever kind it is, and only a small square of it is kept. */
    private void picture(Uri from) {
        InStep.work.execute(() -> {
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
            later(() -> {
                if (say != null) app.say(say);
                else picked("", picture);
            });
        });
    }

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

    @Override boolean back() {
        if (search.length() == 0) return false;
        search.setText("");
        return true;
    }
}
