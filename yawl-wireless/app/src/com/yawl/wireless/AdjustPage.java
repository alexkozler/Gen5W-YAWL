package com.yawl.wireless;

import android.view.View;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Picture and sound of a video in Android Auto: asks for the slider over the video, and shows what it was left at. */
final class AdjustPage extends Page {
	private String ms = "0";
	private boolean asked;

	AdjustPage(MainActivity a, Page from) {
		super(a);
		parent = from;
	}

	@Override
	String name() {
		return "Adjust picture and sound";
	}

	@Override
	View make() {
		return list();
	}

	@Override
	void refresh() {
		Daemon.ask("settings", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				Map<String, String[]> said = new LinkedHashMap<String, String[]>();
				Words.settings(x.lines, said);
				if (!x.ok || !said.containsKey("aa.sync.ms") || !said.containsKey("aa.sync.adjust")) {
					rows.show(new ArrayList<Row>());
					empty.say("The YAWL Wireless service is not answering, so the settings cannot be read. See Status.");
					return;
				}
				ms = said.get("aa.sync.ms")[0];
				asked = said.get("aa.sync.adjust")[0].equals("1");
				show();
			}
		});
	}

	private void show() {
		List<Row> out = new ArrayList<Row>();
		out.add(Row.note("YAWL holds a video's picture back until its sound comes out of the speakers. The last part of that "
				+ "time was measured in one car, so yours may need a little more or less. A sync test video on YouTube, "
				+ "with a flash and a beep, shows it best."));
		out.add(Row.tall("Show the slider over videos", "It comes up over a video in Android Auto, in Park, and works at once. Its button Hide "
				+ "closes it until the next video, and Don\u2019t show again also unticks this.").box(asked).tap(new Runnable() {
			public void run() {
				asked = !asked;
				set("aa.sync.adjust", asked ? "1" : "0");
			}
		}));
		if (ms.equals("0")) out.add(Row.tall(Words.shift(ms), "Nothing is changed by the slider."));
		else out.add(Row.tall("Reset", "Back to the picture as measured.").value(Words.shift(ms), 0).tap(new Runnable() {
			public void run() {
				ms = "0";
				set("aa.sync.ms", "0");
			}
		}));
		rows.show(out);
	}

	private void set(String key, String value) {
		show();
		Daemon.ask("set " + key + " " + value, new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				if (!x.ok) a.note("Not saved: " + x.head, true, false);
				refresh();
			}
		});
	}
}
