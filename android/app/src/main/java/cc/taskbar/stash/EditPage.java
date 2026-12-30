package cc.taskbar.stash;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Base64;
import org.json.JSONObject;

/** A new login, or changing one. A new one starts with a strong password of its own. */
final class EditPage extends Page {
    private String key;
    private final EditText title, username, password, url, notes, code;
    private final TextView save, heading;
    private final ImageView eye;
    private boolean seen, warned, touched;
    /** It has a password, or could have: not a code by itself. */
    private boolean whole;
    private View remove;
    private Runnable after;
    /** What it all said at first, so that only what's changed in here is saved, and nothing that came in from the PC since is undone. */
    private JSONObject from;
    /** For a code by itself. */
    private boolean bare;
    /** The logo that was picked in here: what it's kept as, nothing to go by the name, or null if none was. */
    private String logo;
    /** A new one of someone's own, which only gets kept with the rest. */
    private byte[] picture;
    /** One that was chosen is still being read. */
    boolean reading;
    private final ImageView face;
    /** The logo as it will be: whether it goes by the name, its number, or the new picture. */
    boolean named;
    Integer icon;
    private Bitmap mine;
    /** What the logo is kept as that was picked for it before, for when the entry goes while it's changed in here. */
    private String had;

    EditPage(MainActivity app, JSONObject entry, String name) {
        super(app);
        key = entry == null ? "" : entry.optString("key");
        boolean fresh = entry == null, login = fresh || entry.optBoolean("login");
        LinearLayout all = whole();
        save = Look.button(app, "Save", true, this::save);
        save.setTextSize(15);
        Look.pad(save, 16, 0, 16, 0);
        heading = (TextView) head(all, fresh ? "New password" : "Change", save).getChildAt(1);
        LinearLayout in = scroll(all);

        face = new ImageView(app);
        face.setScaleType(ImageView.ScaleType.CENTER);
        FrameLayout top = new FrameLayout(app);
        top.addView(face, new FrameLayout.LayoutParams(Look.dp(84), Look.dp(84), Gravity.CENTER_HORIZONTAL));
        ImageView pencil = Look.sign(app, Sign.PENCIL, 15, 0xFFFFFFFF);
        pencil.setBackground(new LayerDrawable(new Drawable[] {Look.round(Look.BACK, 15), new InsetDrawable(Look.round(Look.BLUE, 15), Look.dp(3))}));
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(Look.dp(30), Look.dp(30), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        corner.topMargin = Look.dp(61);
        pencil.setTranslationX(Look.dp(38));
        top.addView(pencil, corner);
        face.setContentDescription("Logo");
        Look.press(face, 22, () -> app.go(new LogosPage(app, this)));
        Look.margins(Look.add(in, top, -1, 96), 0, 4, 0, 14);

        LinearLayout first = card(in);
        title = field(first, "Name", "GitHub", false);
        username = field(first, "Username", "Name or email", false);
        username.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        eye = Look.button(app, Sign.EYE, 22, Look.QUIET, "Show password", () -> see(!seen));
        password = field(first, "Password", login ? "Password" : "None", true, eye, Look.button(app, Sign.AGAIN, 21, Look.QUIET, "Make a new one", this::make));
        url = field(first, "Website", "github.com", false);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_URI);

        LinearLayout second = card(in);
        boolean has = entry != null && entry.has("code");
        code = field(second, "Code", has ? "Already here" : "Paste a key", true, Look.button(app, Sign.SCAN, 22, Look.QUIET, "Scan", () -> app.go(new ScanPage(app, this::scanned))));
        code.setEnabled(!has);

        LinearLayout third = card(in);
        notes = field(third, "Notes", "Anything else worth keeping", false);
        notes.setSingleLine(false);
        notes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        notes.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_FULLSCREEN);

