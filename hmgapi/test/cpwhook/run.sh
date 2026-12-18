#!/bin/sh
# The CarPlay layer as the HMG-API mod builds it (CPW_HOOK: loaded by the mod's hook after the app's
# own libCarPlayAndroid.so, nothing laid over it), on the PC with native/cpwtest's stand-ins for the
# car's libraries; AddressSanitizer and UndefinedBehaviorSanitizer as there.
#   sh hmgapi/test/cpwhook/run.sh
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
N=$HERE/../../../native
CT=$N/cpwtest
O=$(mktemp -d)
trap 'rm -rf "$O"' EXIT
mkdir -p $O/lib $O/app $O/notes $O/notes2 $O/share
SAN="-fsanitize=address,undefined -fno-sanitize-recover=undefined -fno-omit-frame-pointer"
CF="-std=gnu11 -O1 -g -Wall -Wextra -Werror -Wno-sign-compare -fPIC"
NOW="-Wl,-z,now -Wl,-z,relro"
gcc $CF $SAN -shared -o $O/lib/libtinyalsa.so $CT/fake_tinyalsa.c
gcc $CF $SAN -shared $NOW -I$N -o $O/lib/libCarPlayAudio.so $HERE/test_audio.c -L$O/lib -ltinyalsa -lm
gcc $CF $SAN -shared $NOW -DNEEDS_AUDIO -Wl,--no-as-needed -o $O/app/libCarPlayAndroid.so $CT/fake_cpandroid.c -L$O/lib -lCarPlayAudio
W="-shared -fvisibility=hidden -DCPW_HOOK=1 -DCPW_WANT=\"$O/share/cpw_want\" -DCPW_WINDOW_MS=300 -DCPW_TICK_MS=100 -DCPE_TICK_MS=20 -I$N/../tests"
gcc $CF $SAN $W -DCPW_DIR="\"$O/notes\"" -DCPE_CTL="\"$O/share/cp_eq.bin\"" -DCPE_OFF="\"$O/share/disabled\"" \
    -o $O/eqe_cpwatch.so $N/cpwatch.c -ldl -lpthread -lm
gcc $CF $SAN $W -DCPW_DIR="\"$O/notes2\"" -DCPE_CTL="\"$O/share/cp_eq.bin\"" -DCPE_OFF="\"$O/share/disabled\"" \
    -o $O/eqe_cpwatch2.so $N/cpwatch.c -ldl -lpthread -lm
gcc $CF $SAN -o $O/test_hook $HERE/test_hook.c -ldl
export ASAN_OPTIONS=detect_leaks=0
export LD_LIBRARY_PATH=$O/lib
pass=0; fail=0
ok() { if eval "$2"; then pass=$((pass+1)); echo "  ok   $1"; else fail=$((fail+1)); echo "  FAIL $1"; fi; }

export CPE_TEST_CTL=$O/share/cp_eq.bin CPW_TEST_WANT=$O/share/cpw_want
echo "1 fixture 1000" > "$CPW_TEST_WANT"
echo "== the layer loaded by the hook after the app's own library"
$O/test_hook $O/app/libCarPlayAndroid.so $O/eqe_cpwatch.so 1.2 || fail=$((fail+1))
L=$(ls $O/notes/cpw_*.log 2>/dev/null | head -n 1)
[ -n "$L" ] && cat "$L"
ok "one log, named by the process" "[ -n '$L' ] && [ -f '$L' ]"
ok "it says the hook loaded it, after the app's library" "grep -q \"loaded by EQ Engine's HMG-API hook after the app loaded libCarPlayAndroid.so\" '$L'"
ok "its first line says how it was loaded, and nothing of a library laid over the app's" "head -n 1 '$L' | grep -q \"(loaded by HMG-API's hook beside libCarPlayAndroid.so)\" && ! grep -qE 'in place of|factory library: /|copy' '$L'"
ok "the audio library's four TinyALSA imports are watched, the table read-only again" "grep -q 'libCarPlayAudio.so: 4 of 4 TinyALSA imports watched (pcm_open pcm_close pcm_write pcm_read), the table read-only again\$' '$L'"
ok "the writes were seen through the layer" "grep -qE 'pcm_open|opened|stream' '$L'"

echo "== the hook in a process without the app's library"
$O/test_hook - $O/eqe_cpwatch2.so 0 || fail=$((fail+1))
L2=$(ls $O/notes2/cpw_*.log 2>/dev/null | head -n 1)
[ -n "$L2" ] && cat "$L2"
ok "nothing watched, and it says why" "grep -q \"loaded by EQ Engine's HMG-API hook (HMG-API\" '$L2' && grep -q 'the factory CarPlay libraries are not loaded in this process: nothing is watched' '$L2'"
ok "no import touched" "! grep -q 'imports watched' '$L2'"
echo "cpwhook: $pass passed, $fail failed"
[ $fail = 0 ]
