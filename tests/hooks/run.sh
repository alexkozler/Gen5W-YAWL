#!/bin/bash
# run.sh <scratch dir>: the hooks' logic that needs no Android, tested on the PC. Each test class has
# public static int run().
set -e
T=$1
cd "$(dirname "$0")/../.."
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
jc() { javac -nowarn -Xlint:-options -source 1.7 -target 1.7 -bootclasspath $AJ "$@"; }
echo "== hook tests"
CP=$AJ
for d in yawl-wireless/hooks/stubs/*/; do
	o=$T/stubs/$(basename $d)
	mkdir -p $o && jc -d $o $(find $d -name '*.java')
	CP=$CP:$o
done
mkdir -p $T/classes
jc -cp $CP -d $T/classes $(find yawl-wireless/hooks/src tests/hooks -name '*.java') tests/host/HookTests.java
N=
for f in $(grep -rl 'public static int run()' --include=*.java tests/hooks); do
	N="$N $(sed -n 's/^package \(.*\);.*/\1/p' $f).$(basename $f .java)"
done
java -cp $T/classes:$CP HookTests $N
