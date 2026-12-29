package androidx.test.internal.runner.lifecycle;

/** Stands in for a part of Google's test library, which only listens in and isn't needed here. */
public final class ActivityLifecycleMonitorImpl implements androidx.test.runner.lifecycle.ActivityLifecycleMonitor {
    public void signalLifecycleChange(androidx.test.runner.lifecycle.Stage stage, android.app.Activity activity) {}
}