        if (fresh) {
            title.setText(name == null ? "" : name.trim());
            make();
            if (title.length() == 0) app.main.postDelayed(() -> { if (isAttachedToWindow()) app.showKeys(title); }, Look.SMOOTH);
        } else {
            title.setText(entry.optString("title", entry.optString("name")));
            username.setText(entry.optString("username", entry.optString("user")));
            if (login) app.tried(() -> password.setText(Core.passwordOf(key)));
            url.setText(entry.optString("url"));
            notes.setText(entry.optString("notes"));
            whole = login;
            remove = Look.text(app, "Remove", 16, true, Look.RED);
            ((TextView) remove).setGravity(Gravity.CENTER);
            remove.setBackground(Look.round(0xFF2B2325, 16));
            Look.press(remove, 16, this::remove);
            Look.add(in, remove, -1, 54);
            from = said();
        }
        // What was just copied out of here is about to be used somewhere, so it has to be here afterwards.
        ((Look.Box) password).copied = () -> touched = true;
        TextWatcher watch = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable now) { touched = true; warned = false; fit(); }
        };
        password.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) password.post(this::fit); });
        for (EditText one : new EditText[] {title, username, password, url, notes, code}) one.addTextChangedListener(watch);
        TextWatcher named = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable now) { face(); }
        };
        title.addTextChangedListener(named);
        url.addTextChangedListener(named);
        face();
    }

    void picked(String kept, byte[] picture) {
        logo = kept;
        this.picture = picture;
        touched = true;
        warned = false;
        face();
    }

    /** Works out the logo as it will be. It follows the name and the website until one is picked. */
    private void face() {
        if (!Core.open()) return;
        named = false;
        icon = null;
        mine = null;
        try {
            if (picture != null) mine = Core.preview(picture);
        } catch (IllegalStateException e) {
            // Then it keeps what it had.
            picture = null;
            logo = null;
        }
        if (mine == null) app.tried(() -> {
            String name = name(), site = url.getText().toString();
            JSONObject found = logo == null ? Core.ask("look", "key", key, "title", name, "url", site) : Core.ask("look", "key", key, "title", name, "url", site, "logo", logo);
            icon = found.isNull("icon") ? null : found.optInt("icon");
            named = found.optBoolean("named");
            if (!key.isEmpty() && logo == null) had = named || icon == null ? null : Core.ask("kept", "icon", icon);
        });
        show(face, 52, 22);
    }

    String name() { return title.getText().toString().trim(); }

    /** Whether it's a new picture of someone's own, which has no number yet. */
    boolean fresh() { return mine != null; }

    /** The logo that goes with the name and the website, whatever was picked. */
    Integer goes() {
        JSONObject found = Core.ask("look", "key", "", "title", name(), "url", url.getText().toString(), "logo", "");
        return found.isNull("icon") ? null : found.optInt("icon");
    }

    /** Draws the logo on a tile of its own colour. */
    void show(ImageView on, float size, float radius) {
        // Without a name there's nothing to go by yet.
        boolean empty = mine == null && icon == null && name().isEmpty();
        if (mine != null) on.setImageDrawable(new BitmapDrawable(getResources(), Bitmap.createScaledBitmap(mine, Look.dp(size), Look.dp(size), true)));
        else on.setImageDrawable(empty ? new Sign(Sign.PICTURE, size * .58f, Look.QUIET) : Look.logo(icon, name(), size));
        on.setBackground(empty ? Look.round(Look.TILE, radius) : Look.slope(Look.mix(tint(), 0xFF2A2D30, .35f), 0xFF25282B, radius));
    }

    int tint() { return mine != null ? Look.tint(mine) : icon == null && name().isEmpty() ? 0xFF454A51 : Look.tint(icon, name()); }

    /** The entry may be gone, removed on the PC, and one of someone's own logos too. */
    @Override void again() {
        if (!key.isEmpty() && from != null && !bare && whole && known(key) == null) {
            // What's in here is all there is of it, so saving makes a new one.
            key = "";
            from = null;
            if (logo == null && picture == null) logo = had;
            touched = true;
            remove.setVisibility(GONE);
            app.say("This was removed on your PC. Save to keep it.");
        }
        face();
    }

    /** A code by itself, from a key that's typed or pasted. */
    EditPage(MainActivity app) {
        this(app, null, "");
        bare();
    }

    private void bare() {
        bare = true;
        heading.setText("New code");
        password.setText("");
        see(false);
        without(password);
        without(url);
        ((View) line(notes).getParent()).setVisibility(View.GONE);
        touched = false;
    }

    /** What was half typed when Stash was left. */
    EditPage(MainActivity app, JSONObject draft) {
        this(app, known(draft), "");
        if (draft.optBoolean("bare")) bare();
        title.setText(draft.optString("title"));
        username.setText(draft.optString("username"));
        password.setText(draft.optString("password"));
        url.setText(draft.optString("url"));
        notes.setText(draft.optString("notes"));
        code.setText(draft.optString("code"));
        // If it was removed on the PC meanwhile, it's a new one.
        from = key.isEmpty() ? null : draft.optJSONObject("from");
        logo = draft.isNull("logo") ? null : draft.optString("logo");
        picture = draft.isNull("picture") ? null : Base64.getDecoder().decode(draft.optString("picture"));
        face();
        see(false);
        touched = true;
    }

    private static JSONObject known(JSONObject draft) {
        return known(draft.optString("key"));
    }

    private static JSONObject known(String key) {
        if (key.isEmpty()) return null;
        try {
            return Core.ask("entry", "key", key);
        } catch (IllegalStateException gone) {
            return null;
        }
    }

    private JSONObject said() {
        try {
            return new JSONObject().put("title", title.getText().toString()).put("username", username.getText().toString()).put("password", password.getText().toString())
                .put("url", url.getText().toString()).put("notes", notes.getText().toString());
        } catch (org.json.JSONException never) {
            throw new IllegalStateException(never);
        }
    }

    /** Puts it away sealed, for when Stash is opened again. */
    void keep() {
        if (!touched || after != null) return;
        try {
            Core.ask("keep draft", "draft", said().put("key", key).put("code", code.getText().toString()).put("bare", bare).put("from", from)
                .put("logo", logo).put("picture", picture == null ? null : Base64.getEncoder().encodeToString(picture)));
        } catch (org.json.JSONException never) {
            throw new IllegalStateException(never);
        }
    }

    private static View line(EditText of) { return (View) of.getTag(); }

    private static void without(EditText field) {
        LinearLayout card = (LinearLayout) line(field).getParent();
        int at = card.indexOfChild(line(field));
        // The line above it goes too.
        card.getChildAt(at).setVisibility(View.GONE);
        card.getChildAt(at - 1).setVisibility(View.GONE);
    }

    /** Filled in with what was just typed into an app or a page. */
    EditPage with(String host, String name, String user, String typed, Runnable then) {
        // One that's in here already only gets its new password.
        if (name != null) title.setText(name);
        if (host != null) url.setText(host);
        if (user != null) username.setText(user);
        password.setText(typed);
        see(false);
        after = then;
        return this;
    }

    private EditText field(LinearLayout card, String name, String hint, boolean secret, View... right) {
        if (card.getChildCount() > 0) Look.rule(card, 17);
        LinearLayout line = Look.row(app);
        line.setMinimumHeight(Look.dp(58));
        Look.pad(line, 17, 0, 8, 0);
        TextView words = Look.text(app, name, 15, false, Look.QUIET);
        // With large letters the name goes above, or there'd be room for neither. All of them do then, so it looks even.
        boolean above = Look.tight(app) && Look.wide(Look.text(app, "Username", 15, false, Look.QUIET)) > 84;
        LinearLayout both = above ? Look.column(app) : line;
        Look.margins(Look.add(both, words, above ? -1 : 84, 0), 0, above ? 12 : 0, 8, 0);
        EditText out = Look.field(app, hint, secret);
        out.setTextSize(15.5f);
        Look.pad(out, 0, above ? 6 : 18, 0, above ? 12 : 18);
        out.setContentDescription(name);
        if (above) {
            Look.add(both, out, -1, 0);
            Look.fill(line, both);
        } else Look.fill(line, out);
        out.setTag(line);
        for (View one : right) Look.add(line, one, 42, 48);
        line.setOnClickListener(v -> app.showKeys(out));
        Look.reach(line);
        Look.add(card, line, -1, 0);
        return out;
    }

    /** A long password gets smaller letters while it can be seen, so that all of it is seen. */
    private void fit() {
        password.setTextSize(15.5f);
        float room = password.getWidth() - Look.dp(3), wide = password.getPaint().measureText(password.getText().toString());
        if (seen && room > 0 && wide > room) password.setTextSize(Math.max(11, 15.5f * room / wide));
    }

    private void see(boolean on) {
        seen = on;
        int at = password.getSelectionEnd();
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | (on ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
        password.setTypeface(Look.medium);
        password.setSelection(Math.max(0, at));
        eye.setImageDrawable(new Sign(on ? Sign.SHUT : Sign.EYE, 22, Look.QUIET));
        eye.setContentDescription(on ? "Hide password" : "Show password");
        fit();
    }

    private void make() {
        app.tried(() -> {
            password.setText(MakerPage.make(app));
            see(true);
        });
    }

    private void scanned(String text) {
        code.setText(text);
        if (!code.isEnabled()) app.say("This takes the place of the code that's here once you save.");
    }

    private void save() {
        // It's on its way out already.
        if (!app.pages.contains(this)) return;
        if (reading) {
            app.say("Still reading the picture. One moment.");
            return;
        }
        app.tried(() -> {
            // Until a new picture is really kept, the logo it had stays.
            String saved = Core.ask("save", "logo", picture == null ? logo : null, "from", from, "key", key, "title", title.getText().toString(), "username", username.getText().toString(), "password", password.getText().toString(),
                "url", url.getText().toString(), "notes", notes.getText().toString(), "code", code.getText().toString());
            if (after == null) Core.ask("drop draft");
            touched = false;
            app.close(this);
            // The rest is saved by now, so if there's no room for the picture that's all that's missing.
            if (picture != null) app.tried(() -> Core.logo(saved, picture, Core.now()));
            app.changed();
            if (after != null) after.run();
        });
    }

    private void remove() {
        if (!app.pages.contains(this)) return;
        app.tried(() -> {
            JSONObject gone = Core.ask("entry", "key", key);
            Core.ask("remove", "key", key);
            Core.ask("drop draft");
            touched = false;
            app.close(this);
            app.changed();
            app.say(gone.optBoolean("login") && gone.has("code") ? "Password removed. Its code is still here." : "Removed. You can put it back in the settings.");
        });
    }

    @Override boolean back() {
        if (!touched || warned) {
            if (after == null) {
                app.tried(() -> Core.ask("drop draft"));
                return false;
            }
            after.run();
            return true;
        }
        // Once more leaves without saving.
        warned = true;
        app.say("Not saved yet. Back again to leave it.");
        return true;
    }
}
