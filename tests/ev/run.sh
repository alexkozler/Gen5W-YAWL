#!/bin/bash
# run.sh <scratch dir> <the app's R.java> [<libs>]: YAWL EV's host tests, in the build image. Java 7
# classes against Android 23's jar and our stand-ins; nothing here touches Android.
# <libs>: a folder with the factory's libraries before and after YAWL's changes (stock-, patched-, pp-
# and both-*.so), and other-*.so with them in the other factory builds. They are not in this repository; without them those few checks are left out.
set -e
T=$1 R=$2 LIBS=
cd "$(dirname "$0")/../.."
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
jc() { javac -nowarn -Xlint:-options -source 1.7 -target 1.7 -bootclasspath $AJ "$@"; }
rm -rf "$T" && mkdir -p "$T"
H=yawl-ev/hooks
fails=0

if [ -f "$3/patched-aa.so" ]; then
	LIBS=-Dev.libs=$3
	for k in stock.aa patched.aa pp.aa both.aa; do LIBS="$LIBS -Dev.$k=$3/${k/./-}.so"; done
else
	echo "   (no library files: their checks are left out)"
fi

echo "== EV hook tests"
mkdir -p $T/run $T/stubs $T/hooks && jc -d $T/run tests/host/HookTests.java
jc -d $T/stubs $(find $H/stubs -name '*.java')
jc -cp $AJ:$T/stubs -d $T/hooks $(find $H/src tests/ev/car tests/ev/iap2 tests/ev/gpm -name '*.java')
java -cp $T/run:$T/hooks:$T/stubs:$AJ -Dev.model=$T/model.bin -Dev.status=$T/status.bin $LIBS HookTests \
	com.yawl.ev.car.CarEvTests com.yawl.ev.iap2.Iap2EvTests com.yawl.ev.gpm.GpmEvTests || fails=$((fails + 1))
python3 tests/ev/model_fields.py $T/model.bin || fails=$((fails + 1))
python3 tests/ev/apple_maps.py $T/status.bin || fails=$((fails + 1))

echo "== EV app tests"
mkdir -p $T/app
# the app's pages compile against the resources' R
jc -cp $T/stubs -d $T/app $R $(find shared/src yawl-ev/app/src tests/ev/app -name '*.java') $H/src/com/yawl/ev/gpm/Lib.java
java -cp $T/run:$T/app:$T/stubs:$AJ -Dev.post=yawl-ev/pkg/scripts/post.sh $LIBS -Dev.hooks=$H/src/com/yawl/ev HookTests com.yawl.ev.AppEvTests || fails=$((fails + 1))

[ $fails = 0 ] && echo "EV tests: all passed" || { echo "EV tests: $fails group(s) FAILED"; exit 1; }
