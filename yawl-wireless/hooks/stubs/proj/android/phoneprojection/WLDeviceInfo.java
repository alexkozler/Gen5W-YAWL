package android.phoneprojection;

/** Compile-only stand-in: the car framework's projection device record. */
public class WLDeviceInfo {
	public String getWLDevBtAddr() {
		throw new RuntimeException("stub");
	}

	public String getWLDevSerialNum() {
		throw new RuntimeException("stub");
	}

	/** 1 CarPlay, 2 Android Auto. */
	public int getWLDType() {
		throw new RuntimeException("stub");
	}

	/** 0 USB, 1 wireless. */
	public int getWLTransferType() {
		throw new RuntimeException("stub");
	}
}
