package com.yawl.ev.iap2;

import java.io.RandomAccessFile;

/**
 * Whether YAWL EV's changes to the factory libraries are in. LivePatch mounts the changed copy
 * over the stock file, so the bytes at the changed places tell. Made for factory build 260903; on
 * another build the bytes differ and the features that need the change stay off.
 */
final class Lib {
	static final String IAP2 = "/system/lib/libiap2session.so";
	static final String AA = "/system/lib/libautoreceiver_infobank.so";

	// places in the files, and the bytes there once changed
	static final long[] IAP2_AT = {0x30e00, 0x30e18, 0x30e30, 0x30e48};
	static final byte[] IAP2_TYPE = {5, 0, 0, 0}; // the range as a 16-bit number
	static final long[] AA_AT = {0x144ec0, 0xbb29e, 0xadcb4, 0x1a60f0};
	static final byte[][] AA_BYTES = {
		{0x01, 0x38, 0x16, 0x28},
		{(byte) 0xea, (byte) 0xf0, 0x62, (byte) 0xbf},
		{(byte) 0xf8, (byte) 0xf0, 0x1c, (byte) 0xfa},
		{0x08, 0x2a, 0x0b, (byte) 0xdb, 0x0b, 0x78, 0x4e, 0x2b},
	};

	private static Boolean iap2, aa;

	private Lib() {}

	static synchronized boolean iap2() {
		if (iap2 == null) {
			byte[][] b = new byte[IAP2_AT.length][];
			for (int i = 0; i < b.length; i++) b[i] = IAP2_TYPE;
			iap2 = has(IAP2, IAP2_AT, b);
		}
		return iap2;
	}

	static synchronized boolean aa() {
		if (aa == null) aa = has(AA, AA_AT, AA_BYTES);
		return aa;
	}

	static boolean has(String path, long[] at, byte[][] want) {
		RandomAccessFile f = null;
		try {
			f = new RandomAccessFile(path, "r");
			for (int i = 0; i < at.length; i++) {
				byte[] b = new byte[want[i].length];
				f.seek(at[i]);
				f.readFully(b);
				for (int j = 0; j < b.length; j++) if (b[j] != want[i][j]) return false;
			}
			return true;
		} catch (Exception e) {
			return false;
		} finally {
			try {
				if (f != null) f.close();
			} catch (Exception e) {
				// read already
			}
		}
	}
}
