#!/bin/bash
# build-all.sh: both packages for one release, with one version number, and all their host tests:
#   out/yawl.wireless-<version>.zip
#   out/yawl.ev-<version>.zip
# Runs in Git Bash on Windows; Linux should work too, not tried yet. Needs Docker, and:
#   R8=<r8.jar>         Google's R8 (made with 8.13.25), default tools/r8.jar
#   NEMESIS=<folder>    a checkout of NEMESIS (1.17.4 or later) for its packaging tool, default ../hmg_nemesis
#   KEYS=<folder>       where the apps' test key is, default out/key; made there the first time
# TESTS_ONLY=1: the tests alone.
set -e
cd "$(dirname "$0")/.."
HERE=$(pwd -W 2>/dev/null || pwd)
[ ! -f private/env.sh ] || . private/env.sh
R8=${R8:-$HERE/tools/r8.jar}
PACKAGER=${PACKAGER:-${NEMESIS:-$HERE/../hmg_nemesis}/NEMESIS Source/tools/make_nemesis_package.py}
KEYS=${KEYS:-$HERE/out/key}
[ -f "$R8" ] || { echo "no r8.jar at $R8 (set R8=)"; exit 1; }
[ -f "$PACKAGER" ] || { echo "no NEMESIS packaging tool at $PACKAGER (set NEMESIS=)"; exit 1; }

v() { sed -n 's/^package-version=//p' "$1/pkg/NEMESIS.data" | tr -d '\r'; }
V=$(v yawl-wireless)
[ "$(v yawl-ev)" = "$V" ] || { echo "YAWL EV is at $(v yawl-ev), YAWL Wireless at $V"; exit 1; }
for f in yawl-wireless/app/AndroidManifest.xml yawl-ev/app/AndroidManifest.xml; do
	grep -q "versionName=\"$V\"" $f || { echo "$f is not at $V"; exit 1; }
done
grep -q "VERSION = \"$V\"" yawl-wireless/daemon/src/com/yawl/wireless/daemon/Main.java || { echo "the service is not at $V"; exit 1; }

mkdir -p out "$KEYS"
# the finished changes to the factory's files (in pkg/) are made anew where their sources are
[ ! -d private ] || [ -n "$TESTS_ONLY" ] || bash private/tools/parts.sh
docker build -q -t yawl-build tools/docker > /dev/null
MSYS_NO_PATHCONV=1 docker run --rm -e TESTS_ONLY="$TESTS_ONLY" -v "$HERE:/src:ro" -v "$HERE/out:/out" -v "$KEYS:/key" \
	-v "$R8:/tools/r8.jar:ro" -v "$PACKAGER:/tools/make_nemesis_package.py:ro" yawl-build \
	bash -c "tr -d '\r' < /src/tools/build.sh > /tmp/build.sh && bash /tmp/build.sh"
[ -n "$TESTS_ONLY" ] || md5sum out/yawl.wireless-$V.zip out/yawl.ev-$V.zip
