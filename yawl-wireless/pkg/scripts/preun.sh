#!/system/bin/sh
# YAWL Wireless: before uninstall, and before an update replaces this version.
am force-stop com.yawl.wireless >/dev/null 2>&1
exit 0
