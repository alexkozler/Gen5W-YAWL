#!/bin/bash
# run.sh <scratch dir>: the service, the Wireless app's words and the head-unit scripts, tested on the PC.
set -e
T=$1
cd "$(dirname "$0")/../.."
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
echo "== host tests"
mkdir -p "$T"
javac -nowarn -d "$T" -cp $AJ $(find shared/src yawl-wireless/daemon/src tests/host -name '*.java') yawl-wireless/app/src/com/yawl/wireless/Words.java
java -cp "$T:$AJ" HostTests
bash tests/host/edit_test.sh yawl-wireless/pkg/bin/edit.sh

# what the head unit runs: its own shell, LF, and none of the tools it lacks
bad=0
for f in $(find yawl-*/pkg -name '*.sh'); do
	[ "$(head -1 $f)" = "#!/system/bin/sh" ] || { echo "FAIL $f: not #!/system/bin/sh"; bad=1; }
	! grep -q $'\r' $f || { echo "FAIL $f: CR line endings"; bad=1; }
	! grep -nE '(^|[;|&(`])[[:space:]]*(printf|awk|sed|head|tail|tr|wc)([[:space:]]|$)' $f || { echo "FAIL $f: a tool the unit lacks"; bad=1; }
done
[ $bad = 0 ] && echo "ok   head-unit scripts"
