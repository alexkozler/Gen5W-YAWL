package com.yawl.wireless.daemon;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The daemon's logic on the PC: the firewall against a stand-in iptables, and the settings file. */
public final class DaemonTests {
	private static int failed;

	private DaemonTests() {}

	static void check(boolean ok, String what) {
		System.out.println((ok ? "ok   " : "FAIL ") + what);
		if (!ok) failed++;
	}

	/** iptables with only what Firewall uses: -S, -N, -F, -A, -D, -I. Busy for the first few writes if asked. */
	static final class FakeTables implements Firewall.Shell {
		final Map<String, List<String>> chains = new LinkedHashMap<String, List<String>>();
		int busy, calls, writes;
		boolean noV6;

		FakeTables() {
			chains.put("INPUT", new ArrayList<String>());
		}

		@Override
		public Object[] run(String... a) {
			calls++;
			if (a[0].equals("ip6tables") && noV6) return new Object[] {1, "can't initialize ip6tables"};
			String op = a[1], chain = a[2];
			if (op.equals("-S")) {
				List<String> rules = chains.get(chain);
				if (rules == null) return new Object[] {1, "No chain/target/match by that name."};
				StringBuilder sb = new StringBuilder(chain.equals("INPUT") ? "-P INPUT ACCEPT\n" : "-N " + chain + "\n");
				for (String r : rules) sb.append("-A ").append(chain).append(' ').append(r).append('\n');
				return new Object[] {0, sb.toString()};
			}
			writes++;
			if (busy > 0) {
				busy--;
				return new Object[] {4, "Resource temporarily unavailable. Try again"};
			}
			if (op.equals("-N")) {
				if (chains.containsKey(chain)) return new Object[] {1, "Chain already exists."};
				chains.put(chain, new ArrayList<String>());
				return new Object[] {0, ""};
			}
			List<String> rules = chains.get(chain);
			if (rules == null) return new Object[] {1, "No chain"};
			if (op.equals("-F")) {
				rules.clear();
				return new Object[] {0, ""};
			}
			if (op.equals("-I")) {
				rules.add(Integer.parseInt(a[3]) - 1, join(a, 4));
				return new Object[] {0, ""};
			}
			String rule = join(a, 3);
			if (op.equals("-A")) {
				rules.add(rule);
				return new Object[] {0, ""};
			}
			if (op.equals("-D")) return new Object[] {rules.remove(rule) ? 0 : 1, ""};
			return new Object[] {2, "unknown " + op};
		}

		static String join(String[] a, int from) {
			StringBuilder sb = new StringBuilder();
			for (int i = from; i < a.length; i++) sb.append(i > from ? " " : "").append(a[i]);
			return sb.toString();
		}
	}

	static void firewall() {
		FakeTables t = new FakeTables();
		t.chains.get("INPUT").add("-i lo -j ACCEPT");
		Firewall f = new Firewall(null, t);
		int want = Firewall.rules(4, false).size();
		check(f.ensure(4, false).equals("repaired"), "first check writes the rules");
		check(t.chains.get(Firewall.CHAIN).size() == want, "chain holds " + want + " rules");
		check(t.chains.get("INPUT").get(0).equals("-i wlan0 -j " + Firewall.CHAIN), "jump is first in INPUT");
		t.writes = 0;
		check(f.ensure(4, false).equals("ok") && t.writes == 0, "second check reads only");
		check(f.ensure(4, true).equals("repaired"), "Wireless ADB on adds its rule");
		check(t.chains.get(Firewall.CHAIN).get(want).contains("--dport 5555"), "ADB rule is 5555");
		t.chains.get("INPUT").add(0, "-j some_other_chain");
		check(f.ensure(4, true).equals("repaired"), "a rule put above ours: written again");
		int jumps = 0;
		for (String r : t.chains.get("INPUT")) if (r.endsWith("-j " + Firewall.CHAIN)) jumps++;
		check(jumps == 1 && t.chains.get("INPUT").get(0).endsWith(Firewall.CHAIN), "exactly one jump, on top");
		FakeTables busy = new FakeTables();
		busy.busy = 3;
		check(new Firewall(null, busy).ensure(4, false).equals("repaired"), "iptables busy a few times: retried");
		FakeTables gone = new FakeTables();
		gone.noV6 = true;
		check(new Firewall(null, gone).ensure(6, false).equals("ok"), "no IPv6 firewall: nothing to do");
		List<String[]> v6 = Firewall.rules(6, false);
		boolean icmp = false;
		for (String[] r : v6) for (String s : r) icmp |= s.equals("icmpv6");
		check(icmp, "IPv6 rules let neighbour discovery through");
		check(Firewall.firstRule("-P INPUT ACCEPT\n-A INPUT -i wlan0 -j YAWL_HOTSPOT\n").equals(Firewall.jump()), "first rule parsed");
		Firewall fresh = new Firewall(null, new FakeTables());
		fresh.check("test");
		check(fresh.state().equals("ok"), "freshly written rules count as open");
	}

	static void conf() throws Exception {
		File f = File.createTempFile("ppconf", ".conf");
		f.delete();
		Conf c = new Conf(f.getPath(), new Conf.Key("hotspot.recover", "live", "1", "0"),
				new Conf.Key("log.level", "live", "info", "warn", "error", "debug"));
		c.load();
		check(c.get("hotspot.recover").equals("1") && c.on("hotspot.recover"), "default is the first value");
		check(c.set("hotspot.recover", "maybe") != null, "a value not listed is refused");
		check(c.set("nope", "1") != null, "an unknown key is refused");
		check(c.set("log.level", "debug") == null, "a listed value is stored");
		Conf again = new Conf(f.getPath(), new Conf.Key("hotspot.recover", "live", "1", "0"),
				new Conf.Key("log.level", "live", "info", "warn", "error", "debug"));
		again.load();
		check(again.get("log.level").equals("debug"), "kept across a restart");
		check(!new File(f.getPath() + ".tmp").exists(), "no temp file left");
		f.delete();
	}

