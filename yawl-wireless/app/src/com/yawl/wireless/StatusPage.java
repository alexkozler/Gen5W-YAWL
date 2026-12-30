package com.yawl.wireless;

import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Where everything stands, as the daemon tells it: one row each, the state on the right. */
final class StatusPage extends Page {
	/** Only while a phone projects; and over Wi-Fi with the cable in it as well. */
	private Btn again, cable;

	StatusPage(MainActivity a) {
		super(a);
	}

	@Override
	String name() {
		return "Status";
	}

	@Override
	View make() {
		return list();
	}

	@Override
	void tools(LinearLayout bar) {
		again = Ui.tool(bar, "Reconnect", new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				a.reconnect.run();
			}
		});
		again.setVisibility(View.GONE);
		cable = Ui.tool(bar, "Switch to cable", new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				a.toCable.run();
			}
		});
		cable.setVisibility(View.GONE);
		Ui.tool(bar, Glyph.text(a, Glyph.REFRESH, 22, "Check now"), new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				Daemon.ask("check", new Daemon.Reply() {
					@Override
					public void on(Daemon.Answer x) {
						refresh();
					}
				});
			}
		});
	}

	@Override
	void refresh() {
		Daemon.ask("status", new Daemon.Reply() {
			@Override
			public void on(Daemon.Answer x) {
				Map<String, String> s = new HashMap<String, String>();
				Words.pairs(x.lines, s);
				List<Row> out = new ArrayList<Row>();
				for (String[] r : Words.status(s, x.ok)) out.add(Row.tall(r[0], r[1]).value(r[2], Ui.tone(r[3])));
				// nothing changed: no redraw, no jump
				rows.show(out);
				again.setVisibility(x.ok && Words.projects(s) ? View.VISIBLE : View.GONE);
				cable.setVisibility(x.ok && Words.cableToo(s) ? View.VISIBLE : View.GONE);
			}
		});
	}
}
