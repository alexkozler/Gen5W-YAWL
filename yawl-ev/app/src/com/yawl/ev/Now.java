package com.yawl.ev;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.HashMap;
import java.util.Map;

/**
 * What the phones' maps are told now and what the drive record says, asked from the factory's Android Auto app, where
 * YAWL EV works both out (hooks gpm Ask): the pages show what is really sent, not a second reading of it.
 */
final class Now {
	interface Reply {
		void on(Now n);
	}

	private final Map<String, String> map = new HashMap<String, String>();

	/** text: key=value lines, null for no answer. */
	Now(String text) {
		if (text != null) for (String l : text.split("\n")) {
			int eq = l.indexOf('=');
			if (eq > 0) map.put(l.substring(0, eq), l.substring(eq + 1));
		}
	}

	static void ask(Context c, final Reply r) {
		// in front of the unit's other broadcasts: a page waits for it
		c.getApplicationContext().sendOrderedBroadcast(new Intent("com.yawl.ev.NOW").addFlags(Intent.FLAG_RECEIVER_FOREGROUND), null,
				new BroadcastReceiver() {
					@Override
					public void onReceive(Context c, Intent i) {
						r.on(new Now(getResultData()));
					}
				}, null, 0, null, null);
	}

	/** null when it was not said. */
	String text(String key) {
		return map.get(key);
	}

	/** NaN when it was not said. */
	double number(String key) {
		try {
			return Double.parseDouble(map.get(key));
		} catch (RuntimeException e) {
			return Double.NaN;
		}
	}
}
