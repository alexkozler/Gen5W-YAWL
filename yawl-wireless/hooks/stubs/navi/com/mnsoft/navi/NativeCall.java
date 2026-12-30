package com.mnsoft.navi;

import android.content.Context;

/** Compile-only: the factory navigation's bridge to its native engine. */
public class NativeCall {
	public static Context getCurrentContext() {
		return null;
	}

	/** A message for the cluster by its kind, on the engine's way there. */
	public static void sendClusterData(int kind, int[] numbers, double[] values, String[] texts, byte[] bytes) {
	}
}
