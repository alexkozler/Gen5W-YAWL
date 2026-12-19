#!/system/bin/sh
# YAWL EV: after uninstall. An update keeps the switches; a real uninstall takes them away.
[ -d /data/nemesis/stage/yawl.ev ] && exit 0
rm -f /data/nemesis/yawl/addons/yawl.ev /data/nemesis/yawl/ev.conf
rm -f /data/nemesis/logs/yawl.ev/install.txt
exit 0