	static void keeper() {
		final int K = Hotspot.Keeper.NOTHING;
		Hotspot.Keeper k = new Hotspot.Keeper();
		check(k.ap(13, 2, 0) == Hotspot.Keeper.UP && k.client(1, 0) == K, "boot: projection hotspot up, client off");
		check(k.ap(10, 2, 1000) == Hotspot.Keeper.LOST && k.ap(11, 2, 2000) == K, "hotspot going down: lost once");
		check(k.client(2, 3000) == Hotspot.Keeper.TAKEN, "client Wi-Fi coming on just after: it took the hotspot");
		check(k.client(3, 5000) == K && k.client(1, 60000) == Hotspot.Keeper.BRING_BACK, "client Wi-Fi off later: bring it back");
		check(k.idle(), "client off and hotspot off: room for the hotspot");
		check(k.client(2, 61000) == K && k.client(1, 62000) == K, "a second client round on its own: nothing");

		Hotspot.Keeper same = new Hotspot.Keeper();
		same.ap(13, 2, 0);
		same.client(1, 0);
		check(same.ap(11, 2, 4000) == Hotspot.Keeper.LOST && same.client(3, 4000) == Hotspot.Keeper.TAKEN,
				"both changes seen in one read: still taken");

		Hotspot.Keeper owner = new Hotspot.Keeper();
		owner.ap(13, 1, 0);
		owner.client(1, 0);
		check(owner.ap(11, 1, 1000) == K && owner.client(3, 2000) == K && owner.client(1, 9000) == K,
				"the owner's own hotspot: left alone");

		Hotspot.Keeper late = new Hotspot.Keeper();
		late.ap(13, 2, 0);
		late.client(1, 0);
		late.ap(11, 2, 1000);
		check(late.client(3, 40000) == K && late.client(1, 50000) == K, "client Wi-Fi long after the hotspot went: not ours to undo");
		check(!new Hotspot.Keeper().idle(), "nothing read yet: no start");
	}

	/** Records the commands Link sends, as "pkg-short what k=v ...". */
	static final class Sent implements Link.Out {
		final List<String> cmds = new ArrayList<String>();
		int changes;

		@Override
		public void cmd(String pkg, String what, String... kv) {
			StringBuilder sb = new StringBuilder(pkg.equals(Link.IAP2) ? "iap2 " : pkg.equals(Link.PROJ) ? "proj " : pkg.equals(Link.DIPO) ? "dipo " : pkg + " ");
			sb.append(what);
			for (int i = 0; i + 1 < kv.length; i += 2) sb.append(' ').append(kv[i]).append('=').append(kv[i + 1]);
			cmds.add(sb.toString());
		}

		@Override
		public void changed() {
			changes++;
		}

		@Override
		public void carPlayPhone(String addr) {
			cmds.add("remember " + addr);
		}

		/** The commands since the last call. */
		String take() {
			String s = cmds.toString();
			cmds.clear();
			return s;
		}
	}

	static void ev(Link l, String line) {
		int sp = line.indexOf(' ');
		l.on(sp < 0 ? line : line.substring(0, sp), sp < 0 ? "" : line.substring(sp + 1));
	}

