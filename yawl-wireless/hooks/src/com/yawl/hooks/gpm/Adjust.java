package com.yawl.hooks.gpm;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.yawl.hooks.Yawl;

/**
 * The slider over a video in Android Auto: how much later (or sooner) its picture comes than worked out. A window of
 * its own, so touches on it do not go to the phone and the picture stays held to the sound, which is what the owner
 * judges here. Dark by day too, as a video is around it, and see-through while no finger is on it. Sync decides when it
 * is there; all drawing and touching is on the app's main thread.
 */
final class Adjust extends View {
	/** How far it goes, and one step, in ms. The same as the setting's in the service (Core, aa.sync.ms). */
	static final int MOST = 200, STEP = 10;
	private static final int NONE = 0, LESS = 1, MORE = 2, SLIDE = 3, RESET = 4, HIDE = 5, NEVER = 6;
	/** Solid for so long once it comes up, and after a touch, in ms; then it gets see-through in steps, FRAME ms each. */
	private static final int AT_FIRST = 2500, AFTER = 1000, STEPS = 10, FRAME = 30;
	private static final int INK = 0xFFFFFFFF, SUB = 0xFFA9B5BA, ACCENT = 0xFF0ABDDB, GOOD = 0xFF72D98B, WARN = 0xFFE9A23B;

	private static Handler main;
	/** Sync wants it on the screen. Only Sync's calls change it, one at a time. */
	private static boolean wanted;
	/** The one on the screen. Main thread only. */
	private static Adjust bar;

	private final WindowManager wm;
	private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final RectF r = new RectF();
	private final RectF less = new RectF(), more = new RectF(), track = new RectF(), reset = new RectF(),
			hide = new RectF(), never = new RectF();
	private final int w, h;
	/** A 480th of the screen's height. */
	private final float u;
	private int ms, state, held = NONE;
	/** From the finger to the middle of the knob. */
	private float grip;
	/** 0 solid, up to STEPS as see-through as it gets. */
	private int clear;
	private final Runnable fade = new Runnable() {
		@Override
		public void run() {
			if (bar != Adjust.this || clear >= STEPS) return;
			clear++;
			invalidate();
			main.postDelayed(this, FRAME);
		}
	};

	/** state: 0 not to be seen, else Sync.state()'s. ms: the correction now. Called under Sync's lock. */
	static void show(final Context c, final int state, final int ms) {
		if (c == null || state == 0 && !wanted) return;
		wanted = state != 0;
		if (main == null) main = new Handler(Looper.getMainLooper());
		main.post(new Runnable() {
			@Override
			public void run() {
				try {
					update(c, state, ms);
				} catch (Throwable t) {
					Yawl.warn("gpm", "slider", t);
					bar = null;
					Sync.close("could not be shown: " + t);
				}
			}
		});
	}

	private static void update(Context c, int state, int ms) {
		if (state == 0) {
			if (bar == null) return;
			Adjust gone = bar;
			bar = null;
			main.removeCallbacks(gone.fade);
			gone.wm.removeViewImmediate(gone);
			if (gone.held == SLIDE || gone.held == LESS || gone.held == MORE) Sync.moved(gone.ms, true);
			return;
		}
		if (bar == null) {
			Adjust a = new Adjust(c);
			a.ms = ms;
			a.state = state;
			WindowManager.LayoutParams lp = new WindowManager.LayoutParams(a.w, a.h, WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
					WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
							| WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
			lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
			lp.y = Math.round(10 * a.u);
			lp.setTitle("YawlSync");
			a.wm.addView(a, lp);
			bar = a;
			a.solid(AT_FIRST);
			return;
		}
		if (bar.held != NONE || bar.ms == ms && bar.state == state) return;
		bar.ms = ms;
		bar.state = state;
		bar.invalidate();
	}

	private Adjust(Context c) {
		super(c);
		wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
		DisplayMetrics d = new DisplayMetrics();
		wm.getDefaultDisplay().getRealMetrics(d);
		u = Math.min(d.heightPixels, d.widthPixels) / 480f;
		w = Math.round(Math.min(1040 * u, d.widthPixels * 0.94f));
		h = Math.round(144 * u);
		float e = w - 16 * u;
		never.set(e - 176 * u, 10 * u, e, 54 * u);
		hide.set(e - 272 * u, 10 * u, e - 188 * u, 54 * u);
		reset.set(e - 368 * u, 10 * u, e - 284 * u, 54 * u);
		less.set(16 * u, 62 * u, 84 * u, 110 * u);
		more.set(e - 68 * u, 62 * u, e, 110 * u);
		track.set(less.right + 36 * u, 62 * u, more.left - 36 * u, 110 * u);
		p.setTypeface(Typeface.DEFAULT);
	}

	/** Solid now, and see-through some time later; 0: not before the finger is gone. */
	private void solid(int during) {
		main.removeCallbacks(fade);
		if (clear != 0) invalidate();
		clear = 0;
		if (during > 0) main.postDelayed(fade, during);
	}

	/** color as solid as it is now, between its own and, see-through, that many 255ths. */
	private int thin(int color, int least) {
		int a = color >>> 24;
		return a - (a - least) * clear / STEPS << 24 | color & 0xFFFFFF;
	}

	@Override
	protected void onMeasure(int a, int b) {
		setMeasuredDimension(w, h);
	}

	@Override
	protected void onDraw(Canvas c) {
		r.set(0, 0, w, h);
		round(c, r, thin(0xFF2A3438, 0), 10);
		r.inset(u, u);
		round(c, r, thin(0xF5151B1E, 0x59), 9);

		text(c, words(ms), 22 * u, 40 * u, 24, INK, Paint.Align.LEFT);
		float x = 22 * u + p.measureText(words(ms)) + 26 * u;
		String now = state == 2 ? "In step: judge it now" : "Getting in step\u2026";
		p.setTextSize(18 * u);
		if (x + p.measureText(now) > reset.left - 8 * u) now = state == 2 ? "In step" : "Not yet"; // a narrower screen
		text(c, now, x, 39 * u, 18, state == 2 ? GOOD : WARN, Paint.Align.LEFT);
		button(c, reset, "Reset", RESET, ms != 0);
		button(c, hide, "Hide", HIDE, true);
		button(c, never, "Don\u2019t show again", NEVER, true);

		button(c, less, "\u2212", LESS, ms > -MOST);
		button(c, more, "+", MORE, ms < MOST);
		float y = track.centerY(), k = at(ms), zero = at(0);
		r.set(track.left, y - 4 * u, track.right, y + 4 * u);
		round(c, r, thin(0xFF36434A, 0xB0), 4);
		r.set(Math.min(k, zero), y - 4 * u, Math.max(k, zero), y + 4 * u);
		p.setColor(ACCENT);
		c.drawRect(r, p);
		p.setColor(SUB);
		c.drawRect(zero - u, y - 14 * u, zero + u, y + 14 * u, p);
		p.setColor(held == SLIDE ? ACCENT : INK);
		c.drawCircle(k, y, (held == SLIDE ? 19 : 16) * u, p);

		String how = "Sound too late: move right. Sound too early: move left. A touch on the video itself ends the sync for about 6 seconds.";
		p.setTextSize(15 * u);
		text(c, how, w / 2f, 131 * u, 15 * Math.min(1, (w - 24 * u) / p.measureText(how)), thin(SUB, 0), Paint.Align.CENTER);
	}

	private void round(Canvas c, RectF f, int color, float radius) {
		p.setColor(color);
		c.drawRoundRect(f, radius * u, radius * u, p);
	}

	private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align align) {
		if (color >>> 24 == 0) return;
		p.setTextAlign(align);
		p.setTextSize(size * u);
		p.setColor(color);
		if (clear > 0) p.setShadowLayer(3 * u, 0, u, color & 0xFF000000); // a bright video may be behind it
		c.drawText(s, x, y, p);
		p.clearShadowLayer();
	}

