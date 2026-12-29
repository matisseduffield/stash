package androidx.test.platform.app;

/** Stands in for a part of Google's test library, which only listens in and isn't needed here. */
public final class InstrumentationRegistry {
    private static android.app.Instrumentation now;
    public static void registerInstance(android.app.Instrumentation one, android.os.Bundle with) { now = one; }
    public static android.app.Instrumentation getInstrumentation() { return now; }
}
