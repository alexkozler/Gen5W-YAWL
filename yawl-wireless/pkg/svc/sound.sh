#!/system/bin/sh
# YAWL Wireless: less delay in Android's sound (bin/soundqueue). NEMESIS starts this as yawl.wireless/sound, which
# has to be before the audio server opens its output: nothing may be done first here. The files are those that the audio
# server opens on the way there: its policy, its sound driver, the library that only this one needs, the sound card.
exec /data/nemesis/apps/yawl.wireless/bin/soundqueue /system/bin/mediaserver /dev/snd/controlC0 \
	/system/lib/hw/audio* /system/lib/libavnspdifsound.so
