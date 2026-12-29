package androidx.test.runner.lifecycle;

/** Stands in for a part of Google's test library, which only listens in and isn't needed here. */
public enum Stage { PRE_ON_CREATE, CREATED, STARTED, RESUMED, PAUSED, STOPPED, RESTARTED, DESTROYED }
