#!/system/bin/sh
# YAWL EV: before uninstall, and before an update replaces this version.
am force-stop com.yawl.ev >/dev/null 2>&1
# an update takes the app away and puts it back, and its files go with it: the Expert page's values are
# kept for post.sh. A real uninstall (nothing staged) lets them go
E=/data/data/com.yawl.ev/files/expert.conf
K=/data/nemesis/yawl/keep
if [ -d /data/nemesis/stage/yawl.ev ] && [ -s $E ]; then
	mkdir -p $K
	cat $E > $K/expert.conf
fi
exit 0
