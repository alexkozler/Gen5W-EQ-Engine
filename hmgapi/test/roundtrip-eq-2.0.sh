#!/bin/bash
# Simulate install, apply, restore and uninstall on the 260902 stock test tree.
# The resulting /system must match the stock reference byte for byte.
# WL=1 includes Wireless CarPlay + Android Auto. Set WLZ to select a specific zip
# if the stick has multiple versions.
#   ENG=<2.0 engine classes> LP=<2.0 lpatch-host> STICK=<stick A> bash roundtrip-eq-2.0.sh <ref tree> <work dir> <eq zip>
# Optional PREVIOUS_EQ: absolute path to a package with all four original changes, signed
# with the same author key. Apply it first to check removal of its two obsolete libraries.
# Must-fail controls (the run must FAIL):
#   CORRUPT_BACKUP=1  HMG-API's backup of the effects list is not the stock bytes at the uninstall
#   WRONG_GATE=1      the unit already has a file where EQ Engine's gate says the stock unit has none
#                     (/system/lib/soundfx/libeqengine.so): the apply must refuse, so EQ Engine's
#                     changes are missing (and the planted file stays)
set -u
REF=$1; W=$2; EQ=$(readlink -f "$3")
STICK=${STICK:?the HMG-API 2.0 stick (sticks-2.0/A-move-2.0)}
PL=$STICK/HMGAPI/install/payload
ZIPS=("$EQ")
if [ -n "${WL:-}" ]; then
    if [ -z "${WLZ:-}" ]; then
        wireless=("$STICK"/HMGAPI/updates/wireless-carplay-aa-*.zip)
        if [ "${#wireless[@]}" -ne 1 ] || [ ! -f "${wireless[0]}" ]; then
            echo "Set WLZ to one Wireless package when the stick has no unique match." >&2
            exit 1
        fi
        WLZ=${wireless[0]}
    fi
    [ -f "$WLZ" ] || { echo "Missing Wireless package: $WLZ" >&2; exit 1; }
    WLZ=$(readlink -f "$WLZ") || exit 1
    ZIPS+=("$WLZ")
fi
ENG=${ENG:?engine classes of the 2.0 build}; LP=${LP:?lpatch-host of the 2.0 build}
pass=0; fail=0
ok() { if eval "$2"; then pass=$((pass+1)); echo "ok    $1"; else fail=$((fail+1)); echo "FAIL  $1"; fi; }
tree() { (cd "$1" && find . \( -type f -o -type l \) | LC_ALL=C sort | while read -r f; do
    if [ -L "$f" ]; then echo "link $(readlink "$f") $f"; else echo "$(md5sum < "$f" | cut -c1-32) $f"; fi; done); }
modes() { (cd "$1" && find . -type f | LC_ALL=C sort | while read -r f; do echo "$(stat -c %a "$f") $f"; done); }

mkdir -p "$W" || exit 1
R=$W/root; T=$W/t
mkdir "$R" "$T" || { echo "Use a fresh work directory"; exit 1; }
mkdir -p "$T/bin"
mkdir -p $R/data/dalvik-cache $R/data/local/tmp $R/dev $R/proc
cp -a "$REF" "$R/system" || exit 1
if [ -n "${WRONG_GATE:-}" ]; then echo "not stock" > $R/system/lib/soundfx/libeqengine.so; echo "control: a file where the gate says absent"; fi
BEFORE=$(tree $R/system); MBEFORE=$(modes $R/system)
FX0=$(md5sum < $R/system/etc/audio_effects.conf | cut -c1-32)

