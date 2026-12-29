package cc.taskbar.stash;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

/** A new login, or changing one. A new one starts with a strong password of its own. */
final class EditPage extends Page {
    private final String key;
    private final EditText title, username, password, url, notes, code;
    private final TextView save, heading;
    private final ImageView eye;
    private boolean seen, warned, touched;
    private Runnable after;
    /** What it all said at first, so that only what's changed in here is saved, and nothing that came in from the PC since is undone. */
    private JSONObject from;
    /** For a code by itself. */
    private boolean bare;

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
            TextView remove = Look.text(app, "Remove", 16, true, Look.RED);
            remove.setGravity(Gravity.CENTER);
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
        see(false);
        touched = true;
    }

    private static JSONObject known(JSONObject draft) {
        if (draft.optString("key").isEmpty()) return null;
        try {
            return Core.ask("entry", "key", draft.optString("key"));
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
            Core.ask("keep draft", "draft", said().put("key", key).put("code", code.getText().toString()).put("bare", bare).put("from", from));
        } catch (org.json.JSONException never) {
            throw new IllegalStateException(never);
        }
    }

    private static View line(EditText of) { return (View) of.getParent(); }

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
        Look.margins(Look.add(line, Look.text(app, name, 15, false, Look.QUIET), 84, 0), 0, 0, 8, 0);
        EditText out = Look.field(app, hint, secret);
        out.setTextSize(15.5f);
        Look.pad(out, 0, 18, 0, 18);
        out.setContentDescription(name);
        Look.fill(line, out);
        for (View one : right) Look.add(line, one, 42, 48);
        line.setOnClickListener(v -> app.showKeys(out));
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

    private void scanned(String text) { code.setText(text); }

    private void save() {
        // It's on its way out already.
        if (!app.pages.contains(this)) return;
        app.tried(() -> {
            Core.ask("save", "from", from, "key", key, "title", title.getText().toString(), "username", username.getText().toString(), "password", password.getText().toString(),
                "url", url.getText().toString(), "notes", notes.getText().toString(), "code", code.getText().toString());
            if (after == null) Core.ask("drop draft");
            touched = false;
            app.close(this);
            app.changed();
            if (after != null) after.run();
        });
    }

    private void remove() {
        if (!app.pages.contains(this)) return;
        app.tried(() -> {
            Core.ask("remove", "key", key);
            Core.ask("drop draft");
            touched = false;
            app.close(this);
            app.changed();
            app.say("Removed. You can put it back in the settings.");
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
