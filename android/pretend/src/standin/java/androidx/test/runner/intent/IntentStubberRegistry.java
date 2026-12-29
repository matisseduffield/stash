package androidx.test.runner.intent;

/** Stands in for a part of Google's test library, which only listens in and isn't needed here. */
public final class IntentStubberRegistry {
    public static boolean isLoaded() { return false; }
    public static IntentStubber getInstance() { return null; }
}
