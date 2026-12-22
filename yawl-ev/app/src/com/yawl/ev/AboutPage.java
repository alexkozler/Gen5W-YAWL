package com.yawl.ev;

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
		out.add(Row.tall("YAWL EV", "Version " + Ui.versionName(a)));
		out.add(Row.note("Tells CarPlay and Android Auto that the car is electric, with its battery, range, plugs and what it "
				+ "uses, so Apple Maps and Google Maps can plan charging stops and say what is left on arrival. It "
				+ "can ask the car to warm the battery on the way to a DC charger. It needs YAWL Wireless and "
				+ "works inside the factory CarPlay and Android Auto apps. Uninstalling gives the factory ones back."));
		out.add(Row.note("Apple Maps is set up once, parked and with CarPlay connected: in Maps on the iPhone get directions, "
				+ "then tap Connect above the routes."));
		out.add(Row.note("This is a test build."));
		out.add(Row.note("The car's data is only read, never changed, apart from the preconditioning request. The VIN is "
				+ "never read or logged."));
		out.add(Row.note("Free software under the AGPL-3.0 licence, without warranty. Both apps' pages are NEMESIS Manager's, "
				+ "changed to fit; NEMESIS is by xwtk, JacobPantuso and its contributors. The source, the licence and "
				+ "every project YAWL learned from are at github.com/alexkozler/Gen5W-YAWL."));
		rows.show(out);
		return v;
	}
}
