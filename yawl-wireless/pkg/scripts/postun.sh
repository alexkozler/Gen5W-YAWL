#!/system/bin/sh
# YAWL Wireless: after uninstall. During an update the new version is staged and keeps the
# settings and the hotspot rules; only a real uninstall clears them.
[ -d /data/nemesis/stage/yawl.wireless ] && exit 0
for t in iptables ip6tables; do
	n=0
	while [ $n -lt 5 ] && $t -D INPUT -i wlan0 -j YAWL_HOTSPOT >/dev/null 2>&1; do
		n=$((n + 1))
	done
	$t -F YAWL_HOTSPOT >/dev/null 2>&1
	$t -X YAWL_HOTSPOT >/dev/null 2>&1
done
# the factory-log logcat, if the service was killed while it ran
if [ -f /data/nemesis/yawl/factory.pid ]; then
	read P < /data/nemesis/yawl/factory.pid
	[ -n "$P" ] && grep -q logcat /proc/$P/cmdline 2>/dev/null && kill $P
fi
rm -r /data/nemesis/yawl
exit 0
