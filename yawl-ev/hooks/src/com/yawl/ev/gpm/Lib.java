package com.yawl.ev.gpm;

import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Whether YAWL EV's change to the factory's Android Auto library is in; the app's Status page asks here as well. LivePatch
 * mounts the changed copy over the stock file, and binpatch.sh puts in the whole change or none of it. The code it adds is the
 * last in the library and begins with the look for Model.MARK, in every factory build alike, though at other places.
 */
public final class Lib {
	private static final String AA = "/system/lib/libautoreceiver_infobank.so";
	/** cmp r2, #8; blt +22; ldrb r3, [r1]; cmp r3, #'N' */
	private static final String ADDED = "\b*\13\333\13xN+";
	/** More than is added (246 bytes), and than the headers at the library's start. */
	private static final int ROOM = 512;

	private static Boolean aa;

	private Lib() {}

	public static synchronized boolean aa() {
		if (aa == null) aa = aa(AA);
		return aa;
	}

	public static boolean aa(String path) {
		try {
			RandomAccessFile f = new RandomAccessFile(path, "r");
			try {
				ByteBuffer head = ByteBuffer.wrap(read(f, 0)).order(ByteOrder.LITTLE_ENDIAN);
				int at = head.getInt(0x1c);
				for (int n = head.getShort(0x2c); n > 0; n--, at += 32)
					if (head.getInt(at) == 1 && head.getInt(at + 4) == 0) // loaded, from the file's start: the code
						return new String(read(f, head.getInt(at + 16) - ROOM), "ISO-8859-1").contains(ADDED);
			} finally {
				f.close();
			}
		} catch (Exception e) {
			// not a library we know
		}
		return false;
	}

	private static byte[] read(RandomAccessFile f, int at) throws Exception {
		byte[] b = new byte[ROOM];
		f.seek(at);
		f.readFully(b);
		return b;
	}
}
