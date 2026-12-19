package com.google.android.projection.protocol;

/** Compile-only stand-in: the factory's Android Auto sensor channel. */
public class SensorSource {
	/** Registers the sensors (types), fuel types and EV plug types with the native receiver. */
	public boolean init(int channel, long receiver, int[] sensors, int location, int[] fuel, int[] plugs) {
		throw new RuntimeException("stub");
	}
}
