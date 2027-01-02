#!/bin/bash
# build.sh: the service, both apps, their tests and both packages. Runs in the build image
# (tools/build-all.sh starts it); the packages go to /out. Sources are copied to /work with CR
# stripped, so Windows line endings never reach the head unit.
set -e
export LC_ALL=C.UTF-8 JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF-8
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
d8() { java -cp /tools/r8.jar com.android.tools.r8.D8 --min-api 19 --release --lib $AJ "$@"; }
jc() { javac -nowarn -Xlint:-options -source 1.7 -target 1.7 -bootclasspath $AJ "$@"; }

rm -rf /work && mkdir -p /work && cd /src && cp -r --parents LICENSE shared yawl-wireless yawl-ev tests tools/allow-sha1.security /work/ && cd /work
find . -type f \( -name '*.sh' -o -name '*.data' -o -name '*.xml' -o -name '*.java' -o -name '*.py' -o -name '*.edits' \) -exec sed -i 's/\r$//' {} +

# a key to try builds with, named as NEMESIS's own build names its test key
[ -f /key/nemesis.keystore ] || keytool -genkeypair -keystore /key/nemesis.keystore -storetype JKS -alias nemesis \
	-storepass nemesis -keypass nemesis -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=YAWL test" 2> /dev/null

echo "== service"
mkdir -p b/daemon b/daemon-dex
jc -d b/daemon $(find shared/src yawl-wireless/daemon/src -name '*.java')
d8 --output b/daemon-dex $(find b/daemon -name '*.class')
(cd b/daemon-dex && zip -q -X ../yawld.jar classes.dex)

app() { # <project> <apk name> [classes to compile against only] [a hook's source it uses too]
	local A=$1/app O=b/$1
	echo "== app: $2"
	mkdir -p $O/gen $O/classes $O/dex
	aapt package -f -M $A/AndroidManifest.xml -S $A/res -I $AJ -J $O/gen -F $O/unsigned.apk
	jc ${3:+-cp $3} -d $O/classes $O/gen/R.java $(find shared/src $A/src -name '*.java') $4
	d8 ${3:+--classpath $3} --output $O/dex $(find $O/classes -name '*.class')
	(cd $O/dex && zip -q -X ../unsigned.apk classes.dex)
	jarsigner -J-Djava.security.properties=/work/tools/allow-sha1.security -sigalg SHA1withRSA -digestalg SHA1 \
		-keystore /key/nemesis.keystore -storepass nemesis -keypass nemesis $O/unsigned.apk nemesis > /dev/null
	zipalign -f 4 $O/unsigned.apk $O/$2.apk
}
app yawl-wireless YawlWireless
# the car's own electric-car service: its real classes are there on the car
mkdir -p b/ev-stubs && jc -d b/ev-stubs yawl-ev/hooks/stubs/car/com/hkmc/hev/*.java
app yawl-ev YawlEv b/ev-stubs yawl-ev/hooks/src/com/yawl/ev/gpm/Lib.java

bash tests/host/run.sh b/test-host
bash tests/hooks/run.sh b/test-hooks
# YAWL EV's checks of the changed libraries run where private/tools/parts.sh left them
bash tests/ev/run.sh b/test-ev b/yawl-ev/gen/R.java /out/ev/libs
[ -z "$TESTS_ONLY" ] || exit 0

package() { # <project> <id> <apk name>
	local P=b/pkg/$2 V
	mkdir -p $P/app
	cp -r $1/pkg/. $P/
	cp LICENSE $P/
	cp b/$1/$3.apk $P/app/
	[ $1 != yawl-wireless ] || cp b/yawld.jar $P/bin/
	chmod 755 $P/bin/* $P/scripts/*.sh
	V=$(sed -n 's/^package-version=//p' $P/NEMESIS.data)
	rm -f /out/$2-$V.zip
	python3 /tools/make_nemesis_package.py $P -o /out/$2-$V.zip
}
echo "== packages"
package yawl-wireless yawl.wireless YawlWireless
package yawl-ev yawl.ev YawlEv
