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
		out.add(Row.note("Tells CarPlay and Android Auto that the car is electric, with its battery level and range, and "
				+ "can ask the car to warm the battery on the way to a DC charger. It needs YAWL Wireless and "
				+ "works inside the factory CarPlay and Android Auto apps. Uninstalling gives the factory ones back."));
		out.add(Row.note("This is a test build. Charging-stop planning in Apple Maps needs details this car's libraries "
				+ "cannot send yet, so it is not here. Range learning comes later."));
		out.add(Row.note("The car's data is only read, never changed, apart from the preconditioning request. The VIN is "
				+ "never read or logged."));
		rows.show(out);
		return v;
	}
}
