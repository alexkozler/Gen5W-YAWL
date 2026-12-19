package com.yawl.wireless;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Talks to the root daemon over its local socket. Requests run one at a time off the UI thread. */
final class Daemon {
	/** A reply: ok or not, the rest of its last line, and the lines before it. */
	static final class Answer {
		final boolean ok;
		final String head;
		final List<String> lines;

		Answer(boolean ok, String head, List<String> lines) {
			this.ok = ok;
			this.head = head;
			this.lines = lines;
		}
	}

	interface Reply {
		void on(Answer a);
	}

	private static final ExecutorService one = Executors.newSingleThreadExecutor();
	private static final Handler main = new Handler(Looper.getMainLooper());

	private Daemon() {}

	static void ask(final String request, final Reply reply) {
		one.execute(new Runnable() {
			@Override
			public void run() {
				final Answer a = askNow(request);
				main.post(new Runnable() {
					@Override
					public void run() {
						reply.on(a);
					}
				});
			}
		});
	}

	/** Never throws: no daemon is an answer like any other (ok false, head "no service"). */
	static Answer askNow(String request) {
		LocalSocket s = new LocalSocket();
		List<String> lines = new ArrayList<String>();
		try {
			s.connect(new LocalSocketAddress(Proto.SOCKET));
			s.setSoTimeout(25000);
			OutputStream out = s.getOutputStream();
			// no flush: 4.4's waits without end for the other side to read
			out.write((request + "\n").getBytes("UTF-8"));
			BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
			for (String l; (l = in.readLine()) != null;) {
				if (l.equals("ok") || l.startsWith("ok ")) return new Answer(true, l.substring(Math.min(3, l.length())), lines);
				if (l.startsWith("err")) return new Answer(false, l.substring(Math.min(4, l.length())), lines);
				lines.add(l);
			}
			return new Answer(false, "no reply", lines);
		} catch (Exception e) {
			return new Answer(false, "no service", lines);
		} finally {
			try {
				s.close();
			} catch (Exception e) {
				// already closed
			}
		}
	}
}
