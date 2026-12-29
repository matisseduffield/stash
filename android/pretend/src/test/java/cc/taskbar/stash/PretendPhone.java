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
            for (View view : all()) for (String no : new String[] {"alex@example.com", "alexplays", "@", "••"}) assertFalse(said(view), said(view).contains(no) || view instanceof TextView text && text.getText().toString().contains(no));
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
        press("Look for something");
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

    @Test public void settings() throws Exception {
        unlock();
        press("Settings");
        photo("16 settings");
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
        ((PcPage) app.pages.get(1)).scanned(code);
        rest();
        press("Choose the file");
        shadowOf(app).receiveResult(shadowOf(app).getNextStartedActivityForResult().intent, android.app.Activity.RESULT_OK, new Intent().setData(file));
        rest();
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

    // ------------------------------------------------------------ a new version

    /** A made-up GitHub on this PC. */
    private com.sun.net.httpserver.HttpServer github;
    private final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
    private static final byte[] NEWER = "a made-up newer Stash".getBytes(StandardCharsets.UTF_8);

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
        here.setLongVersionCode(2);
        here.signingInfo = signed("made-up key");
        there("made-up key", 3, "cc.taskbar.stash");
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(android.net.ConnectivityManager.class)).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, android.net.ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED));
    }

    private static android.content.pm.SigningInfo signed(String key) {
        android.content.pm.SigningInfo out = org.robolectric.shadow.api.Shadow.newInstanceOf(android.content.pm.SigningInfo.class);
        shadowOf(out).setSignatures(new android.content.pm.Signature[] {new android.content.pm.Signature(key.getBytes(StandardCharsets.UTF_8))});
        return out;
    }

    /** What Android would say about the app that was downloaded. */
    private static void there(String key, long code, String name) {
        android.content.pm.PackageInfo out = new android.content.pm.PackageInfo();
        out.packageName = name;
        out.setLongVersionCode(code);
        out.signingInfo = signed(key);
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
    }

    @Test public void nothing_is_asked_until_it_is_switched_on() throws Exception {
        github(3, "0.1.2", NEWER, sum(NEWER));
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
        photo("31 settings with updates");
        assertTrue(asked.isEmpty());
    }

    @Test public void a_new_version_goes_in_when_stash_is_left() throws Exception {
        github(3, "0.1.2", NEWER, sum(NEWER));
        Look.settings(RuntimeEnvironment.getApplication()).edit().remove("renew").commit();
        unlock();
        press("Turn on");
        renewed();
        assertEquals(List.of("/newest.json Stash", "/android-v0.1.2/Stash.apk Stash"), asked);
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
        github(3, "0.1.2", "something else, longer or not".substring(0, NEWER.length).getBytes(StandardCharsets.UTF_8), sum(NEWER));
        unlock();
        Renew.turn(app, true, () -> app.say(Renew.how(app)));
        renewed();
        assertEquals(2, asked.size());
        assertFalse(newer().exists());
    }

    @Test public void one_from_someone_else_is_thrown_away() throws Exception {
        github(3, "0.1.2", NEWER, sum(NEWER));
        unlock();
        there("another key", 3, "cc.taskbar.stash");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(newer().exists());
        there("made-up key", 3, "some.other.app");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(newer().exists());
        there("made-up key", 2, "cc.taskbar.stash");
        Renew.turn(app, true, () -> {});
        renewed();
        assertFalse(newer().exists());
        there("made-up key", 3, "cc.taskbar.stash");
        Renew.turn(app, true, () -> {});
        renewed();
        assertTrue(newer().exists());
    }

    @Test public void the_newest_one_stays() throws Exception {
        github(2, "0.1.1", NEWER, sum(NEWER));
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertEquals(1, asked.size());
        assertEquals("This is the newest one.", Renew.how(app));
        assertFalse(newer().exists());
    }

    @Test public void on_mobile_data_it_waits_for_a_press() throws Exception {
        github(3, "0.1.2", NEWER, sum(NEWER));
        shadowOf(app == null ? RuntimeEnvironment.getApplication().getSystemService(android.net.ConnectivityManager.class) : null).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, android.net.ConnectivityManager.TYPE_MOBILE, 0, true, android.net.NetworkInfo.State.CONNECTED));
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertEquals(1, asked.size());
        assertTrue(sees("Stash 0.1.2") && sees("A new version is out"));
        photo("32 a new version");
        press("Update");
        renewed();
        assertEquals(1, sessions().size());
        // Android wants to ask first, so from now on this one waits for a press.
        app.sendBroadcast(new Intent(app, Renew.Answer.class).putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT, new Intent("made.up.QUESTION")));
        renewed();
        assertFalse(Renew.alone(app));
        assertEquals("made.up.QUESTION", shadowOf(app).getNextStartedActivity().getAction());
        assertTrue(sees("Ready to go in"));
    }

    @Test public void without_the_internet_nothing_breaks() throws Exception {
        github(3, "0.1.2", NEWER, sum(NEWER));
        github.stop(0);
        unlock();
        Renew.turn(app, true, () -> {});
        renewed();
        assertEquals("GitHub can't be reached just now.", Renew.how(app));
        assertTrue(Core.open());
    }

    @Test public void looking_for_a_new_version_leaves_what_is_typed() throws Exception {
        github(3, "0.1.2", NEWER, sum(NEWER));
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
