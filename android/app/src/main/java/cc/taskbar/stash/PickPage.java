package cc.taskbar.stash;

import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/** Which login goes in there. The ones that belong to it come first; the others can be searched. */
final class PickPage extends Page {
    private final FillActivity fill;
    private final JSONArray fits;
    private final EditText search;
    private final LinearLayout list;
    private String sure;
    /** When it asked. A double press isn't an answer: nobody has read it yet. */
    private long asked;

    PickPage(FillActivity app, JSONArray fits) {
        super(app);
        fill = app;
        this.fits = fits;
        LinearLayout all = whole();
        LinearLayout top = Look.row(app);
        Look.pad(top, 22, 0, 8, 0);
        LinearLayout words = Look.column(app);
        Look.add(words, Look.text(app, app.codeOnly() ? "Fill in a code" : "Sign in", 25, true, Look.TEXT), 0, 0);
        Look.margins(Look.add(words, Look.text(app, app.where(), 15, false, Look.QUIET), 0, 0), 0, 5, 0, 0);
        Look.fill(top, words);
        Look.add(top, Look.button(app, "M7 7 L17 17 M17 7 L7 17", 24, 0xFFB4B8BC, "Close", app::finish), 48, 48);
        Look.add(all, top, -1, 84);
        LinearLayout box = Look.row(app);
        box.setBackground(Look.round(Look.TILE, 16));
        Look.pad(box, 16, 0, 16, 0);
        Look.margins(Look.add(box, Look.sign(app, Sign.SEARCH, 21, Look.QUIET), 21, 21), 0, 0, 12, 0);
        search = Look.field(app, "Search", false);
        Look.fill(box, search);
        box.setOnClickListener(v -> app.showKeys(search));
        Look.margins(Look.add(all, box, -1, 52), 14, 0, 14, 8);
        list = scroll(all);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable now) { again(); }
        });
        again();
    }

    @Override void again() {
        list.removeAllViews();
        String looked = search.getText().toString().trim();
        boolean mine = looked.isEmpty() && fits.length() > 0;
        JSONArray rows = mine ? fits : Core.rows(looked, fill.codeOnly() ? "codes" : "passwords");
        if (rows.length() == 0) {
            TextView none = Look.text(app, "Not in here yet", 17, true, Look.QUIET);
            none.setGravity(android.view.Gravity.CENTER);
            Look.add(list, none, -1, 120);
            return;
        }
        LinearLayout card = card(list);
        for (int i = 0; i < Math.min(rows.length(), 60); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (i > 0) Look.rule(card, 68);
            LinearLayout line = Look.row(app);
            Look.pad(line, 16, 0, 16, 0);
            String name = row.optString("name"), user = row.optString("user").isEmpty() ? row.optString("apart") : row.optString("user");
            ImageView logo = new ImageView(app);
            logo.setImageDrawable(Look.logo(row.isNull("icon") ? null : row.optInt("icon"), name, 36));
            Look.margins(Look.add(line, logo, 36, 36), 0, 0, 16, 0);
            LinearLayout words = Look.column(app);
            Look.add(words, Look.text(app, name, 17, true, Look.TEXT), 0, 0);
            // Which of two accounts it is can only be told by this.
            if (!user.isEmpty()) Look.margins(Look.add(words, Look.text(app, user, 13.5f, false, Look.QUIET), 0, 0), 0, 5, 0, 0);
            Look.fill(line, words);
            Look.press(line, 16, () -> pick(row, near(row)));
            Look.add(card, line, -1, 68);
        }
    }

    /** The one of those for this page that it is, or nothing. */
    private JSONObject near(JSONObject row) {
        for (int i = 0; i < fits.length(); i++) if (fits.optJSONObject(i).optString("key").equals(row.optString("key"))) return fits.optJSONObject(i);
        return null;
    }

    private void pick(JSONObject row, JSONObject near) {
        String key = row.optString("key");
        if (near != null && fill.sure(near) || key.equals(sure) && android.os.SystemClock.uptimeMillis() - asked >= 700) {
            fill.picked(key, near != null);
            return;
        }
        // This is how a page that only looks like the real one gets a password.
        if (!key.equals(sure)) asked = android.os.SystemClock.uptimeMillis();
        sure = key;
        String site = Core.<JSONObject>ask("entry", "key", key).optString("site");
        app.say(site.isEmpty() || !fill.page() ? "Give this to " + fill.where() + "? Press again." : "This is for " + site + ", not " + fill.where() + ". Press again if you're sure.");
    }

    @Override boolean back() {
        if (search.length() == 0) return false;
        search.setText("");
        return true;
    }
}
