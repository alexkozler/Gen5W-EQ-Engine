#!/bin/bash
# eqe_shot (Screenshot to USB from the display's write-back) against a stand-in for the head
# unit's ION and write-back (fake_kernel.c), under AddressSanitizer and UBSan.
# Run from anywhere: bash tests/shot/run.sh
set -u
HERE=$(cd "$(dirname "$0")" && pwd)
SRC="$HERE/../../native/eqe_shot.c"
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
pass=0; fail=0
check() { if eval "$2"; then pass=$((pass + 1)); echo "ok   $1"; else fail=$((fail + 1)); echo "FAIL $1"; fi; }
has() { grep -q -- "$2" "$1"; }

# a test kernel's version text and its FNV-1a 64 hash, added to the known list for this build
printf 'Linux version 3.18.0-test (test@test) (gcc) #1 SMP PREEMPT\n' > "$T/version_known"
printf 'Linux version 3.18.0-other (test@test) (gcc) #2 SMP PREEMPT\n' > "$T/version_other"
HASH=$(python3 -c "
h = 0xcbf29ce484222325
for c in open('$T/version_known', 'rb').read():
    h = ((h ^ c) * 0x100000001b3) & 0xffffffffffffffff
print('0x%016x' % h)")
gcc -std=c11 -O1 -g -Wall -Wextra -Werror -fsanitize=address,undefined -fno-sanitize-recover=undefined \
    -DEQE_SHOT_FAKE "-DEQE_SHOT_EXTRA_KERNEL=${HASH}ull" -o "$T/eqe_shot" "$SRC" "$HERE/fake_kernel.c" \
    || { echo "build failed"; exit 1; }

# a /proc with three processes and the known kernel; extra fd links added per case
mkproc() {
    rm -rf "$T/proc"
    mkdir -p "$T/proc/1/fd" "$T/proc/163/fd" "$T/proc/166/fd"
    cp "$T/version_known" "$T/proc/version"
    echo "1 (init) S 0" > "$T/proc/1/stat"
    echo "163 (surfaceflinger) S 1" > "$T/proc/163/stat"
    echo "166 (mediaserver) S 1" > "$T/proc/166/stat"
    ln -s /dev/graphics/fb0 "$T/proc/163/fd/24"
    ln -s /dev/overlay "$T/proc/163/fd/105"
    ln -s /dev/scaler1 "$T/proc/163/fd/100"
    ln -s /dev/wmixer1 "$T/proc/166/fd/43"
    ln -s /dev/null "$T/proc/1/fd/0"
}

# run <case> <mode> [--check]: exit code in RC, output in OUT, the stand-in's calls in FK
run() {
    PNG="$T/out_$1.png"
    rm -f "$PNG"
    FK="$T/fk_$1.log"
    OUT="$T/stdout_$1.txt"
    : > "$FK"
    if [ "${3:-}" = --check ]; then set -- "$1" "$2" --check; else set -- "$1" "$2" "$PNG"; fi
    EQE_SHOT_PROC="$T/proc" EQE_SHOT_DEV=/dev FK_MODE="$2" FK_LOG="$FK" \
        "$T/eqe_shot" "$3" > "$OUT" 2> "$T/stderr_$1.txt"
    RC=$?
}

# the PNG against the stand-in's picture (B = x, G = y, R = x + y, each & 255)
pngcheck() {
    python3 - "$1" <<'EOF'
import sys, zlib, struct
png = open(sys.argv[1], 'rb').read()
W, H = 1920, 720
assert png[:8] == b'\x89PNG\r\n\x1a\n'
p, idat, ihdr = 8, b'', None
while p < len(png):
    n, = struct.unpack('>I', png[p:p + 4]); t = png[p + 4:p + 8]; d = png[p + 8:p + 8 + n]
    crc, = struct.unpack('>I', png[p + 8 + n:p + 12 + n])
    assert zlib.crc32(t + d) & 0xffffffff == crc, t
    if t == b'IHDR': ihdr = d
    if t == b'IDAT': idat += d
    p += 12 + n
assert struct.unpack('>IIBBBBB', ihdr) == (W, H, 8, 2, 0, 0, 0), ihdr
px = zlib.decompress(idat)
assert len(px) == H * (1 + W * 3)
for y in (0, 1, 359, 719):
    row = px[y * (1 + W * 3):(y + 1) * (1 + W * 3)]
    assert row[0] == 0
    for x in (0, 1, 255, 256, 1919):
        assert tuple(row[1 + x * 3:4 + x * 3]) == ((x + y) & 255, y & 255, x & 255), (x, y)
print('png ok')
EOF
}
FREED="end: handle_live=0 ion_open=0 wdma_open=0 share_open=0 mapped=0"

mkproc
run check ok --check
check "checks only: exit 0, the kernel named as tested, no device opened" '[ $RC = 0 ] && has "$OUT" "kernel build ${HASH#0x}: tested" && has "$OUT" "checks passed" && ! has "$FK" open'

run cap ok
check "capture: exit 0, saved" '[ $RC = 0 ] && has "$OUT" "saved $PNG"'
check "capture: ION carveout, 5595136 bytes, page aligned, uncached flags 0" 'has "$FK" "ion alloc len=5595136 align=4096 mask=0x4 flags=0"'
check "capture: one one-frame request, 1920x720, 4 bytes a pixel, the buffer's address, the rest 0" 'has "$FK" "wdma ioctl 0x9003 w=1920 h=720 fmt=12 base=0x8a400000 rest=0,0,0,0,0,0,0,0,0" && has "$FK" "wdma_calls=1"'
check "capture: everything closed and freed" 'has "$FK" "$FREED"'
check "capture: the write-back closed before the buffer is freed" '[ $(grep -n "close 60" "$FK" | cut -d: -f1) -lt $(grep -n "ion free" "$FK" | cut -d: -f1) ]'
check "capture: the PNG is the picture" 'pngcheck "$PNG" > /dev/null'
check "capture: no sanitizer report" '[ ! -s "$T/stderr_cap.txt" ]'

cp "$T/version_other" "$T/proc/version"
run unknown ok
check "another kernel build: refused (exit 2) before any device is opened, its hash said" '[ $RC = 2 ] && ! has "$FK" open && has "$OUT" "refused: this kernel build ([0-9a-f]\{16\}) has not been tested"'
run unknowncheck ok --check
check "another kernel build: --check refuses too" '[ $RC = 2 ]'
rm "$T/proc/version"
run noversion ok
check "no kernel version: refused" '[ $RC = 2 ] && ! has "$FK" open'
mkproc

ln -s /dev/video1 "$T/proc/166/fd/60"
run cam ok
check "a camera video device open: refused, no device opened, the process named" '[ $RC = 2 ] && ! has "$FK" open && has "$OUT" "pid 166 (mediaserver) has a camera video device open"'
mkproc
ln -s /dev/wdma "$T/proc/1/fd/9"
run wbusy ok
check "the write-back open elsewhere: refused" '[ $RC = 2 ] && ! has "$FK" open && has "$OUT" "has the write-back open"'
mkproc

run nowrite nowrite
check "no frame: exit 3, no file, said, freed" '[ $RC = 3 ] && [ ! -e "$PNG" ] && has "$OUT" "no frame came" && has "$FK" "$FREED"'
run late late
check "a frame on the second look: saved and right" '[ $RC = 0 ] && pngcheck "$PNG" > /dev/null'
run over overrun
check "a write past the frame: exit 4, no file, said, freed" '[ $RC = 4 ] && [ ! -e "$PNG" ] && has "$OUT" "wrote past the frame" && has "$FK" "$FREED"'
run allocf allocfail
check "no ION buffer: exit 1, the write-back never opened" '[ $RC = 1 ] && ! has "$FK" "open wdma" && has "$FK" "end: handle_live=0 ion_open=0"'
run physf physfail
check "no physical address: exit 1, freed, the write-back never opened" '[ $RC = 1 ] && ! has "$FK" "open wdma" && has "$FK" "$FREED"'
run badp badphys
check "an unusable address: exit 1, nothing sent to the write-back" '[ $RC = 1 ] && ! has "$FK" "open wdma" && has "$OUT" "not usable" && has "$FK" "$FREED"'

EQE_SHOT_PROC="$T/proc" EQE_SHOT_DEV=/dev FK_MODE=ok FK_LOG="$T/fk_nodir.log" "$T/eqe_shot" "$T/nodir/x.png" > "$T/stdout_nodir.txt" 2>&1
RC=$?
check "the stick gone (cannot write): exit 1, said, freed, no file" '[ $RC = 1 ] && has "$T/stdout_nodir.txt" "cannot write" && has "$T/fk_nodir.log" "$FREED" && [ ! -e "$T/nodir/x.png" ]'
"$T/eqe_shot" > /dev/null 2>&1; RC=$?
check "no arguments: usage, exit 1" '[ $RC = 1 ]'

echo "eqe_shot host test: $pass passed, $fail failed"
[ $fail = 0 ]
