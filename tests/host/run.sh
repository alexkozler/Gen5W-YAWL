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

# without a settings file the hooks in the car's apps go by their own defaults: the same as the service's
bad=0
grep -rhoE 'Yawl\.(on|conf)\("[a-z0-9.]+", ("[^"]*"|true|false)\)' yawl-*/hooks/src | sort -u | sed -E 's/.*\("([^"]+)", "?([^")]*)"?\)/\1 \2/; s/ true$/ 1/; s/ false$/ 0/' > "$T/defaults"
while read -r key def; do
	grep -qE "Conf\.Key\(\"$key\", \"[a-z]+\", \"$def\"|Key\.number\(\"$key\"" yawl-wireless/daemon/src/com/yawl/wireless/daemon/Core.java || { echo "FAIL $key: $def in the hooks, not in the service"; bad=1; }
done < "$T/defaults"
for d in "aa.version 6.0" "aa.h265 1" "cp.h265 1"; do grep -qx "$d" "$T/defaults" || { echo "FAIL at first: $d"; bad=1; }; done
[ $bad = 0 ] && echo "ok   the settings' defaults, $(grep -c '' "$T/defaults") of them on both sides"

# what the head unit runs: its own shell, LF, and none of the tools it lacks
bad=0
for f in $(find yawl-*/pkg -name '*.sh'); do
	[ "$(head -1 $f)" = "#!/system/bin/sh" ] || { echo "FAIL $f: not #!/system/bin/sh"; bad=1; }
	! grep -q $'\r' $f || { echo "FAIL $f: CR line endings"; bad=1; }
	! grep -nE '(^|[;|&(`])[[:space:]]*(printf|awk|sed|head|tail|tr|wc)([[:space:]]|$)' $f || { echo "FAIL $f: a tool the unit lacks"; bad=1; }
done
[ $bad = 0 ] && echo "ok   head-unit scripts"
