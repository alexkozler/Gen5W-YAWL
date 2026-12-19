package android.app;

/** Compile-only stand-in for the framework's hidden ActivityThread (present on every 4.4 build). */
public final class ActivityThread {
	public static Application currentApplication() {
		throw new RuntimeException("stub");
	}
}
