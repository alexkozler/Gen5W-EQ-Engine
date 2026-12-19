#!/bin/bash
# The HMG-API port's own tests (no car, no Android): the root channel (who may ask, what may be
# asked, how act.sh runs) and act.sh/boot.sh in HMG-API mode on a simulated unit, in the car's
# shell (mksh) and in dash; the CarPlay layer as the hook loads it (cpwhook/). Needs javac/java 8+,
# gcc with AddressSanitizer, and mksh.
#   bash hmgapi/test/run.sh
set -u
R=$(cd "$(dirname "$0")/../.." && pwd)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
rc=0
mkdir -p "$T/c"
javac --release 8 -nowarn -d "$T/c" "$R/app/src/com/eqengine/app/ActCommand.java" "$R/hmgapi/rootd/com/eqengine/app/ChannelCore.java" \
    "$R/hmgapi/test/java/ChannelTest.java" || exit 1
java -cp "$T/c" com.eqengine.app.ChannelTest "$T" > "$T/channel.txt" 2>&1 || rc=1
grep -E 'FAIL|channel:' "$T/channel.txt"
sh "$R/hmgapi/test/cpwhook/run.sh" > "$T/cpwhook.txt" 2>&1 || rc=1
grep -E 'FAIL|cpwhook:' "$T/cpwhook.txt"
for sh in mksh dash; do
    bash "$R/hmgapi/test/units.sh" $sh > "$T/units.txt" 2>&1 || rc=1
    grep -A6 FAIL "$T/units.txt"; tail -n 1 "$T/units.txt"
done
exit $rc
