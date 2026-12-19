/** Runs every host test; exits non-zero when one fails. */
public final class HostTests {
	private HostTests() {}

	public static void main(String[] args) throws Exception {
		int failed = com.yawl.wireless.daemon.DaemonTests.run() + com.yawl.wireless.WordsTests.run();
		System.out.println(failed == 0 ? "host tests: all passed" : "host tests: " + failed + " FAILED");
		if (failed > 0) System.exit(1);
	}
}
