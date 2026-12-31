package cc.taskbar.stash;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** The real app on Android's own code, without a phone. With -Dphotos=<folder> it also takes pictures. Everything in it is made up. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36, qualifiers = "w412dp-h892dp-night-420dpi")
public class PretendPhone {
    private static final Path TRIAL = Path.of(System.getProperty("trial"));
    private static final String MASTER = "made-up only";
    private ActivityController<MainActivity> phone;
    private MainActivity app;

    @Before public void clean() {
        Core.pretend = 1_798_500_007_000L;
        File folder = new File(RuntimeEnvironment.getApplication().getNoBackupFilesDir(), "stash");
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) file.delete();
        Look.settings(RuntimeEnvironment.getApplication()).edit().clear().putBoolean("renew", false).commit();
        // Android gives these to every app that asks, as it's put on.
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.HIDE_OVERLAY_WINDOWS, android.Manifest.permission.USE_BIOMETRIC, android.Manifest.permission.FOREGROUND_SERVICE, android.Manifest.permission.RECEIVE_BOOT_COMPLETED);
    }

    @After public void away() {
        held(false);
        if (phone != null && !app.isDestroyed()) phone.pause().stop().destroy();
        if (app != null && Core.open()) Core.close();
    }

    private void store() throws Exception {
        File folder = new File(RuntimeEnvironment.getApplication().getNoBackupFilesDir(), "stash");
        folder.mkdirs();
        Files.copy(TRIAL.resolve("vault.dat"), folder.toPath().resolve("vault.dat"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private void begin(boolean store) throws Exception {
        if (store) store();
        phone = Robolectric.buildActivity(MainActivity.class).setup();
        app = phone.get();
        // The bars at the top and the foot of a phone.
        app.getWindow().getDecorView().dispatchApplyWindowInsets(new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 84, 0, 0)).setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 63)).build());
        rest();
    }

    /** Until everything has come to rest, also what's done off to the side. */
    private void rest() throws Exception {
        for (int i = 0; i < 12; i++) {
            InStep.work.submit(() -> {}).get();
            Daily.work.submit(() -> {}).get();
            Core.aside.submit(() -> {}).get();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
        }
    }

    private void all(View from, List<View> to) {
        if (from.getVisibility() != View.VISIBLE) return;
        to.add(from);
        if (from instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) all(group.getChildAt(i), to);
    }

    private List<View> all() {
        List<View> out = new ArrayList<>();
        // What's on top only, as someone would see it.
        Page top = app.pages.get(app.pages.size() - 1);
        all(top, out);
        // The sheet for a new version lies over all of it.
        ViewGroup whole = (ViewGroup) app.root.getParent();
        for (int i = 0; i < whole.getChildCount(); i++) if (whole.getChildAt(i) instanceof Newer sheet) {
            out.clear();
            all(sheet, out);
        }
        return out;
    }

    private static String said(View view) {
        CharSequence said = view.getContentDescription();
        return said != null ? said.toString() : view instanceof TextView text ? text.getText().toString() : "";
    }

    /** Something of a page's own, that can't be seen from outside. */
    private static Object of(Object it, String name) throws Exception {
        for (Class<?> in = it.getClass(); in != null; in = in.getSuperclass()) for (java.lang.reflect.Field field : in.getDeclaredFields()) if (field.getName().equals(name)) {
            field.setAccessible(true);
            return field.get(it);
        }
        throw new NoSuchFieldException(name);
    }

    private View one(String said) { return all().stream().filter(view -> said(view).startsWith(said)).findFirst().orElseThrow(() -> new AssertionError("no " + said)); }

    private boolean sees(String what) { return all().stream().anyMatch(view -> said(view).contains(what) || view instanceof TextView text && text.getText().toString().contains(what)); }

    private void press(String what) throws Exception {
        tap(what);
        rest();
    }

    private void tap(String what) throws Exception {
        View found = null;
        for (View view : all()) if (said(view).equals(what)) { found = view; break; }
        if (found == null) for (View view : all()) if (said(view).startsWith(what)) { found = view; break; }
        if (found == null) fail("no " + what + " in " + all().stream().map(PretendPhone::said).filter(said -> !said.isEmpty()).toList());
        while (!found.isClickable()) found = (View) found.getParent();
        // As far down as someone would scroll for it.
        found.requestRectangleOnScreen(new Rect(0, 0, found.getWidth(), found.getHeight()), true);
        Rect seen = new Rect();
        assertTrue(what + " isn't on the screen", found.getGlobalVisibleRect(seen));
        found.performClick();
    }

    private EditText box(String hint) {
        for (View view : all()) if (view instanceof EditText box && (hint.contentEquals(box.getHint() == null ? "" : box.getHint()) || hint.equals(said(box)))) return box;
        throw new AssertionError("no box for " + hint);
    }

    private void type(String hint, String what, boolean send) throws Exception {
        EditText box = box(hint);
        box.setText(what);
        if (send) box.onEditorAction(EditorInfo.IME_ACTION_GO);
        rest();
    }

    private void unlock() throws Exception {
        begin(true);
        type("Master password", MASTER, true);
        assertTrue(app.pages.get(0) instanceof ListPage);
    }

    private String copied() {
        android.content.ClipData clip = app.getSystemService(ClipboardManager.class).getPrimaryClip();
        return clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText().toString();
    }

    private void photo(String name) throws Exception {
        String folder = System.getProperty("photos");
        View whole = app.getWindow().getDecorView();
        Bitmap out = Bitmap.createBitmap(whole.getWidth(), whole.getHeight(), Bitmap.Config.ARGB_8888);
        whole.draw(new Canvas(out));
        if (folder == null || folder.isEmpty()) return;
        new File(folder).mkdirs();
        try (FileOutputStream to = new FileOutputStream(new File(folder, name + ".png"))) { out.compress(Bitmap.CompressFormat.PNG, 100, to); }
    }

    // ------------------------------------------------------------

    @Test public void a_new_phone() throws Exception {
        begin(false);
        assertTrue(sees("Open a copy from my PC") && sees("Start fresh"));
        photo("01 new");
        press("Open a copy from my PC");
        assertTrue("the way isn't shown", sees("then My Drive, then Kit Backup") && sees("vault.dat"));
        photo("57 where the copy is");
        app.onBackPressed();
        rest();
        assertTrue(sees("Start fresh"));
        press("Start fresh");
        photo("02 choose a password");
        type("Master password", "short", false);
        type("Once more", "short", true);
        assertTrue(sees("at least 8"));
        type("Master password", "long enough", false);
        type("Once more", "long enouch", true);
        assertTrue(sees("aren't the same"));
        type("Once more", "long enough", true);
        assertTrue(app.pages.get(0) instanceof ListPage && Core.open());
        photo("03 empty codes");
        press("Passwords tab");
        photo("03 empty");
        press("New password");
    }

    @Test public void a_wrong_password_and_then_the_right_one() throws Exception {
        begin(true);
        photo("05 locked");
        type("Master password", "made-up onli", true);
        assertTrue(sees("isn't right") && !Core.open());
        photo("06 wrong password");
        type("Master password", MASTER, true);
        assertTrue(Core.open() && sees("Copy the code for GitHub"));
        photo("07 codes");
        press("Passwords tab");
        assertTrue(sees("Netflix"));
        photo("07 passwords");
    }

    @Test public void the_main_page_shows_no_usernames_or_passwords() throws Exception {
        unlock();
        for (String tab : new String[] {"Passwords tab", "Codes tab"}) {
            press(tab);
            // The codes do say whose they are.
            for (View view : all()) for (String no : tab.startsWith("Codes") ? new String[] {"••"} : new String[] {"alex@example.com", "alexplays", "@", "••"}) assertFalse(said(view), said(view).contains(no) || view instanceof TextView text && text.getText().toString().contains(no));
        }
        press("Copy the code for GitHub");
        assertTrue(copied(), copied().matches("\\d{6}"));
        assertTrue(app.getSystemService(ClipboardManager.class).getPrimaryClipDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
        assertEquals(Clip.class.getName(), shadowOf(app).getNextStartedService().getComponent().getClassName());
        rest();
        rest();
        // Once more, to stop while it says so.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        tap("Copy the code for GitHub");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));
        photo("08 code copied");
        org.robolectric.shadows.ShadowChoreographer.setPaused(false);
        rest();
    }

    @Test public void inside_an_entry() throws Exception {
        unlock();
        press("Passwords tab");
        press("Netflix");
        assertTrue(app.pages.get(app.pages.size() - 1) instanceof EntryPage && sees("alex@example.com"));
        photo("09 entry");
        press("Username, alex@example.com");
        assertEquals("alex@example.com", copied());
        press("Password, hidden");
        String password = copied();
        assertEquals(20, password.length());
        assertFalse(sees(password));
        press("Show password");
        assertTrue(sees(password));
        photo("10 password shown");
        // It covers itself again.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));
        assertFalse(sees(password));
        press("Change");
        photo("11 change");
        app.onBackPressed();
        rest();
        app.onBackPressed();
        rest();
        assertEquals(1, app.pages.size());
        press("GitHub");
        press("Copy code");
        assertTrue(copied().matches("\\d{6}"));
        photo("12 entry with code");
    }

    @Test public void adding_and_removing() throws Exception {
        unlock();
        press("Passwords tab");
        press("New password");
        type("Name", "Corner Library", false);
        type("Username", "alex", false);
        photo("04 new password");
        // Back asks once before what's typed is gone.
        app.onBackPressed();
        rest();
        assertEquals(2, app.pages.size());
        press("Save");
        assertEquals(1, app.pages.size());
        press("Corner Library");
        press("Change");
        press("Remove");
        rest();
        assertFalse(sees("Corner Library"));
        photo("13 removed");
        assertEquals("nothing of it may stay open", 1, app.pages.size());
        press("Settings");
        press("Backup");
        press("Recently removed");
        photo("20 bin");
        press("Put back");
        app.onBackPressed();
        rest();
        while (app.pages.size() > 1) { app.onBackPressed(); rest(); }
        assertTrue(sees("Corner Library"));
    }

    private android.view.autofill.AutofillId box(int at) { return new android.view.View(app != null ? app : RuntimeEnvironment.getApplication()).getAutofillId(); }

    private FillActivity over(String host, String app, boolean code) throws Exception {
        android.view.autofill.AutofillId user = box(1), password = box(2);
        Intent ask = new Intent(RuntimeEnvironment.getApplication(), FillActivity.class).setAction("fill 1").putExtra("host", host).putExtra("app", app).putExtra("package", app);
        if (code) ask.putExtra("code", user); else ask.putExtra("user", user).putExtra("password", password);
        ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, ask).setup();
        this.app = made.get();
        phone = (ActivityController) made;
        this.app.getWindow().getDecorView().dispatchApplyWindowInsets(new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 84, 0, 0)).setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 63)).build());
        rest();
        assertTrue("it has to ask for the password first", this.app.pages.get(0) instanceof Door && !Core.open());
        type("Master password", MASTER, true);
        return made.get();
    }

    private List<String> filled(FillActivity from) {
        assertTrue(from.isFinishing());
        assertFalse("Stash has to lock again after that", Core.open());
        android.service.autofill.Dataset out = shadowOf(from).getResultIntent().getParcelableExtra(android.view.autofill.AutofillManager.EXTRA_AUTHENTICATION_RESULT, android.service.autofill.Dataset.class);
        return out.getFieldValues().stream().map(value -> value.getTextValue().toString()).toList();
    }

    @Test public void filling_in_a_page() throws Exception {
        store();
        List<String> out = filled(over("www.netflix.com", "com.brave.browser", false));
        assertEquals("alex@example.com", out.get(0));
        assertEquals(20, out.get(1).length());
    }

    @Test public void filling_in_a_code() throws Exception {
        store();
        assertTrue(filled(over("discord.com", "com.brave.browser", true)).get(0).matches("\\d{6}"));
    }

    @Test public void two_accounts_for_one_page() throws Exception {
        store();
        FillActivity over = over("github.com", "com.brave.browser", false);
        assertTrue(sees("alex@example.com") && sees("alex-work@example.com") && !sees("Netflix"));
        photo("21 which one");
        press("alex-work@example.com");
        assertEquals("alex-work@example.com", filled(over).get(0));
    }

    @Test public void a_page_that_only_looks_like_it() throws Exception {
        store();
        FillActivity over = over("netflix.com.example.org", "com.brave.browser", false);
        assertFalse(over.isFinishing());
        type("Search", "netflix", false);
        press("Netflix");
        assertFalse("one press gave it away", over.isFinishing());
        photo("22 not the same site");
    }

    @Test public void what_was_copied_is_cleared() throws Exception {
        unlock();
        press("Copy the code for GitHub");
        assertNotNull(copied());
        var clip = Robolectric.buildService(Clip.class, new Intent(app, Clip.class)).create().startCommand(0, 1);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(29));
        assertNotNull(copied());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertNull(copied());
        clip.destroy();
    }

    @Test @Config(sdk = 36, qualifiers = "w892dp-h412dp-land-night-420dpi") public void on_its_side() throws Exception {
        begin(true);
        photo("23 locked on its side");
        type("Master password", MASTER, true);
        assertTrue(Core.open());
        photo("24 on its side");
        press("Passwords tab");
        photo("24 on its side passwords");
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 1.3f) public void a_small_phone_with_large_letters() throws Exception {
        unlock();
        photo("25 small");
        press("Passwords tab");
        photo("25 small passwords");
        press("GitHub");
        photo("26 small entry");
    }

    @Test public void searching() throws Exception {
        unlock();
        type("Search", "net", false);
        // It has no code, so the other tab is offered.
        assertFalse(sees("Netflix"));
        photo("15 in the other tab");
        press("Look in Passwords");
        assertTrue(sees("Netflix") && !sees("Spotify"));
        photo("14 search");
        type("Search", "nothing like it", false);
        photo("15 nothing found");
        app.onBackPressed();
        rest();
        assertTrue(sees("Spotify") && app.pages.size() == 1);
    }

    private void more(String title, String user, String url, String secret) {
        Core.ask("save", "key", "", "title", title, "username", user, "password", title.isEmpty() ? "" : "made up " + user, "url", url, "notes", "", "code", secret);
    }

    /** A second Discord and a second GitHub, one with a login and one that's only a code, and a long one. */
    private void two_of_the_same() throws Exception {
        more("Discord", "alex.work", "discord.com", "GEZDGNBVGY3TQOJR");
        more("", "", "", "otpauth://totp/GitHub:alexandra.longname.with.a.lot.more%40mail.example.com?secret=MZXW6YTBOJQWCYLB&issuer=GitHub");
        app.pages.get(0).again();
        rest();
    }

    @Test public void two_with_the_same_name_say_whose_they_are() throws Exception {
        unlock();
        assertTrue(sees("Copy the code for Discord, alexplays"));
        two_of_the_same();
        photo("49 two of the same");
        assertTrue(sees("Copy the code for Discord, alexplays") && sees("Copy the code for Discord, alex.work"));
        assertFalse(sees("Copy the code for Discord 1") || sees("Copy the code for Discord 2"));
        press("Copy the code for Discord, alex.work");
        String work = copied();
        rest();
        press("Copy the code for Discord, alexplays");
        assertNotEquals(work, copied());
        // Looked for, it still says so.
        type("Search", "work", false);
        assertTrue(sees("Copy the code for Discord, alex.work") && !sees("alexplays"));
        app.onBackPressed();
        rest();
        press("Passwords tab");
        // The tiles say it only inside, as always.
        photo("50 two of the same, tiles");
        assertTrue(sees("Discord 1") && sees("Discord 2") && !sees("alexplays"));
        press("Show a list with usernames");
        photo("51 two of the same, list");
        assertTrue(sees("Discord, alexplays") && sees("Discord, alex.work") && !sees("Discord 1"));
    }

    @Test public void the_seconds_count_down_and_rest_while_stash_is_away() throws Exception {
        for (long[] one : new long[][] {{0, 30, 30}, {1, 30, 30}, {1000, 30, 29}, {29_000, 30, 1}, {29_999, 30, 1}, {30_000, 30, 30}, {0, 60, 60}, {30_000, 60, 30}, {59_999, 60, 1}}) {
            Core.pretend = 1_798_500_000_000L + one[0];
            assertEquals(one[2], Look.seconds(one[1]));
        }
        unlock();
        var second = ListPage.class.getDeclaredField("second");
        second.setAccessible(true);
        Core.pretend = 1_798_500_026_500L;
        rest();
        photo("54 the last seconds");
        assertEquals(Core.pretend / 1000, second.getLong(app.pages.get(0)));
        Look.settings(app).edit().putInt("lock", 60).commit();
        phone.pause().stop();
        long before = second.getLong(app.pages.get(0));
        Core.pretend += 3000;
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertEquals(before, second.getLong(app.pages.get(0)));
        phone.restart().start().resume();
        rest();
        assertEquals(Core.pretend / 1000, second.getLong(app.pages.get(0)));
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2f) public void two_with_the_same_name_in_the_largest_letters() throws Exception {
        unlock();
        two_of_the_same();
        photo("52 two of the same, largest letters");
        press("Passwords tab");
        press("Show a list with usernames");
        photo("53 two of the same, list, largest letters");
    }

    @Test public void passwords_as_a_list_with_usernames() throws Exception {
        unlock();
        // Codes stay as they are.
        assertFalse(sees("Show a list with usernames"));
        press("Passwords tab");
        photo("40 tiles");
        press("Show a list with usernames");
        photo("41 list");
        assertTrue(sees("Discord, alexplays"));
        assertFalse(sees("GitHub 1"));
        for (View view : all()) assertFalse(said(view), said(view).contains("••"));
        press("Show tiles");
        for (View view : all()) assertFalse(said(view), said(view).contains("alexplays"));
        press("Show a list with usernames");
        press("Discord, alexplays");
        assertTrue(app.pages.get(1) instanceof EntryPage);
        app.onBackPressed();
        rest();
        type("Search", "net", false);
        assertTrue(sees("Netflix, ") && !sees("Discord, "));
        photo("42 list, one found");
        app.onBackPressed();
        rest();
        press("Codes tab");
        assertFalse(sees("Show tiles"));
        // It's still that way the next time.
        phone.pause().stop().destroy();
        unlock();
        press("Passwords tab");
        assertTrue(sees("Discord, alexplays"));
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 1.3f) public void the_list_on_a_small_phone_with_large_letters() throws Exception {
        unlock();
        press("Passwords tab");
        press("Show a list with usernames");
        photo("43 list, small");
        assertTrue(sees("Discord, alexplays"));
    }

    /** Nothing at the top is pushed off the screen, however large the letters are. */
    private void reachable() throws Exception {
        for (String tab : new String[] {"Codes tab", "Passwords tab"}) {
            press(tab);
            for (View view : all()) if (List.of("Settings", "Show a list with usernames", "Codes tab", "Passwords tab").contains(said(view))) {
                Rect seen = new Rect();
                assertTrue(said(view), view.getGlobalVisibleRect(seen));
                assertTrue(said(view) + seen, seen.width() == view.getWidth() && seen.right <= app.getWindow().getDecorView().getWidth());
            }
            photo("44 largest letters, " + tab + " " + app.getResources().getConfiguration().screenWidthDp);
        }
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void the_largest_letters_on_a_small_phone() throws Exception {
        unlock();
        reachable();
    }

    @Test @Config(sdk = 36, fontScale = 2) public void the_largest_letters() throws Exception {
        unlock();
        reachable();
    }

    private void drag(float from, float to) throws Exception {
        View page = app.pages.get(0);
        long at = android.os.SystemClock.uptimeMillis();
        float y = Look.dp(300);
        for (int i = 0; i <= 6; i++) page.dispatchTouchEvent(android.view.MotionEvent.obtain(at, at + i * 16, i == 0 ? 0 : 2, from + (to - from) * i / 6, y, 0));
        page.dispatchTouchEvent(android.view.MotionEvent.obtain(at, at + 110, 1, to, y, 0));
        rest();
    }

    @Test public void swiping_changes_the_tab_and_copies_nothing() throws Exception {
        unlock();
        drag(800, 200);
        assertTrue(sees("Netflix") && app.pages.size() == 1);
        drag(200, 800);
        assertFalse(sees("Netflix"));
        assertNull(copied());
    }

    @Test public void a_key_typed_in() throws Exception {
        unlock();
        app.go(new EditPage(app));
        rest();
        assertFalse(sees("Website") || sees("Show password"));
        type("Name", "Corner Library", false);
        type("Code", "not a key!", false);
        press("Save");
        assertEquals(2, app.pages.size());
        type("Code", "JBSWY3DPEHPK3PXQ", false);
        photo("27 new code");
        press("Save");
        assertTrue(app.pages.size() == 1 && sees("Copy the code for Corner Library"));
        press("Passwords tab");
        assertFalse(sees("Corner Library"));
    }

    @Test public void leaving_locks() throws Exception {
        unlock();
        press("Passwords tab");
        press("Netflix");
        phone.pause().stop();
        assertFalse(Core.open());
        phone.restart().start().resume();
        rest();
        assertTrue(app.pages.size() == 1 && app.pages.get(0) instanceof Door);
        type("Master password", MASTER, true);
        assertTrue(Core.open());
        // And when the screen goes dark.
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        rest();
        assertFalse(Core.open());
        assertTrue(app.pages.get(0) instanceof Door);
    }

    @Test public void leaving_while_it_checks() throws Exception {
        begin(true);
        EditText box = box("Master password");
        box.setText(MASTER);
        box.onEditorAction(EditorInfo.IME_ACTION_GO);
        phone.pause().stop();
        rest();
        assertFalse("it stayed open", Core.open());
        assertTrue(app.pages.get(0) instanceof Door);
    }

    @Test public void filling_in_can_be_switched_on() throws Exception {
        unlock();
        var fill = app.getSystemService(android.view.autofill.AutofillManager.class);
        shadowOf(fill).setAutofillSupported(true);
        press("Settings");
        assertTrue(sees("Off"));
        press("Fill in passwords");
        assertFalse(sees("Open Brave's settings"));
        rest();
        photo("29 fill in, off");
        press("In apps, off");
        assertEquals(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, shadowOf(app).getNextStartedActivity().getAction());
        shadowOf(fill).setAutofillServiceComponentName(new android.content.ComponentName(app, FillService.class));
        phone.pause().resume();
        rest();
        assertTrue(sees("In apps, on") && sees("Open Brave's settings"));
        photo("29 fill in");
        back();
        photo("16 settings with filling in");
    }

    @Test public void settings() throws Exception {
        unlock();
        press("Settings");
        photo("16 settings");
        for (String no : new String[] {"Save a backup", "Clear what", "Look for updates", "Master password"}) assertFalse("too much on the first page", sees(no));
        press("Security");
        photo("29 security");
        press("Clear what was copied");
        assertTrue(sees("Clear what was copied, 60 s"));
        press("Lock, When I leave");
        assertTrue(sees("Lock, After 1 minute"));
        press("New passwords");
        back();
        back();
        press("Backup");
        photo("29 backup");
        assertTrue(sees("Recently removed"));
        back();
        press("About");
        photo("29 about");
        assertTrue(sees("Version ") && sees("Look for updates, off") == Renew.HERE);
        back();
        press("Security");
        press("Lock now");
        assertFalse(Core.open());
    }

    @Test public void the_way_has_the_right_logo() throws Exception {
        assertTrue(Files.readAllLines(TRIAL.resolveSibling("core").resolve("assets/logos.txt")).get(Way.DRIVE).contains(" googledrive "));
        assertNotNull(Core.picture(Way.DRIVE));
    }

    @Test public void linked_with_a_pc() throws Exception {
        unlock();
        String code = Files.readString(TRIAL.resolve("pair/code.txt")).strip();
        byte[] letter = Files.readAllBytes(TRIAL.resolve("pair/Stash phone.step"));
        Uri file = Uri.parse("content://made.up/letter");
        ByteArrayOutputStream wrote = new ByteArrayOutputStream();
        shadowOf(app.getContentResolver()).registerInputStreamSupplier(file, () -> new ByteArrayInputStream(wrote.size() > 0 ? wrote.toByteArray() : letter));
        shadowOf(app.getContentResolver()).registerOutputStreamSupplier(file, () -> { wrote.reset(); return wrote; });
        app.go(new PcPage(app, null));
        rest();
        photo("17 your pc");
        assertFalse(sees("three lines"));
        ((PcPage) app.pages.get(1)).scanned(code);
        rest();
        assertTrue("the way isn't shown", sees("then My Drive, then Stash phone.step"));
        photo("55 where the file is");
        press("Choose the file");
        shadowOf(app).receiveResult(shadowOf(app).getNextStartedActivityForResult().intent, android.app.Activity.RESULT_OK, new Intent().setData(file));
        rest();
        assertFalse(sees("three lines"));
        photo("18 pc password");
        type("Master password from your PC", MASTER, true);
        assertFalse("the phone's own password isn't the PC's", sees("Linked"));
        type("Master password from your PC", "made-up pc", true);
        assertTrue(sees("Linked"));
        assertTrue("it wrote nothing back", wrote.size() > 0);
        photo("19 in step");
        app.onBackPressed();
        rest();
        press("Passwords tab");
        assertTrue(sees("Steam"));
        int many = wrote.size();
        // The PC gets another master password, so this phone is out until it scans the new code.
        wrote.reset();
        wrote.write(Files.readAllBytes(TRIAL.resolve("pair/newer.step")));
        app.step();
        rest();
        assertEquals(1, app.pages.size());
        press("Settings");
        assertTrue(sees("Link your PC again"));
        press("Link your PC again");
        photo("28 a new code");
        assertTrue(sees("Scan the new code"));
        ((PcPage) app.pages.get(2)).scanned(Files.readString(TRIAL.resolve("pair/newer.txt")).strip());
        rest();
        // The file is known already, so only the password is missing.
        type("Master password from your PC", "made-up newer", true);
        assertTrue(sees("Linked"));
        app.onBackPressed();
        rest();
        app.onBackPressed();
        rest();
        assertFalse("what the PC removed came back", sees("Steam"));
        assertTrue(sees("Netflix") && many > 0);
    }

    /** What Android's own page for files answers. */
    private Intent chosen(Uri file) throws Exception {
        Intent ask = shadowOf(app).getNextStartedActivityForResult().intent;
        shadowOf(app).receiveResult(ask, android.app.Activity.RESULT_OK, new Intent().setData(file));
        rest();
        return ask;
    }

    private Uri file(String name, byte[] what) {
        Uri out = Uri.parse("content://made.up/" + Uri.encode(name));
        shadowOf(app.getContentResolver()).registerInputStreamSupplier(out, () -> new ByteArrayInputStream(what));
        return out;
    }

    private void back() throws Exception {
        app.onBackPressed();
        rest();
    }

    private void line(String group, String name, boolean in) { assertTrue(group, sees(name + (in ? ", in it" : ", not in it"))); }

    @Test public void groups() throws Exception {
        unlock();
        press("Passwords tab");
        assertFalse(sees("All groups"));
        press("Settings");
        press("Groups");
        photo("30 no groups");
        press("Make them for me");
        photo("31 groups");
        press("New group");
        type("Name", "Sam and me", false);
        press("Colour 5");
        press("Netflix");
        press("Spotify");
        line("a new one", "Netflix", true);
        line("a new one", "PayPal", false);
        photo("32 one group");
        // What's half done isn't gone with one press.
        back();
        assertTrue(sees("Colour 5"));
        press("Save");
        assertTrue(sees("Sam and me"));
        back();
        back();
        assertTrue(sees("Sam and me group") && sees("Dropbox"));
        photo("33 chips");
        press("Sam and me group");
        assertTrue(sees("Netflix") && sees("Spotify") && !sees("Dropbox"));
        photo("34 one group shown");
        press("Codes tab");
        assertTrue(sees("No codes in Sam and me"));
        photo("35 none in it");
        press("Show all");
        assertTrue(sees("Discord"));
        press("Passwords tab");
        press("Dropbox");
        press("Groups");
        press("Sam and me");
        photo("36 groups of one");
        back();
        assertTrue(sees("Sam and me") || sees("2"));
        back();
        press("Sam and me group");
        assertTrue(sees("Dropbox"));
        press("Settings");
        press("Groups");
        press("Sam and me");
        press("Remove the group");
        back();
        back();
        assertTrue(sees("Netflix") && !sees("Sam and me group"));
    }

    @Test public void the_check_up_and_earlier_passwords() throws Exception {
        unlock();
        press("Settings");
        press("Security");
        assertTrue(sees("Reused: 0"));
        press("Reused");
        photo("37 all good");
        back();
        back();
        back();
        press("Passwords tab");
        String[] before = {""};
        for (String[] one : new String[][] {{"Netflix", "summer-Boat-1984"}, {"Spotify", "summer-Boat-1984"}, {"Reddit", "abc12"}, {"Twitch", "password123"}}) {
            press(one[0]);
            press("Password, hidden");
            if (before[0].isEmpty()) before[0] = copied();
            press("Change");
            type("Password", one[1], false);
            press("Save");
            back();
        }
        press("Settings");
        assertTrue(sees("4 to look at"));
        press("Security");
        press("Short");
        assertTrue(sees(" are good") && sees("Netflix, Spotify, Same password") && sees("Reddit, Too short") && sees("Twitch, Easy to guess"));
        rest();
        photo("38 check-up");
        assertFalse("a password on it", sees("summer") || sees("abc12"));
        // Which of the two it's for shows once it's opened up.
        press("Netflix, Spotify, Same password");
        assertTrue(sees("Close"));
        photo("38 check-up, opened up");
        View one = null;
        for (View view : all()) if (said(view).startsWith("Netflix, ") && !said(view).contains("Same password")) one = view;
        one.performClick();
        rest();
        assertTrue(sees("Used on 2 sites"));
        press("Earlier passwords");
        assertFalse(sees(before[0]));
        press("Show password");
        assertTrue(sees(before[0]));
        photo("39 earlier");
        press("Password until");
        assertEquals(before[0], copied());
        back();
        photo("40 entry with earlier");
    }

    @Test public void another_logo() throws Exception {
        unlock();
        press("Passwords tab");
        press("Corner Bakery");
        assertFalse(sees("Logo"));
        press("Change");
        photo("40 change with logo");
        press("Logo");
        photo("41 logos");
        assertTrue(sees("discord") && sees("Drawings") && !sees("From the name"));
        press("Drawings");
        press("Colour 3");
        photo("41 drawings");
        press("Yours");
        photo("41 none of ones own");
        assertTrue(sees("Choose a picture"));
        press("Logos");
        press("Search logos");
        type("Search", "stea", false);
        photo("42 logos searched");
        press("steam");
        back();
        photo("42 logo picked");
        for (View view : all()) if (said(view).equals("discord")) assertEquals("its top is cut off", 0, view.getTop());
        for (View view : all()) if (view instanceof TextView text && text.getText().toString().equals("Logo")) assertEquals("the title isn't in the middle", app.pages.get(0).getWidth() / 2f, text.getLeft() + ((View) text.getParent()).getLeft() + text.getWidth() / 2f + text.getTranslationX(), 1);
        press("Done");
        assertEquals("it goes back to the form", 3, app.pages.size());
        assertTrue("nothing is kept before it's saved", icon("Corner Bakery") == null);
        press("Save");
        assertNotNull(icon("Corner Bakery"));
        press("Change");
        press("Logo");
        press("The one for this name");
        press("Done");
        press("Save");
        assertNull(icon("Corner Bakery"));
        // A picture of one's own, which also gets listed first. The made-up Android reads no pictures, so it goes in where that ends.
        press("Change");
        press("Logo");
        press("Use my own picture");
        assertEquals("image/*", shadowOf(app).getNextStartedActivityForResult().intent.getType());
        back();
        back();
        EditPage edit = new EditPage(app, Core.ask("entry", "key", key("Corner Bakery")), "");
        app.go(edit);
        rest();
        edit.picked("", orange());
        photo("43 own logo in the form");
        assertEquals(0, own());
        // Leaving in the middle keeps the picture too.
        edit.keep();
        app.home();
        rest();
        assertTrue("the draft isn't there", app.pages.get(1) instanceof EditPage);
        photo("43 own logo in a draft");
        press("Save");
        assertEquals(1, own());
        assertNotNull(icon("Corner Bakery"));
        press("Passwords tab");
        press("Corner Bakery");
        photo("44 entry with own logo");
        press("Change");
        press("Logo");
        press("Yours");
        photo("44 own logos");
        // Scrolled down, the logo is still seen beside the title.
        press("Logos");
        scrolled(30);
        photo("44 logos further down");
        press("Drawings");
        assertTrue(sees("Colour 1"));
    }

    /** Moves the list of logos down to a line of it. */
    private void scrolled(int line) throws Exception {
        android.widget.ListView[] list = {null};
        java.util.ArrayDeque<View> left = new java.util.ArrayDeque<>(List.of(app.pages.get(app.pages.size() - 1)));
        while (!left.isEmpty()) {
            View one = left.poll();
            if (one instanceof android.widget.ListView found) list[0] = found;
            else if (one instanceof ViewGroup in) for (int i = 0; i < in.getChildCount(); i++) left.add(in.getChildAt(i));
        }
        list[0].setSelection(line);
        rest();
    }

    @Test public void a_logo_for_a_code_and_for_a_new_password() throws Exception {
        unlock();
        app.go(new EntryPage(app, key("GitHub")));
        rest();
        press("Change");
        photo("40 change with a known logo");
        press("Logo");
        photo("41 known logo");
        assertTrue(lit("The one for this name"));
        // The same one, picked by hand, is still the one that's on.
        press("Search logos");
        type("Search", "github", false);
        assertTrue(lit("github"));
        press("github");
        back();
        assertTrue(lit("The one for this name"));
        press("Search logos");
        type("Search", "stea", false);
        press("steam");
        assertTrue(lit("steam"));
        back();
        assertFalse(lit("The one for this name"));
        press("Done");
        String alone = Core.ask("save", "key", "", "title", "Corner Shop", "username", "alex", "password", "", "code", "NB2W45DFOIZA2345");
        app.go(new EntryPage(app, alone));
        rest();
        press("Change");
        photo("45 change a code");
        press("Logo");
        press("Search logos");
        type("Search", "stea", false);
        press("steam");
        press("Done");
        press("Save");
        int steam = Core.<JSONObject>ask("entry", "key", alone).optInt("icon");
        assertEquals("steam", Core.ask("label", "icon", steam));
        app.go(new EditPage(app, null, ""));
        rest();
        photo("45 new password");
        type("Name", "Made up place", false);
        press("Logo");
        press("Search logos");
        type("Search", "stea", false);
        press("steam");
        press("Done");
        photo("45 new password with logo");
        press("Save");
        assertEquals((Integer) steam, icon("Made up place"));
    }

    private boolean lit(String what) { return all().stream().anyMatch(view -> said(view).equals(what) && view.isSelected()); }

    private static int own() { return Core.<JSONObject>ask("logos", "search", "", "colour", 0).optJSONArray("own").length(); }

    private static Integer icon(String name) {
        JSONObject entry = Core.ask("entry", "key", key(name));
        return entry.isNull("icon") ? null : entry.optInt("icon");
    }

    private static byte[] orange() throws Exception {
        ByteArrayOutputStream picture = new ByteArrayOutputStream();
        java.awt.image.BufferedImage drawn = new java.awt.image.BufferedImage(90, 60, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 60; y++) for (int x = 0; x < 90; x++) drawn.setRGB(x, y, 0xFFE07A2F);
        javax.imageio.ImageIO.write(drawn, "png", picture);
        return picture.toByteArray();
    }

    private static String key(String name) { return Core.rows(name, "").optJSONObject(0).optString("key"); }

    @Test public void bringing_in_from_another_app() throws Exception {
        unlock();
        press("Settings");
        press("Backup");
        press("Bring passwords in");
        photo("45 bring in");
        press("Another app");
        String theirs = "name,url,username,password\nCorner Library,https://library.example,alex,made-up-and-long-1\nNetflix,https://netflix.com,alex@example.com,another-one-9921\nPixel Garden,https://pixelgarden.example,alex,made-up-and-long-2\n";
        chosen(file("Chrome Passwords.csv", theirs.getBytes(StandardCharsets.UTF_8)));
        photo("46 what is in it");
        assertTrue(sees("Add 2 passwords") && sees("Replace 1 that differs"));
        assertEquals(0, Core.rows("Library", "").length());
        press("Replace 1 that differs");
        assertTrue(sees("kept as earlier passwords"));
        press("Add 2 passwords");
        assertEquals(3, app.pages.size());
        assertEquals(1, Core.rows("Library", "").length());
        assertEquals("another-one-9921", Core.passwordOf(key("Netflix")));
        press("Bring passwords in");
        press("Another app");
        chosen(file("holiday.jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, 1, 2, 3}));
        assertTrue("something else than passwords", sees("Another app"));
    }

    @Test public void a_copy_after_starting_fresh() throws Exception {
        begin(false);
        press("Start fresh");
        type("Master password", "another made-up", false);
        type("Once more", "another made-up", true);
        assertTrue(app.pages.get(0) instanceof ListPage);
        photo("47 fresh");
        press("Bring passwords in");
        photo("58 bring in");
        press("A copy from my PC");
        chosen(file("vault.dat", Files.readAllBytes(TRIAL.resolve("vault.dat"))));
        photo("48 its password");
        type("Master password", "not that one", true);
        assertTrue(sees("Type the master password it had"));
        type("Master password", MASTER, true);
        photo("49 a copy");
        press("Add 18 passwords and 4 codes");
        assertEquals(1, app.pages.size());
        press("Passwords tab");
        assertTrue(sees("Netflix"));
        // The phone keeps its own master password.
        Core.close();
        assertFalse(Core.unlock(MASTER.getBytes(StandardCharsets.UTF_8)));
        assertTrue(Core.unlock("another made-up".getBytes(StandardCharsets.UTF_8)));
    }

    @Test public void a_backup() throws Exception {
        unlock();
        press("Settings");
        ByteArrayOutputStream wrote = new ByteArrayOutputStream();
        Uri file = Uri.parse("content://made.up/backup");
        shadowOf(app.getContentResolver()).registerOutputStream(file, wrote);
        press("Backup");
        press("Save a backup");
        assertTrue(chosen(file).getStringExtra(Intent.EXTRA_TITLE).endsWith(".vault"));
        assertFalse(wrote.toString(StandardCharsets.ISO_8859_1).contains("alex"));
        assertTrue(Core.read("backup.vault", wrote.toByteArray(), null).optBoolean("locked"));
        assertEquals(22, Core.read("backup.vault", wrote.toByteArray(), MASTER.getBytes(StandardCharsets.UTF_8)).optInt("same"));
    }

    @Test public void how_new_passwords_are_made() throws Exception {
        unlock();
        press("Settings");
        press("Security");
        press("New passwords");
        photo("50 new passwords");
        press("Symbols, on");
        Look.settings(app).edit().putInt("length", 31).commit();
        back();
        back();
        back();
        press("Passwords tab");
        press("New password");
        assertTrue(box("Password").getText().toString().matches("[A-Za-z0-9]{31}"));
    }

    /** The pictures for the Play Store, where other people's logos have no place: every name and logo in them is made up. */
    // ------------------------------------------------------------ what once went wrong

    private static final Uri LETTER = Uri.parse("content://made.up/letter");

    /** The file in Google Drive, which can be made to fail. */
    private final class Drive {
        byte[] there;
        RuntimeException strange;
        boolean cut;

        Drive(byte[] there) {
            this.there = there;
            shadowOf(app.getContentResolver()).registerInputStreamSupplier(LETTER, () -> { if (strange != null) throw strange; return new ByteArrayInputStream(this.there); });
            shadowOf(app.getContentResolver()).registerOutputStreamSupplier(LETTER, () -> {
                if (strange != null) throw strange;
                return new ByteArrayOutputStream() {
                    @Override public synchronized void write(byte[] what, int from, int many) {
                        super.write(what, from, cut ? 100 : many);
                        Drive.this.there = toByteArray();
                        if (cut) throw new java.io.UncheckedIOException(new java.io.IOException());
                    }
                };
            });
        }
    }

    private Drive linked() throws Exception {
        Drive drive = new Drive(Files.readAllBytes(TRIAL.resolve("pair/Stash phone.step")));
        app.go(new PcPage(app, Files.readString(TRIAL.resolve("pair/code.txt")).strip()));
        rest();
        press("Choose the file");
        chosen(LETTER);
        type("Master password from your PC", "made-up pc", true);
        assertTrue(sees("Linked"));
        back();
        return drive;
    }

    @Test public void a_code_that_counts_up_gives_a_new_one_each_time() throws Exception {
        unlock();
        String key = Core.ask("save", "key", "", "title", "Old Bank", "username", "", "password", "", "url", "", "notes", "", "code", "otpauth://hotp/Old%20Bank:alex?secret=GEZDGNBVGY3TQOJQGEZDGNBV&counter=1");
        app.changed();
        rest();
        java.util.Set<String> all = new java.util.HashSet<>();
        for (int i = 0; i < 3; i++) { press("Copy the code for Old Bank"); all.add(copied()); }
        app.go(new EntryPage(app, key));
        rest();
        for (int i = 0; i < 3; i++) { press("Copy code"); all.add(copied()); }
        assertEquals(6, all.size());
    }

    @Test public void locking_while_a_file_is_chosen() throws Exception {
        unlock();
        new Drive(Files.readAllBytes(TRIAL.resolve("pair/Stash phone.step")));
        app.go(new PcPage(app, Files.readString(TRIAL.resolve("pair/code.txt")).strip()));
        rest();
        press("Choose the file");
        Intent ask = shadowOf(app).getNextStartedActivityForResult().intent;
        phone.pause().stop();
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        rest();
        phone.restart();
        shadowOf(app).receiveResult(ask, android.app.Activity.RESULT_OK, new Intent().setData(LETTER));
        rest();
        assertTrue(!Core.open() && app.pages.size() == 1 && app.pages.get(0) instanceof Door);
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void the_way_to_the_file_with_the_largest_letters() throws Exception {
        unlock();
        app.go(new PcPage(app, Files.readString(TRIAL.resolve("pair/code.txt")).strip()));
        rest();
        for (View view : all()) if (view instanceof Way) view.requestRectangleOnScreen(new Rect(0, 0, view.getWidth(), view.getHeight()), true);
        rest();
        photo("56 where the file is, largest letters");
        press("Choose the file");
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, shadowOf(app).getNextStartedActivityForResult().intent.getAction());
        app.go(new BringPage(app));
        rest();
        assertTrue(sees("then My Drive, then Kit Backup"));
    }

    @Test public void leaving_right_after_link() throws Exception {
        unlock();
        new Drive(Files.readAllBytes(TRIAL.resolve("pair/Stash phone.step")));
        app.go(new PcPage(app, Files.readString(TRIAL.resolve("pair/code.txt")).strip()));
        rest();
        press("Choose the file");
        // Android's own page for files is in front for a moment.
        phone.pause().stop().restart();
        chosen(LETTER);
        phone.resume();
        EditText box = box("Master password from your PC");
        box.setText("made-up pc");
        box.onEditorAction(EditorInfo.IME_ACTION_GO);
        InStep.work.submit(() -> {}).get();
        phone.pause().stop();
        rest();
        assertTrue(!Core.open() && app.pages.get(0) instanceof Door);
        phone.restart().resume();
        type("Master password", MASTER, true);
        rest();
        press("Passwords tab");
        assertTrue("it was linked, so it goes on by itself", sees("Steam"));
    }

    @Test public void the_answer_about_a_finger_comes_too_late() throws Exception {
        unlock();
        press("Settings");
        press("Security");
        Page page = app.pages.get(2);
        phone.pause().stop();
        page.later(page::again);
        rest();
        assertTrue(app.pages.size() == 1 && app.pages.get(0) instanceof Door);
    }

    @Test public void every_window_locks_at_once() throws Exception {
        unlock();
        Look.settings(app).edit().putInt("lock", 60).commit();
        ActivityController<MainActivity> its = phone;
        phone.pause().stop();
        assertTrue(Core.open());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40));
        Intent ask = new Intent(RuntimeEnvironment.getApplication(), FillActivity.class).setAction("fill 1").putExtra("host", "netflix.com.example.org").putExtra("app", "com.brave.browser").putExtra("package", "com.brave.browser").putExtra("user", box(1)).putExtra("password", box(2));
        ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, ask).setup();
        app = made.get();
        rest();
        assertTrue(app.pages.get(0) instanceof PickPage);
        type("Search", "net", false);
        assertTrue(sees("Netflix"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(25));
        assertTrue(!Core.open() && app.pages.size() == 1 && app.pages.get(0) instanceof Door);
        assertEquals("nothing of the page before stays", 1, java.util.stream.IntStream.range(0, app.root.getChildCount()).filter(i -> app.root.getChildAt(i) instanceof Page).count());
        // Opened again for this one, it's closed with this one.
        type("Master password", MASTER, true);
        assertTrue(Core.open() && app.pages.get(0) instanceof PickPage);
        app.finish();
        assertFalse(Core.open());
        made.pause().stop().destroy();
        its.destroy();
        phone = null;
    }

    @Test public void two_quick_presses_on_save_make_one() throws Exception {
        unlock();
        press("Passwords tab");
        press("New password");
        type("Name", "Corner Library", false);
        View save = all().stream().filter(view -> said(view).equals("Save")).findFirst().get();
        save.performClick();
        save.performClick();
        rest();
        assertEquals(1, Core.rows("corner library", "").length());
    }

    @Test public void a_strange_answer_from_drive_ends_nothing() throws Exception {
        unlock();
        Drive drive = linked();
        for (RuntimeException one : new RuntimeException[] {new IllegalArgumentException("Unknown document"), new UnsupportedOperationException(), new NullPointerException(), new SecurityException(), new IllegalStateException("made up")}) {
            drive.strange = one;
            InStep.trouble = null;
            app.step();
            rest();
            assertEquals("The file in Google Drive can't be reached.", InStep.trouble);
        }
        back();
        app.go(new BringPage(app));
        rest();
        press("A copy from my PC");
        chosen(LETTER);
        assertTrue(app.pages.get(app.pages.size() - 1) instanceof BringPage);
        drive.strange = null;
        app.step();
        rest();
        assertNull(InStep.trouble);
    }

    @Test public void cut_off_while_writing_and_a_new_code_meanwhile() throws Exception {
        unlock();
        Drive drive = linked();
        // The first hundred bytes of its own letter: it writes that one again.
        drive.cut = true;
        Core.ask("save", "key", "", "title", "Something new", "username", "", "password", "x", "url", "", "notes", "", "code", "");
        app.step();
        rest();
        assertTrue(drive.there.length == 100 && InStep.trouble != null);
        drive.cut = false;
        app.step();
        rest();
        assertTrue(drive.there.length > 1000 && InStep.trouble == null);
        // The same again, but now the PC got there first, with a new code. That one isn't written over.
        drive.cut = true;
        Core.ask("save", "key", "", "title", "Something else", "username", "", "password", "y", "url", "", "notes", "", "code", "");
        app.step();
        rest();
        drive.cut = false;
        byte[] newer = Files.readAllBytes(TRIAL.resolve("pair/newer.step"));
        drive.there = newer;
        // The settings say it in the card at the top, so nothing comes up over them.
        press("Settings");
        app.step();
        rest();
        assertArrayEquals(newer, drive.there);
        assertTrue(InStep.newCode());
        assertTrue(sees("Link your PC again"));
        assertNull(of(app, "note"));
    }

    @Test public void what_is_half_typed_is_still_there_afterwards() throws Exception {
        unlock();
        press("Passwords tab");
        press("New password");
        String made = box("Password").getText().toString();
        // Copied out of the box by hand, to put it in at the site first. Nothing was typed yet.
        EditText box = box("Password");
        box.requestFocus();
        box.selectAll();
        assertTrue(box.onTextContextMenuItem(android.R.id.copy));
        assertEquals(made, copied());
        assertTrue("it has to be cleared again", Clip.waits && Look.settings(app).contains("copied"));
        type("Name", "Corner Library", false);
        phone.pause().stop();
        rest();
        assertFalse(Core.open());
        phone.restart().resume();
        rest();
        type("Master password", MASTER, true);
        assertTrue(app.pages.size() == 2 && app.pages.get(1) instanceof EditPage);
        assertTrue(box("Name").getText().toString().equals("Corner Library") && box("Password").getText().toString().equals(made));
        photo("45 half typed");
        press("Save");
        assertEquals(1, Core.rows("corner library", "").length());
        // Once saved, or left on purpose, it doesn't come back.
        for (int i = 0; i < 2; i++) {
            phone.pause().stop().restart().resume();
            rest();
            type("Master password", MASTER, true);
            assertEquals(1, app.pages.size());
            press("Passwords tab");
            press("New password");
            type("Name", "Not this one", false);
            back();
            back();
        }
        assertEquals(0, Core.rows("not this one", "").length());
    }

    @Test public void a_change_from_the_pc_while_the_form_is_open() throws Exception {
        unlock();
        press("Passwords tab");
        press("Netflix");
        press("Change");
        String key = Core.rows("netflix", "").optJSONObject(0).optString("key");
        // This comes in from the PC now.
        Core.ask("save", "key", key, "title", "Netflix", "username", "alex@example.com", "password", "newer from the PC", "url", "netflix.com", "notes", "written on the PC", "code", "");
        type("Username", "sam@example.com", false);
        // Also over a lock in between.
        phone.pause().stop().restart().resume();
        rest();
        type("Master password", MASTER, true);
        press("Save");
        JSONObject now = Core.ask("entry", "key", key);
        assertEquals("sam@example.com written on the PC newer from the PC", now.optString("username") + " " + now.optString("notes") + " " + Core.passwordOf(key));
    }

    @Test public void a_browser_page_without_an_address_always_asks() throws Exception {
        store();
        for (int i = 0; i < 2; i++) {
            Intent ask = new Intent(RuntimeEnvironment.getApplication(), FillActivity.class).setAction("fill 1").putExtra("host", "").putExtra("app", "com.brave.browser 00ff").putExtra("package", "com.brave.browser").putExtra("browser", true).putExtra("user", box(1)).putExtra("password", box(2));
            ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, ask).setup();
            app = made.get();
            rest();
            type("Master password", MASTER, true);
            assertFalse("it went in by itself", app.isFinishing());
            type("Search", "netflix", false);
            press("Netflix");
            assertFalse(app.isFinishing());
            press("Netflix");
            assertEquals("alex@example.com", filled(made.get()).get(0));
            made.pause().stop().destroy();
            app = null;
        }
        phone = null;
    }

    @Test public void a_neighbour_asks_once() throws Exception {
        store();
        for (int i = 0; i < 2; i++) {
            FillActivity over = over("help.netflix.com", "com.brave.browser", false);
            assertEquals("only where someone said yes", i == 1, over.isFinishing());
            if (i == 0) {
                press("Netflix");
                assertFalse(over.isFinishing());
                photo("46 a neighbour");
                press("Netflix");
            }
            assertEquals("alex@example.com", filled(over).get(0));
            phone.pause().stop().destroy();
        }
        assertFalse(over("other.netflix.com", "com.brave.browser", false).isFinishing());
    }

    @Test public void a_browser_is_believed_only_from_a_shop() throws Exception {
        var all = shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
        for (String shop : new String[] {"com.android.vending", "com.google.android.packageinstaller"}) {
            var one = new android.content.pm.PackageInfo();
            one.packageName = shop;
            one.applicationInfo = new android.content.pm.ApplicationInfo();
            one.applicationInfo.packageName = shop;
            one.applicationInfo.flags = android.content.pm.ApplicationInfo.FLAG_INSTALLED;
            all.installPackage(one);
        }
        var brave = new android.content.pm.PackageInfo();
        brave.packageName = "com.brave.browser";
        brave.applicationInfo = new android.content.pm.ApplicationInfo();
        brave.applicationInfo.packageName = brave.packageName;
        all.installPackage(brave);
        var by = RuntimeEnvironment.getApplication();
        assertFalse(FillService.vouched(by, brave.packageName));
        all.setInstallSourceInfo(brave.packageName, "com.google.android.packageinstaller", "com.google.android.packageinstaller");
        assertFalse(FillService.vouched(by, brave.packageName));
        all.setInstallSourceInfo(brave.packageName, "com.android.vending", "com.android.vending");
        assertTrue(FillService.vouched(by, brave.packageName));
        assertFalse(FillService.vouched(by, "org.mozilla.firefox"));
    }

    @Test public void what_was_typed_and_not_kept_is_forgotten() throws Exception {
        store();
        Form<android.view.autofill.AutofillId> typed = new Form<>();
        typed.typedPassword = "just typed";
        FillService.typed = typed;
        ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, new Intent(RuntimeEnvironment.getApplication(), FillActivity.class).setAction("save 1").putExtra("host", "example.org").putExtra("app", "x").putExtra("package", "x")).setup();
        app = made.get();
        rest();
        back();
        made.pause().stop().destroy();
        assertNull(FillService.typed);
        app = null;
    }

    @Test public void a_backup_is_read_back_and_never_left_half_made() throws Exception {
        unlock();
        press("Settings");
        press("Backup");
        Uri file = Uri.parse("content://made.up/backup");
        ByteArrayOutputStream wrote = new ByteArrayOutputStream();
        boolean[] opened = {false}, loses = {true};
        shadowOf(app.getContentResolver()).registerOutputStreamSupplier(file, () -> { opened[0] = true; wrote.reset(); return wrote; });
        shadowOf(app.getContentResolver()).registerInputStreamSupplier(file, () -> new ByteArrayInputStream(wrote.toByteArray(), 0, loses[0] ? 50 : wrote.size()));
        press("Save a backup");
        chosen(file);
        assertTrue(note().contains("Try another place"));
        loses[0] = false;
        press("Save a backup");
        // The logos go into the chest then, and the made-up clock runs ahead for that, so it's looked at right after it's said.
        Intent second = shadowOf(app).getNextStartedActivityForResult().intent;
        shadowOf(app).receiveResult(second, android.app.Activity.RESULT_OK, new Intent().setData(file));
        InStep.work.submit(() -> {}).get();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(note(), note().startsWith("Saved"));
        for (int i = 0; i < 6; i++) rest();
        photo("29 backup, saved");
        opened[0] = false;
        press("Save a backup");
        Intent ask = shadowOf(app).getNextStartedActivityForResult().intent;
        phone.pause().stop();
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        rest();
        phone.restart();
        shadowOf(app).receiveResult(ask, android.app.Activity.RESULT_OK, new Intent().setData(file));
        rest();
        assertFalse("the file was emptied for nothing", opened[0]);
    }

    /** Android's own files: how large they say they are, what's really in them, and which were taken away. */
    public static final class Files2 extends android.content.ContentProvider {
        static final java.util.Map<String, Object[]> all = new java.util.HashMap<>();
        static final List<String> gone = new ArrayList<>();
        @Override public boolean onCreate() { return true; }
        @Override public android.database.Cursor query(Uri file, String[] what, String a, String[] b, String c) {
            var out = new android.database.MatrixCursor(new String[] {android.provider.OpenableColumns.SIZE});
            out.addRow(new Object[] {all.get(file.getLastPathSegment())[0]});
            return out;
        }
        @Override public android.os.Bundle call(String what, String arg, android.os.Bundle with) {
            if (what.equals("android:deleteDocument")) gone.add(with.getParcelable("uri", Uri.class).getLastPathSegment());
            return new android.os.Bundle();
        }
        @Override public String getType(Uri file) { return null; }
        @Override public Uri insert(Uri file, android.content.ContentValues what) { return null; }
        @Override public int delete(Uri file, String a, String[] b) { return 0; }
        @Override public int update(Uri file, android.content.ContentValues what, String a, String[] b) { return 0; }
    }

    @Test public void only_a_file_that_is_surely_empty_is_taken_away() throws Exception {
        unlock();
        Robolectric.setupContentProvider(Files2.class, "files.made.up");
        Files2.gone.clear();
        byte[] nothing = {}, backup = "an earlier backup".getBytes();
        Object[][] files = {{"new", 0L, nothing}, {"earlier", (long) backup.length, backup}, {"unknown", null, nothing}, {"wrong size", 0L, backup}, {"away", 0L, null}};
        press("Settings");
        press("Backup");
        for (Object[] one : files) {
            Files2.all.put((String) one[0], new Object[] {one[1]});
            Uri file = new Uri.Builder().scheme("content").authority("files.made.up").appendPath("document").appendPath((String) one[0]).build();
            shadowOf(app.getContentResolver()).registerInputStreamSupplier(file, () -> { if (one[2] == null) throw new IllegalArgumentException(); return new ByteArrayInputStream((byte[]) one[2]); });
            press("Save a backup");
            Intent ask = shadowOf(app).getNextStartedActivityForResult().intent;
            phone.pause().stop();
            app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
            rest();
            phone.restart();
            shadowOf(app).receiveResult(ask, android.app.Activity.RESULT_OK, new Intent().setData(file));
            phone.resume();
            rest();
            type("Master password", MASTER, true);
            press("Settings");
            press("Backup");
        }
        assertEquals(List.of("new"), Files2.gone);
    }

    /** The words at the foot. */
    private String note() {
        for (int i = app.root.getChildCount() - 1; i >= 0; i--) if (app.root.getChildAt(i) instanceof TextView text) return text.getText().toString();
        return "";
    }

    @Test public void a_damaged_store_opens_from_its_copy() throws Exception {
        unlock();
        String key = Core.ask("save", "key", "", "title", "Corner Library", "username", "", "password", "made up", "url", "", "notes", "", "code", "");
        phone.pause().stop();
        Path file = new File(app.getNoBackupFilesDir(), "stash/vault.dat").toPath();
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length / 2] ^= 1;
        Files.write(file, bytes);
        phone.restart().resume();
        rest();
        type("Master password", MASTER, true);
        assertTrue(sees("is damaged, but copies"));
        photo("47 a damaged file");
        press("Open the last copy");
        photo("48 the last copy");
        type("Master password", "something else", true);
        assertTrue(sees("That password isn't right.") && !Core.open());
        back();
        assertTrue(sees("Open the last copy"));
        press("Open the last copy");
        type("Master password", MASTER, true);
        assertTrue(Core.open() && note().startsWith("This is the copy from "));
        assertEquals("made up", Core.passwordOf(key));
        // And when it's gone altogether.
        phone.pause().stop();
        Files.delete(file);
        phone.pause().stop().destroy();
        begin(false);
        assertTrue(sees("is gone, but copies"));
        press("Open the last copy");
        type("Master password", MASTER, true);
        assertEquals("made up", Core.passwordOf(key));
    }

    @Test public void drawing_does_not_wait_for_a_key() throws Exception {
        unlock();
        byte[] first = MASTER.getBytes(), other = "made-up other".getBytes();
        Core.slow = true;
        Thread off = new Thread(() -> Core.change(first, other, Core.now()));
        long began = System.nanoTime();
        off.start();
        Thread.sleep(20);
        long before = System.nanoTime();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        long waited = System.nanoTime() - before;
        off.join();
        Core.slow = false;
        assertTrue(waited + " of " + (System.nanoTime() - began), waited < (System.nanoTime() - began) / 2);
    }

    @Test public void pictures_for_the_store() throws Exception {
        begin(false);
        press("Start fresh");
        type("Master password", MASTER, false);
        type("Once more", MASTER, true);
        String[] names = {"Aster Bank", "Brickle", "Emberfall", "Farorbit", "Fogbell", "Hollowpine", "Kestrel", "Lowtide", "Moonmoth", "Northwind Mail", "Oakside Bakery", "Paperboat", "Plumdrop", "Snailpost", "Tinwhistle"};
        List<String> two = List.of("Aster Bank", "Farorbit", "Kestrel", "Moonmoth", "Northwind Mail");
        StringBuilder table = new StringBuilder("name,url,username,password,totp\n");
        for (int i = 0; i < names.length; i++) {
            String word = names[i].toLowerCase(java.util.Locale.ROOT).replace(" ", "");
            // Two share a password and one is short, so that the check-up has something to say.
            String password = names[i].equals("Fogbell") ? "fog12" : names[i].equals("Snailpost") || names[i].equals("Paperboat") ? "Quiet-Harbour-58" : "Tq7#" + word + "-Vm" + (31 + i) + "xk";
            table.append(names[i]).append(",https://").append(word).append(".example,alex@").append(word).append(".example,").append(password).append(',').append(two.contains(names[i]) ? "JBSWY3DPEHPK3PX" + "ABCDEFGHIJKLMNO".charAt(i) : "").append('\n');
        }
        press("Bring passwords in");
        press("Another app");
        chosen(file("Passwords.csv", table.toString().getBytes(StandardCharsets.UTF_8)));
        press("Add ");
        assertEquals(1, app.pages.size());
        for (String name : names) for (String only : List.of("passwords", "codes")) {
            org.json.JSONArray rows = Core.rows(name, only);
            if (rows.length() > 0) Core.logo(rows.optJSONObject(0).optString("key"), Files.readAllBytes(TRIAL.resolve("shop/" + name + ".png")), Core.now());
        }
        for (String[] group : new String[][] {{"Home", "Aster Bank", "Oakside Bakery", "Plumdrop", "Snailpost"}, {"Fun", "Emberfall", "Farorbit", "Moonmoth", "Tinwhistle"}, {"Work", "Brickle", "Northwind Mail", "Kestrel", "Paperboat"}, {"Outside", "Hollowpine", "Fogbell", "Lowtide"}}) {
            org.json.JSONArray in = new org.json.JSONArray();
            for (int i = 1; i < group.length; i++) in.put(key(group[i]));
            Core.ask("group", "was", "", "name", group[0], "members", in);
        }
        app.changed();
        press("Codes tab");
        // Until what it said about them is gone.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        rest();
        photo("60 store codes");
        assertTrue(sees("Kestrel") && !sees("Brickle"));
        press("Passwords tab");
        photo("61 store passwords");
        press("Moonmoth");
        photo("62 store entry");
        assertTrue(sees("alex@moonmoth.example"));
        back();
        press("Settings");
        photo("63 store settings");
        press("Security");
        press("Reused: 2");
        photo("64 store check-up");
        back();
        back();
        press("Backup");
        press("Bring passwords in");
        photo("65 store bring in");
        back();
        back();
        press("Your PC");
        photo("66 store pc");
    }

    /** What Android is asked for. The one for the Play Store can't go online, and says nothing of GitHub. */
    // ------------------------------------------------------------ a copy every day

    private void login(String title, String user, String password, String url, String notes) throws Exception {
        Core.ask("save", "logo", null, "from", null, "key", "", "title", title, "username", user, "password", password, "url", url, "notes", notes, "code", "");
        app.changed();
        rest();
    }

    /** Once it was scrolled to, all of it is on the screen. */
    private void whole(String words) {
        View one = all().stream().filter(view -> said(view).equals(words)).findFirst().get();
        one.requestRectangleOnScreen(new Rect(0, 0, one.getWidth(), one.getHeight()), true);
        Rect seen = new Rect();
        assertTrue(words + " isn't on the screen", one.getGlobalVisibleRect(seen));
        assertEquals(words + " is cut off", one.getHeight(), seen.height());
        assertTrue(one.getHeight() >= ((TextView) one).getLayout().getHeight());
    }

    /** Another app with files, which answers what Android asks one: a folder on this PC. */
    public static final class Shelf extends android.content.ContentProvider {
        static File at;
        /** It answers nothing, or it says that it kept something and didn't. */
        static boolean away, half;
        static final List<String> wrote = new ArrayList<>();

        private static File of(Uri file) {
            String id = android.provider.DocumentsContract.getDocumentId(file);
            return id.equals("root") ? at : new File(at, id.substring(5));
        }
        @Override public boolean onCreate() { return true; }
        @Override public android.database.Cursor query(Uri file, String[] what, String a, String[] b, String c) {
            if (away) throw new IllegalStateException("made up: gone");
            var out = new android.database.MatrixCursor(what);
            for (File one : file.getLastPathSegment().equals("children") ? at.listFiles() : new File[] {of(file)}) out.addRow(java.util.Arrays.stream(what).map(name -> switch (name) {
                case "document_id" -> "root/" + one.getName();
                case "_display_name" -> one.getName();
                case "_size" -> one.length();
                default -> throw new AssertionError(name);
            }).toArray());
            return out;
        }
        @Override public android.os.Bundle call(String what, String arg, android.os.Bundle with) {
            if (away) throw new IllegalStateException("made up: gone");
            Uri file = with.getParcelable("uri", Uri.class);
            android.os.Bundle out = new android.os.Bundle();
            if (what.equals("android:deleteDocument")) assertTrue(of(file).delete());
            else if (what.equals("android:createDocument")) {
                String name = with.getString("_display_name");
                try {
                    assertTrue(name + " is there already", new File(at, name).createNewFile());
                } catch (java.io.IOException e) {
                    throw new IllegalStateException(e);
                }
                out.putParcelable("uri", android.provider.DocumentsContract.buildDocumentUriUsingTree(file, "root/" + name));
            } else throw new AssertionError(what);
            return out;
        }
        @Override public android.os.ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
            if (away) throw new java.io.FileNotFoundException();
            File file = of(uri);
            if (mode.startsWith("w")) {
                wrote.add(file.getName());
                if (half) file = new File(at.getParentFile(), "lost");
            }
            return android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.parseMode(mode));
        }
        @Override public String getType(Uri file) { return null; }
        @Override public Uri insert(Uri file, android.content.ContentValues what) { return null; }
        @Override public int delete(Uri file, String a, String[] b) { return 0; }
        @Override public int update(Uri file, android.content.ContentValues what, String a, String[] b) { return 0; }

        static Uri begin(String authority) throws Exception {
            at = Files.createTempDirectory("shelf").resolve("Backups").toFile();
            assertTrue(at.mkdir());
            away = half = false;
            wrote.clear();
            Daily.moment = 1;
            Robolectric.setupContentProvider(Shelf.class, authority);
            return android.provider.DocumentsContract.buildTreeDocumentUri(authority, "root");
        }

        static List<String> names() { return java.util.Arrays.stream(at.listFiles()).map(File::getName).sorted().toList(); }
        static byte[] read(String name) throws Exception { return Files.readAllBytes(new File(at, name).toPath()); }
    }

    private static final String DRIVE = "com.google.android.apps.docs.storage", PHONE = "com.android.externalstorage.documents";
    private static final long DAY = 86_400_000L;

    /** The copy of the last save, as every real phone has one beside the store. */
    private void saved() throws Exception {
        Core.ask("save", "logo", null, "from", null, "key", "", "title", "Corner Library", "username", "", "password", "made up", "url", "", "notes", "", "code", "");
        app.changed();
        rest();
    }

    private static List<android.app.job.JobInfo> jobs() { return RuntimeEnvironment.getApplication().getSystemService(android.app.job.JobScheduler.class).getAllPendingJobs(); }

    /** Android looks in, with Stash closed. Says whether it had to do something. */
    private boolean looksIn() throws Exception {
        var service = Robolectric.buildService(Daily.class).create();
        boolean busy = service.get().onStartJob(org.robolectric.shadow.api.Shadow.newInstanceOf(android.app.job.JobParameters.class));
        rest();
        return busy;
    }

    private void leaveIt() throws Exception {
        phone.pause().stop();
        rest();
        assertFalse(Core.open());
    }

    private Intent asks() { return shadowOf(app).getNextStartedActivityForResult().intent; }

    @Test public void a_copy_every_day_in_a_folder() throws Exception {
        Uri tree = Shelf.begin(PHONE);
        unlock();
        saved();
        press("Settings");
        press("Backup");
        photo("29 backup, by hand");
        assertTrue(sees("Every day, off"));
        press("Every day");
        photo("29 backup, where to");
        assertTrue(sees("Where should it go?"));
        press("A folder");
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, chosen(tree).getAction());
        rest();
        String first = "Stash copy " + Daily.day(Core.now()) + ".vault";
        assertEquals(List.of(first), Shelf.names());
        assertArrayEquals("not as it lies there", Files.readAllBytes(new File(app.getNoBackupFilesDir(), "stash/vault.dat").toPath()), Shelf.read(first));
        assertTrue(sees("Saved today") && sees("in Backups") && sees("Every day, on"));
        photo("29 backup, in a folder");
        assertEquals(1, jobs().size());
        assertTrue(jobs().get(0).isPersisted() && jobs().get(0).isPeriodic());
        // It opens with the master password and with nothing else.
        assertTrue(Core.read("copy.vault", Shelf.read(first), null).optBoolean("locked"));
        assertEquals(0, Core.read("copy.vault", Shelf.read(first), MASTER.getBytes(StandardCharsets.UTF_8)).optInt("new"));
        app.onBackPressed();
        rest();
        assertTrue(sees("Backup") && sees("Every day"));

        // Locked, and Android looks in: nothing more today, and one a day after that. Fourteen stay, and someone's own files too.
        leaveIt();
        Files.write(new File(Shelf.at, "Holiday.jpg").toPath(), new byte[] {1, 2, 3});
        Files.write(new File(Shelf.at, "Stash copy 2020-01-01.vault").toPath(), "not one of ours, just called that".getBytes());
        assertFalse(looksIn());
        for (int i = 0; i < 20; i++) {
            Core.pretend += DAY;
            assertTrue(looksIn());
            assertFalse(looksIn());
            assertFalse("it opened something", Core.open());
        }
        assertEquals(16, Shelf.names().size());
        assertTrue(Shelf.names().containsAll(List.of("Holiday.jpg", "Stash copy 2020-01-01.vault", "Stash copy " + Daily.day(Core.now()) + ".vault")));
        assertFalse(Shelf.names().contains(first));
    }

    @Test public void a_copy_every_day_in_google_drive() throws Exception {
        Shelf.begin(DRIVE);
        unlock();
        saved();
        press("Settings");
        press("Backup");
        press("Every day");
        press("Google Drive");
        photo("29 backup, the way to Drive");
        assertTrue(sees("then Save"));
        press("Choose the place");
        assertTrue(new File(Shelf.at, Daily.FILE).createNewFile());
        Uri file = android.provider.DocumentsContract.buildDocumentUri(DRIVE, "root/" + Daily.FILE);
        assertEquals(Daily.FILE, chosen(file).getStringExtra(Intent.EXTRA_TITLE));
        rest();
        photo("29 backup, in Drive");
        assertTrue(sees("Saved today") && sees("in Google Drive"));
        byte[] first = Shelf.read(Daily.FILE);
        // The same again isn't written again. After a change it is, over the same file.
        Shelf.wrote.clear();
        press("Save one now");
        assertEquals(List.of(), Shelf.wrote);
        login("Another", "alex", "made up too", "", "");
        press("Save one now");
        assertEquals(List.of(Daily.FILE), Shelf.names());
        assertFalse(java.util.Arrays.equals(first, Shelf.read(Daily.FILE)));

        // A new master password: the copy opens with that one right away.
        press("Every day");
        assertFalse(Daily.on(app));
        assertEquals(0, jobs().size());
        assertEquals(List.of(), app.getContentResolver().getPersistedUriPermissions());
        assertEquals("turning it off took the copy away", List.of(Daily.FILE), Shelf.names());
    }

    @Test public void a_new_master_password_goes_into_the_copy_at_once() throws Exception {
        Uri tree = Shelf.begin(PHONE);
        unlock();
        saved();
        daily(tree, true);
        press("Settings");
        press("Security");
        press("Master password");
        type("The one now", MASTER, false);
        type("New one", "made up again", false);
        type("Once more", "made up again", false);
        press("Change it");
        assertEquals("one a day", 1, Shelf.names().size());
        byte[] copy = Shelf.read(Shelf.names().get(0));
        assertTrue(Core.read("copy.vault", copy, "made up again".getBytes(StandardCharsets.UTF_8)).optInt("same") > 0);
        assertTrue(Core.read("copy.vault", copy, MASTER.getBytes(StandardCharsets.UTF_8)).optBoolean("locked"));
    }

    private void daily(Uri place, boolean folder) throws Exception {
        String[] why = {"never answered"};
        Daily.choose(app, place, folder, said -> why[0] = said);
        rest();
        assertNull(why[0]);
    }

    @Test public void a_place_that_is_gone_says_so_after_a_day() throws Exception {
        Uri tree = Shelf.begin(PHONE);
        unlock();
        saved();
        daily(tree, true);
        leaveIt();
        Shelf.away = true;
        Core.pretend += DAY;
        assertTrue(looksIn());
        // One day is nothing yet.
        assertTrue(Daily.well(app));
        Core.pretend += 2 * DAY;
        looksIn();
        assertFalse(Daily.well(app));
        phone.restart().start().resume();
        type("Master password", MASTER, true);
        assertTrue(note(), note().startsWith("No backup since "));
        press("Settings");
        assertEquals(Look.AMBER, ((TextView) one("Not saved")).getCurrentTextColor());
        press("Backup");
        photo("29 backup, not saved");
        assertTrue(sees("Not saved since") && sees("The folder can't be reached"));
        press("Try again");
        assertEquals("The folder can't be reached.", note());
        Shelf.away = false;
        press("Try again");
        assertTrue(sees("Saved today"));
        // Android took it back: it has to be chosen again.
        Shelf.away = true;
        app.getContentResolver().releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        Core.pretend += 3 * DAY;
        press("Save one now");
        assertTrue(sees("The folder was moved or removed"));
        press("Choose again");
        assertTrue(sees("Where should it go?"));
        app.onBackPressed();
        rest();
        assertFalse(sees("Where should it go?"));
    }

    @Test public void a_damaged_store_never_takes_a_copys_place() throws Exception {
        Shelf.begin(DRIVE);
        unlock();
        saved();
        assertTrue(new File(Shelf.at, Daily.FILE).createNewFile());
        daily(android.provider.DocumentsContract.buildDocumentUri(DRIVE, "root/" + Daily.FILE), false);
        byte[] good = Shelf.read(Daily.FILE);
        leaveIt();
        Path store = new File(app.getNoBackupFilesDir(), "stash/vault.dat").toPath();
        byte[] bad = Files.readAllBytes(store);
        bad[bad.length / 2] ^= 1;
        Files.write(store, bad);
        Core.pretend += DAY;
        Shelf.wrote.clear();
        looksIn();
        assertEquals(List.of(), Shelf.wrote);
        assertArrayEquals(good, Shelf.read(Daily.FILE));
        assertTrue("it says so though it didn't", Daily.title(app).startsWith("Saved yesterday"));
    }

    @Test public void half_a_copy_is_no_copy() throws Exception {
        Uri tree = Shelf.begin(PHONE);
        unlock();
        saved();
        daily(tree, true);
        List<String> before = Shelf.names();
        Shelf.half = true;
        Core.pretend += DAY;
        String[] why = {null};
        Daily.now(app, said -> why[0] = said);
        rest();
        assertEquals("The folder can't be reached", why[0]);
        // What was half made is gone, and the one from before is still there.
        assertEquals(before, Shelf.names());
    }

    @Test public void nothing_of_anyone_elses_is_written_over() throws Exception {
        Shelf.begin(DRIVE);
        unlock();
        saved();
        Uri file = android.provider.DocumentsContract.buildDocumentUri(DRIVE, "root/" + Daily.FILE);
        byte[] list = "a shopping list, and nothing of Stash's".getBytes();
        Files.write(new File(Shelf.at, Daily.FILE).toPath(), list);
        String[] why = {null};
        Daily.choose(app, file, false, said -> why[0] = said);
        rest();
        assertEquals("Something else is in that file", why[0]);
        assertFalse(Daily.on(app));
        assertEquals(List.of(), app.getContentResolver().getPersistedUriPermissions());
        assertArrayEquals(list, Shelf.read(Daily.FILE));
    }

    @Test public void choosing_nothing_leaves_it_off() throws Exception {
        Shelf.begin(PHONE);
        unlock();
        press("Settings");
        press("Backup");
        press("Every day");
        press("A folder");
        shadowOf(app).receiveResult(asks(), android.app.Activity.RESULT_CANCELED, null);
        rest();
        app.onBackPressed();
        rest();
        assertTrue(sees("Every day, off") && sees("Save a backup"));
        assertFalse(Daily.on(app));
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void a_copy_every_day_on_a_small_phone() throws Exception {
        Uri tree = Shelf.begin(PHONE);
        unlock();
        saved();
        press("Settings");
        press("Backup");
        press("Every day");
        photo("29 backup, where to, small");
        whole("Where should it go?");
        press("Google Drive");
        photo("29 backup, the way, small");
        whole("Choose the place");
        // It doesn't have to be scrolled to.
        android.graphics.Rect seen = new android.graphics.Rect();
        View place = one("Choose the place");
        assertTrue(place.getGlobalVisibleRect(seen) && seen.height() == place.getHeight());
        app.onBackPressed();
        rest();
        press("A folder");
        chosen(tree);
        rest();
        photo("29 backup, in a folder, small");
        whole("Saved today");
        whole("Save one now");
    }

    @Test public void the_one_for_the_store_stays_offline() throws Exception {
        List<String> asks = List.of(RuntimeEnvironment.getApplication().getPackageManager().getPackageInfo("cc.taskbar.stash", android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions);
        assertEquals(Renew.HERE, asks.contains("android.permission.INTERNET"));
        assertEquals(Renew.HERE, asks.contains("android.permission.REQUEST_INSTALL_PACKAGES"));
        unlock();
        assertFalse(sees("Look for updates?"));
        press("Settings");
        press("About");
        photo("51 about" + (Renew.HERE ? "" : " in the store"));
        assertEquals(Renew.HERE, sees("Look for updates"));
        assertEquals(Renew.HERE, sees("GitHub page"));
        if (Renew.HERE) {
            press("GitHub page");
            assertEquals("github.com", shadowOf(app).getNextStartedActivity().getData().getHost());
        }
        press("Privacy");
        assertEquals("https://taskbar.cc/stash/privacy/", shadowOf(app).getNextStartedActivity().getDataString());
    }

    /** Holds the clock of everything that moves, or it all runs on to its end by itself. */
    private static void held(boolean on) {
        org.robolectric.shadows.ShadowChoreographer.setPaused(on);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(on ? 15 : 1));
    }

    // ------------------------------------------------------------ a new version

    /** A made-up GitHub on this PC. */
    private com.sun.net.httpserver.HttpServer github;
    private final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
    private static final byte[] NEWER = "a made-up newer Stash".getBytes(StandardCharsets.UTF_8);

    /** The one that's on the made-up phone, whatever is being built. */
    private static final int MINE = 2;

    private void github(int code, String version, byte[] app, String sum) throws Exception {
        github = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        String text = "{\"code\": " + code + ", \"version\": \"" + version + "\", \"size\": " + NEWER.length + ", \"sha256\": \"" + sum + "\"}";
        github.createContext("/", ask -> {
            asked.add(ask.getRequestURI().getPath() + " " + ask.getRequestHeaders().getFirst("User-Agent"));
            byte[] out = ask.getRequestURI().getPath().endsWith(".json") ? text.getBytes(StandardCharsets.UTF_8) : app;
            ask.sendResponseHeaders(200, out.length);
            ask.getResponseBody().write(out);
            ask.close();
        });
        github.start();
        String at = "http://127.0.0.1:" + github.getAddress().getPort();
        Renew.text = at + "/newest.json";
        Renew.place = at + "/android-v%s/Stash.apk";
        android.content.pm.PackageManager packages = RuntimeEnvironment.getApplication().getPackageManager();
        android.content.pm.PackageInfo here = shadowOf(packages).getInternalMutablePackageInfo("cc.taskbar.stash");
        here.setLongVersionCode(MINE);
        here.signingInfo = signed("made-up key");
        there("made-up key", 99, "cc.taskbar.stash");
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(android.net.ConnectivityManager.class)).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, android.net.ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED));
    }

    private static android.content.pm.Signature keyed(String key) { return new android.content.pm.Signature(key.getBytes(StandardCharsets.UTF_8)); }

    /** With one key, or with the newest key first and then the ones that handed over to it, the oldest first. */
    private static android.content.pm.SigningInfo signed(String key, String... before) {
        android.content.pm.SigningInfo out = org.robolectric.shadow.api.Shadow.newInstanceOf(android.content.pm.SigningInfo.class);
        shadowOf(out).setSignatures(new android.content.pm.Signature[] {keyed(key)});
        if (before.length > 0) {
            List<android.content.pm.Signature> all = new java.util.ArrayList<>();
            for (String one : before) all.add(keyed(one));
            all.add(keyed(key));
            shadowOf(out).setPastSigningCertificates(all.toArray(new android.content.pm.Signature[0]));
        }
        return out;
    }

    /** What Android would say about the app that was downloaded. */
    private static void there(String key, long code, String name, String... before) {
        android.content.pm.PackageInfo out = new android.content.pm.PackageInfo();
        out.packageName = name;
        out.setLongVersionCode(code);
        out.signingInfo = signed(key, before);
        for (String file : new String[] {"new.part", "new.apk"}) shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).setPackageArchiveInfo(new File(RuntimeEnvironment.getApplication().getNoBackupFilesDir(), file).getPath(), out);
    }

    private static String sum(byte[] of) throws Exception { return String.format("%064x", new java.math.BigInteger(1, java.security.MessageDigest.getInstance("SHA-256").digest(of))); }

    private void renewed() throws Exception {
        for (int i = 0; i < 6; i++) {
            Renew.work.submit(() -> {}).get();
            rest();
        }
    }

    private static List<android.content.pm.PackageInstaller.SessionInfo> sessions() { return RuntimeEnvironment.getApplication().getPackageManager().getPackageInstaller().getMySessions(); }
    private static File newer() { return new File(RuntimeEnvironment.getApplication().getNoBackupFilesDir(), "new.apk"); }

    @After public void offline() {
        if (github != null) github.stop(0);
        newer().delete();
        if (Renew.going()) RuntimeEnvironment.getApplication().sendBroadcast(new Intent(RuntimeEnvironment.getApplication(), Renew.Answer.class).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED));
        shadowOf(Looper.getMainLooper()).idle();
        // The next test has a phone of its own.
        Renew.later(RuntimeEnvironment.getApplication());
        Renew.seen = 0;
        MainActivity.there.clear();
        Clip.waits = false;
    }

    @Test public void nothing_is_asked_until_it_is_switched_on() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        Look.settings(RuntimeEnvironment.getApplication()).edit().remove("renew").commit();
        unlock();
        renewed();
        photo("30 update by itself");
        assertTrue(sees("Look for updates?") && asked.isEmpty());
        press("Not now");
        renewed();
        assertFalse(sees("Look for updates?"));
        assertTrue(asked.isEmpty());
        press("Settings");
        press("About");
        photo("31 about with updates");
        assertTrue(asked.isEmpty());
    }

    @Test public void a_new_version_asks_and_never_goes_in_by_itself() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        Look.settings(RuntimeEnvironment.getApplication()).edit().remove("renew").putInt("lock", 300).commit();
        unlock();
        press("Turn on");
        renewed();
        assertEquals(List.of("/newest.json Stash", "/android-v9.0.0/Stash.apk Stash"), asked);
        assertArrayEquals(NEWER, Files.readAllBytes(newer().toPath()));
        assertTrue(sees("A new Stash is here") && sees(" \u2192  9.0.0") && sees("Update") && sees("Maybe later"));
        // Not again the same day.
        Renew.look(app);
        renewed();
        assertEquals(2, asked.size());
        phone.pause().stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        renewed();
        assertTrue(sessions().isEmpty());
        phone.restart().resume();
        rest();
        assertTrue(sees("A new Stash is here"));
    }

    /** "Later" holds for some days, and leaves a dot at the settings, where it can be had at any time. */
    @Test public void later_is_later() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        unlock();
        assertFalse(sees("Settings, new version"));
        Renew.turn(app, true, () -> {});
        renewed();
        press("Maybe later");
        assertFalse(app.asks());
        assertTrue(sees("Settings, new version") && sees("Codes"));
        app.lock();
        type("Master password", MASTER, true);
        rest();
        assertFalse(app.asks());
        press("Settings, new version");
        press("About");
        press("Stash 9.0.0");
        assertTrue(sees("A new Stash is here"));
        // Back is "Later" too, and closes only that.
        app.onBackPressed();
        rest();
        assertTrue(!app.asks() && sees("Look for updates"));
        app.onBackPressed();
        app.onBackPressed();
        rest();
        // Four days on it asks again.
        Look.settings(app).edit().putLong("newLater", System.currentTimeMillis() - 4 * 86_400_000L).commit();
        app.lock();
        type("Master password", MASTER, true);
        rest();
        assertTrue(sees("A new Stash is here"));
        // Nothing of it stays once Stash is locked.
        app.lock();
        assertFalse(app.asks());
        assertEquals(1, ((ViewGroup) app.root.getParent()).getChildCount());
    }

    /** It never comes between someone and what they're looking for. */
    @Test public void nothing_is_asked_while_something_is_looked_for() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        unlock();
        EditText search = null;
        for (View one : all()) if (one instanceof EditText box) search = box;
        search.setText("net");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(app.asks());
        assertTrue(sees("Settings, new version"));
    }

    /** Four fifths of it are here, and the rest hangs. */
    @Test public void the_bar_shows_how_far_it_is() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(android.net.ConnectivityManager.class)).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, android.net.ConnectivityManager.TYPE_MOBILE, 0, true, android.net.NetworkInfo.State.CONNECTED));
        java.util.concurrent.CountDownLatch hangs = new java.util.concurrent.CountDownLatch(1);
        github.createContext("/android-v9.0.0/", ask -> {
            ask.sendResponseHeaders(200, NEWER.length);
            ask.getResponseBody().write(NEWER, 0, 17);
            ask.getResponseBody().flush();
            try { hangs.await(); } catch (InterruptedException e) { }
            ask.getResponseBody().write(NEWER, 17, NEWER.length - 17);
            ask.close();
        });
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        photo("32 a new version, mobile data");
        tap("Update");
        for (int i = 0; i < 100 && Renew.part() < .6f; i++) Thread.sleep(20);
        assertEquals(.8f * 17 / NEWER.length, Renew.part(), .001f);
        // Drawn anew for each step of the clock, as a phone would.
        for (int i = 0; i < 40; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
            photo("33 downloading");
        }
        assertTrue(sees("Downloading, 60 percent") && sees("Stop") && !sees("Maybe later"));
        assertTrue(sessions().isEmpty());
        tap("Stop");
        hangs.countDown();
        for (int i = 0; i < 3; i++) renewed();
        assertTrue(sessions().isEmpty() && !newer().exists() && sees("Maybe later"));
    }

    /** Stopped while it's still downloading: nothing of it stays, and it can be pressed again. */
    @Test public void it_can_be_stopped() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        tap("Update");
        assertTrue(Renew.going());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(450));
        tap("Stop");
        for (int i = 0; i < 3; i++) renewed();
        assertTrue(!Renew.going() && !Renew.busy() && !handed());
        assertTrue(sessions().isEmpty());
        assertTrue(sees("Update") && sees("Maybe later"));
        press("Update");
        renewed();
        assertTrue(handed() && !sees("Stop"));
    }

    /** Put away while it's going, the codes can be used, and it's back before Stash closes. */
    @Test public void it_goes_on_behind_the_codes() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        tap("Update");
        app.onBackPressed();
        assertTrue(!app.asks() && Renew.going());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        assertTrue(!app.asks() && sees("Codes"));
        for (int i = 0; i < 3; i++) renewed();
        assertTrue(handed() && app.asks() && sees("Updating Stash"));
        // Now it's Android's, and there's no way back.
        app.onBackPressed();
        assertTrue(app.asks());
    }

    @Test public void what_went_wrong_is_on_the_sheet() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        newer().delete();
        github.stop(0);
        press("Update");
        renewed();
        assertTrue(sees("That didn't work") && sees("It couldn't be downloaded. Nothing has changed.") && sees("Try again"));
        photo("34 it didn't work");
        press("Maybe later");
        assertTrue(!app.asks() && Renew.wrong() == null);
    }

    /** The first time the new one is opened it says so, once. A Stash that was the newest already doesn't. */
    @Test public void the_new_one_says_that_it_is_in() throws Exception {
        github(MINE, "0.0.9", NEWER, sum(NEWER));
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(app.asks());
        // What the version before wrote down, also one that knew nothing of all this.
        Look.settings(app).edit().putBoolean("renew", true).putInt("newCode", MINE).remove("newSeen").commit();
        app.lock();
        type("Master password", MASTER, true);
        rest();
        assertTrue(sees("You're up to date") && !sees("Maybe later"));
        photo("34 the new one is in");
        press("Done");
        assertFalse(app.asks());
        app.lock();
        type("Master password", MASTER, true);
        rest();
        assertFalse(app.asks());
    }

    @Test public void one_that_is_not_right_is_thrown_away() throws Exception {
        github(99, "9.0.0", "something else, longer or not".substring(0, NEWER.length).getBytes(StandardCharsets.UTF_8), sum(NEWER));
        unlock();
        Renew.turn(app, true, () -> app.say(Renew.how(app)));
        renewed();
        assertEquals(2, asked.size());
        assertFalse(newer().exists());
    }

    @Test public void one_from_someone_else_is_thrown_away() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        unlock();
        there("another key", 99, "cc.taskbar.stash");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(newer().exists());
        there("made-up key", 99, "some.other.app");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(newer().exists());
        there("made-up key", MINE, "cc.taskbar.stash");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(newer().exists());
        there("made-up key", 99, "cc.taskbar.stash");
        Renew.turn(app, true, () -> {});
        renewed();
        assertTrue(newer().exists());
    }

    @Test public void a_key_can_hand_over_to_a_new_one() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        unlock();
        // Handed over by a key that isn't this app's.
        there("new key", 99, "cc.taskbar.stash", "another key");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(newer().exists());
        there("new key", 99, "cc.taskbar.stash", "made-up key");
        Renew.turn(app, true, () -> {});
        renewed();
        assertTrue(newer().exists());
        // Once handed over, the old key alone counts for nothing any more.
        shadowOf(app.getPackageManager()).getInternalMutablePackageInfo("cc.taskbar.stash").signingInfo = signed("new key", "made-up key");
        there("made-up key", 99, "cc.taskbar.stash");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(newer().exists());
        // The next one may come with the new key only, as from the Play Store.
        there("new key", 99, "cc.taskbar.stash");
        Renew.turn(app, true, () -> {});
        renewed();
        assertTrue(newer().exists());
    }

    @Test public void the_newest_one_stays() throws Exception {
        github(MINE, "0.0.9", NEWER, sum(NEWER));
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertEquals(1, asked.size());
        assertEquals("This is the newest one.", Renew.how(app));
        assertFalse(newer().exists());
    }

    @Test public void on_mobile_data_it_waits_for_a_press() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(app == null ? RuntimeEnvironment.getApplication().getSystemService(android.net.ConnectivityManager.class) : null).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, android.net.ConnectivityManager.TYPE_MOBILE, 0, true, android.net.NetworkInfo.State.CONNECTED));
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertEquals(1, asked.size());
        assertTrue(sees("A new Stash is here"));
        shadowOf(app).grantPermissions("android.permission.POST_NOTIFICATIONS");
        press("Update");
        renewed();
        assertEquals(1, sessions().size());
        // Android wants to ask first.
        app.sendBroadcast(new Intent(app, Renew.Answer.class).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT, new Intent("made.up.QUESTION")));
        renewed();
        assertEquals("made.up.QUESTION", shadowOf(app).getNextStartedActivity().getAction());
        assertTrue(sees("Update") && !Renew.going());
    }

    /** One press, a bar to see it by, and a notice afterwards: Android closes an app that's renewed. */
    @Test public void a_press_puts_the_new_version_in() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertTrue(newer().exists() && sees("A new Stash is here") && sees(" \u2192  9.0.0"));
        assertTrue(sessions().isEmpty());
        photo("32 a new version");
        // What was copied can't be cleared once Android has ended Stash.
        Clip.copy(app, "made-up copied");
        assertEquals("made-up copied", copied());
        press("Update");
        renewed();
        assertNull(copied());
        assertEquals(1, sessions().size());
        assertTrue(Renew.going() && sees("It closes for a moment at the end") && !sees("Update"));
        photo("33 updating");
        // Leaving meanwhile doesn't start it a second time.
        int id = sessions().get(0).getSessionId();
        phone.pause().stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        renewed();
        assertEquals(id, sessions().get(0).getSessionId());
        // The new one is in.
        android.app.NotificationManager notices = RuntimeEnvironment.getApplication().getSystemService(android.app.NotificationManager.class);
        new Renew.Here().onReceive(app, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        android.app.Notification notice = shadowOf(notices).getNotification(Renew.NOTICE);
        assertEquals("Stash is updated", shadowOf(notice).getContentTitle());
        assertNull(notices.getNotificationChannel("new").getSound());
        assertEquals(MainActivity.class.getName(), shadowOf(notice.contentIntent).getSavedIntent().getComponent().getClassName());
        phone.start().resume();
        assertNull(shadowOf(notices).getNotification(Renew.NOTICE));
        // Without a press nobody is told.
        phone.pause().stop();
        new Renew.Here().onReceive(app, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertNull(shadowOf(notices).getNotification(Renew.NOTICE));
        phone.start().resume();
        app.sendBroadcast(new Intent(app, Renew.Answer.class).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED));
        renewed();
        assertFalse(Renew.going());
    }

    /** Android was told to go on with it: only then does it end Stash. */
    private static boolean handed() { return Look.settings(RuntimeEnvironment.getApplication()).getBoolean("newTell", false); }

    @Test public void a_new_version_waits_for_what_is_typed() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        // Before it's ready someone writes down a new password, and copies it.
        app.go(new EditPage(app, null, null));
        assertFalse(MainActivity.idle());
        Renew.now(app);
        renewed();
        renewed();
        assertTrue(Renew.going() && !handed());
        Clip.copy(app, "a made-up new one");
        renewed();
        assertEquals("a made-up new one", copied());
        // Also with Stash left for a moment, to put it in somewhere.
        Look.settings(app).edit().putInt("lock", 300).commit();
        phone.pause().stop();
        renewed();
        renewed();
        assertTrue(app.pages.get(app.pages.size() - 1) instanceof EditPage && !handed());
        phone.start().resume();
        app.close(app.pages.get(app.pages.size() - 1));
        assertTrue(MainActivity.idle());
        for (int i = 0; i < 3; i++) renewed();
        assertTrue(handed());
        assertNull(copied());
        // One more in the very last second: the new version clears it.
        Clip.copy(app, "made-up and late");
        assertEquals("made-up and late", copied());
        new Renew.Here().onReceive(app, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertNull(copied());
        // And never what was copied later, somewhere else.
        app.getSystemService(ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("", "a shopping list"));
        new Renew.Here().onReceive(app, new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));
        assertEquals("a shopping list", copied());
    }

    private void says(int status, Intent question) throws Exception {
        app.sendBroadcast(new Intent(app, Renew.Answer.class).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, status).putExtra(Intent.EXTRA_INTENT, question));
        renewed();
    }

    @Test public void what_android_says_while_stash_is_left_is_seen_later() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Look.settings(app).edit().putInt("lock", 300).commit();
        Renew.turn(app, true, () -> {});
        renewed();
        press("Update");
        renewed();
        phone.pause().stop();
        says(android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED, null);
        phone.restart().resume();
        rest();
        assertTrue(sees("Update") && !sees("It closes for a moment at the end"));
        // Its question waits until Stash is in front again.
        press("Update");
        renewed();
        phone.pause().stop();
        says(android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION, new Intent("made.up.QUESTION"));
        assertNull(shadowOf(app).getNextStartedActivity());
        phone.restart().resume();
        rest();
        assertEquals("made.up.QUESTION", shadowOf(app).getNextStartedActivity().getAction());
        assertTrue(sees("Update"));
        // One that was given up long ago changes nothing.
        press("Update");
        renewed();
        app.sendBroadcast(new Intent(app, Renew.Answer.class).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED).putExtra(android.content.pm.PackageInstaller.EXTRA_SESSION_ID, 123456));
        renewed();
        assertTrue(Renew.going());
    }

    @Test public void a_file_that_does_not_answer_stops_nothing_for_good() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        java.util.concurrent.CountDownLatch hangs = new java.util.concurrent.CountDownLatch(1);
        try {
            InStep.work.execute(() -> { try { hangs.await(); } catch (InterruptedException e) { } });
            Renew.now(app);
            for (int i = 0; i < 3; i++) {
                Renew.work.submit(() -> {}).get();
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            }
            assertTrue(Renew.going() && Renew.busy());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));
            assertTrue(!Renew.going() && !Renew.busy());
        } finally {
            hangs.countDown();
        }
        renewed();
        assertFalse(handed());
        assertTrue(sees("The file for your PC doesn't answer. Nothing has changed."));
        press("Try again");
        renewed();
        assertTrue(handed());
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void a_new_version_with_the_largest_letters() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        photo("34 a new version, largest letters");
        assertTrue(sees("A new Stash is here"));
        press("Update");
        renewed();
        photo("34 updating, largest letters");
        assertTrue(sees("It closes for a moment at the end"));
    }

    /** Android's question about notices comes once, and whatever the answer, the new version goes in. */
    @Test public void notices_are_asked_for_once() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        press("Update");
        renewed();
        assertTrue(sessions().isEmpty() && !Renew.going());
        // Android says so while Stash is still behind the question.
        phone.pause();
        app.onRequestPermissionsResult(2, new String[] {"android.permission.POST_NOTIFICATIONS"}, new int[] {-1});
        phone.resume();
        assertTrue(sees("It closes for a moment at the end") && !sees("Update"));
        renewed();
        assertEquals(1, sessions().size());
        app.sendBroadcast(new Intent(app, Renew.Answer.class).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED));
        renewed();
        assertTrue(!Renew.going() && sees("Update"));
        press("Update");
        renewed();
        assertTrue(Renew.going());
    }

    @Test public void without_the_internet_nothing_breaks() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        github.stop(0);
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertEquals("GitHub can't be reached just now.", Renew.how(app));
        assertTrue(Core.open());
    }

    @Test public void looking_for_a_new_version_leaves_what_is_typed() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        unlock();
        Page[] drawn = {null};
        int[] times = {0};
        app.go(drawn[0] = new Page(app) {
            @Override void again() { times[0]++; }
        });
        rest();
        Renew.turn(app, true, () -> {});
        renewed();
        assertEquals(2, asked.size());
        assertEquals(0, times[0]);
    }

    // ------------------------------------------------------------ left, dark, slept, ended

    private Intent asks(String host) { return new Intent(RuntimeEnvironment.getApplication(), FillActivity.class).setAction("fill 1").putExtra("host", host).putExtra("app", "com.brave.browser 00ff").putExtra("package", "com.brave.browser").putExtra("browser", true).putExtra("user", box(1)).putExtra("password", box(2)); }

    /** Left with "after 5 minutes", then the phone slept for three hours: its own clock for timers stands still in that, and Android 14 drops the word that the screen went dark. */
    @Test public void asks_again_after_hours_asleep() throws Exception {
        unlock();
        Look.settings(app).edit().putInt("lock", 300).commit();
        phone.pause().stop();
        Core.pretend += 3 * 3600_000L;
        ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, asks("netflix.com")).setup();
        boolean filled = made.get().isFinishing() && shadowOf(made.get()).getResultIntent() != null;
        assertFalse("it was filled in without asking", filled);
    }

    /** Android takes the window away, not the app. */
    @Test public void locks_without_a_window() throws Exception {
        unlock();
        Look.settings(app).edit().putInt("lock", 60).commit();
        phone.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofHours(1));
        Core.pretend += 3600_000L;
        begin(false);
        assertTrue(app.pages.get(0) instanceof Door);
    }

    @Test public void every_window_locks() throws Exception {
        store();
        Look.settings(RuntimeEnvironment.getApplication()).edit().putInt("lock", 60).putBoolean("logins", true).commit();
        ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, asks("example.org")).setup();
        app = made.get();
        rest();
        type("Master password", MASTER, true);
        assertTrue(app.pages.get(0) instanceof PickPage);
        made.pause().stop();
        begin(false);
        phone.pause().stop();
        made.restart().start().resume();
        made.get().finish();
        made.pause().stop().destroy();
        rest();
        phone.restart().start().resume();
        rest();
        assertTrue(!Core.open() && app.pages.get(0) instanceof Door);
    }

    @Test public void a_password_to_be_kept_survives_a_lock() throws Exception {
        store();
        Form<android.view.autofill.AutofillId> typed = new Form<>();
        typed.typedUser = "alex";
        typed.typedPassword = "just made at the site";
        FillService.typed = typed;
        ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, new Intent(RuntimeEnvironment.getApplication(), FillActivity.class).setAction("save 1").putExtra("host", "example.org").putExtra("app", "x").putExtra("package", "x")).setup();
        app = made.get();
        phone = (ActivityController) made;
        rest();
        type("Master password", MASTER, true);
        assertTrue(app.pages.get(0) instanceof EditPage);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        rest();
        assertTrue(app.pages.get(0) instanceof Door);
        type("Master password", MASTER, true);
        boolean closed = app.isFinishing();
        phone.pause().stop().destroy();
        begin(false);
        type("Master password", MASTER, true);
        assertTrue(!closed || app.pages.size() > 1);
    }

    @Test public void choosing_a_file_counts_once() throws Exception {
        unlock();
        app.chooseFile(uri -> {});
        Intent ask = shadowOf(app).getNextStartedActivityForResult().intent;
        // The list of files only lay over it, so it never stopped.
        phone.pause();
        shadowOf(app).receiveResult(ask, android.app.Activity.RESULT_CANCELED, null);
        phone.resume();
        rest();
        phone.pause().stop();
        assertFalse(Core.open());
    }

    @Test public void no_username_leaves_the_box_alone() throws Exception {
        unlock();
        Core.ask("save", "key", "", "title", "Nameless", "username", "", "password", "made up here", "url", "nameless.example", "notes", "", "code", "");
        phone.pause().stop().destroy();
        List<String> out = filled(over("nameless.example", "com.brave.browser", false));
        assertFalse("what was typed as the username is emptied", out.contains(""));
    }

    @Test public void a_full_phone_still_fills_in() throws Exception {
        store();
        File full = new File(RuntimeEnvironment.getApplication().getNoBackupFilesDir(), "stash/vault.dat.tmp");
        assertTrue(full.mkdirs());
        try {
            FillActivity over = over("www.netflix.com", "com.brave.browser", false);
            assertNotNull(shadowOf(over).getResultIntent());
        } finally { full.delete(); }
    }

    private static List<String> noted(MainActivity of) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < of.root.getChildCount(); i++) if (of.root.getChildAt(i) instanceof TextView text) out.add(text.getText().toString());
        return out;
    }

    @Test public void a_picker_left_behind_holds_nothing_up() throws Exception {
        store();
        ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, asks("netflix.com")).setup();
        rest();
        made.pause().stop();
        github(99, "9.0.0", NEWER, sum(NEWER));
        Look.settings(RuntimeEnvironment.getApplication()).edit().putBoolean("newAsked", true).commit();
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        press("Update");
        renewed();
        for (int i = 0; i < 60; i++) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1)); }
        renewed();
        boolean stuck = Renew.going();
        made.destroy();
        for (int i = 0; i < 4; i++) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40)); renewed(); }
        assertFalse(stuck);
    }

    @Test public void a_typed_master_password_goes_with_the_light() throws Exception {
        begin(true);
        box("Master password").setText(MASTER);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        phone.pause().stop();
        Core.pretend += 3600_000L;
        phone.restart().start().resume();
        rest();
        box("Master password").onEditorAction(EditorInfo.IME_ACTION_GO);
        rest();
        assertFalse(Core.open());
    }

    @Test public void dark_while_it_checks() throws Exception {
        begin(true);
        Look.settings(app).edit().putInt("lock", 300).commit();
        EditText box = box("Master password");
        box.setText(MASTER);
        // The key takes a moment, longer on a phone than here.
        var key = new java.util.concurrent.CountDownLatch(1);
        InStep.work.execute(() -> { try { key.await(); } catch (InterruptedException e) { throw new IllegalStateException(e); } });
        box.onEditorAction(EditorInfo.IME_ACTION_GO);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
        phone.pause().stop();
        shadowOf(Looper.getMainLooper()).idle();
        key.countDown();
        rest();
        assertFalse(Core.open());
    }

    @Test public void made_anew_keeps_the_form() throws Exception {
        unlock();
        press("Passwords tab");
        press("New password");
        type("Name", "Corner Library", false);
        phone.recreate();
        app = phone.get();
        rest();
        assertEquals(2, app.pages.size());
    }

    @Test public void copied_and_then_ended() throws Exception {
        unlock();
        press("Copy the code for GitHub");
        assertNotNull(copied());
        phone.pause().stop().destroy();
        // Android or the phone's maker ended the app, and with it what would have cleared it.
        Clip.waits = false;
        Core.pretend += 60_000;
        begin(false);
        phone.windowFocusChanged(true);
        rest();
        assertNull(copied());
    }

    /** One quick double tap on the wrong line, before anyone could have read the question. */
    @Test public void a_double_tap_is_one_press() throws Exception {
        store();
        FillActivity over = over("netflix.com.example.org", "com.brave.browser", false);
        type("Search", "netflix", false);
        View line = all().stream().filter(view -> said(view).equals("Netflix")).findFirst().get();
        while (!line.isClickable()) line = (View) line.getParent();
        line.performClick();
        line.performClick();
        assertNull(shadowOf(over).getResultIntent());
    }

    // ---- groups, the bin and own logos

    /** What MainActivity does with it: put away as Stash locks, and there again once it's open. */
    private GroupsPage.One locked(GroupsPage.One form) throws Exception {
        form.keep();
        app.lock();
        rest();
        assertFalse(Core.open());
        assertTrue(Core.unlock(MASTER.getBytes(StandardCharsets.UTF_8)));
        JSONObject draft = Core.ask("draft");
        assertTrue(draft.optBoolean("group"));
        app.only(new ListPage(app));
        GroupsPage.One again = new GroupsPage.One(app, draft);
        app.go(again);
        rest();
        return again;
    }

    private static List<String> inside(String group) {
        org.json.JSONArray rows = Core.ask("rows", "search", "", "only", "", "group", group);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) out.add(rows.optJSONObject(i).optString("name"));
        java.util.Collections.sort(out);
        return out;
    }

    private static JSONObject group(String name) {
        org.json.JSONArray groups = Core.ask("groups");
        for (int i = 0; i < groups.length(); i++) if (groups.optJSONObject(i).optString("name").equals(name)) return groups.optJSONObject(i);
        return null;
    }

    @Test public void a_group_half_made_survives_a_lock() throws Exception {
        unlock();
        GroupsPage.One form = new GroupsPage.One(app, null, key("Netflix"));
        app.go(form);
        rest();
        form.keep();
        assertNull("nothing was done in it yet", Core.ask("draft"));
        type("Name", "Holidays", false);
        press("Colour 5");
        press("Spotify");
        form = locked(form);
        assertEquals("Holidays", box("Name").getText().toString());
        line("half made", "Netflix", true);
        line("half made", "Spotify", true);
        line("half made", "PayPal", false);
        // Back asks once, also about what was there again.
        back();
        assertEquals(2, app.pages.size());
        press("Save");
        assertEquals(1, app.pages.size());
        assertEquals(List.of("Netflix", "Spotify"), inside("Holidays"));
        assertEquals(4, group("Holidays").optInt("colour"));
        assertNull("saved, so there's nothing to keep", Core.ask("draft"));
        form = new GroupsPage.One(app, group("Holidays"), null);
        app.go(form);
        rest();
        press("Spotify");
        form.keep();
        back();
        back();
        assertNull("left on purpose", Core.ask("draft"));
        assertEquals(2, inside("Holidays").size());
        // Its group is removed on the PC while it waits, so it's a new one with all that was in it.
        form = new GroupsPage.One(app, group("Holidays"), null);
        app.go(form);
        rest();
        press("Spotify");
        press("PayPal");
        form.keep();
        Core.ask("ungroup", "name", "Holidays");
        locked(form);
        press("Save");
        assertEquals(List.of("Netflix", "PayPal"), inside("Holidays"));
    }

    @Test public void a_change_from_the_pc_while_a_group_is_open() throws Exception {
        unlock();
        String netflix = key("Netflix"), spotify = key("Spotify"), paypal = key("PayPal");
        Core.ask("group", "was", "", "name", "Mine", "colour", 1, "put", new org.json.JSONArray(List.of(netflix, spotify)));
        GroupsPage.One form = new GroupsPage.One(app, group("Mine"), null);
        app.go(form);
        rest();
        press("Spotify");
        // This comes in from the PC now.
        Core.ask("member", "key", paypal, "name", "Mine", "on", true);
        Core.ask("group", "was", "Mine", "colour", 6);
        app.again();
        rest();
        line("from the PC", "PayPal", true);
        line("unticked in here", "Spotify", false);
        // And this one while it's put away.
        form.keep();
        Core.ask("member", "key", key("Reddit"), "name", "Mine", "on", true);
        locked(form);
        press("Save");
        assertEquals(List.of("Netflix", "PayPal", "Reddit"), inside("Mine"));
        assertEquals(6, group("Mine").optInt("colour"));
    }

    @Test public void a_group_among_thousands() throws Exception {
        unlock();
        StringBuilder csv = new StringBuilder("name,url,username,password\n");
        for (int i = 0; i < 1500; i++) csv.append("Site ").append(i).append(",https://site").append(i).append(".example,alex").append(i).append(",made up ").append(i).append('\n');
        Core.read("made up.csv", csv.toString().getBytes(StandardCharsets.UTF_8), null);
        Core.ask("bring in", "group", false);
        app.again();
        rest();
        long at = System.nanoTime();
        app.go(new GroupsPage.One(app, null, null));
        rest();
        System.out.println("a group among thousands: " + (System.nanoTime() - at) / 1_000_000 + " ms");
        assertTrue("only what's near the screen", all().size() < 400);
        type("Name", "Some", false);
        org.json.JSONArray rows = Core.rows("", "");
        android.widget.ScrollView page = (android.widget.ScrollView) all().stream().filter(view -> view instanceof android.widget.ScrollView).findFirst().get();
        List<String> ticked = new ArrayList<>();
        // All the way down, with one ticked here and there, and what's at the foot can be reached.
        for (int line : new int[] {3, 700, 701, 1200, rows.length() - 1}) {
            page.scrollTo(0, Look.dp(58) * line);
            rest();
            Rect seen = new Rect();
            for (View view : all()) if (said(view).endsWith(", not in it") && view.getGlobalVisibleRect(seen) && view.getHeight() == seen.height()) {
                ticked.add(said(view).replace(", not in it", ""));
                view.performClick();
                assertTrue(said(view), said(view).endsWith(", in it"));
                break;
            }
        }
        assertEquals(5, ticked.size());
        assertTrue(all().size() < 600);
        View last = all().stream().filter(view -> said(view).startsWith(rows.optJSONObject(rows.length() - 1).optString("name") + ",")).findFirst().get();
        View card = (View) last.getParent().getParent();
        assertEquals("the card ends with the last one", card.getHeight(), ((View) last.getParent()).getBottom());
        // Used again further up, a line doesn't keep the tick of another.
        page.scrollTo(0, 0);
        rest();
        assertEquals(1, all().stream().filter(view -> said(view).endsWith(", in it")).count());
        press("Save");
        java.util.Collections.sort(ticked);
        assertEquals(ticked, inside("Some"));
    }

    @Test public void a_switch_that_was_not_kept_goes_back() throws Exception {
        unlock();
        Core.ask("group", "was", "", "name", "Mine");
        app.go(new GroupsPage(app, key("Netflix")));
        rest();
        // No room for the store: a folder is in its way.
        File way = new File(RuntimeEnvironment.getApplication().getNoBackupFilesDir(), "stash/vault.dat.tmp");
        assertTrue(way.mkdirs());
        press("Mine");
        assertTrue(way.delete());
        assertEquals(List.of(), inside("Mine"));
        assertTrue("it says it's in there", sees("Mine, off") && all().stream().noneMatch(view -> view instanceof Look.Toggle one && one.on()));
        press("Mine");
        assertEquals(List.of("Netflix"), inside("Mine"));
    }

    @Test public void removing_a_logo_takes_two_presses() throws Exception {
        unlock();
        String bakery = key("Corner Bakery");
        Core.logo(bakery, orange(), Core.now());
        Core.ask("save", "key", "", "title", "Corner Bakery", "username", "sam", "password", "made up", "url", "", "notes", "", "code", "");
        app.again();
        app.go(new EditPage(app, Core.ask("entry", "key", bakery), ""));
        rest();
        press("Logo");
        press("Yours");
        hold();
        assertTrue(note(), note().equals("2 entries use it. Press again to remove it."));
        // Too late, on another tab in between, and with something picked in between.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        hold();
        press("Logos");
        press("Yours");
        hold();
        ((LogosPage) app.pages.get(app.pages.size() - 1)).again();
        press("Search logos");
        back();
        hold();
        assertEquals("one that was held once is gone", 1, own());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        // Another one takes its place in the list, so its number is another's now.
        hold();
        Core.logo(key("Netflix"), small(0xFF2FA0E0), Core.now());
        app.again();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        hold();
        assertEquals("another one was removed", 2, own());
        assertTrue(note(), note().equals("1 entry uses it. Press again to remove it."));
        tap("Netflix");
        rest();
        assertEquals(1, own());
        assertNotNull("the bakery's went", icon("Corner Bakery"));
    }

    /** Holds the first of someone's own. */
    private void hold() {
        all().stream().filter(View::isLongClickable).findFirst().get().performLongClick();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    }

    private static byte[] small(int colour) throws Exception {
        ByteArrayOutputStream picture = new ByteArrayOutputStream();
        java.awt.image.BufferedImage drawn = new java.awt.image.BufferedImage(60, 60, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 60; y++) for (int x = 0; x < 60; x++) drawn.setRGB(x, y, colour);
        javax.imageio.ImageIO.write(drawn, "png", picture);
        return picture.toByteArray();
    }

    @Test public void a_picture_is_drawn_once() throws Exception {
        unlock();
        byte[] one = orange(), other = small(0xFF2FA0E0);
        Bitmap first = Core.preview(one);
        assertSame(first, Core.preview(one));
        assertNotSame(first, Core.preview(other));
        Bitmap last = Core.preview(other);
        assertThrows(IllegalStateException.class, () -> Core.preview(new byte[] {1, 2, 3}));
        assertSame(last, Core.preview(other));
        // Nothing of it stays when Stash locks.
        app.lock();
        assertNotSame(last, Core.preview(other));
    }

    @Test public void an_earlier_password_covers_itself_again() throws Exception {
        unlock();
        String key = key("Netflix"), before = Core.passwordOf(key);
        Core.ask("save", "key", key, "title", "Netflix", "username", "alex@example.com", "password", "another", "url", "netflix.com", "notes", "", "code", "");
        app.go(new EarlierPage(app, key));
        rest();
        press("Show password");
        assertTrue(sees(before) && sees("Hide password"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));
        assertFalse(sees(before));
        press("Show password");
        press("Hide password");
        assertFalse(sees(before));
    }

    @Test public void leaving_while_a_file_is_opened_waits_for_nothing() throws Exception {
        unlock();
        byte[] copy = Files.readAllBytes(TRIAL.resolve("vault.dat"));
        long at = System.nanoTime();
        Core.read("vault.dat", copy, MASTER.getBytes(StandardCharsets.UTF_8));
        long takes = System.nanoTime() - at;
        app.go(new BringPage(app));
        rest();
        press("A copy from my PC");
        chosen(file("vault.dat", copy));
        box("Master password").setText(MASTER);
        tap("Open");
        while (!Core.slow) Thread.sleep(1);
        at = System.nanoTime();
        app.onBackPressed();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        long waited = System.nanoTime() - at;
        assertTrue(waited / 1_000_000 + " ms of " + takes / 1_000_000, waited < takes / 2);
        rest();
        assertEquals(1, app.pages.size());
        // And nothing of the file is left.
        assertTrue(assertThrows(IllegalStateException.class, () -> Core.ask("bring in", "group", false)).getMessage().contains("again"));
    }

    @Test public void what_came_from_the_pc_meanwhile_is_not_brought_in_twice() throws Exception {
        unlock();
        app.go(new BringPage(app));
        rest();
        press("Another app");
        chosen(file("Chrome Passwords.csv", "name,url,username,password\nCorner Library,https://library.example,alex,made-up-and-long-1\n".getBytes(StandardCharsets.UTF_8)));
        Core.ask("save", "key", "", "title", "Corner Library", "username", "alex", "password", "made-up-and-long-1", "url", "https://library.example", "notes", "", "code", "");
        tap("Add 1 password");
        assertEquals("Nothing new in it.", note());
        assertEquals(1, Core.rows("library", "").length());
    }

    @Test public void a_group_is_called_what_the_box_says() throws Exception {
        unlock();
        app.go(new GroupsPage.One(app, null, null));
        rest();
        EditText box = box("Name");
        for (char one : "Everything for the holidays in 2027".toCharArray()) box.append("" + one);
        String said = box.getText().toString();
        press("Save");
        assertNotNull(said, group(said));
    }

    @Test public void a_group_half_made_is_there_after_a_lock() throws Exception {
        unlock();
        app.go(new GroupsPage.One(app, null, null));
        rest();
        type("Name", "Holidays", false);
        press("Netflix");
        phone.pause().stop().restart().resume();
        rest();
        type("Master password", MASTER, true);
        assertEquals("Holidays", box("Name").getText().toString());
        line("half made", "Netflix", true);
        press("Save");
        assertEquals(List.of("Netflix"), inside("Holidays"));
    }

    @Test public void put_back_twice_is_once() throws Exception {
        unlock();
        for (String name : new String[] {"Netflix", "Spotify", "Corner Bakery"}) Core.ask("remove", "key", key(name));
        app.go(new SettingsPage.BinPage(app));
        rest();
        for (int i = 0; i < 2; i++) {
            all().stream().filter(view -> said(view).equals("Put back")).findFirst().get().performClick();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
        rest();
        assertEquals(2, Core.<org.json.JSONArray>ask("bin").length());
        press("Put back");
        assertEquals(1, Core.<org.json.JSONArray>ask("bin").length());
    }

    @Test public void a_code_someone_else_has_stays_in_the_bin() throws Exception {
        unlock();
        String link = "otpauth://totp/Corner%20Shop:alex?secret=NB2W45DFOIZA2345&issuer=Corner%20Shop";
        Core.ask("remove", "key", Core.<String>ask("save", "key", "", "title", "", "password", "", "code", link));
        Core.ask("save", "key", "", "title", "Work", "username", "sam", "password", "made up", "code", "NB2W45DFOIZA2345");
        app.go(new SettingsPage.BinPage(app));
        rest();
        tap("Put back");
        assertEquals("Work has this code already.", note());
        assertEquals(1, Core.<org.json.JSONArray>ask("bin").length());
    }

    // ---- the list, the settings and the look

    private void animations(float scale) throws Exception { android.animation.ValueAnimator.class.getMethod("setDurationScale", float.class).invoke(null, scale); }

    private String message() throws Exception { return ((TextView) of(app, "note")).getText().toString(); }

    /** Made-up logins that don't need looking at, for a long list. */
    private void many(int many) throws Exception {
        StringBuilder csv = new StringBuilder("name,url,username,password,note\n");
        for (int i = 0; i < many; i++) csv.append(String.format("Made up %04d,https://made%d.example/,person%d@example.com,xK9$mQ2w%dZp!7,\n", i, i, i, i));
        Core.read("made up.csv", csv.toString().getBytes(StandardCharsets.UTF_8), new byte[0]);
        Core.ask("bring in", "replace", false, "group", false);
        app.changed();
        rest();
    }

    @Test public void the_tick_is_there_with_animations_off() throws Exception {
        unlock();
        animations(0);
        try {
            tap("Copy the code for GitHub");
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000));
            assertEquals(1f, of(app.pages.get(0), "copiedMuch"));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700));
            assertEquals("it goes again", 0f, of(app.pages.get(0), "copiedMuch"));
            press("Passwords tab");
            press("GitHub");
            tap("Copy code");
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000));
            assertEquals(1f, of(app.pages.get(1), "copied"));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700));
            assertEquals(0f, of(app.pages.get(1), "copied"));
        } finally {
            animations(1);
        }
    }

    @Test public void what_talkback_says() throws Exception {
        unlock();
        press("Passwords tab");
        press("Netflix");
        assertTrue(sees("Username, alex@example.com") && sees("Password, hidden") && sees("Website, netflix.com"));
        String password = Core.passwordOf(Core.rows("Netflix", "passwords").optJSONObject(0).optString("key"));
        assertFalse("a hidden password is never said", sees(password));
        press("Show password");
        assertTrue(sees("Password, " + password));
        press("Hide password");
        assertTrue(sees("Password, hidden") && !sees(password));
        press("Username");
        assertEquals("Username copied", message());
        assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, ((View) of(app, "note")).getAccessibilityLiveRegion());
        List<String> does = one("Website, ").createAccessibilityNodeInfo().getActionList().stream().map(action -> "" + action.getLabel()).toList();
        assertTrue("" + does, does.contains("Open") && does.contains("Copy"));
        back();
        press("GitHub");
        assertTrue(sees("Copy code for GitHub"));
    }

    @Test public void a_switch_says_what_it_is_now() throws Exception {
        unlock();
        boolean[] heard = {true};
        app.go(new Page(app) {{ toggle(card(scroll(whole())), Sign.AGAIN, "Made up", true, on -> heard[0] = on); }});
        rest();
        press("Made up, on");
        assertTrue(sees("Made up, off") && !heard[0]);
        press("Made up, off");
        assertTrue(sees("Made up, on") && heard[0]);
    }

    @Test public void the_chosen_colour_and_tab_say_so() throws Exception {
        unlock();
        EditPage form = new EditPage(app, null, "Netflix");
        app.go(form);
        rest();
        app.go(new LogosPage(app, form));
        rest();
        press("Drawings");
        assertTrue(one("Drawings").isSelected() && !one("Logos").isSelected());
        press("Colour 3");
        for (int i = 1; i <= 8; i++) assertEquals("Colour " + i, i == 3, one("Colour " + i).isSelected());
    }

    /** Everything on an empty page can be brought above the search, which lies over its foot. */
    private void empty() throws Exception {
        begin(false);
        press("Start fresh");
        type("Master password", "long enough", false);
        type("Once more", "long enough", true);
        android.widget.ScrollView around = (android.widget.ScrollView) of(app.pages.get(0), "around");
        View glass = (View) of(app.pages.get(0), "glass");
        for (String tab : new String[] {"Codes tab", "Passwords tab"}) {
            press(tab);
            ViewGroup empty = (ViewGroup) of(app.pages.get(0), "empty");
            assertTrue(sees("Bring passwords in") && sees("Link my PC"));
            around.scrollTo(0, 100_000);
            rest();
            View last = empty.getChildAt(empty.getChildCount() - 1);
            Rect seen = new Rect(), over = new Rect();
            assertTrue(last.getGlobalVisibleRect(seen) && glass.getGlobalVisibleRect(over));
            assertEquals("all of it", last.getHeight(), seen.height());
            assertTrue(tab + " " + seen + " under " + over, seen.bottom <= over.top);
        }
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 1.3f) public void an_empty_page_scrolls_on_a_small_phone() throws Exception { empty(); }
    @Test @Config(sdk = 36, qualifiers = "w892dp-h412dp-land-night-420dpi") public void an_empty_page_scrolls_on_its_side() throws Exception { empty(); }

    @Test public void the_check_up_is_worked_out_once_and_off_to_the_side() throws Exception {
        unlock();
        app.go(new SettingsPage(app));
        assertTrue("it can't hold the page up", CheckPage.known() == null && CheckPage.looking());
        assertTrue(sees("Security"));
        rest();
        JSONObject found = CheckPage.known();
        assertNotNull(found);
        press("Security");
        assertTrue(sees("Reused: 0"));
        back();
        assertSame("nothing changed, so it's still that", found, CheckPage.known());
        login("Made up", "alex", "abc12", "", "");
        assertNotSame(found, CheckPage.known());
        assertTrue(sees("1 to look at"));
        press("Security");
        assertTrue(sees("Short: 1"));
    }

    @Test public void a_check_up_for_a_locked_store_is_never_shown() throws Exception {
        unlock();
        login("Made up", "alex", "abc12", "", "");
        app.go(new SettingsPage(app));
        // It's found, and then Stash locks before it could be shown.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1));
        Core.aside.submit(() -> {}).get();
        app.lock();
        rest();
        assertTrue(!Core.open() && CheckPage.known() == null && !CheckPage.looking());
        assertTrue(app.pages.get(0) instanceof Door && !sees("to look at"));
        type("Master password", MASTER, true);
        press("Settings");
        assertTrue(sees("1 to look at"));
        app.lock();
        assertNull("names are in it", of(new CheckPage(app), "known"));
    }

    /** The first line that can be seen whole. Of the one above it the edge may still be there. */
    private static int top(android.widget.ListView list) {
        int at = 0;
        while (list.getChildAt(at).getTop() < 0) at++;
        return at;
    }

    private void size(int wide, int high) throws Exception {
        app.pages.get(0).setLayoutParams(new android.widget.FrameLayout.LayoutParams(Look.dp(wide), Look.dp(high)));
        rest();
    }

    @Test public void turning_the_phone_keeps_the_place() throws Exception {
        unlock();
        many(200);
        press("Passwords tab");
        android.widget.ListView list = (android.widget.ListView) of(app.pages.get(0), "list");
        list.setSelection(30);
        rest();
        String before = said(((ViewGroup) list.getChildAt(top(list))).getChildAt(0));
        size(892, 360);
        ViewGroup line = (ViewGroup) list.getChildAt(top(list));
        assertEquals("more beside each other", 7, line.getChildCount());
        boolean there = false;
        for (int i = 0; i < line.getChildCount(); i++) there |= said(line.getChildAt(i)).equals(before);
        assertTrue(before + " isn't on the first line, " + said(line.getChildAt(0)) + " is", there);
        int now = list.getFirstVisiblePosition() + top(list);
        // The other tab had its own place, and this one is still where it was after a look at that.
        press("Codes tab");
        press("Passwords tab");
        assertEquals(now, list.getFirstVisiblePosition() + top(list));
        // It's wider than this window, so it can't be pressed where it is.
        one("Show a list").performClick();
        list.setSelection(50);
        rest();
        int at = list.getFirstVisiblePosition();
        size(412, 780);
        assertEquals("one below the other nothing moves", at, list.getFirstVisiblePosition());
    }

    @Test public void the_other_tab_keeps_its_place_too() throws Exception {
        unlock();
        many(200);
        press("Passwords tab");
        android.widget.ListView list = (android.widget.ListView) of(app.pages.get(0), "list");
        list.setSelection(30);
        rest();
        press("Codes tab");
        size(892, 360);
        press("Passwords tab");
        assertEquals("of 7 beside each other instead of 3", 30 * 3 / 7, list.getFirstVisiblePosition() + top(list));
    }

    /** Android keeps what it measures lines with. What's left of other tests doesn't know how wide letters really are. */
    private static void letters() throws Exception {
        // Its paint stands in for the real one, so there's no use for it where that draws.
        org.junit.Assume.assumeTrue("LEGACY".equals(System.getProperty("robolectric.graphicsMode")));
        java.lang.reflect.Field lines = Class.forName("android.text.TextLine").getDeclaredField("sCached");
        lines.setAccessible(true);
        java.util.Arrays.fill((Object[]) lines.get(null), null);
        java.lang.reflect.Field pool = Class.forName("android.text.MeasuredParagraph").getDeclaredField("sPool");
        pool.setAccessible(true);
        while (((android.util.Pools.Pool<?>) pool.get(null)).acquire() != null);
    }

    /** Nothing in words is cut off, on any page that has lines of its own. */
    private void whole(boolean two) throws Exception {
        letters();
        unlock();
        String key = Core.rows("Netflix", "passwords").optJSONObject(0).optString("key");
        Core.ask("save", "logo", null, "from", null, "key", key, "title", "Netflix", "username", "alex@example.com", "password", "short1", "url", "https://netflix.com", "notes", "Made up", "code", "");
        login("Spare", "alex", "short1", "", "");
        press("Passwords tab");
        ViewGroup line = (ViewGroup) ((ViewGroup) of(app.pages.get(0), "list")).getChildAt(0);
        assertEquals("beside each other", two ? 2 : 3, line.getChildCount());
        List<java.util.function.Supplier<Page>> pages = List.of(() -> new SettingsPage(app), () -> new SettingsPage.SecurityPage(app), () -> new BackupPage(app), () -> new SettingsPage.AboutPage(app), () -> new SettingsPage.MasterPage(app),
            () -> new SettingsPage.FillPage(app, app.getSystemService(android.view.autofill.AutofillManager.class)), () -> new CheckPage(app), () -> new MakerPage(app), () -> new EarlierPage(app, key), () -> new EntryPage(app, key), () -> new SettingsPage.BinPage(app));
        Core.ask("remove", "key", Core.rows("GitHub", "passwords").optJSONObject(0).optString("key"));
        app.changed();
        for (java.util.function.Supplier<Page> make : pages) {
            Page page = make.get();
            app.go(page);
            rest();
            for (View view : all()) if (view instanceof TextView words && !(view instanceof EditText) && words.length() > 0 && words.getLayout() != null) {
                String what = page.getClass().getSimpleName() + ": " + words.getText();
                int last = words.getLayout().getLineCount() - 1, room = words.getWidth() - words.getPaddingLeft() - words.getPaddingRight();
                assertTrue(what, words.getMaxLines() != 1 || words.getPaint().measureText(words.getText().toString()) <= room + 1);
                assertEquals(what, 0, words.getLayout().getEllipsisCount(last));
                assertTrue(what + " is too low", words.getLayout().getHeight() * .85f <= words.getHeight() + 1);
                View in = (View) words.getParent();
                assertTrue(what + " sticks out", in instanceof android.widget.ScrollView || words.getTop() >= 0 && words.getBottom() <= in.getHeight());
            }
            app.close(page);
            rest();
        }
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 1.3f, shadows = {RealPaint.class, RealPaint.Words.class}) public void nothing_is_cut_off_on_a_small_phone() throws Exception { whole(false); }
    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2, shadows = {RealPaint.class, RealPaint.Words.class}) public void nothing_is_cut_off_with_the_largest_letters() throws Exception { whole(true); }
    @Test @Config(sdk = 36, qualifiers = "w360dp-h780dp-night-480dpi", fontScale = 1.3f, shadows = {RealPaint.class, RealPaint.Words.class}) public void nothing_is_cut_off_on_a_narrow_phone() throws Exception { whole(false); }
    @Test @Config(sdk = 36, qualifiers = "w360dp-h780dp-night-480dpi", fontScale = 2, shadows = {RealPaint.class, RealPaint.Words.class}) public void nothing_is_cut_off_on_a_narrow_phone_with_the_largest_letters() throws Exception { whole(true); }

    @Test @Config(sdk = 36, qualifiers = "w411dp-h891dp-night-420dpi", shadows = {RealPaint.class, RealPaint.Words.class}) public void on_a_usual_phone_lines_are_as_high_as_ever() throws Exception {
        letters();
        unlock();
        press("Settings");
        assertEquals(Look.dp(60), ((View) one("Security").getParent()).getHeight());
        assertEquals(Look.dp(98), ((View) one("Lock").getParent()).getHeight());
        press("Security");
        assertEquals(Look.dp(98), one("Reused").getHeight());
        assertEquals(Look.dp(60), one("Clear what was copied").getHeight());
        back();
        app.go(new EntryPage(app, Core.rows("Netflix", "passwords").optJSONObject(0).optString("key")));
        rest();
        assertEquals(Look.dp(58), one("Website, ").getHeight());
    }

    @Test public void dates_read_like_dates() throws Exception {
        java.util.TimeZone zone = java.util.TimeZone.getDefault();
        java.util.Locale tongue = java.util.Locale.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
            // Stash is in English, whatever the phone is in.
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("es-ES"));
            long noon = java.time.LocalDate.of(2026, 12, 30).atTime(12, 0).toEpochSecond(java.time.ZoneOffset.UTC);
            Core.pretend = noon * 1000;
            Object[][] all = {{0L, "just now"}, {-40L, "just now"}, {60L * 2, "2 minutes ago"}, {60L * 119, "1 hour ago"}, {3600L * 5, "5 hours ago"}, {86_400L, "yesterday"}, {86_400L * 3, "3 days ago"}, {86_400L * 22, "8 Dec 2026"}, {86_400L * 400, "25 Nov 2025"}};
            for (Object[] one : all) assertEquals(one[1], Look.since(noon - (long) one[0]));
            assertEquals("Yesterday", Look.ago(noon - 86_400));
            assertEquals("8 Dec 2026", Look.ago(noon - 86_400 * 22));
        } finally {
            java.util.TimeZone.setDefault(zone);
            java.util.Locale.setDefault(tongue);
        }
    }

    @Test public void a_change_long_ago_has_a_date() throws Exception {
        unlock();
        login("Made up", "alex", "abc12", "", "");
        String key = Core.rows("Made up", "passwords").optJSONObject(0).optString("key");
        Core.pretend += 40L * 86_400_000;
        app.go(new EntryPage(app, key));
        rest();
        String when = all().stream().map(PretendPhone::said).filter(said -> said.startsWith("Changed ")).findFirst().get();
        assertTrue(when, when.matches("Changed \\d{1,2} [A-Z][a-z]{2} \\d{4}"));
    }

    @Test public void holding_a_code_is_told_once_ever() throws Exception {
        unlock();
        more("", "", "", "otpauth://totp/Old%20Bank:alex?secret=MZXW6YTBOJQWCYLB&issuer=Old%20Bank");
        app.changed();
        rest();
        press("Copy the code for Old Bank");
        assertEquals("Hold it to open it.", message());
        app.quiet();
        press("Copy the code for Old Bank");
        assertNull(of(app, "note"));
        app.lock();
        rest();
        type("Master password", MASTER, true);
        press("Copy the code for Old Bank");
        assertNull("not after opening Stash again either", of(app, "note"));
    }

    /** Someone changes the size of everything in Android's settings. */
    private void dots(int dpi) throws Exception {
        RuntimeEnvironment.setQualifiers("+" + dpi + "dpi");
        android.content.res.Configuration now = new android.content.res.Configuration(app.getResources().getConfiguration());
        now.densityDpi = dpi;
        android.util.DisplayMetrics size = new android.util.DisplayMetrics();
        size.setTo(app.getResources().getDisplayMetrics());
        size.densityDpi = dpi;
        size.density = size.scaledDensity = dpi / 160f;
        app.getResources().updateConfiguration(now, size);
        app.getWindow().getDecorView().dispatchConfigurationChanged(now);
        rest();
    }

    @Test public void another_display_size_measures_everything_anew() throws Exception {
        unlock();
        press("Passwords tab");
        type("Search", "g", false);
        press("GitHub");
        ListPage before = (ListPage) app.pages.get(0);
        dots(560);
        assertEquals(3.5f, Look.density, .001f);
        assertTrue("still in there", app.pages.size() == 2 && app.pages.get(1) instanceof EntryPage);
        assertEquals(Look.dp(236), one("Copy code").getHeight());
        back();
        assertNotSame(before, app.pages.get(0));
        assertEquals("g", box("Search").getText().toString());
        assertEquals(Look.dp(114), one("GitHub").getHeight());
        assertEquals(1, app.root.getChildCount());
    }

    @Test public void another_display_size_while_stash_is_locked() throws Exception {
        unlock();
        phone.pause().stop();
        assertTrue(!Core.open() && app.pages.get(0) instanceof Door);
        dots(560);
        phone.restart().start().resume();
        rest();
        assertEquals(Look.dp(250), ((float[]) of(of(app.pages.get(0), "stage"), "to"))[2], 1);
        type("Master password", MASTER, true);
        assertEquals(Look.dp(48), one("Settings").getWidth());
    }

    @Test public void what_is_typed_stays_when_the_display_size_changes() throws Exception {
        unlock();
        press("Passwords tab");
        press("New password");
        type("Name", "Corner Library", false);
        dots(560);
        assertEquals("Corner Library", box("Name").getText().toString());
        press("Save");
        assertEquals(1, app.pages.size());
    }

    private long stays(String what) throws Exception {
        app.say(what);
        View note = (View) of(app, "note");
        long from = android.os.SystemClock.uptimeMillis();
        while (note.getParent() != null && android.os.SystemClock.uptimeMillis() - from < 20_000) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        return android.os.SystemClock.uptimeMillis() - from;
    }

    @Test public void a_longer_message_stays_longer() throws Exception {
        unlock();
        long few = stays("Changed."), some = stays("Your PC has a new code. Link it again in the settings."), much = stays("made-up words ".repeat(30));
        assertTrue("" + few, few >= 2800 && few <= 3300);
        assertTrue("" + some, some > few + 1000 && some < much);
        assertTrue("" + much, much >= 6000 && much <= 6500);
    }

    /** A finger that lands so far below it, in dp. */
    private boolean beside(View what, float below) throws Exception {
        int[] at = new int[2], root = new int[2];
        what.getLocationInWindow(at);
        app.root.getLocationInWindow(root);
        long now = android.os.SystemClock.uptimeMillis();
        float x = at[0] - root[0] + what.getWidth() / 2f, y = at[1] - root[1] + what.getHeight() + below * Look.density;
        boolean[] pressed = {false};
        what.setOnClickListener(v -> pressed[0] = true);
        app.root.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, 0, x, y, 0));
        app.root.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 40, 1, x, y, 0));
        rest();
        return pressed[0];
    }

    @Test public void a_finger_just_beside_something_small_still_presses_it() throws Exception {
        unlock();
        Core.ask("sort");
        app.changed();
        rest();
        View group = one("Email group");
        group.requestRectangleOnScreen(new Rect(0, 0, group.getWidth(), group.getHeight()), true);
        assertTrue("a group", beside(group, 1.5f));
        assertFalse("but not from anywhere", beside(one("Email group"), 6));
        press("Settings");
        assertTrue("the lock", beside(one("Lock"), .7f));
        login("Made up", "alex", "abc12", "", "");
        Core.ask("remove", "key", Core.rows("Made up", "passwords").optJSONObject(0).optString("key"));
        app.go(new SettingsPage.BinPage(app));
        rest();
        assertTrue("one that was removed", beside(one("Put back"), 2.5f));
        back();
        EditPage form = new EditPage(app, null, "Netflix");
        app.go(form);
        rest();
        app.go(new LogosPage(app, form));
        rest();
        assertTrue("a tab", beside(one("Drawings"), 2.5f));
        assertTrue("a button at the top", beside(one("Done"), 1.5f));
    }

    @Test public void without_a_password_there_is_no_line_for_it() throws Exception {
        unlock();
        login("Only a site", "alex", "", "https://example.org/way/in", "Under the mat");
        app.go(new EntryPage(app, Core.rows("Only a site", "").optJSONObject(0).optString("key")));
        rest();
        assertFalse(sees("Password") || sees("Show password") || sees("Weak"));
        assertTrue(sees("Username, alex") && sees("Website, example.org"));
        one("Website, ").performLongClick();
        rest();
        assertEquals("https://example.org/way/in", copied());
        assertEquals("Website copied", message());
        assertTrue("it's cleared like everything else", Clip.waits);
        press("Notes");
        assertEquals("Under the mat", copied());
        assertEquals("Notes copied", message());
        assertTrue(app.getSystemService(ClipboardManager.class).getPrimaryClipDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
        // A press still opens it.
        while (shadowOf(app).getNextStartedActivity() != null);
        press("Website, ");
        assertEquals(Intent.ACTION_VIEW, shadowOf(app).getNextStartedActivity().getAction());
    }

    @Test public void earlier_passwords_cover_themselves_again() throws Exception {
        unlock();
        Look.settings(app).edit().putInt("lock", 300).commit();
        String key = Core.rows("Netflix", "passwords").optJSONObject(0).optString("key"), was = Core.passwordOf(key);
        Core.ask("save", "logo", null, "from", null, "key", key, "title", "Netflix", "username", "alex", "password", "another-Boat-1984", "url", "", "notes", "", "code", "");
        app.changed();
        app.go(new EarlierPage(app, key));
        rest();
        assertTrue(sees("Password until just now, hidden"));
        press("Show password");
        assertTrue(sees(was) && sees("Hide password"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31));
        assertTrue(!sees(was) && sees("Show password"));
        press("Show password");
        assertTrue(sees(was));
        // Stash is left, though it stays open for a while.
        phone.pause().stop();
        // A real window tells its pages that it's left. The one in here never does.
        app.pages.get(1).onVisibilityAggregated(false);
        assertTrue(Core.open());
        assertFalse(sees(was));
        phone.restart().start().resume();
        rest();
        assertTrue(Core.open() && !sees(was));
        press("Show password");
        EarlierPage page = (EarlierPage) app.pages.get(1);
        back();
        List<View> left = new ArrayList<>();
        all(page, left);
        assertTrue(left.stream().noneMatch(view -> said(view).contains(was)));
    }

    @Test public void what_is_used_is_counted_without_waiting_for_it() throws Exception {
        unlock();
        String last = Core.rows("", "codes").optJSONObject(3).optString("key"), name = Core.rows("", "codes").optJSONObject(3).optString("name");
        java.util.concurrent.CountDownLatch hold = new java.util.concurrent.CountDownLatch(1);
        Core.aside.execute(() -> {
            try {
                hold.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        // Something else is going on off to the side, and the code is copied all the same.
        for (int i = 0; i < 9; i++) tap("Copy the code for " + name);
        assertTrue(copied().matches("\\d{6}"));
        assertNotEquals(last, Core.rows("", "codes").optJSONObject(0).optString("key"));
        hold.countDown();
        rest();
        assertEquals("the most used one comes first", last, Core.rows("", "codes").optJSONObject(0).optString("key"));
    }

    // ---- the form, scanning and linking

    @Test public void a_code_scanned_over_an_old_one() throws Exception {
        unlock();
        String alone = Core.ask("save", "key", "", "title", "Corner Shop", "username", "alex", "password", "", "code", "NB2W45DFOIZA2345");
        app.go(new EntryPage(app, alone));
        rest();
        press("Change");
        press("Scan");
        ((ScanPage) app.pages.get(app.pages.size() - 1)).read("otpauth://totp/Corner%20Shop:alex?secret=GEZDGNBVGY3TQOJS&issuer=Corner%20Shop");
        rest();
        press("Save");
        assertEquals(1, Core.<org.json.JSONArray>ask("bin").length());
        assertEquals(1, Core.rows("Corner Shop", "").length());
        assertFalse(app.pages.get(app.pages.size() - 1) instanceof EditPage);
    }

    @Test public void an_entry_removed_on_the_pc_can_still_be_saved() throws Exception {
        unlock();
        press("Passwords tab");
        press("Netflix");
        press("Change");
        type("Notes", "a long story typed on the phone", false);
        Core.ask("remove", "key", key("Netflix"));
        app.again();
        rest();
        press("Save");
        assertEquals("a long story typed on the phone", Core.<JSONObject>ask("entry", "key", key("Netflix")).optString("notes"));
    }

    @Test public void dark_while_a_page_slides_away() throws Exception {
        unlock();
        press("Passwords tab");
        press("Corner Bakery");
        press("Change");
        press("Logo");
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        try {
            tap("Done");
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(48));
            app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
            assertEquals("only the door is left", 1, app.root.getChildCount());
            app.getWindow().getDecorView().dispatchApplyWindowInsets(new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 84, 0, 0)).build());
            rest();
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(false);
        }
    }

    /** "Done" is pressed while Google Drive is waited for and the picture isn't read yet. */
    @Test public void done_before_the_picture_is_read() throws Exception {
        unlock();
        press("Passwords tab");
        press("Corner Bakery");
        press("Change");
        press("Logo");
        shadowOf(app.getContentResolver()).registerInputStream(Uri.parse("content://made.up/picture"), new ByteArrayInputStream(orange()));
        var hold = new java.util.concurrent.CountDownLatch(1);
        Core.aside.execute(() -> { try { hold.await(); } catch (InterruptedException e) { throw new IllegalStateException(e); } });
        tap("Use my own picture");
        shadowOf(app).receiveResult(shadowOf(app).getNextStartedActivityForResult().intent, android.app.Activity.RESULT_OK, new Intent().setData(Uri.parse("content://made.up/picture")));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals("Reading the picture.", note());
        tap("Done");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        tap("Save");
        assertTrue(app.pages.get(app.pages.size() - 1) instanceof EditPage);
        hold.countDown();
        rest();
        EditPage form = (EditPage) app.pages.get(app.pages.size() - 1);
        assertFalse(form.reading);
        assertTrue("it's in the form", form.fresh() || note().equals("That picture couldn't be opened."));
    }

    @Test public void the_logo_stays_if_the_picture_cannot_be_kept() throws Exception {
        unlock();
        String key = key("Corner Bakery");
        Object icon = Core.<org.json.JSONArray>ask("colours") == null ? null : Core.<JSONObject>ask("logos", "search", "", "colour", 2).optJSONArray("plain").optInt(4);
        Core.ask("save", "key", key, "title", "Corner Bakery", "username", "", "password", "x", "url", "", "notes", "", "code", "", "logo", Core.ask("kept", "icon", icon));
        app.again();
        app.go(new EntryPage(app, key));
        rest();
        press("Change");
        // Read as a picture here, but no use as a logo.
        ((EditPage) app.pages.get(app.pages.size() - 1)).picked("", new byte[] {1, 2, 3});
        press("Save");
        assertEquals(icon, Core.<JSONObject>ask("entry", "key", key).opt("icon"));
    }

    @Test public void another_colour_for_a_drawing_that_is_picked() throws Exception {
        unlock();
        press("Passwords tab");
        press("Corner Bakery");
        press("Change");
        EditPage form = (EditPage) app.pages.get(app.pages.size() - 1);
        press("Logo");
        press("Drawings");
        int drawing = Core.<JSONObject>ask("logos", "search", "", "colour", 0).optJSONArray("plain").optInt(3), other = Core.<JSONObject>ask("logos", "search", "", "colour", 5).optJSONArray("plain").optInt(3);
        press("Colour 1");
        form.picked(Core.ask("kept", "icon", drawing), null);
        press("Colour 6");
        assertEquals((Integer) other, form.icon);
    }

    @Test public void unlinking_takes_two_presses() throws Exception {
        unlock();
        linked();
        app.go(new PcPage(app, null));
        rest();
        tap("Unlink");
        assertNotNull(Core.ask("linked"));
        tap("Unlink");
        assertNull(Core.ask("linked"));
        assertFalse(InStep.on(app));
    }

    private android.view.ViewParent card(String name) { return ((View) one(name).getParent()).getParent(); }

    private static boolean within(View one, View card) {
        for (Object at = one; at instanceof View; at = ((View) at).getParent()) if (at == card) return true;
        return false;
    }

    /** The PC in the settings while it's linked, and once something's in the way. */
    @Test public void the_linked_pc_in_the_settings() throws Exception {
        unlock();
        linked();
        shadowOf(app.getSystemService(android.view.autofill.AutofillManager.class)).setAutofillSupported(true);
        press("Settings");
        // It would look lost in a card of its own.
        View card = (View) card("Groups");
        assertTrue(within(one("Fill in passwords"), card) && within(one("Security"), card) && !within(one("About"), card));
        assertTrue(sees("Linked with your PC") && sees("Synced just now") && !sees("Not linked"));
        List<String> two = all().stream().filter(view -> view instanceof TextView).map(PretendPhone::said).filter(said -> said.contains("\n")).toList();
        assertEquals(1, two.size());
        assertTrue(two.get(0), two.get(0).matches("\\d+ passwords\n\\d+ codes?"));
        photo("14 settings, linked");
        InStep.trouble = "It isn't there.";
        app.again();
        rest();
        assertTrue(sees("Your PC isn't reached"));
        photo("14 settings, not reached");
        press("Your PC isn't reached");
        assertTrue(app.pages.get(app.pages.size() - 1) instanceof PcPage);
        // Looked again with the settings open, they say so by themselves.
        app.onBackPressed();
        rest();
        app.step();
        rest();
        assertTrue(sees("Linked with your PC"));
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void the_linked_pc_on_a_small_phone() throws Exception {
        the_linked_pc_in_the_settings();
        whole("Linked with your PC");
        whole("Synced just now");
    }

    @Test @Config(sdk = 36, qualifiers = "w360dp-h780dp-night-480dpi") public void the_linked_pc_on_a_narrow_phone() throws Exception { the_linked_pc_in_the_settings(); }

    @Test public void unlinked_while_it_was_looking() throws Exception {
        unlock();
        Drive drive = linked();
        shadowOf(app.getContentResolver()).registerInputStreamSupplier(LETTER, () -> {
            Core.ask("unlink");
            InStep.off(app);
            return new ByteArrayInputStream(drive.there);
        });
        app.step();
        rest();
        assertNull(InStep.trouble);
    }

    @Test public void a_full_phone_says_so() throws Exception {
        unlock();
        app.say("Couldn't save: No space left on device (os error 28)");
        assertEquals("Your phone is full, so that wasn't saved.", note());
    }

    // ---- a window that's gone, and what it leaves behind

    /** Closed with back, opened again and in use: the time the first one had left doesn't count any more. */
    @Test public void a_closed_window_never_locks_the_next_one() throws Exception {
        unlock();
        Look.settings(app).edit().putInt("lock", 60).commit();
        app.finish();
        phone.pause().stop().destroy();
        assertFalse(Core.open());
        begin(false);
        type("Master password", MASTER, true);
        assertTrue(Core.open());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(70));
        assertTrue("locked in the middle of it", Core.open());
    }

    /** Filled in somewhere while Stash was open, and then back in Stash. */
    @Test public void having_filled_in_never_locks_stash_in_use() throws Exception {
        unlock();
        Look.settings(app).edit().putInt("lock", 60).commit();
        phone.pause().stop();
        ActivityController<FillActivity> made = Robolectric.buildActivity(FillActivity.class, asks("example.org")).setup();
        rest();
        made.get().finish();
        phone.restart().start();
        made.pause().stop().destroy();
        phone.resume();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(70));
        assertTrue("locked in the middle of it", Core.open());
        // Left for good, it still locks.
        phone.pause().stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(70));
        assertFalse(Core.open());
    }

    /** Android took the window away, and the next one is in use when the first one's time is up. */
    @Test public void a_window_android_took_away_never_locks_the_next_one() throws Exception {
        unlock();
        Look.settings(app).edit().putInt("lock", 60).commit();
        phone.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20));
        begin(false);
        assertTrue(Core.open());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(50));
        assertTrue("locked in the middle of it", Core.open());
    }

    /** Android 11 hands over what was chosen before the window is back. */
    @Test public void a_file_that_comes_before_the_window_locks_nothing() throws Exception {
        unlock();
        boolean[] got = {false};
        app.chooseFile(uri -> got[0] = true);
        Intent ask = shadowOf(app).getNextStartedActivityForResult().intent;
        phone.pause().stop();
        assertTrue(Core.open());
        Core.pretend += 5000;
        shadowOf(app).receiveResult(ask, android.app.Activity.RESULT_OK, new Intent().setData(Uri.parse("content://made.up/file")));
        phone.restart().start().resume();
        rest();
        assertTrue(got[0] && Core.open());
    }

    @Test public void another_display_size_while_something_is_said_at_the_door() throws Exception {
        unlock();
        phone.pause().stop();
        app.say("Something that was said.");
        dots(560);
        assertEquals(Look.dp(250), ((float[]) of(of(app.pages.get(0), "stage"), "to"))[2], 1);
    }

    /** The check-up waits for a picture that Google Drive takes its time with. The codes go on meanwhile. */
    @Test public void codes_go_on_while_the_check_up_waits() throws Exception {
        unlock();
        press("Codes tab");
        var hold = new java.util.concurrent.CountDownLatch(1);
        Core.aside.execute(() -> { try { hold.await(); } catch (InterruptedException e) { throw new IllegalStateException(e); } });
        try {
            tap("Settings");
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            app.onBackPressed();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            Core.pretend += 90_000;
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            tap("Copy the code for GitHub");
            String now = null;
            org.json.JSONArray rows = Core.rows("GitHub", "codes");
            for (int i = 0; i < rows.length(); i++) if (rows.optJSONObject(i).optString("code").equals(copied())) now = copied();
            assertNotNull("an old code was copied", now);
        } finally { hold.countDown(); }
        rest();
    }

    @Test public void an_entry_removed_on_the_pc_keeps_its_logo() throws Exception {
        unlock();
        String key = key("Corner Bakery");
        Integer icon = Core.<JSONObject>ask("logos", "search", "", "colour", 2).optJSONArray("plain").optInt(4);
        Core.ask("save", "key", key, "title", "Corner Bakery", "username", "", "password", "x", "url", "", "notes", "", "code", "", "logo", Core.ask("kept", "icon", icon));
        app.again();
        app.go(new EditPage(app, Core.ask("entry", "key", key), ""));
        rest();
        type("Notes", "typed on the phone", false);
        Core.ask("remove", "key", key);
        app.again();
        rest();
        press("Save");
        assertEquals(icon, Core.<JSONObject>ask("entry", "key", key("Corner Bakery")).opt("icon"));
    }

    @Test public void a_group_removed_on_the_pc_can_still_be_saved() throws Exception {
        unlock();
        Core.ask("group", "was", "", "name", "Trips", "colour", 3, "put", new org.json.JSONArray(List.of(key("Netflix"))));
        app.go(new GroupsPage(app, null));
        rest();
        press("Trips");
        press("GitHub");
        Core.ask("ungroup", "name", "Trips");
        app.again();
        rest();
        press("Save");
        assertFalse("it can't be saved any more", app.pages.get(app.pages.size() - 1) instanceof GroupsPage.One);
        assertEquals(2, Core.<org.json.JSONArray>ask("rows", "search", "", "only", "", "group", "Trips").length());
    }

    // ------------------------------------------------------------ the chest where Stash is locked

    /** Makes a finger enough, as far as Stash can tell. The phone's own chip isn't here, so asking for one always ends with the password. */
    private void finger() {
        android.content.Context here = RuntimeEnvironment.getApplication();
        org.robolectric.shadows.ShadowBiometricManager phone = org.robolectric.shadow.api.Shadow.extract(here.getSystemService(android.hardware.biometrics.BiometricManager.class));
        phone.setCanAuthenticate(true);
        phone.setAuthenticatorType(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG);
        shadowOf(here.getSystemService(android.app.KeyguardManager.class)).setIsDeviceSecure(true);
        Look.settings(here).edit().putString("finger", "made up").commit();
        Finger.typed(here);
        assertTrue(Finger.enough(here));
    }

    /** Locked, and seen before Android's own question is there. */
    private float[] locked() throws Exception {
        unlock();
        finger();
        phone.pause().stop();
        phone.restart().start();
        rest();
        assertTrue(!Core.open() && app.pages.get(0) instanceof Door);
        return (float[]) of(of(app.pages.get(0), "stage"), "to");
    }

    private static void spot(float down) { Look.settings(RuntimeEnvironment.getApplication()).edit().putFloat("spot own", down).commit(); }

    @Test public void the_lock_is_where_the_phone_wants_the_finger() throws Exception {
        spot(.74f);
        float[] at = locked();
        int high = app.getWindow().getDecorView().getHeight();
        assertEquals(app.getWindow().getDecorView().getWidth() / 2f, at[0], 1);
        assertEquals(.74f * high, at[1], 1);
        assertTrue(sees("Use your finger") && sees("Use password"));
        assertFalse("the field is there too", all().stream().anyMatch(one -> one instanceof EditText));
        // What's pressed is right on the lock.
        View lock = (View) of(app.pages.get(0), "finger");
        int[] in = new int[2];
        lock.getLocationInWindow(in);
        assertEquals(at[1], in[1] + lock.getHeight() / 2f, 2);
        photo("40 locked");
        // Without an answer from the finger the chest makes room for the password.
        phone.resume();
        rest();
        assertTrue(box("Master password").isShown() && at[1] < .5f * high && at[2] <= Look.dp(250));
        assertTrue(sees("Type your master password this time."));
        photo("41 the password instead");
        type("Master password", MASTER, true);
        assertTrue(Core.open() && app.pages.get(0) instanceof ListPage);
    }

    @Test public void use_password() throws Exception {
        locked();
        app.here = true;
        press("Use password");
        assertTrue(box("Master password").isShown());
        type("Master password", "not that one", true);
        assertTrue(sees("That password isn't right."));
        photo("41 not that one");
        type("Master password", MASTER, true);
        assertTrue(Core.open());
    }

    /** A phone that wants the finger almost at the foot of its screen, like many OnePlus ones. */
    @Test public void a_very_low_spot() throws Exception {
        spot(.906f);
        float[] at = locked();
        int high = app.getWindow().getDecorView().getHeight();
        assertEquals(.906f * high, at[1], 1);
        View use = (View) of(app.pages.get(0), "use");
        int[] in = new int[2];
        use.getLocationInWindow(in);
        assertTrue("it lies on the chest", in[1] + use.getHeight() <= at[1] - Real.ABOVE * at[2]);
        assertTrue("it's off the screen", in[1] > 84);
        photo("40 locked, a very low spot");
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void locked_on_a_small_phone() throws Exception {
        float[] at = locked();
        assertTrue("the lock isn't at the finger", at[1] > .7f * app.getWindow().getDecorView().getHeight() && sees("Use password"));
        photo("40 locked, small and largest letters");
        phone.resume();
        rest();
        EditText box = box("Master password");
        assertTrue(box.isShown());
        CharSequence hint = box.getHint();
        float part = 1;
        if (hint instanceof android.text.Spanned small) for (var one : small.getSpans(0, hint.length(), android.text.style.RelativeSizeSpan.class)) part = one.getSizeChange();
        assertTrue("its hint is cut off", part * box.getPaint().measureText(hint.toString()) <= box.getWidth());
        photo("41 the password, small and largest letters");
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void nothing_is_cut_off_on_the_first_page() throws Exception {
        begin(false);
        photo("01 new, small and largest letters");
        int seen = 0;
        for (View view : all()) if (view instanceof android.widget.TextView words && words.getLayout() != null) {
            for (int line = 0; line < words.getLineCount(); line++) assertEquals(words.getText() + " is cut off", 0, words.getLayout().getEllipsisCount(line));
            seen++;
        }
        assertTrue(sees("Open a copy from my PC") && seen >= 5);
        whole("From Google Drive or a file");
        whole("Or link your PC after this");
        press("Start fresh");
        assertTrue(box("Once more").isShown());
        photo("02 choosing, small and largest letters");
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi") public void a_new_small_phone() throws Exception {
        begin(false);
        photo("01 new, small");
        whole("From Google Drive or a file");
        whole("Or link your PC after this");
        press("Start fresh");
        assertTrue(box("Once more").isShown());
    }

    /** The same tiles, under words that take even more room. */
    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void a_missing_file_on_a_small_phone() throws Exception {
        unlock();
        Core.ask("save", "key", "", "title", "Corner Library", "username", "", "password", "made up", "url", "", "notes", "", "code", "");
        phone.pause().stop();
        Files.delete(new File(app.getNoBackupFilesDir(), "stash/vault.dat").toPath());
        phone.destroy();
        begin(false);
        assertTrue(sees("is gone, but copies"));
        photo("01 gone, small and largest letters");
        whole("Kept on this phone");
        whole("From Google Drive or a file");
        press("Open the last copy");
        assertTrue(box("Master password").isShown());
    }

    @Test @Config(sdk = 36, qualifiers = "w892dp-h412dp-land-night-420dpi") public void locked_on_its_side() throws Exception {
        locked();
        assertTrue(box("Master password").isShown() && sees("Use your finger"));
        photo("40 locked, on its side");
    }

    @Test public void what_the_phones_say_about_the_spot() {
        android.content.Context here = RuntimeEnvironment.getApplication();
        android.view.Display.Mode mode = here.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(0).getMode();
        java.util.Map<String, String> says = new java.util.HashMap<>();
        Spot.Says phone = name -> says.getOrDefault(name.replace("persist.vendor.fingerprint.", ""), "");
        assertEquals(0, Spot.ask(here, phone), 0);
        says.put("sensor_type", "ultrasonic");
        says.put("optical.iconlocation", "" + mode.getPhysicalHeight() / 4);
        assertEquals(.75f, Spot.ask(here, phone), .001f);
        // Nothing that could be true.
        says.put("optical.iconlocation", "99999");
        assertEquals(0, Spot.ask(here, phone), 0);
        says.put("optical.iconlocation", "none");
        says.put("optical.sensorlocation", mode.getPhysicalWidth() / 2 + "::" + mode.getPhysicalHeight() * 8 / 10 + "::4630946|1::1");
        assertEquals(.8f, Spot.ask(here, phone), .001f);
        says.put("sensor_type", "side");
        assertEquals(-1, Spot.ask(here, phone), 0);
    }

    private Object rising() throws Exception { return of(app, "rise"); }

    /** Types the password and stops as soon as the chest begins to open. */
    private void opens() throws Exception {
        EditText box = box("Master password");
        box.setText(MASTER);
        box.onEditorAction(EditorInfo.IME_ACTION_GO);
        for (int i = 0; i < 40 && !(app.pages.get(0) instanceof ListPage); i++) {
            InStep.work.submit(() -> {}).get();
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue(Core.open() && app.pages.get(0) instanceof ListPage);
    }

    @Test public void the_chest_opens() throws Exception {
        spot(.74f);
        locked();
        // Its pictures are read off to the side.
        for (int i = 0; i < 200 && pictures()[15] == null; i++) Thread.sleep(20);
        // As if the finger had been right.
        Door door = (Door) app.pages.get(0);
        Core.unlock(MASTER.getBytes());
        java.lang.reflect.Method opened = Door.class.getDeclaredMethod("opened");
        opened.setAccessible(true);
        held(true);
        opened.invoke(door);
        assertNotNull(rising());
        int steps = 0;
        for (int now : new int[] {0, 30, 60, 90, 150, 210, 270, 330, 400, 480, 560, 640}) {
            while (rising() != null && (float) of(rising(), "now") < now) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(15));
                steps++;
            }
            assertNotNull("over too soon", rising());
            photo("42 opening " + (now < 100 ? now < 10 ? "00" : "0" : "") + now);
        }
        for (; rising() != null; steps++) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(15));
        assertTrue("it takes too long: " + steps * 15, steps * 15 <= 800);
        assertNull("its pictures are still there", pictures()[16]);
        assertEquals(1, ((ViewGroup) app.root.getParent()).getChildCount());
    }

    private static Object[] pictures() throws Exception {
        java.lang.reflect.Field all = Real.class.getDeclaredField("pictures");
        all.setAccessible(true);
        return (Object[]) all.get(null);
    }

    @Test public void a_press_ends_the_opening() throws Exception {
        begin(true);
        held(true);
        opens();
        assertNotNull(rising());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
        app.onBackPressed();
        assertNull(rising());
        assertTrue("it left with that", !app.isFinishing() && Core.open());
    }

    @Test public void locked_again_while_it_opens() throws Exception {
        begin(true);
        held(true);
        opens();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        app.lock();
        assertNull(rising());
        assertTrue(!Core.open() && app.pages.get(0) instanceof Door && app.root.getChildCount() == 1);
        assertEquals(1, ((ViewGroup) app.root.getParent()).getChildCount());
    }

    /** The switch in the settings, and Android's own for all animations. */
    @Test public void straight_in() throws Exception {
        unlock();
        press("Settings");
        press("Security");
        photo("29 security");
        press("Skip the chest opening");
        app.lock();
        rest();
        opens();
        assertNull(rising());
        assertEquals(1, app.pages.get(0).getAlpha(), 0);
        assertEquals(1, app.root.getChildCount());
        assertNull(pictures()[1]);
        Look.settings(app).edit().remove("straight").commit();
        app.lock();
        rest();
        animations(0);
        try {
            opens();
            assertNull(rising());
        } finally {
            animations(1);
        }
    }

    @Test public void moving_the_lock() throws Exception {
        unlock();
        finger();
        press("Settings");
        press("Security");
        assertFalse(sees("Move the lock"));
        press("Advanced options");
        photo("29 security, advanced");
        press("Move the lock");
        View place = app.pages.get(app.pages.size() - 1);
        place = ((ViewGroup) place).getChildAt(0);
        place.dispatchTouchEvent(android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, place.getWidth() / 2f, place.getHeight() * .8f, 0));
        photo("43 moving the lock");
        press("Save");
        int high = app.getWindow().getDecorView().getHeight();
        assertEquals((place.getHeight() * .8f + 84) / high, Spot.down(app), .002f);
        assertTrue(sees("Moved"));
        press("Move the lock");
        press("Let my phone decide");
        assertFalse(Spot.own(app));
    }
}
