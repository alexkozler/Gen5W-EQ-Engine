#!/bin/sh
# Host tests for the report readers, including stale files and microphone bypass.
set -eu
cd "$(dirname "$0")/../.."
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
[ "$(grep -c '^        report_carplay | safe$' pkg/bin/act.sh)" = 2 ]
sed -n '/^safe() {/,/^}/p; /^report_carplay() (/,/^)/p' pkg/bin/act.sh > "$T/readers"
. "$T/readers"
CPW_D=$T
cp_pid() { echo 123; }
cpw_in() { [ "$1" = 123 ]; }
[ "$(report_carplay)" = "CarPlay watch mapped, awaiting status" ]
snapshot() {
    cat > "$T/status.123" <<STATUS
pid=123
since_s=45
main=s2 card=0 device=2 dir=out rate=44100 ch=2 state=open calls=91
eq=$1
eq_buffers=$2
s1=card=0 device=2 dir=out rate=48000 ch=2 state=$3 calls=90
s2=card=0 device=2 dir=out rate=44100 ch=2 state=open calls=91
STATUS
    report_carplay | safe
}
prefix="CarPlay pid=123 since_s=45"
[ "$(snapshot 'processing s1' 17 open)" = "$prefix stream=s1 pcm_hz=48000 eq=processing eq_buffers=17" ]
[ "$(snapshot 'processing s1 (dry: the microphone is open)' 20 open)" = "$prefix stream=s1 pcm_hz=48000 eq=dry eq_buffers=20" ]
[ "$(snapshot 'untouched s2: not music' 0 open)" = "$prefix stream=s2 pcm_hz=44100 eq=untouched eq_buffers=0" ]
[ "$(snapshot 'processing s1' 20 closed)" = "$prefix stream=s1 pcm_hz=? eq=processing eq_buffers=20" ]
[ "$(snapshot 'idle: waiting' 'private' open)" = "$prefix stream=- pcm_hz=? eq=idle eq_buffers=?" ]
echo pid=124 > "$T/status.123"
[ "$(report_carplay)" = 'CarPlay status PID mismatch' ]
cpw_in() { return 1; }
[ "$(report_carplay)" = 'CarPlay watch not mapped' ]
cp_pid() { return 1; }
[ "$(report_carplay)" = 'CarPlay app not running' ]
echo "CarPlay diagnostics passed"
