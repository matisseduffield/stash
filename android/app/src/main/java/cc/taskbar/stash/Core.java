package cc.taskbar.stash;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import java.io.File;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Stash itself, which is the same Rust code as on the PC. Everything secret stays in there until it's asked for. */
final class Core {
    static { System.loadLibrary("stash"); }

    private static native void start(String folder);
    private static native byte[] call0(String what, byte[] ask, long clock);
    static native void create(byte[] password, long clock);
    static native void take(byte[] copy, byte[] password, long clock);
    static native boolean unlock(byte[] password);
    static native boolean unlockKeys(byte[] keys);
    /** Puts the newest copy that opens with this in the place of a store that's damaged or gone. When it was saved, in seconds, or 0 if none opens. */
    static native long rescue(byte[] password, long clock);
    static native byte[] keys();
    static native boolean change(byte[] old, byte[] password, long clock);
    private static native void lock();
    private static native byte[] password(String key);
    /** With what the PC showed, its master password and the file it left. False if the password isn't the PC's. */
    static native boolean link(String code, byte[] password, String name, byte[] letter);
    static native byte[] step(byte[] letter, long clock);
    /** The file as it's kept, sealed with the master password, for a copy somewhere else. */
    static native byte[] backup();
    /** The file as it lies there, for the daily copy, also while Stash is locked. Null if it has to be open to tell that it's whole. */
    static native byte[] sealed();
    private static native byte[] earlier(String key, int at);
    private static native byte[] read0(String name, byte[] file, byte[] password);
    static native void logo(String key, byte[] picture, long clock);
    private static native byte[] drawn(byte[] picture);
    private static native byte[] icon(int icon);
    private static native byte[] qr(byte[] grey, int width, int height);

    static final int SIZE = 52;
    private static final LruCache<Integer, Bitmap> icons = new LruCache<>(300);
    /** Goes up with every change, so pages know to look again. */
    static volatile int changes;
    /** It's making a key from a password, which takes a moment. Whatever only draws doesn't wait for it. */
    static volatile boolean slow;
    /** For tests, which need the time to stand still. */
    static long pretend;

    static void start(Context context) {
        // Not in any backup Android makes: see the manifest.
        assets = context.getAssets();
        start(new File(context.getNoBackupFilesDir(), "stash").getPath());
    }

    static long now() { return pretend != 0 ? pretend : System.currentTimeMillis(); }

