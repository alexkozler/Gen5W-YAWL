#!/system/bin/sh
# LivePatch exec tool: edit.sh <what> <in> <out>
#   model    a model's featurexml.cfg: comment out the lines that drop wireless CarPlay,
#            wireless Android Auto or the hotspot (other features, the Wi-Fi module included, stay
#            as the model has them)
#   wpa      the wpa_supplicant.conf template: p2p_disabled=0
#   overlay  wpa_supplicant_overlay.conf: no p2p_no_go_freq line
# Exit 0 with <out> written, or 10 when <in> needs nothing. The result depends only on <in>.
# mksh builtins only: the unit has no sed, awk or printf.

what=$1
in=$2
out=$3
case $what in
model | wpa | overlay) ;;
*)
	echo "usage: edit.sh model|wpa|overlay <in> <out>"
	exit 2
	;;
esac
if [ ! -f "$in" ] || [ -z "$out" ]; then
	echo "edit.sh: no input file $in"
	exit 2
fi

changed=0
seen=0

edit_line() {
	case $what in
	model)
		case $1 in
		-*carplay_wireless.xml | -*androidauto_wireless.xml | -*wifihotspot.xml)
			changed=1
			print -r -- "#$1"
			return
			;;
		esac
		;;
	wpa)
		case $1 in
		p2p_disabled=*)
			seen=1
			if [ "$1" != p2p_disabled=0 ]; then
				changed=1
				print -r -- p2p_disabled=0
				return
			fi
			;;
		esac
		;;
	overlay)
		case $1 in
		p2p_no_go_freq=*)
			changed=1
			return
			;;
		esac
		;;
	esac
	print -r -- "$1"
}

while IFS= read -r line || [ -n "$line" ]; do
	edit_line "$line"
done < "$in" > "$out"

if [ $what = wpa ] && [ $seen = 0 ]; then
	print -r -- p2p_disabled=0 >> "$out"
	changed=1
fi

if [ $changed = 0 ]; then
	rm "$out"
	exit 10
fi
echo "edit.sh $what: done"
exit 0
