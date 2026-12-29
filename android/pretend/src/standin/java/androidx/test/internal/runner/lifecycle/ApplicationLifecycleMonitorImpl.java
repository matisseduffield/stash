package androidx.test.internal.runner.lifecycle;

/** Stands in for a part of Google's test library, which only listens in and isn't needed here. */
public final class ApplicationLifecycleMonitorImpl implements androidx.test.runner.lifecycle.ApplicationLifecycleMonitor {
    public void signalLifecycleChange(android.app.Application app, androidx.test.runner.lifecycle.ApplicationStage stage) {}
}