printf '#!/bin/sh\n[ -f "$1" ] || exit 1\nset -- $(md5sum "$1"); echo "$1 $2"\n' > $T/bin/md5
printf '#!/bin/sh\nexit 0\n' > $T/bin/chown
printf '#!/bin/sh\necho 1\n' > $T/bin/getprop
for c in setprop am settings service sync; do printf '#!/bin/sh\necho "%s $*" >> %s/calls.log\n' $c $T > $T/bin/$c; done
printf '#!/bin/sh\necho "pm $*" >> %s/calls.log\ncase "$1" in install) echo Success ;; esac\nexit 0\n' $T > $T/bin/pm
chmod +x $T/bin/*
run() { (cd $T && env PATH="$T/bin:$PATH" ROOT=$R CAPCHECK=0 sh "$@" > $T/out 2>&1); }
eng() { (cd $T && HMGAPI_ROOT=$R HMGAPI_HOST=1 HMGAPI_PRODUCT=SU2IEV.IND.0000.V103.001.260902 HMGAPI_ONEBIN=su2iev_in \
         HMGAPI_LPATCH=$LP java -cp "$ENG" hmgapi.engine.Engine "$@" > $T/eng.out 2>&1); }

# 1. the core, with its own install.sh
cp -r "$PL" $T/payload
run $T/payload/install.sh $T/payload
ok "core installs on the 260902 tree" 'grep -q "installed. Restart" $T/out'
[ $fail = 0 ] || { cat $T/out; exit 1; }
CORE=$(tree $R/system)
# 2. Install EQ Engine and optionally Wireless using the engine.
if [ -n "${PREVIOUS_EQ:-}" ]; then
    eng install "$PREVIOUS_EQ" && eng apply || { cat "$T/eng.out"; exit 1; }
    ok "previous package added both libraries" '[ -f $R/system/lib/libaudio-resampler.so ] && [ -f $R/system/lib/eqe_cpwatch.so ]'
fi
for z in "${ZIPS[@]}"; do
    eng install "$z"; rc=$?
    ok "install ${z##*/}" '[ $rc = 0 ]'
    [ $rc = 0 ] || cat $T/eng.out
done
eng plan; cp $T/eng.out $W/plan.out
ok "plan: no problems" '! grep -qE "^nothing changed: [0-9]+ problem" $W/plan.out'
eng apply; rc=$?
cp $T/eng.out $W/apply.out
ok "apply" '[ $rc = 0 ]'
[ $rc = 0 ] || cat $T/eng.out
if [ -n "${PREVIOUS_EQ:-}" ]; then
    ok "upgrade retired both previous additions" '[ ! -e $R/system/lib/libaudio-resampler.so ] && [ ! -e $R/system/lib/eqe_cpwatch.so ]'
fi
DURING=$(tree $R/system)
diff <(echo "$CORE") <(echo "$DURING") | grep '^[<>]' > $W/changed-by-mods.txt
FX=$R/system/etc/audio_effects.conf
EQL=$(unzip -p "$EQ" lib/libeqengine.so | md5sum | cut -c1-32)
ok "the filter is in /system/lib/soundfx, the package's bytes" '[ "$(md5sum < $R/system/lib/soundfx/libeqengine.so | cut -c1-32)" = "$EQL" ]'
ok "the converter tables are /data/hmgapi/mods/eq-engine/lib/libaudio-resampler.so" '[ "$(md5sum < $R/data/hmgapi/mods/eq-engine/lib/libaudio-resampler.so | cut -c1-32)" = "$(unzip -p "$EQ" lib/libaudio-resampler.so | md5sum | cut -c1-32)" ]'
ok "the CarPlay layer is /data/hmgapi/mods/eq-engine/lib/eqe_cpwatch.so" '[ "$(md5sum < $R/data/hmgapi/mods/eq-engine/lib/eqe_cpwatch.so | cut -c1-32)" = "$(unzip -p "$EQ" lib/eqe_cpwatch.so | md5sum | cut -c1-32)" ]'
ok "the effects list has EQ Engine's library and effect" 'grep -q "path /system/lib/soundfx/libeqengine.so" $FX && grep -q "uuid 64b3439e-9662-4040-9fd1-83f116f74988" $FX'
ok "the effects list keeps every stock line" '[ -z "$(diff <(grep -v "^\s*$" $REF/etc/audio_effects.conf) <(grep -v "^\s*$" $FX) | grep "^<")" ]'
EQPATHS='./lib/soundfx/libeqengine.so|./etc/audio_effects.conf'
# what the apply changed on /system besides EQ Engine's 2 files: only HMG-API's own base state
# (the apply says whose each change is: [hmgapi] for the core's, [<mod id>] for a mod's)
grep -E '^(change|update|same) +/system/' $W/apply.out | sed -n 's|^[a-z]*  */system/\([^ ]*\) \[\([^]]*\)\].*|./\1 \2|p' | sort -u > $W/changes-by-owner.txt
ok "the apply names EQ Engine for exactly its 2 files" '[ "$(grep -c " eq-engine$" $W/changes-by-owner.txt)" = 2 ] && [ -z "$(grep " eq-engine$" $W/changes-by-owner.txt | grep -vE "^($EQPATHS) ")" ]'
if [ -z "${WL:-}" ]; then
    ok "every other file changed on /system is HMG-API's own base state" \
        '[ -z "$(sed "s/^[<>] [^ ]* //" $W/changed-by-mods.txt | sort -u | grep -vE "^($EQPATHS)$" | while read f; do grep -q "^$f hmgapi$" $W/changes-by-owner.txt || echo $f; done)" ]'
