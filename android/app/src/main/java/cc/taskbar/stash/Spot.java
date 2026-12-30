package cc.taskbar.stash;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.view.Display;

/**
 * Where on its screen this phone wants the finger. Android has no question for that, so this asks where the phones' makers keep it.
 * It only decides where the chest is drawn. Whether the phone says anything or not, unlocking is the same.
 */
final class Spot {
    /** Not on the screen, but on its side or its back. */
    private static final float BESIDE = -1;
    private static boolean asked;

    /** How far down the screen it is, from 0 to 1. */
    static float down(Context context) {
        SharedPreferences kept = Look.settings(context);
        float own = kept.getFloat("spot own", 0), told = kept.getFloat("spot " + size(context), 0);
        return own > 0 ? own : told == BESIDE ? .55f : told > 0 ? told : .75f;
    }

    static boolean own(Context context) { return Look.settings(context).contains("spot own"); }

    static void own(Context context, float down) {
        if (down > 0) Look.settings(context).edit().putFloat("spot own", down).apply(); else Look.settings(context).edit().remove("spot own").apply();
    }

    /** A phone that folds has two screens. */
    private static String size(Context context) {
        Display.Mode mode = most(context);
        return mode.getPhysicalWidth() + " " + mode.getPhysicalHeight();
    }

    private static Display screen(Context context) { return context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY); }

    /** The phone counts in the finest dots its screen has, also where it's set to fewer. */
    private static Display.Mode most(Context context) {
        Display.Mode out = screen(context).getMode();
        for (Display.Mode one : screen(context).getSupportedModes()) if (one.getPhysicalWidth() > out.getPhysicalWidth()) out = one;
        return out;
    }

    /** Asks the phone, once each time Stash starts and never on the thread that draws. */
    static void look(Context context, Runnable then) {
        if (asked) return;
        asked = true;
        Context app = context.getApplicationContext();
        Thread by = new Thread(() -> {
            try {
                float before = down(app), found = ask(app, Spot::told);
                String size = "spot " + size(app);
                if (found == 0 || found == Look.settings(app).getFloat(size, 0)) return;
                Look.settings(app).edit().putFloat(size, found).apply();
                if (down(app) != before) new android.os.Handler(android.os.Looper.getMainLooper()).post(then);
            } catch (Throwable other) {
                // Then it's where most phones have it.
            }
        }, "spot");
        by.setPriority(Thread.MIN_PRIORITY);
        by.start();
    }

    interface Says { String says(String name); }

    /** Zero if the phone says nothing, or nothing that can be true. */
    static float ask(Context context, Says phone) {
        Display.Mode mode = most(context);
        int wide = mode.getPhysicalWidth(), high = mode.getPhysicalHeight();
        String kind = phone.says("persist.vendor.fingerprint.sensor_type");
        if (kind.equals("side") || kind.equals("back") || kind.equals("rear") || kind.equals("front") || kind.equals("home")) return BESIDE;
        // OPPO, OnePlus and realme: how far the middle of it is above the lower edge, or else from the left and from the top.
        float up = number(phone.says("persist.vendor.fingerprint.optical.iconlocation"));
        if (up > 0 && real(.5f, 1 - up / high)) return 1 - up / high;
        String[] at = phone.says("persist.vendor.fingerprint.optical.sensorlocation").split("\\|")[0].split("::");
        if (at.length > 1 && real(number(at[0]) / wide, number(at[1]) / high)) return number(at[1]) / high;
        float own = android(wide, high);
        return own != 0 ? own : samsung(context);
    }

    private static boolean real(float across, float down) { return across > .3f && across < .7f && down > .45f && down < .97f; }

    private static float number(String what) {
        try {
            return Float.parseFloat(what.trim());
        } catch (NumberFormatException none) {
            return 0;
        }
    }

    private static String told(String name) {
        try {
            String out = (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, name);
            return out == null ? "" : out;
        } catch (ReflectiveOperationException | RuntimeException none) {
            return "";
        }
    }

    /** What Android itself was told by the phone's maker: across, down, and how large. */
    private static float android(int wide, int high) {
        Resources own = Resources.getSystem();
        try {
            int side = own.getIdentifier("config_is_powerbutton_fps", "bool", "android"), at = own.getIdentifier("config_udfps_sensor_props", "array", "android");
            if (side != 0 && own.getBoolean(side)) return BESIDE;
            int[] all = at == 0 ? new int[0] : own.getIntArray(at);
            // Those three stand in Android as an example.
            if (all.length < 3 || all[0] == 540 && all[1] == 1636 && all[2] == 130) return 0;
            return real((float) all[0] / wide, (float) all[1] / high) ? (float) all[1] / high : 0;
        } catch (Resources.NotFoundException none) {
            return 0;
        }
    }

    private static float samsung(Context context) {
        try {
            Class<?> kind = Class.forName("com.samsung.android.bio.fingerprint.SemFingerprintManager");
            Object asks = kind.getMethod("createInstance", Context.class).invoke(null, context), about = kind.getMethod("getCharacteristics").invoke(asks);
            Rect area = (Rect) about.getClass().getMethod("getSensorAreaInDisplay").invoke(about);
            // In dots of the screen as it's set now, held upright.
            Rect all = now(context);
            return area != null && !area.isEmpty() && real(area.exactCenterX() / all.width(), area.exactCenterY() / all.height()) ? area.exactCenterY() / all.height() : 0;
        } catch (ReflectiveOperationException | RuntimeException none) {
            return 0;
        }
    }

    @SuppressWarnings("deprecation")
    private static Rect now(Context context) {
        android.graphics.Point out = new android.graphics.Point();
        screen(context).getRealSize(out);
        return new Rect(0, 0, Math.min(out.x, out.y), Math.max(out.x, out.y));
    }

    /** Is the window as large as the screen and held upright, so that the spot can be found in it at all? */
    @SuppressWarnings("deprecation")
    static boolean here(MainActivity app, int wide, int high) {
        android.graphics.Point all = new android.graphics.Point();
        screen(app).getRealSize(all);
        return screen(app).getRotation() == android.view.Surface.ROTATION_0 && !app.isInMultiWindowMode() && Math.abs(all.x - wide) < 2 && Math.abs(all.y - high) < 2;
    }

    private Spot() {}
}
