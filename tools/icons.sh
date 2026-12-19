#!/bin/bash
# icons.sh: draws each package's icon.svg as the 192 px PNGs the package list and the launcher show,
# with the Edge or Chrome of this PC. Run it after a change to an icon.svg.
set -e
HERE=$(cd "$(dirname "$0")/.." && pwd -W)
for B in "/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe" "/c/Program Files/Google/Chrome/Application/chrome.exe"; do
	[ -f "$B" ] && break
done
mkdir -p "$HERE/out/icons"
for p in yawl-wireless yawl-ev; do
	o=$HERE/out/icons/$p.png
	rm -f "$o"
	# the page is larger than the icon: a headless window has a least size. The icon is cut out below
	echo "<style>body{margin:0}svg{display:block}</style>$(cat "$HERE/$p/icon.svg")" > "$HERE/out/icons/$p.html"
	"$B" --headless=new --disable-gpu --no-first-run --user-data-dir="$(cygpath -w "$HERE/out/icons/profile")" \
		--force-device-scale-factor=1 --default-background-color=00000000 --window-size=600,600 \
		--screenshot="$(cygpath -w "$o")" "file:///$HERE/out/icons/$p.html" > /dev/null 2>&1
	for i in 1 2 3 4 5 6 7 8 9 10; do [ -s "$o" ] && break; sleep 0.5; done
	python "$HERE/tools/crop.py" "$o" 192 "$HERE/$p/pkg/files/icon.png" "$HERE/$p/app/res/drawable-xxxhdpi/ic_launcher.png"
done
