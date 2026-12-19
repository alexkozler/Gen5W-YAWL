#!/system/bin/sh
# YAWL EV: after install or update. Declares the EV switches to YAWL Wireless's daemon
# (it keeps their values in /data/nemesis/yawl/ev.conf, which an update leaves alone) and notes
# what the unit has, for the log export.
H=/data/nemesis/yawl
A=$H/addons/yawl.ev
mkdir -p $H/addons
chmod 755 $H $H/addons
rm -f $A.new
{
	echo "setting=ev.carplay session 1 0"
	echo "setting=ev.aa session 1 0"
	echo "setting=ev.aa.model session 1 0"
	echo "setting=ev.plugs session auto ccs1 ccs2"
	echo "setting=ev.precondition session 0 1"
	echo "setting=ev.units live car km mi"
	echo "setting=ev.record live 1 0"
} > $A.new || { echo "cannot write $A"; exit 1; }
chmod 644 $A.new
mv $A.new $A || { echo "cannot write $A"; exit 1; }
L=/data/nemesis/logs/yawl.ev
mkdir -p $L
chmod 755 $L
# the drive record and the battery's usable energy: the Android Auto receiver (system) fills them, the
# app reads them. An update leaves them; NEMESIS removes the folder with the package.
for f in drives.txt drives.1.txt usable.txt; do
	[ -f $L/$f ] || touch $L/$f
	chown 1000.1000 $L/$f
	chmod 644 $L/$f
done
# what was kept: the Expert page's values over an update (preun.sh), or everything the old EV Features had
# (YAWL Wireless's pre.sh, once)
K=$H/keep
if [ -d $K ]; then
	for f in drives.txt drives.1.txt usable.txt; do
		[ -s $K/$f ] && [ ! -s $L/$f ] && cat $K/$f > $L/$f
	done
	D=/data/data/com.yawl.ev/files
	if [ -s $K/expert.conf ] && [ ! -f $D/expert.conf ]; then
		while read -r app uid rest; do
			[ "$app" = com.yawl.ev ] || continue
			mkdir -p $D
			cat $K/expert.conf > $D/expert.conf
			chown $uid.$uid $D $D/expert.conf
			chmod 771 $D
			chmod 644 $D/expert.conf
		done < /data/system/packages.list
	fi
	rm -r $K
fi
{
	echo "build=$(getprop ro.build.product)"
	for f in libiap2session.so libautoreceiver_infobank.so; do
		set -- $(md5 /system/lib/$f 2>/dev/null)
		echo "$f=${1:-missing}"
	done
} > $L/install.txt 2>/dev/null
echo "YAWL EV ready; restart the head unit to use it"
exit 0
