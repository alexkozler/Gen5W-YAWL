package com.yawl.ev.iap2;

import java.io.ByteArrayOutputStream;

/** A run of iAP2 parameters being written: each its length (2 bytes, these 4 included), its id (2) and its value. */
final class Params {
	private final ByteArrayOutputStream o = new ByteArrayOutputStream();

	/** One that only has to be there. */
	Params flag(int id) {
		return head(id, 0);
	}

	Params u8(int id, int v) {
		return head(id, 1).put(v, 1);
	}

	Params u16(int id, int v) {
		return head(id, 2).put(v, 2);
	}

	Params u32(int id, long v) {
		return head(id, 4).put(v, 4);
	}

	/** ASCII only: what we send has nothing else. */
	Params text(int id, String s) {
		head(id, s.length() + 1);
		for (int i = 0; i < s.length(); i++) o.write(s.charAt(i));
		return put(0, 1);
	}

	byte[] bytes() {
		return o.toByteArray();
	}

	private Params head(int id, int size) {
		return put(size + 4, 2).put(id, 2);
	}

	private Params put(long v, int bytes) {
		for (int i = bytes - 1; i >= 0; i--) o.write((int) (v >> 8 * i));
		return this;
	}

	/** The big-endian number of that many bytes at b[at]. */
	static long number(byte[] b, int at, int bytes) {
		long v = 0;
		for (int i = 0; i < bytes; i++) v = v << 8 | b[at + i] & 0xff;
		return v;
	}

	/** Where the value of the next parameter with this id begins, from the parameter at from on; -1 for none. */
	static int find(byte[] b, int from, int to, int id) {
		for (int at = from; at + 4 <= to;) {
			int size = (int) number(b, at, 2);
			if (size < 4 || at + size > to) return -1;
			if (number(b, at + 2, 2) == id) return at + 4;
			at += size;
		}
		return -1;
	}

	/** Where the parameter whose value begins at value ends. */
	static int end(byte[] b, int value) {
		return value - 4 + (int) number(b, value - 4, 2);
	}
}
