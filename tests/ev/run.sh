#!/bin/bash
# run.sh <scratch dir> <the app's R.java> [<libs>]: YAWL EV's host tests, in the build image. Java 7
# classes against Android 23's jar and our stand-ins; nothing here touches Android.
# <libs>: a folder with the factory's libraries before and after YAWL's changes (stock-, patched-, pp-
# and both-*.so). They are not in this repository; without them those few checks are left out.
set -e
T=$1 R=$2 LIBS=
cd "$(dirname "$0")/../.."
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
jc() { javac -nowarn -Xlint:-options -source 1.7 -target 1.7 -bootclasspath $AJ "$@"; }
rm -rf "$T" && mkdir -p "$T"
H=yawl-ev/hooks
fails=0

echo "== EV shared classes: one copy per factory app, the same apart from the package"
same() { # <class> <app>: that app's copy against the iap2 one
	if ! diff <(sed 's/com\.yawl\.ev\.iap2/X/g' $H/src/com/yawl/ev/iap2/$1.java) \
		<(sed "s/com\\.yawl\\.ev\\.$2/X/g" $H/src/com/yawl/ev/$2/$1.java) > /dev/null; then
		echo "  FAIL $1.java differs between iap2 and $2"; fails=$((fails + 1))
	fi
}
for c in Bus Car Charger Conf Lib Precond; do same $c gpm; done
same Conf dipo

if [ -f "$3/patched-aa.so" ]; then
	for k in stock.iap2 patched.iap2 stock.aa patched.aa pp.aa both.aa; do LIBS="$LIBS -Dev.$k=$3/${k/./-}.so"; done
else
	echo "   (no library files: their checks are left out)"
fi

echo "== EV hook tests"
mkdir -p $T/run && jc -d $T/run tests/host/HookTests.java
for s in iap2 gpm; do
	mkdir -p $T/stubs-$s $T/$s
	jc -d $T/stubs-$s $(find $H/stubs/$s -name '*.java')
	jc -cp $AJ:$T/stubs-$s -d $T/$s $(find $H/src/com/yawl/ev/$s tests/ev/$s -name '*.java')
done
java -cp $T/run:$T/iap2:$T/stubs-iap2:$AJ $LIBS HookTests com.yawl.ev.iap2.Iap2EvTests || fails=$((fails + 1))
java -cp $T/run:$T/gpm:$T/stubs-gpm:$AJ -Dev.model=$T/model.bin HookTests com.yawl.ev.gpm.GpmEvTests || fails=$((fails + 1))
python3 tests/ev/model_fields.py $T/model.bin || fails=$((fails + 1))

echo "== EV app tests"
mkdir -p $T/app
# the app's pages compile against the resources' R
jc -cp $T/stubs-gpm -d $T/app $R $(find shared/src yawl-ev/app/src tests/ev/app -name '*.java')
java -cp $T/run:$T/app:$T/stubs-gpm:$AJ -Dev.post=yawl-ev/pkg/scripts/post.sh $LIBS -Dev.hooks=$H/src/com/yawl/ev/gpm HookTests com.yawl.ev.AppEvTests || fails=$((fails + 1))

[ $fails = 0 ] && echo "EV tests: all passed" || { echo "EV tests: $fails group(s) FAILED"; exit 1; }
