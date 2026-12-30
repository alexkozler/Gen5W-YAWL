package android.phoneprojection;

/** Compile-only stand-in: the car framework's projection manager (system service "phoneprojection"). */
public class PPManager {
	/** The Bluetooth address of the phone that runs Android Auto; "" for none. */
	public void setAAConnectedBTAddress(String address) {
		throw new RuntimeException("stub");
	}

	/** transfer: 0 the cable, 1 Wi-Fi. */
	public void connectPP(int type, String addr, String serial, int transfer) {
		throw new RuntimeException("stub");
	}

	public void disconnectPP(int type, String addr, String serial, int transfer) {
		throw new RuntimeException("stub");
	}
}
