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
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.HIDE_OVERLAY_WINDOWS, android.Manifest.permission.USE_BIOMETRIC, android.Manifest.permission.FOREGROUND_SERVICE);
    }

    @After public void away() {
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
        return out;
    }

    private static String said(View view) {
        CharSequence said = view.getContentDescription();
        return said != null ? said.toString() : view instanceof TextView text ? text.getText().toString() : "";
    }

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
        press("Copy username");
        assertEquals("alex@example.com", copied());
        press("Copy password");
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
        more("Discord", "alex.work", "discord.com", "GEZDGNBVGY3TQOJQ");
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
        for (String no : new String[] {"Save a backup", "Clear what", "Update by itself", "Master password"}) assertFalse("too much on the first page", sees(no));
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
        assertTrue(sees("Version ") && sees("Update by itself, off") == Renew.HERE);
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
        assertFalse("the phone's own password isn't the PC's", sees("In step"));
        type("Master password from your PC", "made-up pc", true);
        assertTrue(sees("In step"));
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
        assertTrue(sees("Link again"));
        press("Your PC");
        photo("28 a new code");
        assertTrue(sees("Scan the new code"));
        ((PcPage) app.pages.get(2)).scanned(Files.readString(TRIAL.resolve("pair/newer.txt")).strip());
        rest();
        // The file is known already, so only the password is missing.
        type("Master password from your PC", "made-up newer", true);
        assertTrue(sees("In step"));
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
            press("Copy password");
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
        assertTrue(sees("Reused: 2") && sees("Short: 1") && sees("Easy to guess: 1"));
        photo("38 check-up");
        assertFalse("a password on it", sees("summer") || sees("abc12"));
        press("Netflix");
        assertTrue(sees("Used on 2 sites"));
        press("Earlier passwords");
        assertFalse(sees(before[0]));
        press("Show password");
        assertTrue(sees(before[0]));
        photo("39 earlier");
        press("Copy earlier password");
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
        assertTrue(sees("In step"));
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
        app.step();
        rest();
        assertArrayEquals(newer, drive.there);
        assertTrue(InStep.newCode());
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
        chosen(file);
        assertTrue(note().startsWith("Saved"));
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
    @Test public void the_one_for_the_store_stays_offline() throws Exception {
        List<String> asks = List.of(RuntimeEnvironment.getApplication().getPackageManager().getPackageInfo("cc.taskbar.stash", android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions);
        assertEquals(Renew.HERE, asks.contains("android.permission.INTERNET"));
        assertEquals(Renew.HERE, asks.contains("android.permission.REQUEST_INSTALL_PACKAGES"));
        unlock();
        assertFalse(sees("Update by itself?"));
        press("Settings");
        press("About");
        photo("51 about" + (Renew.HERE ? "" : " in the store"));
        assertEquals(Renew.HERE, sees("Update by itself"));
        assertEquals(Renew.HERE, sees("GitHub page"));
        if (Renew.HERE) {
            press("GitHub page");
            assertEquals("github.com", shadowOf(app).getNextStartedActivity().getData().getHost());
        }
        press("Privacy");
        assertEquals("https://taskbar.cc/stash/privacy/", shadowOf(app).getNextStartedActivity().getDataString());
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
        assertTrue(sees("Update by itself?") && asked.isEmpty());
        press("Not now");
        renewed();
        assertFalse(sees("Update by itself?"));
        assertTrue(asked.isEmpty());
        press("Settings");
        press("About");
        photo("31 about with updates");
        assertTrue(asked.isEmpty());
    }

    @Test public void a_new_version_goes_in_when_stash_is_left() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        Look.settings(RuntimeEnvironment.getApplication()).edit().remove("renew").commit();
        unlock();
        press("Turn on");
        renewed();
        assertEquals(List.of("/newest.json Stash", "/android-v9.0.0/Stash.apk Stash"), asked);
        assertArrayEquals(NEWER, Files.readAllBytes(newer().toPath()));
        // Not while it's in use, and not again the same day.
        Renew.look(app);
        renewed();
        assertEquals(2, asked.size());
        assertTrue(sessions().isEmpty());
        // Not before a copied code is cleared.
        Clip.waits = true;
        phone.pause().stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        renewed();
        assertTrue(sessions().isEmpty());
        Clip.waits = false;
        Renew.left(app);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        renewed();
        assertEquals(1, sessions().size());
        assertEquals("cc.taskbar.stash", sessions().get(0).getAppPackageName());
        phone.start().resume();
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
        assertTrue(sees("Stash 9.0.0") && sees("A new version is out"));
        shadowOf(app).grantPermissions("android.permission.POST_NOTIFICATIONS");
        press("Update");
        renewed();
        assertEquals(1, sessions().size());
        // Android wants to ask first, so from now on this one waits for a press.
        app.sendBroadcast(new Intent(app, Renew.Answer.class).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT, new Intent("made.up.QUESTION")));
        renewed();
        assertFalse(Renew.alone(app));
        assertEquals("made.up.QUESTION", shadowOf(app).getNextStartedActivity().getAction());
        assertTrue(sees("Update") && !Renew.going());
    }

    /** One press, a ring to see it by, and a notice afterwards: Android closes an app that's renewed. */
    @Test public void a_press_puts_the_new_version_in() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertTrue(newer().exists() && sees("Stash 9.0.0") && sees("A new version is out"));
        assertTrue(sessions().isEmpty());
        photo("32 a new version");
        // What was copied can't be cleared once Android has ended Stash.
        Clip.copy(app, "made-up copied");
        assertEquals("made-up copied", copied());
        press("Update");
        renewed();
        assertNull(copied());
        assertEquals(1, sessions().size());
        assertTrue(Renew.going() && sees("Updating. Closes for a moment") && !sees("Update"));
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
        assertTrue(sees("Update") && !sees("Updating. Closes for a moment"));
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
        assertTrue(sees("Update"));
        press("Update");
        renewed();
        assertTrue(handed());
    }

    @Test public void by_itself_it_waits_for_what_is_typed_too() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        unlock();
        Look.settings(app).edit().putInt("lock", 300).commit();
        Renew.turn(app, true, () -> {});
        renewed();
        app.go(new EditPage(app, null, null));
        phone.pause().stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        renewed();
        assertTrue(sessions().isEmpty());
        phone.restart().resume();
        app.close(app.pages.get(app.pages.size() - 1));
        phone.pause().stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        renewed();
        assertEquals(1, sessions().size());
        phone.restart().resume();
    }

    @Test @Config(sdk = 36, qualifiers = "w320dp-h568dp-night-320dpi", fontScale = 2) public void a_new_version_with_the_largest_letters() throws Exception {
        github(99, "9.0.0", NEWER, sum(NEWER));
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.POST_NOTIFICATIONS");
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        photo("34 a new version, largest letters");
        assertTrue(sees("Stash 9.0.0"));
        press("Update");
        renewed();
        photo("34 updating, largest letters");
        assertTrue(sees("Updating. Closes for a moment"));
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
        assertTrue(sees("Updating. Closes for a moment") && !sees("Update"));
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
}