	static void link() {
		int was = Lg.level;
		Lg.level = Lg.ERROR;
		String A = "AA:BB:CC:00:00:01", B = "AA:BB:CC:00:00:02";

		// B13: the last CarPlay phone back on Bluetooth gets its CarPlay channel, at most twice
		Sent o = new Sent();
		Link l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=0");
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.iap2-up " + A);
		check(l.state().equals("Waiting for CarPlay"), "iAP2 up, no session: waiting for CarPlay");
		ev(l, "bt.acl-down " + A + " cp=1");
		o.take();
		check(Lg.tail(1, "link").get(0).endsWith(A + " left Bluetooth"), "a phone leaving is in the timeline");
		ev(l, "bt.acl-up " + A.toLowerCase() + " cp=0");
		check(Lg.tail(2, "link").get(0).endsWith(A + " connected on Bluetooth (offers CarPlay)"), "a phone connecting is too");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "the CarPlay phone back on Bluetooth: its channel opened");
		ev(l, "bt.hf " + A + " 2 prev=1");
		check(o.take().equals("[]"), "asked once while it opens");
		ev(l, "bt.spp-fail " + A);
		ev(l, "bt.spp-fail " + A);
		ev(l, "bt.media " + A + " 2 prev=0");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "channel asked at most twice per Bluetooth connection");
		ev(l, "bt.hf " + B + " 2 prev=1");
		check(o.take().equals("[]"), "a phone never seen with CarPlay: no channel");
		ev(l, "bt.cmd hf " + B + " ok=1");
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=1");
		check(o.take().equals("[remember " + B + ", iap2 spp addr=" + B + "]"), "a new iPhone, its services known once paired: kept, channel opened");
		ev(l, "bt.spp-fail " + B);
		ev(l, "bt.spp-fail " + B);
		o.take();
		ev(l, "proj.spp addr=" + B + " type=cp");
		check(o.take().equals("[iap2 spp addr=" + B + "]"), "the projection app's own ask: outside the budget");
		ev(l, "bt.spp-up " + B);
		ev(l, "proj.spp addr=" + B + " type=cp");
		check(o.take().equals("[]"), "its channel is open: not again");
		ev(l, "proj.spp addr=" + A.replace('1', '3') + " type=aa");
		check(o.take().equals("[]"), "an Android Auto phone's channel is not ours");

		// the iAP2 server (re)started: a connected CarPlay phone's channel again, not another phone's
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.acl-up " + B + " cp=0");
		o.take();
		ev(l, "bt.iap2-gone");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "iAP2 server started again: CarPlay channel opened again");

		// before Android is up the daemon's commands are not sent, the events are kept: at boot, the channel
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.hf " + A + " 2 prev=1 cp=1");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "bt.media " + A.replace('1', '3') + " 0 prev=2 cp=1");
		o.take();
		l.booted();
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "Android up: a CarPlay phone already on hands-free gets its channel");

		// B6, B5: CarPlay ended on the head unit waits until the car comes on again
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.iap2-up " + A);
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=3");
		check(l.state().equals("CarPlay over Wi-Fi") && o.changes > 0, "CarPlay session shown, and STATE told");
		ev(l, "proj.user-ended addr=" + A + " type=cp via=wifi");
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=0");
		check(o.take().equals("[iap2 hold addr=" + A + "]"), "ended on the head unit: CarPlay waits, nothing offered again");
		ev(l, "bt.power off");
		check(o.take().equals("[iap2 link-end addr=" + A + ", proj hold addr=* on=1]"), "car off: link ended, Android Auto waits");
		ev(l, "bt.power acc-on");
		check(o.take().equals("[iap2 hold-off addr=" + A + ", proj hold addr=* on=0]"), "car on: every wait lifted");

		// B6: a held phone that left and came back: the wait ends and its channel opens
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.iap2-up " + A);
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=3");
		ev(l, "proj.user-ended addr=" + A + " type=cp via=wifi");
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=0");
		ev(l, "bt.acl-down " + A + " cp=1");
		o.take();
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals("[iap2 hold-off addr=" + A + ", iap2 spp addr=" + A + "]"), "came back: wait lifted, channel opened once");

		// B5: a phone still connected through the car-off delay gets its channel back at car on
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "bt.spp-up " + A);
		o.take();
		ev(l, "bt.power delay");
		ev(l, "bt.spp-down " + A);
		ev(l, "bt.hf " + A + " 2 prev=1");
		check(o.take().equals("[iap2 link-end addr=" + A + ", proj hold addr=* on=1]"), "car going off: channel ended, not opened again");
		ev(l, "bt.power acc-on");
		check(o.take().equals("[iap2 spp addr=" + A + ", proj hold addr=* on=0]"), "car on again: channel opened");

		// the first connection after a restart: Bluetooth has the phone's service list only later
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=?");
		ev(l, "bt.hf " + A + " 2 prev=1 cp=?");
		check(o.take().equals("[]"), "not known yet what it offers: nothing opened");
		ev(l, "bt.services " + A + " cp=1");
		check(o.take().equals("[remember " + A + ", iap2 spp addr=" + A + "]"), "its list is there: kept for the next start, channel opened");
		int said = Lg.steps;
		ev(l, "bt.services " + A + " cp=1");
		check(Lg.steps == said, "the same list again: not said again");
		o.take();
		ev(l, "bt.services " + B + " cp=0");
		check(o.take().equals("[]"), "a phone without CarPlay: nothing");
		o = new Sent();
		l = new Link(o);
		l.known(A);
		check(o.take().equals("[]"), "known from before: nothing until it connects");
		ev(l, "bt.acl-up " + A + " cp=?");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "a phone known from before: channel opened at once");
		ev(l, "bt.services " + A + " cp=1");
		check(o.take().equals("[]"), "its list comes while the channel opens: nothing more");

		// the phone takes the Wi-Fi details and does not come: a new channel, twice at most, then one ask
		o = new Sent();
		l = new Link(o);
		l.known(A);
		ev(l, "bt.acl-up " + A + " cp=1");
		o.take();
		for (int i = 0; i < 2; i++) {
			ev(l, "bt.spp-up " + A);
			ev(l, "bt.iap2-up " + A);
			ev(l, "dipo.iap2-up wireless comp=4 id=" + A);
			ev(l, "dipo.no-session wireless id=" + A);
			check(o.take().equals("[iap2 link-end addr=" + A + "]"), "the phone did not come: its channel closes");
			ev(l, "bt.iap2-down " + A);
			ev(l, "dipo.iap2-down wireless comp=4 id=" + A);
			ev(l, "bt.spp-down " + A);
			check(o.take().equals("[iap2 spp addr=" + A + "]"), "and opens again, with nothing else said");
		}
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.iap2-up " + A);
		ev(l, "dipo.iap2-up wireless comp=4 id=" + A);
		ev(l, "dipo.no-session wireless id=" + A);
		ev(l, "dipo.no-session wireless id=" + A);
		check(o.take().equals("[dipo connect id=" + A + "]"), "after two new channels: the phone is asked once");
		// a phone on its way is left alone
		for (int i = 0; i < 2; i++) {
			o = new Sent();
			l = new Link(o);
			l.known(A);
			ev(l, "bt.acl-up " + A + " cp=1");
			ev(l, "bt.spp-up " + A);
			ev(l, "bt.iap2-up " + A);
			ev(l, "dipo.iap2-up wireless comp=4 id=" + A);
			if (i == 0) ev(l, "dipo.transport-id bt=" + A + " usb=-");
			else l.station(1);
			o.take();
			ev(l, "dipo.no-session wireless id=" + A);
			check(o.take().equals("[dipo connect id=" + A + "]"), i == 0 ? "it said who it is: no new channel" : "it is on the hotspot: no new channel");
		}
		// it left while its channel was closing: nothing opens
		o = new Sent();
		l = new Link(o);
		l.known(A);
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "bt.spp-up " + A);
		ev(l, "dipo.iap2-up wireless comp=4 id=" + A);
		ev(l, "dipo.no-session wireless id=" + A);
		ev(l, "bt.acl-down " + A);
		o.take();
		ev(l, "bt.spp-down " + A);
		check(!o.take().contains("spp addr"), "gone meanwhile: no channel");

		// B11: the phone ended wireless CarPlay: music back on Bluetooth; both apps report it, it counts once
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.iap2-up " + A);
		ev(l, "dipo.session-started via=wireless addr=" + A);
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=3");
		ev(l, "dipo.session-ended via=wireless addr=" + A + " by=phone iap2=up");
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=4");
		check(o.take().equals("[iap2 cp-link addr=" + A + ", iap2 cp-link-end addr=" + A + ", proj media addr=" + A + "]"), "phone's end: music back on Bluetooth, once");
		ev(l, "dipo.session-started via=wireless addr=" + A);
		ev(l, "dipo.session-ended via=wireless addr=" + A + " by=hu iap2=up");
		check(o.take().equals("[iap2 cp-link addr=" + A + ", iap2 cp-link-end addr=" + A + "]"), "after our own end: nothing more");
		ev(l, "proj.status addr=" + A + " type=cp via=usb status=3");
		ev(l, "proj.status addr=" + A + " type=cp via=usb status=0");
		check(o.take().equals("[]"), "a USB session's end: nothing");

		// wireless CarPlay runs: the phone keeps Bluetooth and counts as connected; its iAP2 moves inside CarPlay
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.iap2-up " + A);
		ev(l, "bt.media " + A + " 2 prev=0");
		ev(l, "dipo.iap2-up wireless comp=4 id=" + A);
		o.take();
		ev(l, "dipo.session-started via=wireless addr=" + A);
		check(o.take().equals("[iap2 cp-link addr=" + A + "]"), "CarPlay runs: the car starts iAP2 inside it, without waiting for the phone");
		ev(l, "bt.spp-down " + A);
		ev(l, "bt.hf " + A + " 2 prev=1");
		ev(l, "dipo.iap2-up wireless comp=4 id=" + A + " rejoin=1");
		ev(l, "dipo.no-session wireless id=" + A);
		l.station(1);
		check(o.take().equals("[]"), "session running: no channel, no asking again, no Bluetooth connect");
		ev(l, "dipo.cp-iap2 addr=" + A);
		ev(l, "dipo.cp-iap2 addr=" + A);
		ev(l, "dipo.cp-iap2 addr=" + B);
		ev(l, "bt.cp-iap2-up " + A);
		check(o.take().equals("[]"), "it runs: not asked again, and not for another phone");
		ev(l, "bt.cp-iap2-fail " + A);
		check(o.take().equals("[iap2 cp-link addr=" + A + "]"), "it did not start: once more");
		ev(l, "bt.iap2-gone");
		check(o.take().equals("[iap2 cp-link addr=" + A + "]"), "the iAP2 server started again: once more");
		ev(l, "bt.cp-iap2-down " + A);
		ev(l, "dipo.cp-iap2 addr=" + A);
		check(o.take().equals("[]"), "three times a session at most");
		ev(l, "dipo.session-started via=wireless addr=" + A);
		check(o.take().equals("[iap2 cp-link addr=" + A + "]"), "a new session asks anew");
		ev(l, "dipo.session-ended via=wireless addr=" + A + " by=phone iap2=up");
		check(o.take().equals("[iap2 cp-link-end addr=" + A + ", iap2 spp addr=" + A + "]"),
				"session over: that session ends, the channel comes back; music stayed on Bluetooth");

		// P5: the button for another phone while CarPlay runs: end CarPlay, then connect that phone
		o = new Sent();
		l = new Link(o);
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=3");
		ev(l, "proj.button addr=" + B + " serial=S2 cp=1 aa=0");
		check(o.take().equals("[dipo end addr=" + A + "]"), "button for another phone: CarPlay ends");
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=0");
		check(o.take().equals("[proj connect addr=" + B + " serial=S2]"), "then that phone is connected, and no media/offer rules");

		// P3, P4, B7: Android Auto
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "bt.spp-up " + A);
		o.take();
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		check(o.take().equals("[proj hf addr=" + B + ", iap2 link-end addr=" + A + "]"),
				"AA without hands-free gets it; the other phone's CarPlay start ends");
		ev(l, "bt.iap2-down " + A);
		ev(l, "bt.spp-down " + A);
		ev(l, "bt.services " + A + " cp=1");
		ev(l, "bt.hf " + A + " 2 prev=1 cp=1");
		ev(l, "bt.hf " + A + " 0 prev=2 cp=1");
		ev(l, "proj.spp addr=" + A + " type=cp");
		check(o.take().equals("[]"), "and waits without a word: no channel, no question, hands-free left to the AA phone");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "proj.bt addr=" + B + " state=3 hf=0 media=0");
		check(o.take().equals("[]"), "the app's passing hf=0 while Bluetooth has hands-free: nothing asked");
		ev(l, "bt.hf " + B + " 0 prev=3 cp=0");
		ev(l, "proj.bt addr=" + B + " state=0 hf=0 media=0");
		check(o.take().equals("[proj hf addr=" + B + "]"), "hands-free really gone during AA: asked again");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=0");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "AA ended: the other phone's CarPlay may start");
		ev(l, "bt.acl-down " + A + " cp=1");
		o.take();
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=1");
		check(o.take().equals("[proj connect addr=" + B + " serial=]"), "a known AA phone on hands-free: AA asked for");
		ev(l, "proj.bt addr=" + B + " state=2 hf=0 media=1");
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=1");
		check(o.take().equals("[proj hold addr=" + B + " on=1, proj hold addr=" + B + " on=0, proj connect addr=" + B + " serial=]"),
				"music only holds AA; hands-free back lifts it and asks");
		ev(l, "bt.power delay");
		o.take();
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=1");
		check(o.take().equals("[]"), "car going off: no AA start");
		ev(l, "proj.up");
		check(o.take().equals("[proj hold addr=* on=1]"), "projection app restarted: holds said again");

		// B23: wireless Android Auto plays the phone's music itself: the car is told whose link to drop
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		check(o.take().equals("[]"), "music on Bluetooth, no Android Auto: left alone");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		check(o.take().equals("[proj bt-aa addr=" + B + "]"), "Android Auto up: its Bluetooth music goes");
		ev(l, "bt.media " + B + " 0 prev=3 cp=0");
		ev(l, "bt.acl-up " + A + " cp=0");
		ev(l, "bt.hf " + A + " 2 prev=1 cp=0");
		ev(l, "bt.media " + A + " 2 prev=1 cp=0");
		check(o.take().equals("[]"), "another phone's music stays");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		check(o.take().equals("[proj bt-aa addr=" + B + "]"), "it came back while Android Auto runs: once more");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		check(o.take().equals("[proj bt-aa addr=" + B + "]"), "three times a session at most");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		check(o.take().equals("[]"), "Android Auto over: the music the car brings back stays");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		check(o.take().equals("[proj bt-aa addr=" + B + "]"), "the next session starts anew");
		// it waits for both links, or the car would hang up another phone's hands-free instead
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		check(o.take().equals("[proj hf addr=" + B + "]"), "Android Auto up, no hands-free yet: that first");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		check(o.take().equals("[proj bt-aa addr=" + B + "]"), "hands-free up: now the music");
		// on the cable the car looks after it itself
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		ev(l, "proj.status addr=" + B + " type=aa via=usb status=3");
		check(o.take().equals("[]"), "wired Android Auto: the car's own way");

		// P5 the other way: the iPhone picked in the car while Android Auto runs, then the Android phone again
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		o.take();
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals("[remember " + A + "]"), "an iPhone comes while Android Auto runs: nothing is started or asked");
		ev(l, "proj.button addr=" + A + " serial=null cp=0 aa=1");
		check(o.take().equals("[dipo picked addr=" + A + ", proj hold addr=" + B + " on=1, proj end type=2 addr=" + B + " serial= via=1]"), "picked in the car: Android Auto ends and waits");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=1");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "then CarPlay starts, and Android Auto does not get in again");
		ev(l, "bt.spp-up " + A);
		ev(l, "dipo.session-started via=wireless addr=" + A);
		check(o.take().equals("[proj hold addr=" + B + " on=0, iap2 cp-link addr=" + A + "]"), "CarPlay runs: the other phone's wait is over");
		ev(l, "proj.button addr=" + B + " serial=null cp=1 aa=0");
		ev(l, "dipo.session-ended via=wireless addr=" + A + " by=hu iap2=up");
		ev(l, "bt.spp-down " + A);
		ev(l, "bt.acl-down " + A + " cp=1");
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals("[dipo end addr=" + A + ", iap2 cp-link-end addr=" + A + ", iap2 link-end addr=" + A + ", proj connect addr=" + B + " serial=null]"),
				"the Android phone picked: CarPlay ends and stays out of its way");
		ev(l, "bt.acl-down " + B + " cp=0");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "it left before it was up: the iPhone's turn");

		// never both: the session that comes up second ends
		o = new Sent();
		l = new Link(o);
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		o.take();
		ev(l, "dipo.session-started via=wireless addr=" + A);
		check(o.take().equals("[dipo end addr=" + A + "]"), "CarPlay past stopping when Android Auto came up: it ends");
		ev(l, "dipo.session-ended via=wireless addr=" + A + " by=hu iap2=down");
		check(l.state().startsWith("Android Auto"), "Android Auto goes on");
		o = new Sent();
		l = new Link(o);
		ev(l, "dipo.session-started via=wireless addr=" + A);
		o.take();
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		check(o.take().equals("[proj end type=2 addr=" + B + " serial= via=1]"), "and the same the other way round");

		// the picked phone's CarPlay is to open by itself
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=1");
		o.take();
		ev(l, "proj.request addr=" + A + " type=cp");
		check(o.take().equals("[dipo picked addr=" + A + "]"), "an iPhone picked with nothing running: the CarPlay app is told");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		o.take();
		ev(l, "proj.button addr=" + A + " serial=- cp=0 aa=1");
		check(o.take().startsWith("[dipo picked addr=" + A), "and when Android Auto runs");

		// the iPhone's icon tapped with nobody projecting: whatever state it is in, its CarPlay starts anew
		String tap = "proj.button addr=" + A + " serial=- cp=0 aa=0 type=cp", told = "[dipo picked addr=" + A;
		o = new Sent();
		l = new Link(o);
		ev(l, tap);
		check(o.take().equals("[remember " + A + ", dipo picked addr=" + A + ", proj bt-connect addr=" + A + "]"), "tapped while not connected: Bluetooth calls it");
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "and its channel opens");
		ev(l, tap);
		check(o.take().equals(told + "]"), "tapped while the channel opens: nothing more");
		ev(l, "bt.spp-up " + A);
		ev(l, tap);
		check(o.take().equals(told + ", iap2 link-end addr=" + A + "]"), "tapped with the channel up and no session: it closes");
		ev(l, "bt.spp-down " + A);
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "and opens anew");
		ev(l, "bt.spp-up " + A);
		ev(l, "dipo.iap2-up wireless comp=4 id=" + A);
		ev(l, "dipo.transport-id bt=" + A + " usb=-");
		ev(l, tap);
		check(o.take().equals(told + "]"), "tapped while the phone is on its way: left alone");
		ev(l, "dipo.no-session wireless id=" + A);
		o.take();
		ev(l, tap);
		check(o.take().equals(told + ", iap2 link-end addr=" + A + "]"), "it did not come: tapped, it starts anew");
		ev(l, "bt.spp-down " + A);
		ev(l, "bt.spp-up " + A);
		ev(l, "dipo.session-started via=wireless addr=" + A);
		o.take();
		ev(l, "proj.button addr=" + A + " serial=- cp=1 aa=0 type=cp");
		check(o.take().equals("[]"), "tapped while it projects: left alone");
		ev(l, "proj.user-ended addr=" + A + " type=cp via=wifi");
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "dipo.session-ended via=wireless addr=" + A + " by=hu iap2=down");
		ev(l, "bt.spp-down " + A);
		o.take();
		ev(l, tap);
		check(o.take().equals(told + ", iap2 hold-off addr=" + A + ", iap2 spp addr=" + A + "]"), "ended in the car, then tapped: it may start again");
		o = new Sent();
		l = new Link(o);
		l.known(A);
		ev(l, "iap2.start comp=1 ok=1");
		ev(l, tap);
		check(o.take().equals(told + ", proj connect addr=" + A + " serial=]"), "an iPhone on the cable: the projection app starts it");
		o = new Sent();
		l = new Link(o);
		ev(l, "proj.button addr=" + A + " serial=- cp=0 aa=1 type=cp");
		check(!o.take().contains("spp"), "a session the daemon has not heard of: nothing is started over it");

		// CarPlay over Wi-Fi and the other phone on hands-free beside it: Android Auto stays out
		o = new Sent();
		l = new Link(o);
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=0");
		ev(l, "dipo.session-started via=wireless addr=" + A);
		o.take();
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=1");
		check(o.take().equals("[]"), "the other phone comes to hands-free during CarPlay: nothing is started or dropped");

		// P6: wired CarPlay while Android Auto runs: the owner chooses
		o = new Sent();
		l = new Link(o);
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		o.take();
		ev(l, "dipo.wired-start aa=1 via=wired addr=" + A + " again=0");
		check(o.take().equals("[proj ask addr=" + A + " serial= aa=" + B + "]"), "wired CarPlay over Android Auto: the owner is asked");
		ev(l, "proj.answer yes addr=" + A + " serial=-");
		check(o.take().equals("[proj end type=2 addr=" + B + " serial= via=1]"), "yes: Android Auto ends");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=0");
		check(o.take().equals("[dipo go]"), "then CarPlay starts");
		ev(l, "dipo.wired-start aa=1 via=wired addr=" + A + " again=1");
		ev(l, "proj.answer no addr=" + A + " serial=-");
		check(o.take().equals("[dipo drop, dipo drop]"), "asked again, or no: the wired start is dropped");

		// on the hotspot and no session yet: asked once more; refused twice: the link ends; turn-by-turn while guiding
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.spp-up " + A);
		ev(l, "dipo.iap2-up wireless comp=4 id=" + A);
		l.station(1);
		ev(l, "dipo.no-session wireless id=" + A);
		ev(l, "dipo.no-session wireless id=" + A);
		check(o.take().equals("[dipo connect id=" + A + "]"), "no session yet: the phone is asked once more");
		ev(l, "dipo.connect id=" + A + " result=ERROR");
		ev(l, "dipo.connect id=" + A + " result=ERROR");
		check(o.take().equals("[dipo end addr=" + A + ", iap2 link-end addr=" + A + "]"), "refused twice: CarPlay link ended");
		ev(l, "dipo.iap2-up wireless comp=4 id=" + A);
		ev(l, "bt.spp-down " + A);
		check(o.take().equals("[dipo end addr=" + A + " start=1]"), "channel gone before a session: CarPlay stops waiting");
		ev(l, "dipo.session-started via=wireless addr=" + A);
		ev(l, "dipo.guidance on");
		boolean on = l.guidance().equals("carplay");
		ev(l, "dipo.session-ended via=wireless addr=" + A + " by=link iap2=down");
		check(on && l.guidance().length() == 0, "turn-by-turn shown while CarPlay guides, gone when it ends");

		// a phone that never answers on its CarPlay channel: the channel goes after NO_REPLY waits, once
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.iap2-up " + A);
		for (int i = 1; i < Link.NO_REPLY; i++) ev(l, "iap2.no-reply comp=4");
		check(o.take().equals("[]"), "a silent phone: nothing before the limit");
		ev(l, "iap2.no-reply comp=4");
		ev(l, "iap2.no-reply comp=4");
		check(o.take().equals("[iap2 link-end addr=" + A + "]"), "a silent phone: its CarPlay channel closed once");
		ev(l, "bt.spp-up " + A);
		ev(l, "bt.iap2-up " + A);
		for (int i = 1; i < Link.NO_REPLY; i++) ev(l, "iap2.no-reply comp=4");
		ev(l, "iap2.up comp=4");
		ev(l, "iap2.no-reply comp=1");
		ev(l, "iap2.no-reply comp=4");
		check(o.take().equals("[]"), "the phone answered: the count starts again; USB waits not counted");

		// turn-by-turn: the car's navigation gives way for the app whose session runs, and only then
		o = new Sent();
		l = new Link(o);
		ev(l, "gpm.guidance on");
		check(l.guidance().equals(""), "a route without a session: the car's navigation stays");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=3");
		check(l.guidance().equals("aa"), "Android Auto has the cluster");
		ev(l, "dipo.guidance off");
		check(l.guidance().equals("aa"), "the other app's end changes nothing");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=4");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=3");
		check(l.guidance().equals(""), "the session's end ends it, also without a word from the app");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=4");
		ev(l, "dipo.session-started via=wireless addr=" + A);
		ev(l, "dipo.guidance on");
		check(l.guidance().equals("carplay"), "CarPlay has the cluster");
		ev(l, "dipo.guidance off");
		check(l.guidance().equals(""), "its route ended");

		// a changed setting: which session it waits for, and "Reconnect now"
		o = new Sent();
		l = new Link(o);
		check(!l.uses("aa.density") && !l.uses("tbt") && !l.reconnect(), "no phone: nothing to reconnect");
		ev(l, "bt.acl-up " + A + " cp=0");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=3");
		check(l.uses("aa.density") && l.uses("ev.maps") && l.uses("ev.plugs") && l.uses("tbt") && !l.uses("cp.size"),
				"Android Auto runs: its settings wait for the next session, CarPlay's do not");
		o.take();
		check(l.reconnect() && o.take().equals("[proj end type=2 addr=" + A + " serial= via=1]"), "reconnect ends Android Auto");
		ev(l, "proj.user-ended addr=" + A + " type=aa via=wifi");
		o.take();
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=4");
		check(o.take().equals("[proj hold addr=" + A + " on=0, proj connect addr=" + A + " serial=]"), "and connects it again, not held");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=3");
		o.take();
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=4");
		check(o.take().equals("[]"), "once only");
		for (int i = 0; i < 3; i++) {
			// its CarPlay channel still open, only Bluetooth still there, neither
			o = new Sent();
			l = new Link(o);
			ev(l, "bt.acl-up " + A + " cp=1");
			ev(l, "bt.spp-up " + A);
			ev(l, "dipo.session-started via=wireless addr=" + A);
			if (i > 0) ev(l, "bt.spp-down " + A);
			if (i > 1) ev(l, "bt.acl-down " + A);
			o.take();
			check(l.reconnect() && o.take().equals("[dipo end addr=" + A + "]"), "reconnect ends CarPlay");
			ev(l, "dipo.session-ended via=wireless addr=" + A + " by=hu iap2=up");
			String got = o.take();
			if (i == 0) {
				check(got.endsWith("iap2 link-end addr=" + A + "]"), "its channel is closed: " + got);
				ev(l, "bt.spp-down " + A);
				got = o.take();
			}
			check(got.endsWith(i < 2 ? "iap2 spp addr=" + A + "]" : "proj bt-connect addr=" + A + "]"), "and CarPlay starts anew: " + got);
		}
		l = new Link(o);
		ev(l, "dipo.session-started via=wired addr=" + A);
		check(l.uses("cp.size") && l.wired() && !l.reconnect(), "over USB: the cable does it");

		// an Android Auto phone that leaves is not asked for hands-free
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=0");
		ev(l, "bt.hf " + A + " 2 prev=1");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=3");
		ev(l, "bt.acl-down " + A);
		o.take();
		ev(l, "proj.bt addr=" + A + " hf=0 media=0");
		check(!o.take().contains(" hf "), "gone: no hands-free asked");
		Lg.level = was;
	}

	/** Clear Log: a service log is cut to nothing in place, a missing one is fine, the app's timeline lines go. */
	/** B14: a phone on the hotspot and none on Bluetooth: the car calls the last CarPlay phone, once a join. */
	static void bluetoothBack() {
		int was = Lg.level;
		Lg.level = Lg.ERROR;
		String A = "AA:BB:CC:00:00:01", B = "AA:BB:CC:00:00:02", GO = "[proj bt-connect addr=" + A + "]";

		Sent o = new Sent();
		Link l = new Link(o);
		l.leased();
		check(o.take().equals("[]"), "no CarPlay phone known: nobody to call");
		l.known(B);
		l.known(A);
		l.leased();
		check(o.take().equals(GO), "the hotspot gave a phone its address: the last CarPlay phone is called, also the one kept from before");
		l.leased();
		l.station(1);
		check(o.take().equals("[]"), "the same join told again: called once");
		ev(l, "bt.cmd bt-connect " + A + " ok=0");
		l.station(1);
		check(o.take().equals(GO), "Bluetooth refused (busy): called again when the hotspot next says something");
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "it is there: its channel, as always");
		l.leased();
		check(o.take().equals("[]"), "on Bluetooth already: nothing");
		ev(l, "bt.acl-down " + A + " cp=1");
		for (int i = 0; i < 3; i++) {
			l.station(0);
			l.station(1);
		}
		check(o.take().equals(GO), "three times per car-on at most");

		// a cold start: the phone is on the hotspot before Android is up, when commands go nowhere
		o = new Sent();
		l = new Link(o);
		l.known(A);
		l.station(1);
		o.take();
		l.booted();
		check(o.take().equals(GO), "on the hotspot before Android was up: called once it is");
		l.station(0);
		l.booted();
		check(o.take().equals("[]"), "nobody on the hotspot: nothing");

		for (int i = 0; i < 4; i++) {
			o = new Sent();
			l = new Link(o);
			l.known(A);
			String why = null;
			if (i == 0) {
				why = "another phone is on Bluetooth";
				ev(l, "bt.acl-up " + B + " cp=0");
			} else if (i == 1) {
				why = "the car is going off";
				ev(l, "bt.power delay");
			} else if (i == 2) {
				why = "Android Auto runs";
				ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
			} else {
				why = "CarPlay runs";
				ev(l, "dipo.session-started via=wireless addr=" + A);
			}
			o.take();
			l.leased();
			l.station(1);
			check(!o.take().contains("bt-connect"), why + ": not called");
		}

		// the phone kept for the next start
		o = new Sent();
		l = new Link(o);
		l.known(A);
		l.known(B);
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "dipo.session-started via=wireless addr=" + A);
		check(o.take().contains("remember " + A), "another phone's CarPlay: that one is the last now");
		ev(l, "dipo.session-ended via=wireless addr=" + A + " by=phone iap2=down");
		ev(l, "dipo.session-started via=wireless addr=" + A);
		check(!o.take().contains("remember"), "the same again: not written again");
		Lg.level = was;
	}

	static void clear() throws Exception {
		java.io.File f = java.io.File.createTempFile("svc", ".log");
		java.io.FileOutputStream o = new java.io.FileOutputStream(f, true);
		o.write("old line\n".getBytes());
		check(Lg.empty(f) && f.length() == 0, "clear: a service log cut to nothing");
		o.write("new line\n".getBytes());
		o.close();
		check(f.length() == 9, "clear: its writer goes on from the start");
		f.delete();
		check(Lg.empty(f), "clear: a missing log counts as cleared");
		int was = Lg.level;
		Lg.level = Lg.ERROR;
		Lg.step("test", "a step");
		Lg.clearTimeline();
		check(Lg.tail(10, "").isEmpty(), "clear: the timeline shown in the app is empty");
		// an EV line from long before its app is opened is still there behind hundreds of CarPlay lines
		Lg.step("ev.gpm", "first");
		for (int i = 0; i < 500; i++) Lg.step("iap2", "line " + i);
		Lg.step("evil", "not YAWL EV");
		Lg.step("ev.iap2", "last");
		java.util.List<String> ev = Lg.tail(300, "ev");
		check(ev.size() == 2 && ev.get(0).endsWith(" ev.gpm: first") && ev.get(1).endsWith(" ev.iap2: last"),
				"timeline: one source's lines, oldest first");
		check(Lg.tail(3, "").size() == 3 && Lg.tail(3, "").get(0).endsWith("iap2: line 499"), "timeline: the newest n");
		Lg.clearTimeline();
		// before the car has the time: kept, then shown at the time they really were
		long now = System.currentTimeMillis();
		Lg.step("daemon", "early", 1000L);
		try {
			Thread.sleep(1200);
		} catch (InterruptedException e) {
			// shorter, then
		}
		Lg.step("daemon", "later", now + 1200);
		java.util.List<String> two = Lg.tail(9, "");
		String at = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date(now));
		check(two.size() == 2 && two.get(0).startsWith(at) && two.get(0).endsWith("early") && two.get(1).endsWith("later"),
				"timeline: a line from before the clock was set gets its real time: " + two);
		Lg.step("daemon", "no clock at all", 1000L);
		check(Lg.tail(1, "").get(0).endsWith("no clock at all"), "timeline: and is shown when asked for before that");
		Lg.clearTimeline();
		Lg.level = was;
	}

	/** A logcat stand-in: prints its "pid", then the given lines. */
	private static Process lines(String... l) throws Exception {
		StringBuilder sb = new StringBuilder("echo 4242");
		for (String s : l) sb.append("; echo '").append(s).append("'");
		return new ProcessBuilder("sh", "-c", sb.toString()).start();
	}

	static void capture() throws Exception {
		check(!Capture.counts("dipo.show") && !Capture.counts("proj.up") && !Capture.counts("bt.power"),
				"capture: routine events start nothing");
		check(Capture.counts("iap2.up") && Capture.counts("bt.acl-up") && Capture.counts("dipo.session-started")
				&& Capture.counts("gpm.version") && Capture.counts("gpm.guidance"), "capture: connection events start it");
		String cmd = Capture.command().get(2);
		check(cmd.startsWith("echo $$; exec logcat -v threadtime ") && cmd.contains(" CarPlay_:V ")
				&& cmd.contains(" iAP2:V ") && cmd.contains(" AndroidRuntime:E ") && cmd.endsWith(" '*:S'"),
				"capture: one logcat, its tags only: " + cmd);
		java.io.File dir = java.io.File.createTempFile("cap", "");
		dir.delete();
		dir.mkdirs();
		java.io.File f = new java.io.File(dir, "factory.log"), pid = new java.io.File(dir, "factory.pid");
		Capture c = new Capture(null);
		c.read(lines("--------- beginning of /dev/log/main", "12-17 10:00:00.000  1  1 D CarPlay_: one",
				"12-17 10:00:01.000  1  1 E iAP2    : two"), f, pid, "first try", "");
		String got = Lg.read(f);
		check(got.equals("--- first try\n--------- beginning of /dev/log/main\n12-17 10:00:00.000  1  1 D CarPlay_: one\n"
				+ "12-17 10:00:01.000  1  1 E iAP2    : two\n"), "capture: lines kept as logcat gave them: " + got);
		check(c.last.equals("12-17 10:00:01.000"), "capture: the last line's time noted: " + c.last);
		check(!pid.exists(), "capture: its pid file goes when logcat ends");
		// the next logcat starts with what the car still holds: only the new line is added
		c.read(lines("--------- beginning of /dev/log/main", "12-17 10:00:00.000  1  1 D CarPlay_: one",
				"12-17 10:00:01.000  1  1 E iAP2    : two", "12-17 10:00:05.000  1  1 I hostapd : three"), f, pid,
				"second try", c.last);
		got = Lg.read(f);
		check(got.endsWith("two\n--- second try\n12-17 10:00:05.000  1  1 I hostapd : three\n"),
				"capture: nothing kept twice: " + got);
		f.delete();
		dir.delete();
	}

	public static int run() throws Exception {
		link();
		bluetoothBack();
		clear();
		capture();
		keeper();
		firewall();
		conf();
		return failed;
	}
}
