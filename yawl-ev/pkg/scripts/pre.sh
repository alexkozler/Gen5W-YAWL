#!/system/bin/sh
# YAWL EV: before install or update.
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
