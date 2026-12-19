#!/system/bin/sh
# YAWL Wireless daemon. NEMESIS runs this as yawl.wireless/daemon (root, restarted if it ends);
# exec keeps the pid NEMESIS tracks, so a stop or an update ends the daemon itself.
P=/data/nemesis/apps/yawl.wireless
# init's environment, in case the service was started without it
[ -n "$ANDROID_ROOT" ] || export ANDROID_ROOT=/system
[ -n "$ANDROID_DATA" ] || export ANDROID_DATA=/data
if [ -z "$BOOTCLASSPATH" ]; then
	while read -r word name value; do
		[ "$word $name" = "export BOOTCLASSPATH" ] && export BOOTCLASSPATH=$value
	done < /init.environ.rc
fi
export CLASSPATH=$P/bin/yawld.jar
exec app_process /system/bin --nice-name=yawl.daemon com.yawl.wireless.daemon.Main
