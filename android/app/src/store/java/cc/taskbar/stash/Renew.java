package cc.taskbar.stash;

import android.content.Context;

/** In the one for the Play Store, instead of the Renew that asks GitHub. The store brings new versions, so nothing in here goes online. */
final class Renew {
    static final boolean HERE = false;
    static final int NOTICE = 2;
    static int seen;
    static MainActivity front;
    static int changes;
    static Runnable changed = () -> {};

    static boolean on(Context context) { return false; }
    static boolean asked(Context context) { return true; }
    static boolean busy() { return false; }
    static boolean going() { return false; }
    static float part() { return 0; }
    static boolean ready(Context context) { return false; }
    static boolean news(Context context) { return false; }
    static boolean came(Context context) { return false; }
    static boolean stops() { return false; }
    static String wrong() { return null; }
    static String doing() { return ""; }
    static int size(Context context) { return 0; }
    static String found(Context context) { return null; }
    static String how(Context context) { return ""; }
    static void turn(Context context, boolean on, Runnable then) {}
    static void look(Context context) {}
    static void now(MainActivity by) {}
    static void show(MainActivity by) {}
    static void later(Context context) {}
    static void seen(Context context) {}
    static void stop() {}

    private Renew() {}
}