	private void button(Canvas c, RectF f, String s, int which, boolean on) {
		round(c, f, held == which ? 0xFF46535A : thin(0xFF2B3438, 0x70), 6);
		boolean sign = which == LESS || which == MORE;
		text(c, s, f.centerX(), f.centerY() + (sign ? 11 : 7) * u, sign ? 32 : 20, on ? INK : 0xFF5F6C71, Paint.Align.CENTER);
	}

	/** Where the knob is for that many ms, and back. */
	private float at(int v) {
		return track.centerX() + track.width() / 2 * v / MOST;
	}

	private int value(float x) {
		return steps((x - track.centerX()) / (track.width() / 2) * MOST);
	}

	/** To the nearest step within its ends. */
	static int steps(float v) {
		return Math.max(-MOST, Math.min(MOST, Math.round(v / STEP) * STEP));
	}

	/** As the app says it (Words.shift). */
	static String words(int ms) {
		int hundredths = Math.abs(ms) / 10;
		return ms == 0 ? "Picture as measured"
				: "Picture " + hundredths / 100 + "." + hundredths / 10 % 10 + hundredths % 10 + " s " + (ms > 0 ? "later" : "sooner");
	}

	private int under(float x, float y) {
		if (y < 58 * u) return in(never, x) ? NEVER : in(hide, x) ? HIDE : in(reset, x) ? RESET : NONE;
		if (y > 118 * u) return NONE;
		return x <= less.right + 8 * u ? LESS : x >= more.left - 8 * u ? MORE : SLIDE;
	}

	private boolean in(RectF f, float x) {
		return x >= f.left - 6 * u && x <= f.right + 6 * u;
	}

	@Override
	public boolean onTouchEvent(MotionEvent e) {
		try {
			float x = e.getX();
			switch (e.getActionMasked()) {
				case MotionEvent.ACTION_DOWN:
					held = under(x, e.getY());
					solid(0);
					if (held == LESS) move(ms - STEP);
					if (held == MORE) move(ms + STEP);
					if (held == SLIDE) {
						// beside the knob: it comes to the finger; on it: it stays where it is until the finger moves
						grip = Math.abs(x - at(ms)) < 34 * u ? at(ms) - x : 0;
						move(value(x + grip));
					}
					break;
				case MotionEvent.ACTION_MOVE:
					if (held != SLIDE) return true;
					move(value(x + grip));
					break;
				case MotionEvent.ACTION_UP:
				case MotionEvent.ACTION_CANCEL:
					int was = held;
					held = NONE;
					solid(AFTER);
					boolean there = e.getActionMasked() == MotionEvent.ACTION_UP && under(x, e.getY()) == was;
					if (was == RESET && there) move(0);
					if (was == HIDE && there) Sync.hide();
					if (was == NEVER && there) Sync.close(null);
					if (was != NONE && was != HIDE && was != NEVER) Sync.moved(ms, true);
					break;
				default:
					return true;
			}
			invalidate();
		} catch (Throwable t) {
			Yawl.warn("gpm", "slider touch", t);
		}
		return true;
	}

	private void move(int to) {
		to = steps(to);
		if (to == ms) return;
		ms = to;
		state = 1;
		Sync.moved(ms, false);
	}
}
