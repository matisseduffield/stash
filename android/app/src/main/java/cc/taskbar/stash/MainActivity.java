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
import android.view.ViewGroup;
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
    /** The screen went dark since this window was last seen. */
    private boolean went;
    /** Locks later, also if Android takes the window away before that. */
    private static final Handler clock = new Handler(Looper.getMainLooper());
    /** When Stash was last left, and until when it may stay open. A timer stands still while the phone sleeps, so every new window looks at this too. */
    private static long since, until;
    private final Runnable shut = () -> {
        // A window that's gone has no say over the one someone is at now. That one locks when it's left itself.
        if (!isDestroyed() || there.stream().noneMatch(one -> one.seen)) lock();
    };
    private final BroadcastReceiver dark = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            went = true;
            lock();
        }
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
        if (Core.open() && since != 0 && there.stream().noneMatch(one -> one.seen) && (Core.now() >= until || Core.now() < since)) lock();
        root = new FrameLayout(this);
        root.setBackgroundColor(Look.BACK);
        root.setFilterTouchesWhenObscured(true);
        // The chest's room goes on behind the bars at the top and the foot.
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets room = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(room.left, room.top, room.right, room.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::onBackPressed);
        registerReceiver(dark, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        start();
        Spot.look(this, () -> { for (MainActivity one : there) if (!one.pages.isEmpty() && one.pages.get(0) instanceof Door door) door.requestLayout(); });
    }

    static final List<MainActivity> there = new ArrayList<>();

    /** Would nothing be lost if Android ended Stash right now? Only on pages where nothing is typed or half done, and never while something is being filled in. */
    static boolean idle() {
        for (MainActivity one : there) {
            if (one.away || one instanceof FillActivity over && over.busy()) return false;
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
            go(draft.optBoolean("group") ? new GroupsPage.One(this, draft) : new EditPage(this, draft));
            say("This wasn't saved yet.");
        });
        step();
        Renew.look(this);
        Daily.look(this);
        // Once the page itself is there.
        main.postDelayed(() -> ask(false), 350);
    }

    /** What asks for a new version, on top of everything else. */
    private Newer newer;

    boolean asks() { return newer != null; }

    /** Shows that there's a new version, how far it is, or that it's in. Without a press for it only on the first page, and never while something is looked for. */
    void ask(boolean pressed) {
        if (newer != null) newer.again();
        else if (seen && rise == null && Core.open() && !(this instanceof FillActivity) && !pages.isEmpty() && (pressed || Renew.news(this) && !(Renew.going() && put) && pages.size() == 1 && pages.get(0) instanceof ListPage list && !list.looking())) {
            hideKeys();
            newer = new Newer(this);
            ((ViewGroup) root.getParent()).addView(newer, new FrameLayout.LayoutParams(-1, -1));
            root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    /** It was put away while it's still going. The codes can be used meanwhile, and it comes back for the end. */
    private boolean put;

    /** The sheet is on its way out, or gone at once when Stash locks. */
    void asked(boolean atOnce) {
        if (newer == null) return;
        Newer old = newer;
        newer = null;
        put = Renew.going() && Renew.stops();
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        if (atOnce) ((ViewGroup) root.getParent()).removeView(old); else old.leave();
    }

    /** What's half typed on a page is sealed and put away, so that leaving for a moment, or Stash locking, doesn't lose it. */
    void draft() {
        if (Core.open()) for (Page page : new ArrayList<>(pages)) if (page instanceof EditPage edit) tried(edit::keep); else if (page instanceof GroupsPage.One group) tried(group::keep);
    }

    /** Runs something that needs Stash to be open. If it was locked meanwhile, that's what shows. */
    boolean open(Runnable what) {
        if (Core.open()) return tried(what);
        if (!isDestroyed() && (pages.isEmpty() || !(pages.get(0) instanceof Door))) door();
        return false;
    }

    /** The store was just opened, and this is where the chest is and how large. Straight in for whoever would rather have that, and where something waits to be filled in. */
    void entered(float[] chest) {
        if (!Core.open()) return;
        atOnce = true;
        if (chest != null && opens()) {
            rise = new Rise(this, chest);
            ((ViewGroup) root.getParent()).addView(rise, new FrameLayout.LayoutParams(-1, -1));
        }
        home();
        atOnce = false;
        if (rise == null) Real.drop();
    }

    /** Is the chest seen opening at all? */
    boolean opens() { return !(this instanceof FillActivity) && Look.moves(this) && !Look.settings(this).getBoolean("straight", false); }

    /** The chest while it opens, over the first page. */
    private Rise rise;
    /** The next page is there without fading in. */
    private boolean atOnce;

    void risen(Rise one) {
        if (rise != one || one == null) return;
        rise = null;
        ((ViewGroup) root.getParent()).removeView(one);
        Real.drop();
        ask(false);
    }

    /** Joins with the PC, if it's linked. */
    private static boolean told;

    void step() {
        InStep.now(this, changed -> {
            // The settings say when that was, or what's in the way.
            if (changed) again(); else if (Core.open()) for (Page page : new ArrayList<>(pages)) if (page instanceof SettingsPage) page.again();
            both();
            // The settings and the page of the PC already say so.
            if (InStep.newCode() && !told && !pages.isEmpty() && !(pages.get(pages.size() - 1) instanceof PcPage || pages.get(pages.size() - 1) instanceof SettingsPage)) say("Your PC has a new code. Link it again in the settings.");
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

    /** The daily copy was saved, or couldn't be. */
    void daily() { if (Core.open()) for (Page page : new ArrayList<>(pages)) if (page instanceof BackupPage one) one.daily(); else if (page instanceof SettingsPage) page.again(); }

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
        if (!Renew.going() || !Renew.stops()) put = false;
        if (Core.open()) for (Page page : new ArrayList<>(pages)) if (page instanceof ListPage || page instanceof SettingsPage || page instanceof SettingsPage.AboutPage) page.again();
        ask(false);
    }

    void only(Page page) {
        hideKeys();
        List<Page> old = new ArrayList<>(pages);
        pages.clear();
        pages.add(page);
        // One that's still sliding away isn't among the pages any more.
        if (page instanceof Door) {
            root.removeAllViews();
            asked(true);
            risen(rise);
        }
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        if (page instanceof Door) {
            // Nothing of what was there stays on for even a moment, or could still be typed in.
            old.forEach(root::removeView);
            old.clear();
        }
        if (atOnce) {
            old.forEach(root::removeView);
            return;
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
        under.animate().translationX(-Look.dp(18)).setInterpolator(Look.EASE).setDuration(Look.SMOOTH).withEndAction(() -> { if (pages.indexOf(under) < pages.size() - 1) under.setVisibility(View.INVISIBLE); });
    }

    void close(Page page) {
        int at = pages.indexOf(page);
        if (at < 1) return;
        hideKeys();
        pages.remove(at);
        if (at == pages.size()) pages.get(at - 1).setVisibility(View.VISIBLE);
        if (at == pages.size()) pages.get(at - 1).animate().translationX(0).setInterpolator(Look.EASE).setDuration(Look.SMOOTH);
        page.animate().alpha(0).translationX(Look.dp(36)).setInterpolator(Look.EASE).setDuration(Look.SMOOTH).withEndAction(() -> root.removeView(page));
        page.setEnabled(false);
    }

    @Override public void onBackPressed() {
        if (pages.isEmpty()) { finish(); return; }
        if (rise != null) { risen(rise); return; }
        if (newer != null) { newer.outside(); return; }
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
        if (what.contains("os error 28")) what = "Your phone is full, so that wasn't saved.";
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
        // Only once it can be seen, as that's what makes TalkBack say it.
        now.animate().alpha(1).translationY(0).setDuration(Look.SMOOTH).setInterpolator(Look.EASE).withEndAction(() -> now.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE));
        main.postDelayed(() -> now.animate().alpha(0).setDuration(Look.SMOOTH).withEndAction(() -> root.removeView(now)), stays(what));
    }

    /** The longer it is, the longer it takes to read. Whoever told Android they need more time gets that. */
    private int stays(String what) {
        int out = Math.max(2800, Math.min(6000, 1200 + 55 * what.length()));
        return getSystemService(android.view.accessibility.AccessibilityManager.class).getRecommendedTimeoutMillis(out, android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT);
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
        clock.removeCallbacks(shut);
        for (MainActivity one : there) one.draft();
        if (Core.open()) Core.close();
        doors();
    }

    /** It's locked, so no window shows anything any more. */
    static void doors() { for (MainActivity one : new ArrayList<>(there)) if (!one.isFinishing() && !one.isDestroyed() && one.root != null && (one.pages.isEmpty() || !(one.pages.get(0) instanceof Door door && door.forget()))) one.door(); }

    /** Someone left while the password was still being looked at, when there was nothing to lock yet. */
    boolean gone() { return isDestroyed() || left != 0 && (went || lockAfter(this) == 0); }

    static int lockAfter(Context context) { return Look.settings(context).getInt("lock", 0); }

    @Override protected void onStop() {
        super.onStop();
        seen = false;
        Renew.seen--;
        draft();
        if (isChangingConfigurations()) return;
        left = since = Core.now();
        int after = away ? 120 : lockAfter(this);
        until = since + after * 1000L;
        if (after == 0) lock(); else clock.postDelayed(shut, after * 1000L);
        if (there.stream().noneMatch(one -> one.seen)) Real.drop();
    }

    @Override protected void onStart() {
        super.onStart();
        seen = true;
        for (Page page : pages) page.wake();
        Renew.seen++;
        getSystemService(android.app.NotificationManager.class).cancel(Renew.NOTICE);
        back = true;
        went = false;
        since = 0;
        clock.removeCallbacks(shut);
        // Android may have put the app to sleep before it could lock itself.
        int after = away ? 120 : lockAfter(this);
        away = false;
        if (left != 0 && Core.open() && (Core.now() - left >= after * 1000L || Core.now() < left)) lock();
        else if (left != 0 && Core.open()) step();
        left = 0;
    }

    /** On the screen at all. */
    boolean seen;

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

    @Override public void onWindowFocusChanged(boolean now) {
        super.onWindowFocusChanged(now);
        if (now && !Clip.waits) Clip.left(this);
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
            clock.removeCallbacks(shut);
            for (MainActivity one : there) one.draft();
            Core.close();
            doors();
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------ asking Android

    void chooseFile(Consumer<Uri> then) { choose(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), then); }

    void choosePicture(Consumer<Uri> then) { choose(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), then); }

    /** A whole folder, which Stash may then keep using. */
    void chooseFolder(Consumer<Uri> then) { choose(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), then); }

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
            // Android made an empty file already. One that was there before, to be written over, stays as it is.
            if (made) InStep.work.execute(() -> InStep.dropEmpty(getContentResolver(), file));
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
        // It never stopped if the list only lay over it. If it did, coming back asks how long that was, and on Android 11 that's only after this.
        if (seen) away = false;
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
