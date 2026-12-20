package com.daudio.app.dipo.e;

/** Compile-only: what the CarPlay app is told by CarPlay and iAP2. */
public interface n {
	/** The phone accepted what the car said about itself: CarPlay may start. */
	void aG();

	/** The phone said which Bluetooth address it has: the CarPlay receiver is made if needed, and started. */
	void n(String address);
}
