package com.yawl.wireless.daemon;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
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
			chains.put("OUTPUT", new ArrayList<String>());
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

		// "Switch to cable": the hotspot stays closed to CarPlay for that time only
		final FakeTables four = new FakeTables(), six = new FakeTables();
		Firewall.Shell both = new Firewall.Shell() {
			@Override
			public Object[] run(String... a) {
				return (a[0].equals("iptables") ? four : six).run(a);
			}
		};
		four.chains.get("OUTPUT").add("-j somebodys_chain");
		f = new Firewall(null, both);
		f.check("test");
		String was = four.chains + " " + six.chains, no = "-p tcp --dport 7000 -j REJECT --reject-with tcp-reset", quiet = "-o wlan0 -p udp --dport 5353 -j DROP";
		four.writes = six.writes = 0;
		f.cableOnly(false);
		check(four.writes + six.writes == 0, "open already: nothing is written");
		f.cableOnly(true);
		f.cableOnly(true);
		boolean shut = four.writes == 2 && six.writes == 2;
		for (FakeTables x : new FakeTables[] {four, six}) shut &= x.chains.get(Firewall.CHAIN).get(0).equals(no) && x.chains.get("OUTPUT").get(0).equals(quiet);
		check(shut, "only over the cable: CarPlay's port refused before all else, and not offered; IPv4 and IPv6, once");
		four.writes = 0;
		check(f.ensure(4, false).equals("ok") && four.writes == 0, "a check meanwhile leaves it so");
		four.chains.get(Firewall.CHAIN).remove(4);
		check(f.ensure(4, false).equals("repaired") && four.chains.get(Firewall.CHAIN).get(0).equals(no), "and one that writes the rules anew keeps it closed");
		f.cableOnly(false);
		check(was.equals(four.chains + " " + six.chains), "open again: as before, nobody else's rule touched");
		f.cableOnly(true);
		f = new Firewall(null, both);
		f.check("test");
		check(was.equals(four.chains + " " + six.chains), "the service was stopped in the middle: what it left behind goes at the next start");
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

		Lg.overwrite(f, "aa.sync=-100\naa.sync.ms=35\n"); // the first as 0.4.6.63 had it
		Conf n = new Conf(f.getPath(), new Conf.Key("aa.sync", "live", "1", "0"), Conf.Key.number("aa.sync.ms", "live", 200, 10));
		n.load();
		check(n.on("aa.sync") && n.get("aa.sync.ms").equals("0"), "a value that is no longer taken falls back to the default");
		check(n.set("aa.sync.ms", "30") == null && n.set("aa.sync.ms", "-200") == null && n.set("aa.sync.ms", "200") == null
				&& n.set("aa.sync.ms", "0") == null, "a number setting takes its steps up to both ends");
		check(n.set("aa.sync.ms", "35") != null && n.set("aa.sync.ms", "210") != null && n.set("aa.sync.ms", "-0") != null, "and nothing between or past them");
		f.delete();
	}

	/** The main routing table and the rules as Linux keeps them: a route goes before those with a higher metric, after its equals. */
	static final class FakeRoutes implements Firewall.Shell {
		final List<String> main = new ArrayList<String>(), rules = new ArrayList<String>(), own = new ArrayList<String>();
		int writes;
		boolean stuck;

		FakeRoutes(String... routes) {
			main.addAll(Arrays.asList(routes));
			rules.add("0:\tfrom all lookup local ");
			rules.add("32766:\tfrom all lookup main ");
		}

		static int metric(String route) {
			int at = route.indexOf(" metric ");
			return at < 0 ? 0 : Integer.parseInt(route.substring(at + 8).trim());
		}

		@Override
		public Object[] run(String... a) {
			String what = a[1] + " " + a[2];
			if (what.equals("route show")) return new Object[] {0, FakeTables.join(main.toArray(new String[0]), 0).replace(" 192.168.0.0/24", "\n192.168.0.0/24")};
			if (what.equals("rule show")) return new Object[] {0, FakeTables.join(rules.toArray(new String[0]), 0).replace(" 9123:", "\n9123:").replace(" 32766:", "\n32766:")};
			writes++;
			if (stuck) return new Object[] {2, "RTNETLINK answers: Operation not permitted"};
			String l = FakeTables.join(a, 3);
			if (what.equals("rule add")) {
				rules.add(1, "9123:\tfrom " + a[4] + " lookup " + a[6] + " ");
			} else if (what.equals("rule del")) {
				return new Object[] {rules.remove("9123:\tfrom " + a[4] + " lookup " + a[6] + " ") ? 0 : 2, ""};
			} else if (l.contains(" table ")) {
				if (own.contains(l)) return new Object[] {2, "RTNETLINK answers: File exists"};
				own.add(l);
			} else if (what.equals("route add")) {
				int at = 0;
				while (at < main.size() && metric(main.get(at)) <= metric(l)) if (main.get(at++).trim().equals(l)) return new Object[] {2, "File exists"};
				main.add(at, l);
			} else if (what.equals("route del")) {
				for (int i = 0; i < main.size(); i++) {
					if (!main.get(i).replaceAll(" +", " ").startsWith(l)) continue;
					main.remove(i);
					return new Object[] {0, ""};
				}
				return new Object[] {2, "RTNETLINK answers: No such process"};
			}
			return new Object[] {0, ""};
		}
	}

	/** Network ADB's eth0 in the hotspot's range. The same is tried with Linux's own routes in private/tests/routes. */
	static void routes() {
		String eth = "192.168.0.0/24 dev eth0  proto kernel  scope link  src 192.168.0.123 ", wlan = "192.168.0.0/24 dev wlan0  proto kernel  scope link  src 192.168.0.1 ";
		FakeRoutes f = new FakeRoutes(eth, wlan);
		Routes r = new Routes(f);
		check(r.check("test") && f.main.get(0).equals(wlan) && f.main.size() == 2 && f.main.get(1).endsWith("metric 100"), "the hotspot's route comes first: " + f.main);
		check(f.rules.get(1).equals("9123:\tfrom 192.168.0.123 lookup 123 ") && f.own.size() == 1 && f.own.get(0).contains("dev eth0"),
				"answers from eth0's own address still leave by eth0");
		f.writes = 0;
		check(r.check("test") && f.writes == 0, "in order already: nothing is written");
		f.main.remove(0);
		f.main.add(0, eth);
		f.main.add(1, wlan);
		check(r.check("test") && f.main.get(0).equals(wlan) && f.main.size() == 2 && f.rules.size() == 3, "eth0 came up anew: again, with one rule: " + f.main);
		f.main.remove(1);
		check(r.mine() && r.check("test") && f.rules.size() == 2 && !r.mine(), "network ADB off: our rule goes");
		f.writes = 0;
		check(r.check("test") && f.writes == 0, "nothing more to do");
		f = new FakeRoutes(eth, wlan);
		f.stuck = true;
		check(!new Routes(f).check("test") && f.main.get(0).equals(eth), "routes that cannot be changed: said");
	}

	static void keeper() {
		final int K = Hotspot.Keeper.NOTHING;
		Hotspot.Keeper k = new Hotspot.Keeper();
		check(k.ap(13, 2, 0) == Hotspot.Keeper.UP && k.client(1, 0) == K, "boot: projection hotspot up, client off");
		check(k.ap(10, 2, 1000) == Hotspot.Keeper.LOST && k.ap(11, 2, 2000) == K, "hotspot going down: lost once");
		check(k.client(2, 3000) == Hotspot.Keeper.TAKEN, "client Wi-Fi coming on just after: it took the hotspot");
		check(k.client(3, 5000) == K && k.client(1, 60000) == Hotspot.Keeper.BRING_BACK, "client Wi-Fi off later: bring it back");
		check(k.idle(), "client off and hotspot off: room for the hotspot");
		check(k.client(1, 60500) == K, "once");
		check(k.client(2, 61000) == K && k.client(1, 62000) == Hotspot.Keeper.BRING_BACK, "a second client round before the hotspot was up: again");

		Hotspot.Keeper same = new Hotspot.Keeper();
		same.ap(13, 2, 0);
		same.client(1, 0);
		check(same.ap(11, 2, 4000) == Hotspot.Keeper.LOST && same.client(3, 4000) == Hotspot.Keeper.TAKEN,
				"both changes seen in one read: still taken");

		Hotspot.Keeper owner = new Hotspot.Keeper();
		owner.ap(13, 1, 0);
		owner.client(1, 0);
		check(owner.ap(11, 1, 1000) == Hotspot.Keeper.OWNERS_OFF && owner.client(3, 2000) == K
				&& owner.client(1, 9000) == Hotspot.Keeper.BRING_BACK, "client Wi-Fi after the owner's own hotspot: the same");
		owner = new Hotspot.Keeper();
		owner.client(3, 0);
		owner.client(1, 1000);
		check(owner.ap(12, 1, 1500) == K && !owner.idle(), "client Wi-Fi off for the owner's own hotspot: no room for ours");

		Hotspot.Keeper late = new Hotspot.Keeper();
		late.ap(13, 2, 0);
		late.client(1, 0);
		late.ap(11, 2, 1000);
		check(late.client(3, 40000) == K && late.client(1, 50000) == Hotspot.Keeper.BRING_BACK, "client Wi-Fi long after the hotspot went");

		// the car starts with client Wi-Fi on: the factory starts no hotspot, and none when it is turned off
		Hotspot.Keeper on = new Hotspot.Keeper();
		check(on.ap(11, -1, 0) == K && on.client(3, 0) == K && !on.idle(), "started with client Wi-Fi on: no hotspot");
		check(on.client(0, 90000) == K && on.client(1, 91000) == Hotspot.Keeper.BRING_BACK && on.idle(), "turned off later: the hotspot comes");
		Hotspot.Keeper off = new Hotspot.Keeper();
		check(off.client(1, 0) == K, "off at the start: nothing to bring back");

		// the same, and the head unit has just started: Wi-Fi goes off once, for the hotspot
		final int LEFT_ON = Hotspot.Keeper.LEFT_ON;
		Hotspot.Keeper left = new Hotspot.Keeper();
		check(left.ap(11, -1, 0) == K && left.client(1, 0) == K && !left.leftOn(), "a restart with Wi-Fi left on: the factory is not there yet");
		check(left.client(2, 15000) == LEFT_ON && left.client(3, 16000) == K, "it brings Wi-Fi up: off with it, once");
		check(left.client(0, 17000) == K && left.client(1, 18000) == Hotspot.Keeper.BRING_BACK && left.idle(), "off: room for the hotspot");
		check(left.ap(13, 2, 21000) == Hotspot.Keeper.UP && left.ap(11, 2, 90000) == Hotspot.Keeper.LOST && left.client(2, 90100) == Hotspot.Keeper.TAKEN
				&& left.client(3, 91000) == K, "Wi-Fi the owner turns on later stays");
		left = new Hotspot.Keeper();
		check(left.ap(11, -1, 0) == K && left.client(3, 0) == K && left.leftOn(), "up before the first look: the same");
		check(left.client(1, 2000) == Hotspot.Keeper.BRING_BACK && left.client(2, 60000) == K, "and once");
		left = new Hotspot.Keeper();
		check(left.ap(13, 2, 0) == Hotspot.Keeper.UP && left.client(1, 0) == K && !left.leftOn() && left.ap(11, 2, 50000) == Hotspot.Keeper.LOST
				&& left.client(2, 50100) == Hotspot.Keeper.TAKEN, "an image that starts the hotspot all the same: nothing to do, and Wi-Fi turned on later stays");
		left = new Hotspot.Keeper();
		check(left.ap(11, -1, 0) == K && left.client(1, 0) == K && !left.leftOn() && left.ap(13, 2, 3000) == Hotspot.Keeper.UP
				&& left.ap(11, 2, 50000) == Hotspot.Keeper.LOST && left.client(2, 50100) == Hotspot.Keeper.TAKEN, "the same, with the hotspot a moment later");
		check(!new Hotspot.Keeper().idle(), "nothing read yet: no start");

		String rows = "Row: 0 name=wifi_on, value=0\r\nRow: 1 name=wifi_ap_on, value=1\n";
		check(Hotspot.setting(rows, "wifi_on").equals("0") && Hotspot.setting(rows, "wifi_ap_on").equals("1")
				&& Hotspot.setting("No result found.\n", "wifi_on").equals("") && Hotspot.setting("", "wifi_on").equals(""), "the factory's two settings, as Android prints them");

		// the Wi-Fi settings in front, by the screens on top
		String home = "com.hkmc.launcher/com.hkmc.launcher.Home", wifi = "com.hkmc.wifisettings/com.hkmc.wifisettings.WifiClientSettings",
				popup = "com.daudio.app.phoneprojection/com.daudio.app.phoneprojection.popup.PopupWiFi",
				list = "com.daudio.app.phoneprojection/com.daudio.app.phoneprojection.wireless.WPPSettingsSubActivity";
		check(Hotspot.settings(Arrays.asList(wifi, home)) && Hotspot.settings(Arrays.asList(popup, wifi, home)), "in front, also under a popup");
		check(!Hotspot.settings(Arrays.asList(home, wifi)) && !Hotspot.settings(Arrays.asList(popup, home, wifi))
				&& !Hotspot.settings(Arrays.asList(list, wifi)) && !Hotspot.settings(new ArrayList<String>()), "closed, or behind another screen");
	}

	/** Records the commands Link sends, as "pkg-short what k=v ...". */
	static final class Sent implements Link.Out {
		final List<String> cmds = new ArrayList<String>();
		int changes;

		@Override
		public void cmd(String pkg, String what, String... kv) {
			StringBuilder sb = new StringBuilder(pkg.equals(Link.IAP2) ? "iap2 " : pkg.equals(Link.PROJ) ? "proj " : pkg.equals(Link.DIPO) ? "dipo " : pkg.equals(Link.GPM) ? "gpm " : pkg.equals(Link.BT) ? "bt " : pkg + " ");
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

		@Override
		public void cableOnly(boolean on) {
			cmds.add("cable only " + (on ? "on" : "off"));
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
		check(o.take().equals("[iap2 spp addr=" + A + ", bt aa-phone addr= failed=]"), "Android up: a CarPlay phone already on hands-free gets its channel");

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
		check(o.take().equals("[]"), "and waits without a word");
		ev(l, "bt.hf " + A + " 2 prev=1 cp=1");
		check(o.take().equals("[proj hf-off addr=" + A + ", proj hf addr=" + B + "]"), "it took hands-free before the AA phone had it: that goes to the AA phone"); // B21
		ev(l, "bt.hf " + A + " 0 prev=2 cp=1");
		ev(l, "proj.spp addr=" + A + " type=cp");
		check(o.take().equals("[]"), "no channel, no question");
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

		// B26: Bluetooth hears which phone Android Auto starts on, so that its music goes before the next phone is called
		o = new Sent();
		l = new Link(o);
		String startsOn = "[bt aa-phone addr=" + B + " failed=]", isOver = "[bt aa-phone addr= failed=]", cameToNothing = "[bt aa-phone addr= failed=" + B + "]";
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		check(o.take().equals("[]"), "the end the car says ahead of each start is none");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		check(o.take().equals(startsOn), "Android Auto starts: Bluetooth hears it");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		ev(l, "bt.media " + B + " 0 prev=3 cp=0");
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=0");
		check(o.take().equals("[]"), "once, and nothing else while its music goes");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		check(o.take().equals("[]"), "it is up, and its music is off already: nothing left to do");
		ev(l, "proj.up");
		check(o.take().equals(isOver), "the projection app starts again during the session: no start, and no music back");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		check(o.take().equals("[]"), "its end: the car itself brings the music back");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		check(o.take().equals(startsOn.replace("]", ", ") + isOver.substring(1)), "the next session: the start and the end, nobody failed");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		check(o.take().equals(startsOn.replace("]", ", ") + cameToNothing.substring(1)), "it did not come up: that phone gets its music back");
		ev(l, "bt.media " + B + " 2 prev=1 cp=0");
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=1");
		check(o.take().equals("[]"), "and that starts nothing: no loop of starts that fail");
		ev(l, "bt.hf " + B + " 0 prev=3 cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=0");
		check(o.take().equals("[proj connect addr=" + B + " serial=]"), "hands-free anew: a new try, as ever");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		o.take();
		ev(l, "proj.up");
		check(o.take().equals(cameToNothing), "the projection app starts again during a start: that one is over");
		ev(l, "proj.request addr=" + B + " type=aa");
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=0");
		check(o.take().equals("[proj connect addr=" + B + " serial=]"), "the user asked: free again");
		ev(l, "proj.status addr=" + B + " type=aa via=usb status=2");
		ev(l, "proj.status addr=" + A + " type=cp via=wifi status=2");
		check(o.take().equals("[]"), "on the cable, or CarPlay: the car's own way");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=2");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=4");
		check(o.take().equals("[bt aa-phone addr=" + B + " failed=, bt aa-phone addr= failed=" + B + ", bt aa-phone addr=" + A + " failed=, bt aa-phone addr= failed=" + A + "]"),
				"another phone's start takes over: the first gets its music back");
		// a start from before Android was up, when commands go nowhere
		o = new Sent();
		l = new Link(o);
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		o.take();
		l.booted();
		check(o.take().equals(startsOn), "Android is up: said again");

		// B28: the hotspot goes while wireless Android Auto runs or starts: it starts once the hotspot is back
		String goes = "[gpm start addr=" + B + "]";
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		o.take();
		l.hotspot(false);
		l.hotspot(true);
		check(o.take().equals("[]"), "the hotspot was away for a moment and the session is not over: the car's own retry will do");
		l.hotspot(false);
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		o.take();
		l.hotspot(true);
		check(o.take().equals(goes), "the link broke, then the hotspot is back: Android Auto starts");
		l.hotspot(true);
		check(o.take().equals("[]"), "once");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		ev(l, "gpm.start addr=" + B + " ok=1");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		o.take();
		// away for longer: the car's own retry finds no hotspot, and gives up without a word
		l.hotspot(false);
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		o.take();
		l.hotspot(true);
		check(o.take().equals(goes), "minutes later, after the car's own retry came to nothing");
		ev(l, "gpm.start addr=" + B + " ok=0");
		check(o.take().equals("[proj connect addr=" + B + " serial=]"), "no data link to the phone: the way that opens it");
		// a first start with the hotspot not there yet
		l.hotspot(false);
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=2");
		o.take();
		l.hotspot(true);
		check(o.take().equals(goes), "it was to start with no hotspot yet: starts with it");
		String[] instead = {"proj.status addr=" + B + " type=aa via=usb status=3", "bt.acl-down " + B + " cp=0", "bt.power delay",
				"proj.request addr=" + A + " type=cp", "proj.button addr=" + A + " serial=null cp=0 aa=0", "proj.bt addr=" + B + " state=2 hf=0 media=1",
				"dipo.session-started via=wireless addr=" + A};
		for (String s : instead) {
			l = new Link(o);
			ev(l, "bt.acl-up " + B + " cp=0");
			ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
			ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
			l.hotspot(false);
			ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
			ev(l, s);
			o.take();
			l.hotspot(true);
			check(o.take().equals("[]"), "not after " + s.substring(0, s.indexOf(' ')) + s.substring(s.lastIndexOf(' ')));
		}
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		l.hotspot(false);
		ev(l, "proj.user-ended addr=" + B + " type=aa via=wifi");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		o.take();
		l.hotspot(true);
		check(o.take().equals("[]"), "the owner ended it: it stays ended");
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		o.take();
		l.hotspot(false);
		l.hotspot(true);
		check(o.take().equals("[]"), "it ended with the hotspot on: the hotspot's return starts nothing");

		iPhoneMissesHotspot();
		readyBeforeHotspot();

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
		check(o.take().equals("[remember " + A + ", dipo picked addr=" + A + ", proj bt-pick addr=" + A + " gave-way=]"), "tapped while not connected: Bluetooth calls it");
		ev(l, "bt.cmd bt-pick " + A + " ok=1");
		ev(l, tap);
		check(o.take().equals("[dipo picked addr=" + A + "]"), "tapped again while it is called: nothing more");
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
		ev(l, "dipo.guidance on");
		check(l.guidance().equals(""), "a route without a session: the car's navigation stays");
		ev(l, "dipo.guidance off");
		ev(l, "gpm.guidance on");
		check(l.guidance().equals("aa") && !l.running(), "Android Auto's route is proof of its session: the car can miss that it is connected");
		ev(l, "dipo.guidance off");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=2");
		l.station(2);
		check(l.guidance().equals("aa"), "it lasts");
		int ended = l.routesOver();
		o.changes = 0;
		ev(l, "gpm.guidance off");
		check(l.guidance().equals("") && l.routesOver() == ended + 1 && o.changes == 1, "until the route ends, which is counted");
		String[] over = {"proj.status addr=" + A + " type=aa via=wifi status=4", "proj.status addr=" + A + " type=aa via=wifi status=0",
				"bt.power delay", "dipo.session-started via=wireless addr=" + B, "station"};
		for (String s : over) {
			Sent heard = new Sent();
			Link m = new Link(heard);
			m.station(1);
			ev(m, "gpm.guidance on");
			boolean had = m.guidance().equals("aa");
			heard.changes = 0;
			if (s.equals("station")) m.station(0);
			else ev(m, s);
			check(had && m.guidance().equals("") && heard.changes > 0, "or, without a word from the app: " + s);
		}
		ev(l, "gpm.guidance on");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=3");
		check(l.guidance().equals("aa"), "Android Auto has the cluster");
		ev(l, "dipo.guidance off");
		check(l.guidance().equals("aa"), "the other app's end changes nothing");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=4");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=3");
		check(l.guidance().equals(""), "the session's end ends it, also without a word from the app");
		ended = l.routesOver();
		o.changes = 0;
		ev(l, "gpm.guidance off");
		check(l.routesOver() == ended + 1 && o.changes == 1, "its word comes late: counted and told all the same");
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
		check(l.uses("aa.density") && l.uses("ev.maps") && l.uses("ev.plugs") && l.uses("tbt") && l.uses("drive.side") && !l.uses("cp.size"),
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
			check(got.endsWith(i < 2 ? "iap2 spp addr=" + A + "]" : "proj bt-pick addr=" + A + " gave-way=]"), "and CarPlay starts anew: " + got);
		}
		l = new Link(o);
		ev(l, "dipo.session-started via=wired addr=" + A);
		check(l.uses("cp.size") && l.uses("cp.h265") && !l.uses("aa.h265") && l.wired(), "over USB: the same settings count");

		// "Reconnect now" on the cable: the car's app restarts USB and the phone comes back by itself
		o.take();
		check(l.reconnect() && o.take().equals("[dipo replug]"), "CarPlay on the cable: its app restarts USB");
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "dipo.session-ended via=wired addr=" + A + " by=phone iap2=down");
		ev(l, "proj.status addr=" + A + " type=cp via=usb serial=- status=0");
		check(o.take().equals("[remember " + A + "]") && !l.running(), "it ended: nothing else is started, over Wi-Fi neither");
		ev(l, "dipo.session-started via=wired addr=" + A);
		check(l.running() && l.wired(), "and it is back");
		o.take();
		l.reconnect();
		ev(l, "dipo.session-started via=wired addr=" + A);
		ev(l, "dipo.session-ended via=wired addr=" + A + " by=phone iap2=down");
		o.take();
		check(!l.reconnect() && o.take().equals("[]"), "nobody connected: nothing to restart");

		// a phone the car knows by its cable only: a session like any other, whichever name either app has for it
		o = new Sent();
		l = new Link(o);
		ev(l, "proj.status addr=- type=aa via=usb serial=Ab12 status=3");
		check(o.take().equals("[]") && l.running() && l.wired(), "Android Auto on the cable, no address: nothing is asked of Bluetooth");
		check(l.reconnect() && o.take().equals("[gpm replug]"), "its app restarts USB");
		ev(l, "proj.status addr=" + B + " type=aa via=usb serial=Ab12 status=4");
		check(!l.running() && o.take().equals("[]"), "it ended under its address: over");
		ev(l, "proj.status addr=- type=aa via=usb serial=Ab12 status=3");
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals("[remember " + A + "]"), "an iPhone on Bluetooth meanwhile: left alone");
		ev(l, "proj.button addr=" + A + " serial=null cp=0 aa=1");
		check(o.take().contains("proj end type=2 addr= serial=Ab12 via=0]"), "another phone picked: this one is ended by its serial number");
		o = new Sent();
		l = new Link(o);
		ev(l, "dipo.session-started via=wired addr=00008020-000A11112222002E");
		check(l.running() && l.wired() && o.take().equals("[]"), "CarPlay on the cable under the iPhone's own number");
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals("[remember " + A + "]"), "its Bluetooth comes: no second CarPlay over Wi-Fi");
		ev(l, "proj.status addr=" + A + " type=cp via=usb serial=x status=3");
		ev(l, "dipo.session-started via=wired addr=00008020-000A11112222002E");
		ev(l, "proj.button addr=" + A + " serial=null cp=1 aa=0");
		check(l.running() && o.take().equals("[]"), "the other app knows its address: that one counts, and picking it changes nothing");
		ev(l, "dipo.session-ended via=wired addr=00008020-000A11112222002E by=phone iap2=down");
		check(!l.running(), "it ended under the number: over");

		// B24: a phone took H.265 and shows nothing: its session starts again, in H.264
		o = new Sent();
		l = new Link(o);
		ev(l, "gpm.no-picture");
		check(o.take().equals("[]"), "no picture, and no session either: nothing");
		ev(l, "bt.acl-up " + A + " cp=0");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=3");
		o.take();
		ev(l, "dipo.no-picture");
		check(o.take().equals("[]"), "a late word from the other app: nothing");
		ev(l, "gpm.no-picture");
		check(o.take().equals("[proj end type=2 addr=" + A + " serial= via=1]"), "no picture: Android Auto is ended");
		ev(l, "proj.user-ended addr=" + A + " type=aa via=wifi");
		o.take();
		ev(l, "proj.status addr=" + A + " type=aa via=wifi status=4");
		check(o.take().equals("[proj hold addr=" + A + " on=0, proj connect addr=" + A + " serial=]"), "and connected again");
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + A + " cp=1");
		ev(l, "bt.spp-up " + A);
		ev(l, "dipo.session-started via=wireless addr=" + A);
		o.take();
		ev(l, "dipo.no-picture");
		check(o.take().equals("[dipo end addr=" + A + "]"), "the same for CarPlay");
		o = new Sent();
		l = new Link(o);
		ev(l, "proj.status addr=" + A + " type=aa via=usb status=3");
		o.take();
		Lg.clearTimeline();
		ev(l, "gpm.no-picture");
		check(o.take().equals("[gpm replug]") && Lg.tail(1, "link").get(0).endsWith("unplug it and plug it in again)"), "on the cable: USB restarts, and what to do if that is not enough");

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

	/** A phone that projects over Wi-Fi is plugged in: nothing changes, and it comes over the cable when the app says so (B29). */
	static void cable() {
		int was = Lg.level;
		Lg.level = Lg.ERROR;
		String A = "AA:BB:CC:00:00:01", B = "AA:BB:CC:00:00:02";
		String ON = "cable only on", OFF = "cable only off", AGAIN = "iap2 hold-off addr=" + A + ", iap2 spp addr=" + A;

		// the iPhone: plugged in during wireless CarPlay, and out again
		Sent o = new Sent();
		Link l = wireless(o, A);
		check(!l.cableToo() && !l.toCable() && o.take().equals("[]"), "not plugged in: nothing to switch to");
		plug(l, A, true);
		check(o.take().equals("[]") && l.running() && !l.wired() && l.cableToo(), "an iPhone plugged in during wireless CarPlay: it goes on, and could go over to the cable");
		ev(l, "bt.cp-iap2-down " + A);
		ev(l, "dipo.cp-iap2 addr=" + A);
		check(o.take().equals("[]"), "its iAP2 is on the cable: none is asked for inside CarPlay");
		ev(l, "iap2.end comp=1");
		check(o.take().equals("[iap2 cp-link addr=" + A + "]") && l.running() && !l.cableToo(), "the cable is out: CarPlay goes on, its iAP2 inside it again");
		for (int i = 0; i < 5; i++) {
			plug(l, A, true);
			ev(l, "iap2.end comp=1");
			check(o.take().equals("[iap2 cp-link addr=" + A + "]"), "in and out once more: the same each time");
		}
		plug(l, B, true);
		check(l.running() && !l.cableToo() && !l.toCable() && o.take().equals("[]"), "another iPhone that only charges: no switch for it");
		ev(l, "iap2.end comp=1");
		o.take();

		// it goes over to the cable
		plug(l, A, true);
		check(l.toCable() && o.take().equals("[iap2 hold addr=" + A + ", dipo end addr=" + A + "]"), "Switch to cable: held off Wi-Fi, and its CarPlay ends");
		over(l, A, "hu");
		String got = o.take();
		check(got.contains("dipo replug addr=" + A) && !got.contains("spp") && !got.contains("remember"), "over: the USB port's power goes off and on, and no channel is opened: " + got);
		ev(l, "dipo.replug result=asked");
		ev(l, "iap2.end comp=1");
		check(o.take().equals("[]"), "the port goes off: that is ours");
		ev(l, "dipo.iap2-up wired comp=1");
		ev(l, "iap2.start comp=1 ok=1");
		check(o.take().equals("[" + ON + "]"), "back on the cable: the hotspot is closed to CarPlay before it looks for it");
		ev(l, "dipo.transport-id bt=" + A + " usb=S1");
		ev(l, "bt.acl-down " + A + " cp=1");
		ev(l, "dipo.session-started via=wired addr=" + A);
		check(o.take().equals("[" + OFF + ", iap2 hold-off addr=" + A + "]") && l.running() && l.wired() && !l.cableToo(), "CarPlay runs over the cable: all is let go");
		ev(l, "dipo.session-ended via=wired addr=" + A + " by=phone iap2=down");
		ev(l, "iap2.end comp=1");
		o.take();
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals("[iap2 spp addr=" + A + "]"), "unplugged then: over Wi-Fi again, as ever");

		// what can go wrong on the way
		String[][] ways = {
				{"dipo.no-session wired", "it does not start over the cable"},
				{"dipo.session-failed via=wired", "its session fails"},
				{"iap2.end comp=1", "the cable is pulled"},
				{"gpm.iphone no-carplay", "it is there, but offers no CarPlay"},
				{"dipo.session-started via=wireless addr=" + A, "it takes Wi-Fi all the same"}};
		for (String[] way : ways) {
			o = new Sent();
			l = wireless(o, A);
			plug(l, A, true);
			l.toCable();
			over(l, A, "hu");
			ev(l, "iap2.end comp=1");
			ev(l, "iap2.start comp=1 ok=1");
			o.take();
			ev(l, way[0]);
			got = o.take();
			check(l.running() ? !l.wired() && got.equals("[" + OFF + ", iap2 hold-off addr=" + A + "]") : got.startsWith("[" + OFF + ", " + AGAIN), way[1] + ": Wi-Fi may have it again: " + got);
		}
		o = new Sent();
		l = wireless(o, A);
		plug(l, A, true);
		l.toCable();
		o.take();
		ev(l, "iap2.end comp=1");
		check(o.take().startsWith("[" + OFF + ", iap2 hold-off addr=" + A), "pulled before its CarPlay has ended: called off");
		over(l, A, "hu");
		got = o.take();
		check(!got.contains("replug") && got.contains("iap2 spp addr=" + A), "and it starts over Wi-Fi again: " + got);
		o = new Sent();
		l = wireless(o, A);
		plug(l, A, true);
		l.toCable();
		over(l, A, "hu");
		o.take();
		ev(l, "dipo.replug result=skipped link=0");
		check(o.take().startsWith("[" + OFF + ", " + AGAIN), "the port's power could not go off: Wi-Fi again");
		o = new Sent();
		l = wireless(o, A);
		plug(l, A, true);
		l.toCable();
		over(l, A, "hu");
		o.take();
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		check(o.take().startsWith("[" + OFF + ", iap2 hold-off addr=" + A) && l.running(), "another phone's Android Auto came first: called off");

		// wireless CarPlay ends by itself while the iPhone is plugged in: the car has not started it for the cable yet
		o = new Sent();
		l = wireless(o, A);
		plug(l, A, true);
		over(l, A, "phone");
		check(o.take().contains("dipo replug addr=" + A), "over with the cable in: the port's power off and on, and the car starts it over the cable");
		o = new Sent();
		l = wireless(o, A);
		plug(l, A, false);
		over(l, A, "phone");
		check(!o.take().contains("replug"), "plugged in with a start of its own: left to the car");
		o = new Sent();
		l = wireless(o, A);
		plug(l, A, true);
		ev(l, "bt.power delay");
		over(l, A, "hu");
		check(!o.take().contains("replug"), "the car goes off: nothing starts");

		// Android Auto: the same button, the car's own request
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1");
		ev(l, "gpm.cable on=1 serial=S2");
		check(!l.cableToo(), "a phone on the cable with nothing running: no switch");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		o.take();
		ev(l, "gpm.cable on=1 serial=");
		check(!l.cableToo(), "a phone without a serial number cannot be asked for");
		ev(l, "gpm.cable on=1 serial=S2");
		check(o.take().equals("[]") && l.cableToo() && !l.wired(), "the phone with wireless Android Auto is plugged in: it goes on");
		ev(l, "gpm.cable on=0");
		check(!l.cableToo() && o.take().equals("[]") && l.running(), "out again: it goes on");
		ev(l, "gpm.cable on=1 serial=S2");
		check(l.toCable() && o.take().equals("[proj hold addr=" + B + " on=1, proj end type=2 addr=" + B + " serial= via=1]"), "Switch to cable: held off Wi-Fi, and Android Auto ends");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		check(o.take().contains("proj cable addr=" + B + " serial=S2"), "over: asked for over the cable");
		ev(l, "gpm.cable on=0");
		ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=1");
		check(o.take().equals("[]"), "its USB starts anew, its hands-free is back: no start over Wi-Fi");
		ev(l, "proj.status addr=" + B + " type=aa via=usb serial=S2 status=2");
		ev(l, "proj.status addr=" + B + " type=aa via=usb serial=S2 status=3");
		check(o.take().contains("proj hold addr=" + B + " on=0") && l.wired() && !l.cableToo(), "it runs over the cable: let go");
		for (int i = 0; i < 2; i++) {
			o = new Sent();
			l = new Link(o);
			ev(l, "bt.acl-up " + B + " cp=0");
			ev(l, "bt.hf " + B + " 2 prev=1");
			ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
			ev(l, "gpm.cable on=1 serial=S2");
			l.toCable();
			o.take();
			if (i == 0) {
				ev(l, "gpm.cable on=0");
				check(o.take().contains("proj hold addr=" + B + " on=0"), "the cable is pulled first: called off");
				continue;
			}
			ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
			ev(l, "proj.status addr=" + B + " type=aa via=usb serial=S2 status=2");
			o.take();
			ev(l, "proj.status addr=" + B + " type=aa via=usb serial=S2 status=4");
			got = o.take();
			check(got.contains("proj hold addr=" + B + " on=0") && got.endsWith("proj connect addr=" + B + " serial=]"), "it does not start over the cable: over Wi-Fi again: " + got);
		}
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		ev(l, "gpm.cable on=1 serial=S2");
		l.toCable();
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=4");
		o.take();
		ev(l, "bt.acl-down " + B);
		check(o.take().contains("proj hold addr=" + B + " on=0"), "it left before it began: let go");

		// B21: the iPhone's cable comes out while Android Auto runs, and the car gives the iPhone the only hands-free
		o = new Sent();
		l = new Link(o);
		ev(l, "bt.acl-up " + B + " cp=0");
		ev(l, "bt.hf " + B + " 2 prev=1");
		ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
		ev(l, "bt.hf " + B + " 0 prev=2");
		ev(l, "bt.acl-up " + A + " cp=1");
		o.take();
		ev(l, "bt.hf " + A + " 2 prev=1");
		check(o.take().equals("[proj hf-off addr=" + A + ", proj hf addr=" + B + "]"), "the iPhone took hands-free from the phone with Android Auto: it goes back there");
		for (int i = 0; i < 6; i++) ev(l, "bt.hf " + A + " 2 prev=1");
		got = o.take();
		check(got.split("proj hf addr").length - 1 <= 3, "a few times at most, no tug of war: " + got);
		ev(l, "bt.hf " + B + " 2 prev=1");
		o.take();
		ev(l, "bt.hf " + A + " 2 prev=1");
		check(o.take().equals("[]"), "the phone with Android Auto has its own: the other one is left alone");
		Lg.level = was;
	}

	/** Wireless CarPlay runs, its iAP2 inside it. */
	private static Link wireless(Sent o, String phone) {
		Link l = new Link(o);
		ev(l, "bt.acl-up " + phone + " cp=1");
		ev(l, "bt.spp-up " + phone);
		ev(l, "bt.iap2-up " + phone);
		ev(l, "dipo.iap2-up wireless comp=4 id=" + phone);
		ev(l, "dipo.session-started via=wireless addr=" + phone);
		ev(l, "bt.spp-down " + phone);
		ev(l, "bt.cp-iap2-up " + phone);
		o.take();
		return l;
	}

	/** B31: a phone ready for Android Auto before the hotspot, whatever comes first at a start. */
	private static void readyBeforeHotspot() {
		String A = "AA:BB:CC:00:00:01", B = "AA:BB:CC:00:00:02", goes = "[gpm start addr=" + B + "]", early = "proj.early addr=" + B;
		Sent o = new Sent();
		Link l = android(o, B);
		ev(l, early);
		l.hotspot(false);
		check(o.take().equals("[]"), "a phone is ready, and nothing was heard of a hotspot yet: it waits");
		l.hotspot(true);
		check(o.take().equals(goes), "the hotspot is up: Android Auto starts");
		l.hotspot(true);
		check(o.take().equals("[]"), "once, early");
		ev(l, "gpm.start addr=" + B + " ok=0");
		check(o.take().equals("[proj connect addr=" + B + " serial=]"), "its data link went in the meantime: the way that opens it");

		l = android(o, B);
		l.hotspot(false);
		l.hotspot(true);
		ev(l, early);
		check(o.take().equals(goes), "the phone's word comes after the hotspot's: Android Auto starts at once");

		// an iPhone whose CarPlay waits for the hotspot goes first; one that left does not keep the other waiting
		for (boolean left : new boolean[] {false, true}) {
			l = android(o, B);
			l.hotspot(false);
			ev(l, "bt.acl-up " + A + " cp=1");
			ev(l, "bt.spp-up " + A);
			ev(l, "dipo.transport-id bt=" + A);
			if (left) ev(l, "bt.acl-down " + A + " cp=1");
			ev(l, early);
			o.take();
			l.hotspot(true);
			check(o.take().equals(left ? goes : "[iap2 link-end addr=" + A + "]"), left ? "the iPhone that waited left: Android Auto" : "an iPhone waits already: its turn");
		}
		String[] instead = {"bt.acl-down " + B + " cp=0", "bt.power delay", "proj.status addr=" + B + " type=aa via=usb status=3",
				"dipo.session-started via=wireless addr=" + A, "proj.request addr=" + A + " type=cp"};
		for (String s : instead) {
			l = android(o, B);
			ev(l, early);
			ev(l, s);
			o.take();
			l.hotspot(true);
			check(o.take().equals("[]"), "ready early, not after " + s.substring(0, s.indexOf(' ')));
		}
		l = android(o, B);
		ev(l, "bt.power delay");
		o.take();
		ev(l, early);
		l.hotspot(true);
		check(o.take().equals("[]"), "the car is going off: no start");
	}

	/** Android is up, and a phone without CarPlay is on Bluetooth. */
	private static Link android(Sent o, String phone) {
		Link l = new Link(o);
		ev(l, "bt.acl-up " + phone + " cp=0");
		ev(l, "bt.hf " + phone + " 2 prev=1 cp=0");
		l.booted();
		o.take();
		return l;
	}

	/** B28 for CarPlay: with the hotspot away nothing comes of an iPhone's start; it gets a new channel once that is back. */
	private static void iPhoneMissesHotspot() {
		String A = "AA:BB:CC:00:00:01", B = "AA:BB:CC:00:00:02", anew = "[iap2 link-end addr=" + A + "]", opens = "[iap2 spp addr=" + A + "]";
		String[] channel = {"bt.spp-up " + A, "bt.iap2-up " + A, "dipo.iap2-up wireless comp=4 id=" + A};
		Sent o = new Sent();
		Link l = wireless(o, A);
		l.hotspot(false);
		l.hotspot(true);
		check(o.take().equals("[]"), "CarPlay, the hotspot was away for a moment and the session is not over: nothing");
		l.hotspot(false);
		over(l, A, "phone");
		check(o.take().startsWith("[iap2 cp-link-end addr=" + A + ", iap2 spp addr=" + A), "CarPlay is over: the channel opens as ever");
		for (String s : channel) ev(l, s);
		ev(l, "dipo.no-session via=wireless addr=" + A);
		ev(l, "dipo.no-session via=wireless addr=" + A);
		check(o.take().equals("[]"), "no session while the hotspot is away: no new channels, there is nothing to join");
		l.hotspot(true);
		check(o.take().equals(anew), "the hotspot is back: CarPlay starts afresh");
		ev(l, "bt.spp-down " + A);
		check(o.take().equals(opens), "with a new channel");
		l.hotspot(true);
		check(o.take().equals("[]"), "once");
		for (String s : channel) ev(l, s);
		ev(l, "dipo.no-session via=wireless addr=" + A);
		check(o.take().equals(anew), "no session with the hotspot there: the tries it always had");

		// the phone left Bluetooth for CarPlay, and comes back to it before or after the hotspot
		l = wireless(o, A);
		ev(l, "bt.acl-down " + A + " cp=1");
		l.hotspot(false);
		over(l, A, "phone");
		o.take();
		l.hotspot(true);
		check(o.take().equals("[]"), "the hotspot is back and the phone is not on Bluetooth: nobody to ask");
		ev(l, "bt.acl-up " + A + " cp=1");
		check(o.take().equals(opens), "it comes: its channel opens as ever");

		// a start with the hotspot not there yet, as after a restart with Wi-Fi left on
		l = new Link(o);
		l.hotspot(false);
		ev(l, "bt.acl-up " + A + " cp=1");
		for (String s : channel) ev(l, s);
		o.take();
		l.hotspot(true);
		check(o.take().equals("[]"), "the hotspot comes before the phone goes for it: nothing to do");
		l.hotspot(false);
		ev(l, "dipo.transport-id bt=" + A);
		l.hotspot(true);
		check(o.take().equals(anew), "the phone went for a hotspot that was not there: afresh");
		ev(l, "bt.spp-down " + A);
		for (String s : channel) ev(l, s);
		ev(l, "dipo.transport-id bt=" + A);
		l.hotspot(false);
		o.take();
		l.hotspot(true);
		check(o.take().equals(anew), "the hotspot went while the phone was on its way: the same");

		String[] instead = {"proj.status addr=" + B + " type=aa via=wifi status=3", "bt.acl-down " + A + " cp=1", "bt.power delay",
				"proj.request addr=" + B + " type=aa", "dipo.session-started via=wireless addr=" + A};
		for (String s : instead) {
			l = new Link(o);
			l.hotspot(false);
			ev(l, "bt.acl-up " + A + " cp=1");
			for (String c : channel) ev(l, c);
			ev(l, "dipo.no-session via=wireless addr=" + A);
			ev(l, s);
			o.take();
			l.hotspot(true);
			check(o.take().equals("[]"), "an iPhone, not after " + s.substring(0, s.indexOf(' ')));
		}
		l = wireless(o, A);
		l.hotspot(false);
		ev(l, "proj.user-ended addr=" + A + " type=cp via=wifi");
		over(l, A, "hu");
		o.take();
		l.hotspot(true);
		check(o.take().equals("[]"), "the owner ended CarPlay: it stays ended");
	}

	/** An iPhone goes on the cable, in the order of the car's log of 2026-12-30; joins: the hook lets the running session be. */
	private static void plug(Link l, String phone, boolean joins) {
		ev(l, "dipo.iap2-up wired comp=1" + (joins ? " id=- rejoin=1" : ""));
		ev(l, "iap2.start comp=1 ok=1");
		ev(l, "dipo.iap2-accepted wired" + (joins ? " rejoin=1" : ""));
		ev(l, "dipo.transport-id bt=" + phone + " usb=S1");
	}

	private static void over(Link l, String phone, String by) {
		ev(l, "dipo.session-ended via=wireless addr=" + phone + " by=" + by + " iap2=up");
		ev(l, "proj.status addr=" + phone + " type=cp via=wifi status=0");
	}

	/** Clear Log: a service log is cut to nothing in place, a missing one is fine, the app's timeline lines go. */
	/** B27: the iPhone is picked and is not on Bluetooth, where the car keeps two phones: how its call can end. */
	static void thirdPhone() {
		int was = Lg.level;
		Lg.level = Lg.ERROR;
		String A = "AA:BB:CC:00:00:01", B = "AA:BB:CC:00:00:02", C = "AA:BB:CC:00:00:03";
		String BACK = ", proj hold addr=" + B + " on=0, proj connect addr=" + B + " serial=";
		for (int i = 0; i < 6; i++) { // it comes; Bluetooth is busy; it does not answer; the call is broken off; another pick meanwhile; Android Auto on the cable
			boolean cable = i == 5;
			Sent o = new Sent();
			Link l = new Link(o);
			for (String p : new String[] {B, C}) ev(l, "bt.acl-up " + p + " cp=0");
			ev(l, "bt.hf " + B + " 2 prev=1 cp=0");
			ev(l, "bt.media " + C + " 2 prev=1 cp=0");
			ev(l, "proj.status addr=" + B + " type=aa via=" + (cable ? "usb serial=S1" : "wifi") + " status=3");
			ev(l, "proj.button addr=" + A + " serial=- cp=0 aa=1 type=cp");
			o.take();
			ev(l, "proj.status addr=" + B + " type=aa via=" + (cable ? "usb serial=S1" : "wifi") + " status=4");
			check(o.take().equals("[proj bt-pick addr=" + A + " gave-way=" + B + "]"), "Android Auto has ended: the car is to make room, and hears who gave way");
			if (i == 1 || cable) {
				ev(l, "bt.cmd bt-pick " + A + " ok=0");
				check(o.take().equals("[proj not-reached addr=" + A + " why=busy" + BACK + (cable ? "S1" : "") + "]"), "Bluetooth is busy: the screen says so, Android Auto comes back");
				ev(l, "proj.bt addr=" + A + " state=6 hf=0 media=0");
				check(o.take().equals("[]"), "said once");
				continue;
			}
			ev(l, "bt.cmd bt-pick " + A + " ok=1");
			ev(l, "bt.acl-down " + C + " cp=0");
			ev(l, "proj.bt addr=" + C + " state=0 hf=0 media=0");
			ev(l, "proj.bt addr=" + B + " state=2 hf=1 media=0");
			ev(l, "proj.bt addr=" + A + " state=1 hf=0 media=0");
			check(o.take().equals("[]"), "the other phone goes, the iPhone is called: Android Auto waits");
			if (i == 0) {
				ev(l, "bt.acl-up " + A + " cp=1");
				check(o.take().equals("[iap2 spp addr=" + A + "]"), "it is there: its CarPlay channel");
				ev(l, "proj.bt addr=" + A + " state=6 hf=0 media=0");
				check(o.take().equals("[]"), "a profile that failed is no phone that failed");
				ev(l, "dipo.session-started via=wireless addr=" + A);
				check(o.take().contains("proj hold addr=" + B + " on=0"), "CarPlay runs");
			} else if (i == 2) {
				ev(l, "proj.bt addr=" + A + " state=6 hf=0 media=0");
				check(o.take().equals("[proj not-reached addr=" + A + " why=away" + BACK + "]"), "it does not answer: the screen says so, Android Auto comes back");
				ev(l, "proj.bt addr=" + A + " state=6 hf=0 media=0");
				check(o.take().equals("[]"), "a later call of the car's own is not ours");
			} else if (i == 3) {
				ev(l, "proj.bt addr=" + A + " state=5 hf=0 media=0");
				check(o.take().equals("[]"), "broken off: the car goes on calling, or its owner did it");
				ev(l, "proj.button addr=" + A + " serial=- cp=0 aa=0 type=cp");
				check(o.take().equals("[dipo picked addr=" + A + ", proj bt-pick addr=" + A + " gave-way=" + B + "]"), "tapped again: called again");
			} else {
				ev(l, "proj.request addr=" + B + " type=aa");
				ev(l, "proj.status addr=" + B + " type=aa via=wifi status=3");
				o.take();
				ev(l, "proj.bt addr=" + A + " state=6 hf=0 media=0");
				check(o.take().equals("[proj not-reached addr=" + A + " why=away]"), "the Android phone was picked again meanwhile: only the word on the screen");
			}
		}
		Lg.level = was;
	}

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
		check(o.take().equals(GO.replace("]", ", bt aa-phone addr= failed=]")), "on the hotspot before Android was up: called once it is");
		l.station(0);
		l.booted();
		check(o.take().equals("[bt aa-phone addr= failed=]"), "nobody on the hotspot: no call");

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

	/** What a session runs with, for the app's Status page. */
	static void runs() {
		int was = Lg.level;
		Lg.level = Lg.ERROR;
		String A = "AA:BB:CC:00:00:01", B = "AA:BB:CC:00:00:02";
		Sent o = new Sent();
		Link l = new Link(o);
		check(l.runs() == null && l.phoneName().isEmpty(), "runs: nothing without a session");
		ev(l, "gpm.version phone=6.2 asked=6.0");
		check(l.runs() == null, "runs: nor before the session is up");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi serial=- status=3 name=Pixel_9_Pro");
		check(l.runs().toString().equals("6.0 6.2   ") && l.phoneName().equals("Pixel 9 Pro"), "runs: the version and the phone's name: " + l.runs() + l.phoneName());
		int n = o.changes;
		ev(l, "gpm.picture is=264 not=phone");
		check(l.runs().toString().equals("6.0 6.2  264 phone") && o.changes == n + 1, "runs: the picture, and STATE told");
		ev(l, "gpm.picture is=264 not=phone");
		check(o.changes == n + 1, "runs: the same again is no news");
		ev(l, "gpm.version phone=6.2 asked=6.2");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi serial=- status=4 name=-");
		check(l.runs() == null && l.phoneName().isEmpty(), "runs: over");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi serial=- status=3 name=-");
		check(l.runs().toString().equals("6.2 6.2   ") && l.phoneName().equals("Pixel 9 Pro"), "runs: the next one was quicker than the last one's end; no name: the one known");
		ev(l, "proj.status addr=" + A + " type=aa via=wifi serial=- status=4");
		ev(l, "dipo.session-started via=wireless addr=" + B);
		ev(l, "dipo.picture is=265");
		ev(l, "proj.status addr=" + B + " type=cp via=wifi serial=- status=3 name=Alex's_phone");
		check(l.runs().toString().equals("   265 ") && l.phoneName().equals("Alex's phone"), "runs: CarPlay, reported by both apps");
		ev(l, "dipo.session-ended via=wireless addr=" + B + " by=phone iap2=down");
		ev(l, "dipo.session-started via=wireless addr=" + B);
		check(l.runs().picture.isEmpty(), "runs: the next session has no picture yet");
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

	/** What is kept of each phone and H.265. */
	static void phones() throws Exception {
		java.io.File f = java.io.File.createTempFile("h265", "");
		f.delete();
		String A = "AA:BB:CC:00:00:01", B = "4A111FDAQ";
		Phones p = new Phones(f.getPath(), "1");
		p.load(true);
		check(!f.exists(), "phones: nothing known, nothing written");
		check(p.say("aa bad " + A) == null && Lg.read(f).equals("version 1\naa " + A + " bad\n"), "phones: one that hung up is kept");
		check(p.say("cp good " + A) == null && p.say("aa wait " + B) == null, "phones: each app has its own");
		p = new Phones(f.getPath(), "1");
		p.load(false);
		check(Lg.read(f).equals("version 1\naa " + A + " bad\ncp " + A + " good\naa " + B + " wait\n"), "phones: the service starts again: the same");
		p.load(true);
		check(Lg.read(f).endsWith("aa " + B + " once\n"), "phones: the head unit starts again: the wait is over");
		p.load(true);
		p.say("aa wait " + B);
		check(Lg.read(f).endsWith("aa " + B + " bad\n"), "phones: and the next time it is bad, also starts later");
		p.say("cp bad " + A);
		check(Lg.read(f).endsWith("cp " + A + " wait\n"), "phones: one that was good gets another try");
		p.load(true);
		p.say("cp good " + A);
		p.say("cp bad " + A);
		check(Lg.read(f).endsWith("cp " + A + " wait\n"), "phones: and if that is good, it is good again");
		p.say("aa bad ?");
		check(Lg.read(f).endsWith("aa ? wait\n"), "phones: nobody in particular is never bad");
		p.load(true);
		check(!Lg.read(f).contains("?"), "phones: and forgotten at the next start");
		check(p.say("asks 1.5 " + B) == null && p.say("asks 1.6 " + B) == null && Lg.read(f).endsWith("\nasks " + B + " 1.6\n") && !Lg.read(f).contains("1.5"),
				"phones: one that turned a version down and named its own: the last counts");
		p.turned("aa");
		check(Lg.read(f).equals("version 1\ncp " + A + " once\nasks " + B + " 1.6\n"), "phones: a switch turned forgets its phones only: " + Lg.read(f));
		p = new Phones(f.getPath(), "1");
		p.load(true);
		check(Lg.read(f).endsWith("\nasks " + B + " 1.6\n"), "phones: the version stays over a start");
		check(p.say("asks none " + B) == null && Lg.read(f).equals("version 1\ncp " + A + " once\n"), "phones: it has a newer one now");
		for (String s : new String[] {"", "aa", "aa bad", "xx bad " + A, "aa once " + A, "aa bad " + A + " more", "asks " + A, "asks bad " + A, "asks 6 " + A, "aa 1.5 " + A, "aa none " + A}) {
			check(p.say(s) != null, "phones: not a line of it: " + s);
		}
		for (int i = 0; i < 100; i++) p.say("aa bad PHONE" + i);
		check(Lg.read(f).split("\n").length == 41 && Lg.read(f).endsWith("PHONE99 bad\n"), "phones: the last 40");
		new Phones(f.getPath(), "2").load(false);
		check(Lg.read(f).equals("version 2\n"), "phones: another version of ours starts anew");
		Lg.overwrite(f, "version 2\nnonsense\naa x\naa " + A + " maybe\nasks " + A + " good\naa " + A + " 1.5\naa " + A + " good\n");
		new Phones(f.getPath(), "2").load(false);
		check(Lg.read(f).equals("version 2\naa " + A + " good\n"), "phones: what is not a line of it goes");
		f.delete();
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

	/** The car's side of the early start: what was asked of Android, in order. */
	static final class Car implements Early.Car {
		final List<String> asked = new ArrayList<String>();
		String missing = "";

		@Override
		public boolean start(String service) {
			asked.add(service);
			return !service.equals(missing);
		}

		@Override
		public void tell(String receiver) {
			asked.add(receiver);
		}

		String take() {
			String s = asked.toString();
			asked.clear();
			return s;
		}
	}

	static void early() {
		int was = Lg.level;
		Lg.level = Lg.ERROR;
		Car c = new Car();
		Early e = new Early(c);
		e.bluetoothReady();
		check(c.take().equals("[]"), "early start: Bluetooth ready before Android is up starts nothing");
		e.androidUp(false);
		check(c.take().equals("[" + Early.MANAGER + ", " + Early.BLUETOOTH + ", " + Early.PROJECTION + ", " + Early.ANDROID_AUTO + "]"),
				"early start: the connection manager, Bluetooth, then the projection app and Android Auto's service");
		e.bluetoothReady();
		e.bluetoothReady();
		check(c.take().equals("[" + Early.CARPLAY + "]"), "early start: CarPlay's service once Bluetooth is ready, once");

		e = new Early(c);
		e.androidUp(true);
		e.bluetoothReady();
		check(c.take().equals("[]"), "early start: nothing while a system update runs");

		for (String gone : new String[] {Early.MANAGER, Early.BLUETOOTH}) {
			c.missing = gone;
			e = new Early(c);
			e.androidUp(false);
			e.bluetoothReady();
			String asked = c.take();
			check(asked.endsWith(gone + "]"), "early start: stops where Android refuses, the car does the rest: " + asked);
		}
		Lg.level = was;
	}

	public static int run() throws Exception {
		early();
		link();
		thirdPhone();
		bluetoothBack();
		cable();
		runs();
		clear();
		phones();
		capture();
		keeper();
		firewall();
		routes();
		conf();
		return failed;
	}
}
