#!/bin/bash
# edit.sh on the PC, under bash with a stand-in for mksh's print. The unit runs it under
# mksh, so a pass here does not prove it there.
tool=$1
print() { [ "$1" = -r ] && shift; [ "$1" = -- ] && shift; printf '%s\n' "$*"; }
export -f print
d=$(mktemp -d)
fail=0
check() { if [ "$1" = 0 ]; then echo "ok   $2"; else echo "FAIL $2"; fail=1; fi; }

printf -- '-/system/etc/permissions/com.hkmc.software.wifihotspot.xml\n\n-/system/etc/permissions/example.another.feature.xml\n#-/system/etc/permissions/example.left.out.already.xml\n-/system/etc/permissions/com.hkmc.software.connectivity.carplay_wireless.xml\n-/system/etc/permissions/com.hkmc.software.connectivity.androidauto_wireless.xml\n-/system/etc/permissions/com.hkmc.software.wifi.module.xml' > $d/model
bash $tool model $d/model $d/model.out; check $? "model: edited"
printf -- '#-/system/etc/permissions/com.hkmc.software.wifihotspot.xml\n\n-/system/etc/permissions/example.another.feature.xml\n#-/system/etc/permissions/example.left.out.already.xml\n#-/system/etc/permissions/com.hkmc.software.connectivity.carplay_wireless.xml\n#-/system/etc/permissions/com.hkmc.software.connectivity.androidauto_wireless.xml\n-/system/etc/permissions/com.hkmc.software.wifi.module.xml\n' > $d/model.want
cmp -s $d/model.out $d/model.want; check $? "model: the three lines commented, the rest (Wi-Fi module, blank line, last line) as it was"
bash $tool model $d/model.out $d/again; [ $? = 10 ] && [ ! -e $d/again ]; check $? "model: edited file needs nothing (exit 10)"

printf 'ctrl_interface=wlan0\nupdate_config=1\np2p_disabled=1\n' > $d/wpa
bash $tool wpa $d/wpa $d/wpa.out && grep -qx 'p2p_disabled=0' $d/wpa.out && ! grep -q 'p2p_disabled=1' $d/wpa.out; check $? "wpa: p2p_disabled=0"
printf 'ctrl_interface=wlan0\n' > $d/wpa2
bash $tool wpa $d/wpa2 $d/wpa2.out && grep -qx 'p2p_disabled=0' $d/wpa2.out; check $? "wpa: added when missing"
bash $tool wpa $d/wpa.out $d/wpa3; check $(( $? == 10 ? 0 : 1 )) "wpa: already 0 (exit 10)"

printf 'disable_scan_offload=1\np2p_no_go_freq=5170-5740\np2p_search_delay=0\n' > $d/ov
bash $tool overlay $d/ov $d/ov.out && ! grep -q p2p_no_go_freq $d/ov.out && grep -qx 'p2p_search_delay=0' $d/ov.out; check $? "overlay: no_go line dropped"
bash $tool overlay $d/ov.out $d/ov2; check $(( $? == 10 ? 0 : 1 )) "overlay: nothing left to drop (exit 10)"
bash $tool bogus $d/ov $d/x > /dev/null; check $(( $? == 2 ? 0 : 1 )) "unknown edit refused"
rm -rf $d
exit $fail