    /** Asks for something, with pairs of names and values. */
    @SuppressWarnings("unchecked")
    static <T> T ask(String what, Object... with) {
        try {
            JSONObject ask = new JSONObject();
            for (int i = 0; i < with.length; i += 2) ask.put((String) with[i], with[i + 1]);
            byte[] in = ask.toString().getBytes(StandardCharsets.UTF_8);
            byte[] out;
            try {
                out = call0(what, in, now());
            } finally {
                Arrays.fill(in, (byte) 0);
            }
            Object answer = new JSONTokener(new String(out, StandardCharsets.UTF_8)).nextValue();
            Arrays.fill(out, (byte) 0);
            return (T) (answer == JSONObject.NULL ? null : answer);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static String state() { return ask("state"); }
    static boolean open() { return state().equals("open"); }

    static JSONArray rows(String search, String only) { return ask("rows", "search", search, "only", only); }

    static String passwordOf(String key) { return secret(password(key)); }

    /** Whether it has one at all. Nothing of it is kept for that. */
    static boolean hasPassword(String key) {
        byte[] there = password(key);
        Arrays.fill(there, (byte) 0);
        return there.length > 0;
    }

    /** For what takes a moment and nobody waits for. Not InStep's, as Google Drive can hold that one up. */
    static final ExecutorService aside = Executors.newSingleThreadExecutor();

    /** It was used, so it goes further to the top. That's written down off to the side. If Stash is locked by then it just isn't counted. */
    static void used(String key) {
        aside.execute(() -> {
            try {
                ask("used", "key", key);
            } catch (IllegalStateException e) {
                // What was copied is copied.
            }
        });
    }

    /** One it had before, the newest first. */
    static String earlierOf(String key, int at) { return secret(earlier(key, at)); }

    /** What's in a file from elsewhere. Nothing of it is kept before "bring in". */
    static JSONObject read(String name, byte[] file, byte[] password) {
        try {
            return new JSONObject(new String(read0(name, file, password), StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String secret(byte[] bytes) {
        String out = new String(bytes, StandardCharsets.UTF_8);
        Arrays.fill(bytes, (byte) 0);
        return out;
    }

    static void close() {
        lock();
        // Someone's own logos say something too.
        forget();
        look(null);
        changes++;
    }

    /** Someone's own logos get other numbers when one comes or goes. */
    static void forget() {
        icons.evictAll();
        Look.TINTS.clear();
        CheckPage.forget();
    }

    static Bitmap picture(int icon) {
        Bitmap known = icons.get(icon);
        if (known != null) return known;
        Bitmap sharp = sharp(icon);
        if (sharp != null) {
            icons.put(icon, sharp);
            return sharp;
        }
        byte[] pixels = icon(icon);
        if (pixels == null) return null;
        Bitmap out = bitmap(pixels);
        icons.put(icon, out);
        return out;
    }

    /** What a picture of someone's own would look like as a logo. */
    static Bitmap preview(byte[] picture) { return look(picture); }

    /** The last picture that was looked at, and what it looks like. A form asks with every letter that's typed, and drawing it takes a while. */
    private static byte[] looked;
    private static Bitmap looks;

    private static synchronized Bitmap look(byte[] picture) {
        if (picture == looked) return looks;
        looks = picture == null ? null : bitmap(drawn(picture));
        looked = picture;
        return looks;
    }

    private static Bitmap bitmap(byte[] pixels) {
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        int[] colours = new int[SIZE * SIZE];
        for (int i = 0; i < colours.length; i++) {
            int at = i * 4;
            colours[i] = (pixels[at + 3] & 255) << 24 | (pixels[at] & 255) << 16 | (pixels[at + 1] & 255) << 8 | pixels[at + 2] & 255;
        }
        out.setPixels(colours, 0, SIZE, 0, 0, SIZE, SIZE);
        return out;
    }

    private static AssetManager assets;

    /** The same logos, drawn three times as large for a phone. Not all of them have one. */
    private static Bitmap sharp(int icon) {
        if (assets == null) return null;
        try (DataInputStream in = new DataInputStream(assets.open("logos.bin", AssetManager.ACCESS_RANDOM))) {
            if (icon >= Integer.reverseBytes(in.readInt())) return null;
            skip(in, 8L * icon);
            int at = Integer.reverseBytes(in.readInt()), size = Integer.reverseBytes(in.readInt());
            if (size == 0) return null;
            skip(in, at - 12 - 8L * icon);
            byte[] picture = new byte[size];
            in.readFully(picture);
            return BitmapFactory.decodeByteArray(picture, 0, picture.length);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void skip(InputStream in, long many) throws IOException {
        while (many > 0) {
            long gone = in.skip(many);
            if (gone <= 0) throw new IOException();
            many -= gone;
        }
    }

    static String[] codesIn(byte[] grey, int width, int height) {
        String all = new String(qr(grey, width, height), StandardCharsets.UTF_8);
        return all.isEmpty() ? new String[0] : all.split("\n");
    }

    /** What was typed, without ever making it a String, which couldn't be wiped. */
    static byte[] typed(android.text.Editable text) {
        char[] letters = new char[text.length()];
        text.getChars(0, letters.length, letters, 0);
        ByteBuffer bytes = StandardCharsets.UTF_8.encode(CharBuffer.wrap(letters));
        byte[] out = new byte[bytes.remaining()];
        bytes.get(out);
        Arrays.fill(bytes.array(), (byte) 0);
        Arrays.fill(letters, '\0');
        return out;
    }

    private Core() {}
}
