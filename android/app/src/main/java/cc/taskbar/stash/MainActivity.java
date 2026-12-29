package cc.taskbar.stash;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** The app's one window. Its pages lie on top of each other. */
public class MainActivity extends Activity {
    final Handler main = new Handler(Looper.getMainLooper());
    final List<Page> pages = new ArrayList<>();
    FrameLayout root;
    private TextView note;
    private Consumer<Uri> chosen;
    private Consumer<Boolean> allowed;
    /** Someone is choosing a file or answering Android, so leaving for a moment is part of it. */
    private boolean away;
    private long left;
    private boolean back;
    private final Runnable shut = this::lock;
    private final BroadcastReceiver dark = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { lock(); }
    };

    @Override protected void onCreate(Bundle state) {
        // Nothing is kept for later: a page could have a password in it.
        super.onCreate(null);
        there.add(this);
        // No screenshots, no recording, and nothing to see among the recent apps.
        // Only a build made for trying things out, which is never handed on, can be photographed.
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        if (Build.VERSION.SDK_INT >= 31) getWindow().setHideOverlayWindows(true);
        getWindow().setDecorFitsSystemWindows(false);
        Look.ready(this);
        Core.start(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(Look.BACK);
        root.setFilterTouchesWhenObscured(true);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets room = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(room.left, room.top, room.right, room.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::onBackPressed);
        registerReceiver(dark, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        start();
    }

    static final List<MainActivity> there = new ArrayList<>();

    /** Would nothing be lost if Android ended Stash right now? Only on pages where nothing is typed or half done, and never while something is being filled in. */
    static boolean idle() {
        for (MainActivity one : there) {
            if (one.away || one instanceof FillActivity && !one.isFinishing()) return false;
            for (Page page : one.pages) if (!(page instanceof ListPage || page instanceof EntryPage || page instanceof CheckPage || page instanceof SettingsPage || page instanceof SettingsPage.AboutPage || page instanceof Door)) return false;
        }
        return true;
    }

    /** The first page, for however things are. */
    void start() {
        if (Core.open()) home(); else door();
    }

    void door() { only(new Door(this)); }

    void home() {
        only(new ListPage(this));
        tried(() -> {
            JSONObject draft = Core.ask("draft");
            if (draft == null) return;
            go(new EditPage(this, draft));
            say("This wasn't saved yet.");
        });
        step();
        Renew.look(this);
    }

    /** What's half typed on a page is sealed and put away, so that leaving for a moment, or Stash locking, doesn't lose it. */
    void draft() {
        if (Core.open()) for (Page page : new ArrayList<>(pages)) if (page instanceof EditPage edit) tried(edit::keep);
    }

    /** Runs something that needs Stash to be open. If it was locked meanwhile, that's what shows. */
    boolean open(Runnable what) {
        if (Core.open()) return tried(what);
        if (!isDestroyed() && (pages.isEmpty() || !(pages.get(0) instanceof Door))) door();
        return false;
    }

    /** The store was just opened. */
    void entered() { if (Core.open()) home(); }

    /** Joins with the PC, if it's linked. */
    private static boolean told;

    void step() {
        InStep.now(this, changed -> {
            if (changed) again();
            both();
            // On that very page it already says so.
            if (InStep.newCode() && !told && !pages.isEmpty() && !(pages.get(pages.size() - 1) instanceof PcPage)) say("Your PC has a new code. Link it again in the settings.");
            told = InStep.newCode();
        });
    }

    /** A password that was changed on both sides at once: the later one counts, and the other isn't lost. */
    void both() {
        JSONArray[] all = {null};
        if (!Core.open() || !tried(() -> all[0] = Core.ask("both"))) return;
        JSONArray names = all[0];
        if (names.length() > 0) say((names.length() == 1 ? names.optString(0) + " was" : names.length() + " passwords were") + " changed on your PC too. The other one is under Earlier passwords.");
    }

    /** Something was changed here. */
    void changed() {
        Core.changes++;
        again();
        InStep.soon(this, () -> {
            again();
            both();
        });
    }

    void again() {
        Core.forget();
        if (Core.open()) for (Page page : new ArrayList<>(pages)) page.again();
    }

    /** Only the pages that show a new version. On the others something may be half typed. */
    private int shown = Renew.changes;

    private void renewed() {
        shown = Renew.changes;
        if (Core.open()) for (Page page : new ArrayList<>(pages)) if (page instanceof ListPage || page instanceof SettingsPage || page instanceof SettingsPage.AboutPage) page.again();
    }

    void only(Page page) {
        hideKeys();
        List<Page> old = new ArrayList<>(pages);
        pages.clear();
        pages.add(page);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        if (page instanceof Door) {
            // Nothing of what was there stays on for even a moment, or could still be typed in.
            old.forEach(root::removeView);
            old.clear();
        }
        page.setAlpha(old.isEmpty() ? 1 : 0);
        page.animate().alpha(1).setDuration(Look.SMOOTH).withEndAction(() -> old.forEach(root::removeView));
    }

    void go(Page page) {
        hideKeys();
        View under = pages.get(pages.size() - 1);
        pages.add(page);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        page.setAlpha(0);
        page.setTranslationX(Look.dp(36));
        page.animate().alpha(1).translationX(0).setInterpolator(Look.EASE).setDuration(Look.SMOOTH);
        under.animate().translationX(-Look.dp(18)).setInterpolator(Look.EASE).setDuration(Look.SMOOTH);
    }

    void close(Page page) {
        int at = pages.indexOf(page);
        if (at < 1) return;
        hideKeys();
        pages.remove(at);
        if (at == pages.size()) pages.get(at - 1).animate().translationX(0).setInterpolator(Look.EASE).setDuration(Look.SMOOTH);
        page.animate().alpha(0).translationX(Look.dp(36)).setInterpolator(Look.EASE).setDuration(Look.SMOOTH).withEndAction(() -> root.removeView(page));
        page.setEnabled(false);
    }

    @Override public void onBackPressed() {
        if (pages.isEmpty()) { finish(); return; }
        Page top = pages.get(pages.size() - 1);
        if (top.back()) return;
        if (pages.size() > 1) close(top); else finish();
    }

    /** What was said doesn't hold any more. */
    void quiet() {
        if (note != null) root.removeView(note);
        note = null;
    }

    /** A few words at the foot that go away by themselves. */
    void say(String what) {
        if (what == null) return;
        if (note != null) root.removeView(note);
        TextView now = note = Look.words(this, what, 15, Look.TEXT);
        now.setBackground(Look.round(0xFF34383B, 14));
        now.setElevation(Look.dp(8));
        Look.pad(now, 18, 12, 18, 12);
        FrameLayout.LayoutParams at = Look.at(0, 0, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        // Above the tabs, or low enough to leave the lines of the other pages free.
        Look.margins(at, 24, 0, 24, !pages.isEmpty() && pages.get(pages.size() - 1) instanceof ListPage ? 92 : 28);
        root.addView(now, at);
        now.setAlpha(0);
        now.setTranslationY(Look.dp(10));
        now.animate().alpha(1).translationY(0).setDuration(Look.SMOOTH).setInterpolator(Look.EASE);
        main.postDelayed(() -> now.animate().alpha(0).setDuration(Look.SMOOTH).withEndAction(() -> root.removeView(now)), 2800);
    }

    /** Runs something that can fail, and says why if it does. */
    boolean tried(Runnable work) {
        try {
            work.run();
            return true;
        } catch (IllegalStateException e) {
            say(e.getMessage());
            return false;
        }
    }

    void showKeys(View field) {
        field.requestFocus();
        field.post(() -> getSystemService(InputMethodManager.class).showSoftInput(field, 0));
    }

    void hideKeys() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    // ------------------------------------------------------------ locking

    void lock() {
        main.removeCallbacks(shut);
        for (MainActivity one : there) one.draft();
        if (Core.open()) Core.close();
        doors();
    }

    /** It's locked, so no window shows anything any more. */
    static void doors() { for (MainActivity one : new ArrayList<>(there)) if (!one.isFinishing() && !one.isDestroyed() && one.root != null && (one.pages.isEmpty() || !(one.pages.get(0) instanceof Door))) one.door(); }

    /** Someone left while the password was still being looked at, when there was nothing to lock yet. */
    boolean gone() { return isDestroyed() || left != 0 && lockAfter(this) == 0; }

    static int lockAfter(Context context) { return Look.settings(context).getInt("lock", 0); }

    @Override protected void onStop() {
        super.onStop();
        Renew.seen--;
        if (isChangingConfigurations()) return;
        if (!away) Renew.left(this);
        left = Core.now();
        draft();
        int after = away ? 120 : lockAfter(this);
        if (after == 0) lock(); else main.postDelayed(shut, after * 1000L);
    }

    @Override protected void onStart() {
        super.onStart();
        Renew.seen++;
        getSystemService(android.app.NotificationManager.class).cancel(Renew.NOTICE);
        back = true;
        main.removeCallbacks(shut);
        // Android may have put the app to sleep before it could lock itself.
        int after = away ? 120 : lockAfter(this);
        away = false;
        if (left != 0 && Core.open() && (Core.now() - left >= after * 1000L || Core.now() < left)) lock();
        else if (left != 0 && Core.open()) step();
        left = 0;
    }

    /** In front right now, so a finger can be asked for. */
    boolean here;

    @Override protected void onResume() {
        super.onResume();
        here = true;
        Renew.front = this;
        Renew.changed = this::renewed;
        // It may have changed while Android's own question was in front, or Stash was left.
        if (shown != Renew.changes) renewed();
        Renew.show(this);
        // Android was just asked about it, perhaps.
        if (Core.open() && !pages.isEmpty() && pages.get(pages.size() - 1) instanceof SettingsPage.FillPage page) page.again();
        if (back && !pages.isEmpty() && pages.get(0) instanceof Door door) door.finger();
        back = false;
    }

    @Override protected void onPause() {
        here = false;
        if (Renew.front == this) {
            Renew.front = null;
            Renew.changed = () -> {};
        }
        super.onPause();
    }

    /** Does Stash lock when this window goes for good? */
    boolean closes() { return true; }

    @Override protected void onDestroy() {
        there.remove(this);
        unregisterReceiver(dark);
        main.removeCallbacksAndMessages(null);
        if (isFinishing() && closes() && Core.open()) {
            Core.close();
            doors();
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------ asking Android

    void chooseFile(Consumer<Uri> then) { choose(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), then); }

    void choosePicture(Consumer<Uri> then) { choose(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), then); }

    /** Asks where to put a new file with that name. */
    void newFile(String name, Consumer<Uri> then) {
        choose(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name), then);
    }

    private void choose(Intent ask, Consumer<Uri> then) {
        Page by = pages.get(pages.size() - 1);
        boolean made = Intent.ACTION_CREATE_DOCUMENT.equals(ask.getAction());
        chosen = file -> {
            // Stash may have locked meanwhile, and then the page that asked is gone.
            if (pages.contains(by)) {
                tried(() -> then.accept(file));
                return;
            }
            say("Stash was locked meanwhile. Open it and try again.");
            // Android made an empty file already.
            if (made) InStep.work.execute(() -> {
                try {
                    android.provider.DocumentsContract.deleteDocument(getContentResolver(), file);
                } catch (java.io.IOException | RuntimeException e) {
                    // Then it stays, empty.
                }
            });
        };
        away = true;
        try {
            startActivityForResult(ask, 1);
        } catch (android.content.ActivityNotFoundException e) {
            away = false;
            say("This phone has nothing to choose a file with.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        Consumer<Uri> then = chosen;
        chosen = null;
        if (request == 1 && result == RESULT_OK && data != null && data.getData() != null && then != null) then.accept(data.getData());
    }

    void allow(String what, Consumer<Boolean> then) {
        if (checkSelfPermission(what) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            then.accept(true);
            return;
        }
        Page by = pages.get(pages.size() - 1);
        allowed = yes -> { if (pages.contains(by)) then.accept(yes); };
        away = true;
        requestPermissions(new String[] {what}, 2);
    }

    @Override public void onRequestPermissionsResult(int request, String[] what, int[] answers) {
        away = false;
        Consumer<Boolean> then = allowed;
        allowed = null;
        if (then != null) then.accept(answers.length > 0 && answers[0] == android.content.pm.PackageManager.PERMISSION_GRANTED);
    }

    /** Opens something of Android's or a web page. */
    void visit(Intent what) {
        try {
            startActivity(what);
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            say("This phone has nothing to open that with.");
        }
    }
}
