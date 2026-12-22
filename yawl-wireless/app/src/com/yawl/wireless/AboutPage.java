package com.yawl.wireless;

import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** What the package is, as the NEMESIS Manager's About: the version, then a paragraph a row. */
final class AboutPage extends Page {
	AboutPage(MainActivity a) {
		super(a);
	}

	@Override
	String name() {
		return "About";
	}

	@Override
	View make() {
		View v = list();
		List<Row> out = new ArrayList<Row>();
		out.add(Row.tall("YAWL Wireless", "Version " + Ui.versionName(a)));
		out.add(Row.note("Wireless CarPlay and Android Auto on the factory apps: the projection hotspot and its firewall, "
				+ "wireless CarPlay's Bluetooth link, CarPlay sound through Android's audio server, the session fixes "
				+ "and turn-by-turn. It changes no files on the unit: NEMESIS LivePatch lays its changes over the "
				+ "factory ones, and uninstalling gives the factory ones back."));
		out.add(Row.note("This is a test build, made for factory build 260903. Wireless CarPlay and Android Auto have both run "
				+ "on one car so far, a 2022 Ioniq 5."));
		out.add(Row.note("The logs hold phone names and Bluetooth addresses. Copy to USB puts them on the stick only "
				+ "when you ask."));
		out.add(Row.note("Free software under the AGPL-3.0 licence, without warranty. Both apps' pages are NEMESIS Manager's, "
				+ "changed to fit; NEMESIS is by xwtk, JacobPantuso and its contributors. The source, the licence and "
				+ "every project YAWL learned from are at github.com/alexkozler/Gen5W-YAWL."));
		rows.show(out);
		return v;
	}
}
