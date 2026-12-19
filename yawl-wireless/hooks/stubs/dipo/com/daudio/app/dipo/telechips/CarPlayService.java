package com.daudio.app.dipo.telechips;

/** Compile-only: the factory's binding to the CarPlay receiver library. */
public class CarPlayService extends android.app.Service {
	public CarPlayReturn connectCarPlay(String deviceId) {
		return null;
	}

	public CarPlayReturn disconnectCarPlay() {
		return null;
	}

	public CarPlayReturn forceKeyFrame() {
		return null;
	}

	/** Ours: iAP2 bytes to the phone inside the CarPlay connection. */
	public int nemIapSend(byte[] data, int len) {
		return 0;
	}

	@Override
	public android.os.IBinder onBind(android.content.Intent intent) {
		return null;
	}
}
