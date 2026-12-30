package cc.taskbar.stash;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.autofill.Dataset;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillManager;
import android.view.autofill.AutofillValue;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;

/** Comes up over another app to fill something in there, or to keep what was typed. It locks Stash again when it goes. */
public final class FillActivity extends MainActivity {
    private String host, app, label;
    private AutofillId user, password, code;
    private boolean save, was, done, browser, sure;

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle state) {
        Intent asked = getIntent();
        host = text(asked, "host");
        app = text(asked, "app");
        label = label(text(asked, "package"));
        user = asked.getParcelableExtra("user");
        password = asked.getParcelableExtra("password");
        code = asked.getParcelableExtra("code");
        // A browser without the address of its page could be showing any.
        browser = asked.getBooleanExtra("browser", false);
        sure = asked.getBooleanExtra("sure", true);
        save = asked.getAction() != null && asked.getAction().startsWith("save");
        super.onCreate(state);
    }

    private static String text(Intent from, String name) {
        String out = from.getStringExtra(name);
        return out == null ? "" : out;
    }

    private String label(String app) {
        try {
            return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return app;
        }
    }

    /** Where it's for, in a few words. */
    String where() { return host.isEmpty() ? label : host; }
    boolean page() { return !host.isEmpty(); }

    @Override void start() {
        was = Core.open();
        super.start();
    }

    /** Whoever opens it from here on does it for this, so it's closed again with this. */
    @Override void door() {
        was = false;
        super.door();
    }

    private JSONArray fits() { return Core.ask("fits", "host", host, "app", browser ? "" : app); }

    /** May this one go in without asking? Only at the very address it's for, or where someone said yes to it before. */
    boolean sure(JSONObject row) { return sure && row.optBoolean("sure"); }

    /** It's open now. */
    @Override void home() {
        if (save) { keep(); return; }
        JSONArray fits = fits();
        JSONArray good = new JSONArray();
        // For a box that wants a code, only what has one.
        for (int i = 0; i < fits.length(); i++) if (!codeOnly() || fits.optJSONObject(i).has("code")) good.put(fits.optJSONObject(i));
        if (good.length() == 1 && sure(good.optJSONObject(0))) fill(good.optJSONObject(0).optString("key"));
        else only(new PickPage(this, good));
    }

    boolean codeOnly() { return user == null && password == null; }

    void fill(String key) {
        tried(() -> {
            JSONObject entry = Core.ask("entry", "key", key);
            Dataset.Builder out = new Dataset.Builder(new RemoteViews(getPackageName(), R.layout.fill));
            boolean any = false;
            if (user != null && !entry.optString("username").isEmpty()) { out.setValue(user, AutofillValue.forText(entry.optString("username"))); any = true; }
            if (password != null && entry.optBoolean("login")) { out.setValue(password, AutofillValue.forText(Core.passwordOf(key))); any = true; }
            if (code != null && entry.has("code")) {
                out.setValue(code, AutofillValue.forText(entry.optString("code")));
                if (entry.optLong("period") == 0) Core.ask("next", "key", key);
                any = true;
            }
            if (!any) {
                say("There's nothing in it for this.");
                return;
            }
            setResult(RESULT_OK, new Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, out.build()));
            try {
                Core.ask("used", "key", key);
            } catch (IllegalStateException e) {
                // Only how often it was used. On a full phone it goes in all the same.
            }
            finish();
        });
    }

    /** One that was picked by hand. For an app it's remembered, and for a page if it's one of the same owner. Otherwise the address decides every time. */
    void picked(String key, boolean near) {
        if (page() ? near && sure : !browser && !app.isEmpty()) tried(() -> Core.ask("remember app", "key", key, "app", app, "host", host));
        fill(key);
    }

    private void keep() {
        Form<AutofillId> typed = FillService.typed;
        if (typed == null) { finish(); return; }
        JSONObject same = null;
        JSONArray fits = fits();
        for (int i = 0; i < fits.length(); i++) {
            JSONObject entry = Core.ask("entry", "key", fits.optJSONObject(i).optString("key"));
            if (typed.typedUser.isEmpty() ? fits.length() == 1 : entry.optString("username").equalsIgnoreCase(typed.typedUser)) same = entry;
        }
        if (same != null && Core.passwordOf(same.optString("key")).equals(typed.typedPassword)) { finish(); return; }
        String name = page() ? named(host) : label;
        EditPage edit = new EditPage(this, same, name);
        only(same == null ? edit.with(host, name, typed.typedUser, typed.typedPassword, this::finish) : edit.with(null, null, null, typed.typedPassword, this::finish));
    }

    /** "github.com" is GitHub's, near enough. The name can still be changed. */
    private static String named(String host) {
        String[] parts = host.split("\\.");
        String out = parts.length < 2 ? host : parts[parts.length - 2].length() <= 3 && parts.length > 2 && !parts[parts.length - 3].equals("www") ? parts[parts.length - 3] : parts[parts.length - 2];
        return out.isEmpty() ? host : out.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + out.substring(1);
    }

    @Override public void finish() {
        // Whoever opened it for this closes it with this.
        boolean close = !done && !was && Core.open();
        if (close) {
            for (MainActivity one : there) one.draft();
            Core.close();
        }
        done = true;
        if (save) FillService.typed = null;
        super.finish();
        if (close) doors();
    }

    @Override protected void onDestroy() {
        // What was typed there isn't kept if nobody wanted it kept.
        if (save && isFinishing()) FillService.typed = null;
        super.onDestroy();
    }

    /** Someone is at it, or something typed waits to be kept. One that was left behind waits for nobody. */
    boolean busy() { return !isFinishing() && (seen || save); }

    @Override boolean closes() { return !was; }
}
