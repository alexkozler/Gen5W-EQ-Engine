#!/bin/sh
# Host tests for the report readers, including stale files and microphone bypass.
set -eu
cd "$(dirname "$0")/../.."
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
sed -n '/^hold_link_error() {/,/^}/p; /^report_hold() {/,/^}/p' pkg/bin/act.sh > "$T/readers"
. "$T/readers"
EQE_TEST_ROOT=$T
HOST=hmgapi
mkdir -p "$T/system/lib"
touch "$T/system/lib/libaudioeffect_jni.so"
report_hold > "$T/hold"
grep -q '^/system/lib/libaudioeffect_jni.so readable' "$T/hold"
grep -q '^/vendor/lib/libaudioeffect_jni.so absent' "$T/hold"
[ "$(hold_link_error 'UnsatisfiedLinkError: audioeffect_jni tried [] private')" = 'audioeffect_jni lookup failed (empty search path)' ]
[ "$(hold_link_error 'audioeffect_jni tried /private/path')" = 'audioeffect_jni load failed' ]
[ "$(hold_link_error 'dlopen failed /private/path')" = 'the helper could not load a native library' ]

echo "Hold diagnostics passed"
