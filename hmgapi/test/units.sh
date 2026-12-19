#!/bin/bash
# EQ Engine's HMG-API mode on a simulated head unit: the gear gate on audio restarts, the boot
# step without any overlay (the filter in the effects list by HMG-API), the 48 kHz keeper's start,
# and nothing made again in the mod's folder once HMG-API has deleted it.
#   bash hmgapi/test/units.sh [shell]       (mksh, the car's, by default; dash too)
SH=${1:-mksh}
R0=$(cd "$(dirname "$0")/../.." && pwd)
T=${EQE_UNITS_DIR:-$(mktemp -d)}; [ -n "$EQE_UNITS_DIR" ] || trap 'rm -rf "$T"' EXIT
pass=0; fail=0
ok() { if eval "$2"; then pass=$((pass+1)); echo "  ok   $1"; else fail=$((fail+1)); echo "  FAIL $1"; [ -f "$T/out" ] && sed "s/^/       | /" "$T/out" | tail -n 6; fi; }

# the unit: R = its root, M = the mod's folder as HMG-API installs it
R=$T/root; M=$R/data/hmgapi/mods/eq-engine; ST=$T/stubs
unit() {
    rm -rf "$R" "$ST"; mkdir -p "$M/bin" "$M/conf" "$R/system/etc" "$R/system/lib/soundfx" "$R/proc/167" "$R/proc/sys/kernel/random" \
        "$R/stubs" "$ST" "$R/data/data/com.eqengine.app/eqengine/settings" "$T/props"
    echo '{"id": "eq-engine"}' > "$M/mod.json"
    mkdir -p "$M/var/state"   # (the boot step makes it at the first start)
    cp "$R0/pkg/bin/act.sh" "$R0/pkg/bin/boot.sh" "$R0/pkg/bin/host.sh" "$M/bin/"
    mkdir -p "$M/lib"
    touch "$M/lib/eqe_cpwatch.so" "$M/lib/libaudio-resampler.so" "$M/lib/private"
    chmod 700 "$M" "$M/lib" "$M/lib/"*
    echo lib > "$R/system/lib/soundfx/libeqengine.so"
    # the effects list as HMG-API leaves it (its "effects" change: the entries last in each block)
    printf 'libraries {\n  bundle {\n    path /system/lib/soundfx/libbundlewrapper.so\n  }\n  eqengine {\n    path /system/lib/soundfx/libeqengine.so\n  }\n}\neffects {\n  eqengine {\n    library eqengine\n    uuid 64b3439e-9662-4040-9fd1-83f116f74988\n  }\n}\n' \
        > "$R/system/etc/audio_effects.conf"
    echo "100.25 50.00" > "$R/proc/uptime"
    echo bootid-1 > "$R/proc/sys/kernel/random/boot_id"
    : > "$R/proc/mounts"
    echo "167 (mediaserver) S 1 167 0 0 -1 4194560 100 0 0 0 10 5 0 0 20 0 9 0 293 30000000 2000 4294967295" > "$R/proc/167/stat"
    cat > "$ST/ps" <<S
#!/bin/sh
echo "USER     PID   PPID  VSIZE  RSS     WCHAN    PC         NAME"
[ -d $R/proc/167 ] && echo "media     167   1     33148  9784  ffffffff b6ea0870 S /system/bin/mediaserver"
exit 0
S
    cat > "$ST/sleep" <<S
#!/bin/sh
read u r < $R/proc/uptime; u=\${u%%.*}; echo "\$((u + \${1%%.*})).10 50.00" > $R/proc/uptime
[ -f $T/sleeps ] && { n=\$(cat $T/sleeps); n=\$((n - 1)); echo \$n > $T/sleeps; [ \$n -le 0 ] && kill \$PPID; }
exit 0
S
    printf '#!/bin/sh\ncat "%s/props/$1" 2>/dev/null\nexit 0\n' "$T" > "$ST/getprop"
    printf '#!/bin/sh\necho "$2" > "%s/props/$1"; echo "$1=$2" >> %s/setprop.log\n' "$T" "$T" > "$ST/setprop"
    printf '#!/bin/sh\necho "$*" >> %s/am.log\n' "$T" > "$ST/am"
    printf '#!/bin/sh\necho "$*" >> %s/mount.log\nexit 1\n' "$T" > "$ST/mount"
    cp "$ST/mount" "$ST/umount"
    printf '#!/bin/sh\nexit 0\n' > "$ST/logcat"
    printf '#!/bin/sh\nexit 0\n' > "$ST/dumpsys"
    printf '#!/bin/sh\nmd5sum "$1"\n' > "$ST/md5"
    printf '#!/bin/sh\necho "printf: not found" >&2\nexit 127\n' > "$ST/printf"
    # hmgapid as the car's: "gear.park 1" in P (once READY), "gear.park 0" out of P or before READY
    printf '#!/bin/sh\necho "$*" >> %s/hmgapid.log\n[ "$1 $2" = "vehicle gear.park" ] && [ -f %s/gear ] && { cat %s/gear; exit 0; }\nexit 1\n' "$T" "$T" "$T" > "$ST/hmgapid"
    printf '#!/bin/sh\necho "kill $*" >> %s/kill.log\n' "$T" > "$R/stubs/kill"
    chmod +x "$ST"/* "$R/stubs/kill"
    rm -f "$T"/*.log "$T/gear" "$T/sleeps"
}
act() {
    ( cd /; HMGAPI_MOD_DIR=$M EQE_TEST_ROOT=$R EQE_HMGAPID=$ST/hmgapid PATH=$ST:/usr/bin:/bin $SH "$M/bin/act.sh" "$@" ) > "$T/out" 2>&1
    rc=$?
}
boot() {   # $1: how many sleeps before the step is stopped
    echo "${1:-40}" > "$T/sleeps"
    ( cd /; HMGAPI_MOD_DIR=$M EQE_TEST_ROOT=$R EQE_PROC=$R/proc EQE_GOOD_AFTER=10 EQE_KEEP_CMD="$ST/keeper" EQE_CPW_CMD="$ST/act cpwboot" \
        PATH=$ST:/usr/bin:/bin exec $SH "$M/bin/boot.sh" ) > "$T/out" 2>&1
    rm -f "$T/sleeps"
}
st() { sed -n "s/^$1=//p" "$M/var/state/status"; }
echo "== $SH: HMG-API CarPlay hook uses the signed mod folder, never an overlay"
unit
mapped() {
    echo "a-b r-xp 0 00:00 1 $1" > "$R/proc/167/maps"
    HMGAPI_MOD_DIR=$M EQE_TEST_ROOT=$R PROC=$R/proc "$SH" -c '. "$HMGAPI_MOD_DIR/bin/host.sh" && vhq_mapped 167'
}
ok "a same-named factory converter does not count" '! mapped /system/lib/libaudio-resampler.so'
ok "the mod converter counts, even after an update" 'mapped "$M/lib/libaudio-resampler.so" && mapped "$M/lib/libaudio-resampler.so (deleted)"'
md5sum "$M/lib/eqe_cpwatch.so" | cut -d' ' -f1 > "$M/conf/eqe_cpwatch.md5"
for lib in libCarPlayAndroid.so libCarPlayAudio.so; do
    echo "$lib" > "$R/system/lib/$lib"
    echo "$lib $(md5sum "$R/system/lib/$lib" | cut -d' ' -f1)" >> "$M/conf/carplay.md5"
done
act cpwatch 1
ok "checked library pair enables the hook without eqe_lab" '[ "$rc" = 0 ] && [ -s "$M/var/state/cpw_want" ] && [ ! -e "$T/mount.log" ]'
act cpwboot
ok "boot prepares the hook without mounting" 'grep -q "state=waiting" "$M/var/state/cpwatch" && [ ! -e "$T/mount.log" ]'
echo changed >> "$R/system/lib/libCarPlayAudio.so"
act cpwboot
ok "firmware change turns the hook off" '[ ! -f "$M/var/state/cpw_want" ] && grep -q "libCarPlayAudio.so" "$T/out"'
: > "$M/bin/host.sh"
act restart
ok "incomplete host adapter never falls back to NEMESIS" '[ "$rc" != 0 ] && [ ! -e "$T/kill.log" ]'


echo "== $SH: audio restarts only in P (HMG-API's gear.park)"
unit
echo "gear.park 0" > "$T/gear"
act restart
ok "out of P (or not READY): refused" '[ $rc != 0 ] && grep -q EQE_WAIT $T/out && grep -q "Shift to P first, with the car switched on (READY)" $T/out'
ok "out of P: the audio server is not touched" '[ ! -f $T/kill.log ]'
ok "out of P: hmgapid was asked" 'grep -q "^vehicle gear.park$" $T/hmgapid.log'
rm -f "$T/gear" "$T/hmgapid.log"
act restart 3
ok "no reading (hmgapid has none): refused, saying it can't read the gear yet" '[ $rc != 0 ] && grep -q "can.t read the gear yet" $T/out && [ ! -f $T/kill.log ]'
ok "... after asking 6 times (about 15 s)" '[ "$(grep -c "^vehicle gear.park$" $T/hmgapid.log)" = 6 ]'
echo "gear.park -" > "$T/gear"
act restart
ok "a reading that isn't 1 (\"-\"): refused" '[ $rc != 0 ] && grep -q "can.t read the gear yet" $T/out && [ ! -f $T/kill.log ]'
# the vehicle service comes up while it waits: "-" twice, then P
printf '#!/bin/sh\necho "$*" >> %s/hmgapid.log\nn=$(grep -c "^vehicle gear.park" %s/hmgapid.log)\n[ "$n" -le 2 ] && { echo "gear.park -"; exit 0; }\necho "gear.park 1"\n' "$T" "$T" > "$ST/hmgapid.late"
chmod +x "$ST/hmgapid.late"; cp "$ST/hmgapid" "$ST/hmgapid.std"; cp "$ST/hmgapid.late" "$ST/hmgapid"
rm -f "$T/hmgapid.log"
echo 5 > "$T/sleeps"
act restart
ok "no reading at first, then P: the restart goes on (pid 167)" 'grep -q "^kill 167$" $T/kill.log && [ "$(grep -c "^vehicle gear.park$" $T/hmgapid.log)" = 4 ]'
unit  # A separate first restart, independent of the previous cooldown.
echo "gear.park 1" > "$T/gear"
echo 3 > "$T/sleeps"
act restart
ok "in P: the audio server is stopped (pid 167)" 'grep -q "^kill 167$" $T/kill.log'
# Simulate gear and PID changes while dumpsys blocks or TERM is pending.
unit
echo "gear.park 1" > "$T/gear"
printf '#!/bin/sh\necho "gear.park 0" > %s/gear\n' "$T" > "$ST/dumpsys"
echo 12 > "$T/sleeps"
act restart 3
ok "left P during dumpsys: no signal, property or restart marker" '[ $rc != 0 ] && grep -q EQE_WAIT $T/out && [ ! -f $T/kill.log ] && [ ! -f $T/setprop.log ] && [ ! -f $M/var/state/expected_restart ]'
unit
echo "gear.park 1" > "$T/gear"
printf '#!/bin/sh\nsed -i "s/ 293 / 294 /" %s/proc/167/stat\n' "$R" > "$ST/dumpsys"
echo 12 > "$T/sleeps"
act restart
ok "same PID, different process after dumpsys: no signal" '[ $rc != 0 ] && grep -q EQE_WAIT $T/out && [ ! -f $T/kill.log ]'
unit
echo "gear.park 1" > "$T/gear"
echo 4 > "$T/props/af.resampler.quality"
echo 1 > "$M/var/state/vhq_load"
echo "echo gear.park 0 > $T/gear" >> "$ST/setprop"
echo 12 > "$T/sleeps"
act restart 3
ok "left P while changing quality: restored settings, no signal" '[ $rc != 0 ] && grep -q EQE_WAIT $T/out && [ "$(cat $T/props/af.resampler.quality)" = 4 ] && [ -f $M/var/state/vhq_load ] && [ ! -f $T/kill.log ] && [ ! -f $M/var/state/expected_restart ]'
for transition in shift unknown reuse; do
    unit
    echo "gear.park 1" > "$T/gear"
    case "$transition" in
        shift) echo "echo gear.park 0 > $T/gear" >> "$R/stubs/kill" ;;
        unknown) echo "rm -f $T/gear" >> "$R/stubs/kill" ;;
        reuse) echo "sed -i 's/ 293 / 294 /' $R/proc/167/stat" >> "$R/stubs/kill" ;;
    esac
    echo 12 > "$T/sleeps"
    act restart
    ok "$transition after TERM: no forced stop" '[ $rc != 0 ] && grep -q EQE_WAIT $T/out && [ "$(cat $T/kill.log)" = "kill 167" ]'
    echo "gear.park 1" > "$T/gear"
    act restart
    ok "$transition after TERM: immediate retry refused by cooldown" '[ $rc != 0 ] && grep -q "Android.s audio was restarted" "$T/out" && [ "$(cat $T/kill.log)" = "kill 167" ]'
done
unit
echo "gear.park 1" > "$T/gear"
# Advance the clock synchronously. dumpsys runs concurrently with the simulated sleep clock.
printf '#!/bin/sh\necho "200.10 50.00" > %s/proc/uptime\necho "gear.park 1"\n' "$R" > "$ST/hmgapid"
echo 12 > "$T/sleeps"
act restart
ok "still in P: forced stop allowed, marker uses the signal time" 'grep -q "^kill -9 167$" $T/kill.log && [ "$(cat $M/var/state/expected_restart)" -ge 200 ]'
unit
echo "gear.park 1" > "$T/gear"
act lab 1
ok "the Lab's driver watch is not part of this port" '[ $rc = 2 ] && grep -q "not part of EQ Engine for HMG-API" $T/out && [ ! -f $T/mount.log ]'

echo "== $SH: the boot step (HMG-API's effects change, no overlay)"
unit
echo 1 > "$T/props/sys.boot_completed"
cat > "$ST/keeper" <<S
#!/bin/sh
echo "keeper \$\$" >> $T/keeper.log
S
cat > "$ST/act" <<S
#!/bin/sh
echo "act \$*" >> $T/cpw.log
S
chmod +x "$ST/keeper" "$ST/act"
boot 40
ok "the app and audio server can load the two mod libraries, other files stay private" '[ "$(stat -c %a $M/lib)" = 711 ] && [ "$(stat -c %a $M/lib/eqe_cpwatch.so)" = 644 ] && [ "$(stat -c %a $M/lib/libaudio-resampler.so)" = 644 ] && [ "$(stat -c %a $M/lib/private)" = 700 ]'
ok "applied, as HMG-API's change" '[ "$(st state)" = applied ] && grep -q "filter is in Android.s effects list (HMG-API" $M/var/state/events.log'
ok "nothing mounted or unmounted" '[ ! -f $T/mount.log ]'
ok "the converter set (very high quality falls back to high: no tables here)" 'grep -q "^af.resampler.quality=3$" $T/setprop.log'
ok "the EQ service started" 'grep -q "startservice -n com.eqengine.app/.EqService" $T/am.log'
ok "the 48 kHz keeper started" '[ -s $T/keeper.log ]'
ok "confirmed good after the wait" '[ "$(st good)" = 1 ]'
ok "the mod's folder made passable (711) for the audio server and the CarPlay app" '[ "$(stat -c %a $M)" = 711 ] && [ "$(stat -c %a $M/var)" = 755 ]'
ok "a new install turns EQ on CarPlay on (act.sh cpwatch 1)" 'grep -q "^act cpwatch 1$" $T/cpw.log'
boot 6
ok "a second start: not a new install" '[ $(grep -c "^act cpwatch 1$" $T/cpw.log) = 1 ]'

unit
echo 1 > "$T/props/sys.boot_completed"
sed -i '/eqengine/,+2d' "$R/system/etc/audio_effects.conf"
boot 10
ok "the filter not in the effects list: refused, with why" '[ "$(st state)" = refused ] && grep -q "HMG-API has not applied the mod yet, or its audio guard" $M/var/state/events.log'
ok "refused: no keeper" '[ ! -f $T/keeper.log ]'
unit
echo 1 > "$T/props/sys.boot_completed"
mkdir -p "$M/var/state"; echo "turned off in the app" > "$M/var/state/disabled"
boot 10
ok "a start while turned off: off, no keeper, nothing mounted" '[ "$(st state)" = off ] && [ ! -f $T/keeper.log ] && [ ! -f $T/mount.log ]'
unit
echo 1 > "$T/props/sys.boot_completed"
# turned off in the app while the step runs (after its 8th sleep)
printf '#!/bin/sh\nread u r < %s/proc/uptime; u=${u%%%%.*}; echo "$((u + ${1%%%%.*})).10 50.00" > %s/proc/uptime\nn=$(cat %s/n 2>/dev/null || echo 0); n=$((n + 1)); echo $n > %s/n\n[ $n = 8 ] && echo "turned off in the app" > %s/var/state/disabled\n[ $n -ge 40 ] && kill $PPID\nexit 0\n' "$R" "$R" "$T" "$T" "$M" > "$ST/sleep"
( cd /; HMGAPI_MOD_DIR=$M EQE_TEST_ROOT=$R EQE_PROC=$R/proc EQE_GOOD_AFTER=10 EQE_KEEP_CMD="$ST/keeper" EQE_CPW_CMD="$ST/act cpwboot" \
    PATH=$ST:/usr/bin:/bin exec $SH "$M/bin/boot.sh" ) > "$T/out" 2>&1
ok "turned off while running: off, the filter attached to nothing, nothing unmounted, the converter back to 0" '[ "$(st state)" = off ] && grep -q "attached to nothing" $M/var/state/events.log && [ ! -f $T/mount.log ] && grep -q "^af.resampler.quality=0$" $T/setprop.log'

echo "== $SH: a removed mod leaves nothing behind"
unit
rm -rf "$M/var"; rm -f "$M/mod.json"
boot 5
ok "the boot step makes no var/ without mod.json" '[ ! -e $M/var ]'
act on
ok "act.sh refuses, and makes nothing" '[ $rc = 1 ] && grep -q "mod is not installed" $T/out && [ ! -e $M/var ]'
rm -rf "$M"
act keep
ok "with the folder gone: nothing made again" '[ ! -e $M ]'
unit
mkdir -p "$M/var/state"
echo 3 > "$T/sleeps"
( cd /; HMGAPI_MOD_DIR=$M EQE_TEST_ROOT=$R EQE_HMGAPID=$ST/hmgapid EQE_KEEP_ROUNDS=50 PATH=$ST:/usr/bin:/bin $SH "$M/bin/act.sh" keep ) > "$T/out" 2>&1 &
KP=$!
i=0; while [ ! -f "$M/var/state/keep.pid" ] && [ $i -lt 100 ]; do /bin/sleep 0.05; i=$((i+1)); done
rm -rf "$M"
wait $KP
ok "the keeper running when HMG-API deletes the folder: ends, makes nothing again" '[ ! -e $M ]'

echo "== $SH: settings written into the app's folder never through a link"
unit
mkdir -p "$M/var/state"
ln -s "$T/victim" "$R/data/data/com.eqengine.app/eqengine/settings/preset1.txt"
mkdir -p "$R/mnt/media_rw/usb0/EQENGINE_CURVES"
echo "0,0,0,0,0,0,0,0,0,0,0" > "$R/mnt/media_rw/usb0/EQENGINE_CURVES/user1.txt"
act curves load "$R/mnt/media_rw/usb0"
ok "a curve loaded over a link the app left: the link replaced, its target untouched" '[ ! -e $T/victim ] && [ ! -L $R/data/data/com.eqengine.app/eqengine/settings/preset1.txt ] && [ -f $R/data/data/com.eqengine.app/eqengine/settings/preset1.txt ]'

echo "== $SH: settings never written into a folder reached through a link"
unit
mkdir -p "$T/elsewhere/settings" "$R/mnt/media_rw/usb0/EQENGINE_CURVES"
echo "0,0,0,0,0,0,0,0,0,0,0" > "$R/mnt/media_rw/usb0/EQENGINE_CURVES/user1.txt"
mv "$R/data/data/com.eqengine.app/eqengine" "$T/real-eqengine"
ln -s "$T/elsewhere" "$R/data/data/com.eqengine.app/eqengine"
act curves load "$R/mnt/media_rw/usb0"
ok "the app's eqengine folder a link to another folder: nothing written there, and it says so" '[ -z "$(ls -A $T/elsewhere/settings)" ] && grep -q "cannot write the settings folder" $T/out'
rm -f "$R/data/data/com.eqengine.app/eqengine"; mv "$T/real-eqengine" "$R/data/data/com.eqengine.app/eqengine"
rm -rf "$T/elsewhere"

echo "== $SH: a file in the app's folders is copied out only when it is the app's own"
unit
A=$R/data/data/com.eqengine.app/files
SETD=$R/data/data/com.eqengine.app/eqengine/settings
mkdir -p "$A" "$R/mnt/media_rw/usb0"
echo "app log" > "$A/eqengine.log"
echo "not the app's" > "$A/eqengine.old.log"
echo "mine" > "$SETD/current.txt"
echo "not the app's" > "$SETD/preset2.txt"
# owner_of reads "ls -ld": these two show as another user's (as a file of root's or system's
# hard-linked into the app's folder keeps its own owner)
cat > "$ST/ls" <<S
#!/bin/sh
case "\$2" in
    $A/eqengine.old.log|$SETD/preset2.txt) echo "-rw-r--r-- root     root          14 2026-01-01 00:00 \${2##*/}"; exit 0 ;;
esac
exec /bin/ls "\$@"
S
chmod +x "$ST/ls"
act save "$R/mnt/media_rw/usb0" "$A" 0
O=$(ls -d "$R"/mnt/media_rw/usb0/EQENGINE/*/ 2>/dev/null | head -n 1)
ok "the app's own log and setting are copied" '[ -n "$O" ] && [ -f "$O/app.log" ] && [ -f "$O/settings_current.txt" ]'
ok "another user's file in the app's folders (a hard link) is not" '[ -n "$O" ] && [ ! -e "$O/app.old.log" ] && [ ! -e "$O/settings_preset2.txt" ]'
rm -f "$ST/ls"

echo "units ($SH): $pass passed, $fail failed"
[ $fail = 0 ]