else
    ok "with Wireless: no conflict in the plan or the apply" '! grep -qi "conflict" $W/plan.out $W/apply.out'
    ok "with Wireless: its files changed too (sanity)" '[ "$(grep -cvE " ($EQPATHS)$" $W/changed-by-mods.txt)" -gt 0 ]'
    ok "with Wireless: no file changed by both (EQ Engine's 2 are its own)" \
        '[ -z "$(unzip -p "$WLZ" patches.json | python3 -c "import json,sys; print(\"\n\".join(c[\"path\"] for c in json.load(sys.stdin)[\"changes\"]))" | grep -E "^/system/(lib/soundfx/libeqengine.so|etc/audio_effects.conf)$")" ]'
    ok "with Wireless: CarPlay libraries untouched on /system (both patch in memory only)" \
        '! grep -qE " ./lib/libCarPlay(Audio|Android).so$" $W/changed-by-mods.txt'
fi
cp $FX $W/effects-during.conf
# 3. the uninstall
if [ -n "${CORRUPT_BACKUP:-}" ]; then
    b=$(find $R/data/hmgapi/stock -path '*etc/audio_effects.conf*' -type f | head -n 1)
    echo "control: corrupting HMG-API's backup $b"; echo x >> "$b"
fi
eng restore; rc=$?
cp $T/eng.out $W/restore.out
ok "engine restore" '[ $rc = 0 ]'
if [ "$rc" != 0 ] || ! cmp -s "$REF/etc/audio_effects.conf" "$FX"; then
    echo "Restore incomplete. Skipping purge and retaining the test tree in $W."
    exit 1
fi
run $R/data/hmgapi/uninstall.sh --purge
cp $T/out $W/uninstall.out
ok "uninstall --purge finishes" 'grep -q "HMG-API uninstalled" $T/out'
AFTER=$(tree $R/system)
diff <(echo "$BEFORE") <(echo "$AFTER") > $W/left-after-uninstall.txt
diff <(echo "$MBEFORE") <(modes $R/system) > $W/modes-changed.txt
ok "EQ Engine's files gone" '[ ! -e $R/system/lib/soundfx/libeqengine.so ]'
ok "the effects list back to the stock bytes" '[ "$(md5sum < $FX | cut -c1-32)" = 4d98c1b38bd1d9eaf929d9b616c0d118 ]'
ok "/system byte-identical to before (content, links)" '[ ! -s $W/left-after-uninstall.txt ]'
# (the reference came through FAT, so its modes aren't the unit's: HMG-API's core puts
# app_process back executable; anything else must be as before)
ok "/system modes as before (but the core's app_process, 644 in the FAT copy)" '[ -z "$(grep "^[<>]" $W/modes-changed.txt | grep -v " ./bin/app_process$")" ]'
ok "/data/hmgapi gone (EQ Engine's state with it)" '[ ! -e $R/data/hmgapi ]'
ok "/system is the stock reference" '[ "$(tree "$REF")" = "$AFTER" ]'
[ -n "${KEEP:-}" ] || rm -rf "$R" "$T"   # (a copy of /system: 1.5 GB)
echo "roundtrip: $pass ok, $fail failed (work: $W)"
[ $fail = 0 ]
