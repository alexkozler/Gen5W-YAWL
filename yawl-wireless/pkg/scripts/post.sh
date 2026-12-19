#!/system/bin/sh
# YAWL Wireless: after install or update. Settings and the timeline live outside the package
# folder, so an update keeps them.
H=/data/nemesis/yawl
mkdir -p $H/addons
chmod 755 $H $H/addons
echo "YAWL Wireless ready; restart the head unit to switch the wireless features on"
exit 0
