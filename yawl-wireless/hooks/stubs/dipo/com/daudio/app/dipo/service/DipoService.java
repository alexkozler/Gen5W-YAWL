package com.daudio.app.dipo.service;

/** Compile-only: the factory's CarPlay service. */
public class DipoService extends android.app.Service {
	public static DipoService bC() {
		return null;
	}

	/** Deletes the CarPlay receiver; the next start makes a new one. */
	public final void bP() {
	}

	/** Remembers whether CarPlay is on the screen: the next start goes by it. */
	public final void B(boolean carPlay) {
	}

	/** Remembers whether CarPlay has the sound: the next start goes by it. */
	public final void C(boolean carPlay) {
	}

	/** What C remembered. */
	public final boolean fp() {
		return false;
	}

	/** Posts one of the service's own messages, in place of the one waiting. */
	public final void b(int what, long delay) {
	}

	/** Takes back one of the service's own messages. */
	public final void d(int what) {
	}

	/** True while CarPlay may not start (an emergency call, Android Auto, valet mode). */
	public final boolean dE() {
		return false;
	}

	public final boolean er() {
		return false;
	}

	public final synchronized i fM() {
		return null;
	}

	@Override
	public android.os.IBinder onBind(android.content.Intent intent) {
		return null;
	}
}
