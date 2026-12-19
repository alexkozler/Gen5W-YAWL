import java.lang.reflect.Method;

/** Runs the factory-app hooks' host tests: each named class's public static int run() (failures). */
public final class HookTests {
	public static void main(String[] names) throws Exception {
		int failed = 0;
		for (String n : names) {
			Method m = Class.forName(n).getMethod("run");
			int f = (Integer) m.invoke(null);
			System.out.println((f == 0 ? "ok   " : "FAIL ") + n + (f == 0 ? "" : ": " + f + " failed"));
			failed += f;
		}
		System.out.println(failed == 0 ? "hook tests: all passed" : "hook tests: " + failed + " FAILED");
		if (failed != 0) System.exit(1);
	}
}
