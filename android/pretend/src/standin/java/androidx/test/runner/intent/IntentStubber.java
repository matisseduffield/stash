package androidx.test.runner.intent;

/** Stands in for a part of Google's test library, which only listens in and isn't needed here. */
public interface IntentStubber { android.app.Instrumentation.ActivityResult getActivityResultForIntent(android.content.Intent intent); }
