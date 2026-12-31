package android.phoneprojection;

/** Compile-only stand-in: the car framework's projection device record. */
public class WLDeviceInfo {
	/** type and via as below. auto: may start by itself; on: used for projection; asked: its first question was shown. */
	public WLDeviceInfo(String btAddr, String name, String mac, String serial, int user, int type, int via, boolean auto, boolean on, boolean asked) {
		throw new RuntimeException("stub");
	}

	public String getWLDevBtAddr() {
		throw new RuntimeException("stub");
	}

	/** As Bluetooth knows it. */
	public String getWLDevName() {
		throw new RuntimeException("stub");
	}

	public String getWLDevSerialNum() {
		throw new RuntimeException("stub");
	}

	/** It may start by itself. */
	public boolean getWLDAutoConnection() {
		throw new RuntimeException("stub");
	}

	/** It is used for projection. */
	public boolean getWLDOnOff() {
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
