package com.yawl.ev;

import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/** A table of the Expert page: a row for each point, one to add another, and Clear beside the title. */
final class PointsPage extends Page {
	private final ExpertPage expert;
	private final Spec spec;

	PointsPage(MainActivity a, ExpertPage from, Spec spec) {
		super(a);
		parent = expert = from;
		this.spec = spec;
	}

	@Override
	String name() {
		return spec.title;
	}

	@Override
	View make() {
		return list();
	}

	@Override
	void tools(LinearLayout bar) {
		final List<double[]> learned = expert.learned(spec.key);
		if (!learned.isEmpty()) {
			Ui.tool(bar, "Use learned", new View.OnClickListener() {
				public void onClick(View v) {
					save(learned);
				}
			});
		}
		Ui.tool(bar, "Clear", new View.OnClickListener() {
			public void onClick(View v) {
				save(new ArrayList<double[]>());
			}
		});
	}

	@Override
	void refresh() {
		List<Row> out = new ArrayList<Row>();
		final Units u = expert.units;
		out.add(Row.note(u.words(spec.note)));
		final List<double[]> points = points();
		for (final double[] p : points) {
			out.add(Row.tall(u.say(p[0], spec.columnUnit), "").value(u.say(p[1], spec.unit), R.color.accent).more(new Runnable() {
				public void run() {
					amount(p[0], u.text(p[1], spec.unit), true);
				}
			}));
		}
		if (points.size() < Own.POINTS) {
			Row add = Row.tall("Add a point", spec.column + " (" + u.name(spec.columnUnit) + "), then " + u.name(spec.unit) + ".").more(new Runnable() {
				public void run() {
					a.open(new NumberPage(a, PointsPage.this, spec.column, spec.title + ": the new point's place.", u.name(spec.columnUnit),
							u.limit(spec.columnMin, spec.columnUnit, true), u.limit(spec.columnMax, spec.columnUnit, false), "", "Next", new NumberPage.Done() {
						public void at(double x) {
							amount(u.metric(x, spec.columnUnit), "", false);
						}
					}));
				}
			});
			add.titleColor = R.color.accent;
			out.add(add);
		}
		rows.show(out);
	}

	private List<double[]> points() {
		return Own.points(expert.own.get(spec.key));
	}

	private void amount(final double x, String was, boolean there) {
		final Units u = expert.units;
		NumberPage p = new NumberPage(a, this, "At " + u.say(x, spec.columnUnit), u.words(spec.note), u.name(spec.unit), u.limit(spec.min, spec.unit, true),
				u.limit(spec.max, spec.unit, false), was, "Save", new NumberPage.Done() {
			public void at(double y) {
				save(with(points(), x, u.metric(y, spec.unit)));
			}
		});
		if (there) {
			p.also("Remove this point", new Runnable() {
				public void run() {
					save(with(points(), x, Double.NaN));
				}
			});
		}
		a.open(p);
	}

	private void save(List<double[]> points) {
		expert.save(spec.key, Own.text(points));
		refresh();
	}

	/** The points with x at y, in order; y NaN takes x away. */
	static List<double[]> with(List<double[]> points, double x, double y) {
		List<double[]> r = new ArrayList<double[]>();
		boolean in = y != y;
		for (double[] p : points) {
			if (!in && x <= p[0]) {
				r.add(new double[] {x, y});
				in = true;
			}
			if (p[0] != x) r.add(p);
		}
		if (!in) r.add(new double[] {x, y});
		return r;
	}
}
