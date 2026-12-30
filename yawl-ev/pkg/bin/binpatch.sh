#!/system/bin/sh
# binpatch.sh <edits> <payload> <in> <out>: LivePatch exec tool. Puts the byte edits that
# were made for one exact factory file, then checks the result by its MD5. A "for" line starts
# the edits for one factory build. The file may come here with YAWL Wireless's own change
# already in it: each "in" line is one file it takes and what that one becomes.
# Exit 0: <out> written. Exit 10: <in> passes through as it is (already patched, or another
# factory build: the features that need the edit stay off). Exit 1: failed; the last line says why.
E=$1
P=$2
IN=$3
OUT=$4
[ -f "$E" ] && [ -f "$P" ] || { echo "binpatch: missing $E or $P"; exit 1; }
set -- $(md5 "$IN" 2>/dev/null)
have=$1
want_out=
made_for=
build=
while read k a b c; do
	[ "$k" = for ] && part="$a${b:+ $b}${c:+ $c}" && made_for="$made_for; $part"
	[ "$k" = in ] || continue
	if [ "$have" = "$b" ]; then
		echo "binpatch: $IN already patched"
		exit 10
	fi
	[ "$have" = "$a" ] && want_out=$b && build=$part
done < "$E"
[ -n "$made_for" ] || { echo "binpatch: $E names no factory build"; exit 1; }
if [ -z "$want_out" ]; then
	# not the build these edits were made for: leave it as it is rather than refuse the package
	echo "binpatch: $IN is ${have:-unreadable}, made for${made_for#;}: left as it is"
	exit 10
fi
rm -f "$OUT"
cp "$IN" "$OUT" || { echo "binpatch: cannot copy $IN"; exit 1; }
part=
while read k a b c; do
	[ "$k" = for ] && part="$a${b:+ $b}${c:+ $c}"
	[ "$k" = put ] && [ "$part" = "$build" ] || continue
	if ! dd if="$P" of="$OUT" bs=1 skip="$c" seek="$a" count="$b" conv=notrunc >/dev/null 2>&1; then
		rm -f "$OUT"
		echo "binpatch: writing $b bytes at $a failed"
		exit 1
	fi
done < "$E"
set -- $(md5 "$OUT" 2>/dev/null)
if [ "$1" != "$want_out" ]; then
	rm -f "$OUT"
	echo "binpatch: result is ${1:-unreadable}, expected $want_out"
	exit 1
fi
echo "binpatch: $IN patched ($build)"
exit 0
