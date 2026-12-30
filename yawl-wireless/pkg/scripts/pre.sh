#!/system/bin/sh
# YAWL Wireless: before install or update.
if [ -d /data/nemesis/backup/wireless.projection ]; then
	nemesis ui error "An old Enable Wireless Features (1.x) changed /system on this unit. Uninstall it first."
	echo "old wireless.projection 1.x backup found: uninstall it first"
	exit 1
fi
# YAWL's own old names, Phone Projection and EV Features, change the same factory apps, so they must go
# first; but their uninstall deletes their settings. Saved here while they are still installed: the
# settings where YAWL reads them, the EV app's values and drive record in keep/ for YAWL EV's post.sh.
A=/data/nemesis/apps
if [ -d $A/phone.projection ] || [ -d $A/ev.features ]; then
	H=/data/nemesis/yawl
	mkdir -p $H/keep
	chmod 755 $H
	keep() {
		[ -s $1 ] && cat $1 > $2 && chmod 644 $2
	}
	O=/data/nemesis/projection
	keep $O/pp.conf $H/wireless.conf
	keep $O/ev.conf $H/ev.conf
	keep $O/carplay-phones $H/carplay-phones
	keep /data/data/com.nemesis.evfeatures/files/expert.conf $H/keep/expert.conf
	for f in drives.txt drives.1.txt usable.txt; do
		keep /data/nemesis/logs/ev.features/$f $H/keep/$f
	done
	nemesis ui error "Your settings are saved for YAWL. Now uninstall EV Features, then Phone Projection, and install YAWL Wireless again."
	echo "settings saved: uninstall ev.features, then phone.projection, and install again"
	exit 1
fi
# On cars like Korea's 261103 the iPhone link's own names are scrambled as well: its changes come in a second make,
# told by a name that every other car has in that app. (Our changed app, from an earlier install, keeps it or lacks it likewise.)
I=/system/app/Iap2ServerApp.odex
if [ -f $I ] && ! grep -q Iap2InitInformationMsg $I; then
	for f in fp/Iap2ServerApp.ids fp/Iap2ServerApp.zip delta/Iap2ServerApp.delta ref/Iap2ServerApp.res; do
		cat files/porter-renamed/$f > files/porter/$f || { echo "cannot write files/porter/$f"; exit 1; }
	done
	echo "iPhone link with scrambled names: its second make is used"
fi
exit 0
