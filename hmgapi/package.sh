#!/bin/bash
# Build of EQ Engine's HMG-API mod (hmgapi/): built with our HMG-API 2.0's mod SDK,
# signed with developer-supplied keys, and plan-tested on the selected map with the car's real product id.
#   hmgapi/package.sh       ->  dist/eq-engine-<mod.json version>.zip
# Build environment: HMGAPI_SDK (the unpacked mod SDK of the HMG-API the car
# runs), ANDROID_HOME, NDK (r25c), PY_NUMPY (a python3 with numpy, for the converter tables),
# MOD_KEY (HMG-API author key, <key>.pub beside it), SIGN_KS (PKCS12), SIGN_PASS_FILE, SIGN_ALIAS
# (the APK's key), PRODUCT (ro.build.product), CAR_MAP (its map folder), STOCK (the car's stock
# /system, private: read for the md5 gates and to link the app, never copied into the package).
# Keys stay where they are: nothing of them is copied into the repo or the package.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
export HMGAPI_SDK=${HMGAPI_SDK:?Set HMGAPI_SDK to an external path}
export ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
export NDK=${NDK:-$ANDROID_HOME/ndk/25.2.9519653}
MOD_KEY=${MOD_KEY:?Set MOD_KEY to an external path}
SIGN_KS=${SIGN_KS:?Set SIGN_KS to an external path}
SIGN_PASS_FILE=${SIGN_PASS_FILE:?Set SIGN_PASS_FILE to an external path}
SIGN_ALIAS=${SIGN_ALIAS:-hmgapi}
PRODUCT=${PRODUCT:?Set PRODUCT}
CAR_MAP=${CAR_MAP:?Set CAR_MAP}
STOCK=${STOCK:?Set STOCK to an external path}
[ -f "$HMGAPI_SDK/bin/mkmodpkg.sh" ] || { echo "no HMG-API mod SDK at $HMGAPI_SDK"; exit 1; }
[ -f "$MOD_KEY" ] && [ -f "$MOD_KEY.pub" ] || { echo "no mod key $MOD_KEY (and .pub)"; exit 1; }
[ -f "$SIGN_KS" ] && [ -f "$SIGN_PASS_FILE" ] || { echo "no APK key $SIGN_KS"; exit 1; }
[ -d "$NDK" ] || { echo "no NDK at $NDK"; exit 1; }
if [ -n "${PY_NUMPY:-}" ]; then export PATH="$(dirname "$PY_NUMPY"):$PATH"; fi
python3 -c 'import numpy' 2>/dev/null || { echo "python3 has no numpy (set PY_NUMPY to one that has)"; exit 1; }
M=$ROOT/hmgapi/mod
V=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["version"])' "$M/mod.json")
ID=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["id"])' "$M/mod.json")
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
fail=0

echo "== stock gates ($STOCK)"
# what patches.json and conf/carplay.md5 expect of the car, against the car's own files
python3 - "$M" "$STOCK" "$HMGAPI_SDK/maps/$CAR_MAP/car.json" "$PRODUCT" "$W/target.json" <<'PY'
import hashlib, json, os, sys
mod, stock, car_map, product, output = sys.argv[1:]
car = json.load(open(car_map))
model, region, *_, firmware = product.split('.')
if firmware != car['firmware'] or model+'.'+region+'.' not in car['products']:
    sys.exit("product does not match the SDK map")
bad = 0
def md5(p): return hashlib.md5(open(p, 'rb').read()).hexdigest()
# HMG-API takes an "effects" change only with "stock": "any" (it merges its entries onto the file as
# found and puts the found bytes back at removal); the stock list it is made for is checked here
EFFECTS_STOCK = '4d98c1b38bd1d9eaf929d9b616c0d118'
if md5(os.path.join(stock, 'framework/framework.odex')) != car['files']['/system/framework/framework.odex']:
    sys.exit("stock framework does not match the SDK map")
for c in json.load(open(os.path.join(mod, 'patches.json')))['changes']:
    p = os.path.join(stock, c['path'][len('/system/'):])
    want = c.get('stock')
    if c['type'] == 'effects' and want == 'any': want = EFFECTS_STOCK
    got = md5(p) if os.path.isfile(p) else 'absent'
    ok = want == got
    print(('ok    ' if ok else 'FAIL  ') + '%s %s: stock gate %s, the car has %s' % (c['type'], c['path'], want, got))
    bad |= not ok
for l in open(os.path.join(mod, 'conf/carplay.md5')):
    name, want = l.split()
    path = os.path.join(stock, 'lib', name)
    if not os.path.isfile(path) or md5(path) != want:
        print("CarPlay EQ unavailable on this firmware. Runtime checks both libraries.")
        break
if bad:
    sys.exit("stock checks failed")
manifest = json.load(open(os.path.join(mod, 'mod.json')))
manifest["system"] = [dict(model=model, region=region, firmware=firmware)]
with open(output, 'w') as f:
    json.dump(manifest, f, indent=2)
    f.write(chr(10))
PY

echo "== build ($ID $V)"
B=$W/build
EQE_CAR=$( [ -f "$STOCK/framework/framework-res.apk" ] && echo "$STOCK/framework" || echo "" ) \
EQE_APK_KS=$SIGN_KS EQE_APK_PASS_FILE=$SIGN_PASS_FILE EQE_APK_ALIAS=$SIGN_ALIAS \
    sh "$HMGAPI_SDK/bin/build-mod.sh" "$M" "$B" "$W/work" > "$W/build.log" 2>&1 || { cat "$W/build.log"; exit 1; }
grep -E '^(==|mod )' "$W/build.log" | sed 's/^/  /'
. "$HMGAPI_SDK/bin/env.sh"
echo "  apk signer $("$BT/apksigner" verify --print-certs "$B/app/EQEngine.apk" 2>/dev/null | grep -m1 'SHA-256 digest' | awk '{print $NF}')"
# the package's checks of its own: the HMG-API build of the app, the layer's hook mode
unzip -p "$B/app/EQEngine.apk" classes.dex | grep -ca 'eqengine-root' > /dev/null || { echo "the APK is not the HMG-API build"; exit 1; }
strings "$B/lib/eqe_cpwatch.so" | grep -c 'loaded by EQ Engine.s HMG-API hook' > /dev/null || { echo "the CarPlay layer is not the hook build"; exit 1; }
strings "$B/lib/libeqengine.so" | grep -c '^/data/hmgapi/mods/eq-engine/var/state/vhq_load$' > /dev/null || { echo "libeqengine.so has not the HMG-API paths"; exit 1; }

echo "== checks (SDK)"
# Upstream's act.sh gives the static check four findings that aren't commands the car lacks: words
# after a ";" inside quoted messages ("...; not starting", "...; removed it", "...; restart the car"),
# and printf, which act.sh runs only where mksh's print is missing (dash, in the PC tests). Any
# other finding stops the build.
sh "$HMGAPI_SDK/bin/check-scripts.sh" "$B" > "$W/scripts.txt" 2>&1 || true
grep -v '^ok' "$W/scripts.txt" | sed "s#$B/##" | grep -vxF -e 'FAIL  bin/act.sh: not (not on the head unit)' \
    -e 'FAIL  bin/act.sh: removed (not on the head unit)' -e 'FAIL  bin/act.sh: restart (not on the head unit)' \
    -e 'FAIL  bin/act.sh: printf (not on the head unit; use print (mksh) or echo)' > "$W/scripts.bad" || true
[ -s "$W/scripts.bad" ] && { cat "$W/scripts.bad"; echo "script check failed"; exit 1; }
echo "  scripts: $(grep -c '^ok' "$W/scripts.txt") ok, 4 known findings in upstream's act.sh (quoted text, printf fallback)"
python3 "$HMGAPI_SDK/bin/check-points.py" "$M" | sed 's/^/  /'

cp "$W/target.json" "$B/mod.json"
echo "== package"
Z=$(cd "$W" && OUT="$W/out" HMGAPI_MOD_BUILD=$B sh "$HMGAPI_SDK/bin/mkmodpkg.sh" "$M" "$MOD_KEY" | tail -n 1)
[ "$(basename "$Z")" = "$ID-$V.zip" ] || { echo "wanted $ID-$V.zip, got $Z"; exit 1; }
mkdir -p "$W/v"; unzip -q "$Z" -d "$W/v"
cmp "$W/target.json" "$W/v/mod.json"
java -cp "$HMGAPI_SDK/lib/hmgapi-engine.jar" hmgapi.engine.Signing verify "$W/v" | sed 's/^/  /'
if unzip -l "$Z" | grep -qiE '\.(key|p12|jks|pem|pfx|keystore)$'; then echo "a key in the package"; exit 1; fi
# none of the car's files in the package (only md5s of them)
if [ -d "$STOCK" ]; then
    find "$STOCK" -type f -size +0 -exec md5sum {} + 2>/dev/null | cut -c1-32 | sort -u > "$W/stock.md5"
    # every file in the package, and every file inside its archives (the source, the app, the jars)
    rm -rf "$W/x"; mkdir -p "$W/x/src"
    tar -xzf "$W/v/source/eq-engine-src.tar.gz" -C "$W/x/src"
    for a in $(cd "$W/v" && find . -type f \( -name '*.apk' -o -name '*.jar' \)); do
        mkdir -p "$W/x/$a.d"; unzip -q "$W/v/$a" -d "$W/x/$a.d"
    done
    n=$(find "$W/x" -type f | wc -l)
    [ "$n" -gt 100 ] || { echo "only $n files unpacked from the package's archives"; exit 1; }
    (find "$W/v" "$W/x" -type f -size +0 -exec md5sum {} + | cut -c1-32 | sort -u) > "$W/pkg.md5"
    common=$(comm -12 "$W/stock.md5" "$W/pkg.md5")
    [ -z "$common" ] || { echo "the package holds a file the car has: $common"; exit 1; }
    echo "  no file of the car's in the package, its source, its app or its jars ($n files unpacked)"
fi

echo "== plan ($PRODUCT, $(cat "$HMGAPI_SDK/VERSION") $(cut -c1-8 "$HMGAPI_SDK/BUILD"))"
set +u   # lib.sh's own variables
. "$HMGAPI_SDK/test/lib.sh"
plan_test "$W/v" > "$W/plan-all.txt"
grep -c '^ok' "$W/plan-all.txt" | sed 's/^/  every map its "system" names: /; s/$/ checks ok/'
grep -E '^(FAIL|skip)' "$W/plan-all.txt" | sed 's/^/  /' || true
grep -q '^FAIL' "$W/plan-all.txt" && fail=1
R=$W/unit
if plan_unit "$CAR_MAP" "$PRODUCT" "$W/v"; then
    check "$PRODUCT: no problems in the plan" "" "$(plan_problems)"
    check "$PRODUCT: $ID's \"system\" takes this unit" "" "$(plan_system "$W/v" || true)"
    check "$PRODUCT: HMG-API uses the car's map" "" "$(printf '%s\n' "$out" | grep '^hooks are off' || true)"
    check "$PRODUCT: the hook point is mapped" "" "$(plan_unmapped "$W/v" framework.Runtime.loadLibrary)"
    check "$PRODUCT: $ID's hooks load" "" "$(printf '%s\n' "$out" | grep "^hooks *$ID won't load" || true)"
    check "$PRODUCT: the boot service runs as root" "1" "$(printf '%s\n' "$out" | grep -c "^service  $ID/boot as root," || true)"
    check "$PRODUCT: the root channel runs as root" "1" "$(printf '%s\n' "$out" | grep -c "^service  $ID/root as root," || true)"
fi
printf '%s\n' "$out" > "$W/plan-target.txt"
# the same unit with the car's own files where EQ Engine's changes go (the stand-ins above are a line
# of text each): every change must plan as it will apply on the car
if [ -d "$STOCK" ] && [ -d "$R/system" ]; then
    for f in etc/audio_effects.conf lib/libCarPlayAndroid.so lib/libCarPlayAudio.so; do
        [ -f "$STOCK/$f" ] || continue
        mkdir -p "$R/system/$(dirname $f)"; cp "$STOCK/$f" "$R/system/$f"
    done
    rm -f "$R/system/lib/soundfx/libeqengine.so" "$R/system/lib/libaudio-resampler.so" "$R/system/lib/eqe_cpwatch.so"
    plan_eng plan
    printf '%s\n' "$out" > "$W/plan-target-stock.txt"
    check "$PRODUCT, the car's files: no problems at all in the plan" "" "$(printf '%s\n' "$out" | sed -n '/^nothing changed: /,$p')"
    for p in /system/lib/soundfx/libeqengine.so /system/etc/audio_effects.conf /system/lib/libaudio-resampler.so /system/lib/eqe_cpwatch.so; do
        check "$PRODUCT, the car's files: $p is in the plan" "1" "$(printf '%s\n' "$out" | grep -c "^change   $p \\[eq-engine\\]" || true)"
    done
    cat "$W/plan-target-stock.txt" >> "$W/plan-target.txt"
fi
[ "$fail" = 0 ] || { echo "plan test failed"; cat "$W/plan-target.txt"; exit 1; }
set -u

mkdir -p "$ROOT/dist"
cp "$Z" "$ROOT/dist/"
cp "$W/plan-target.txt" "$ROOT/dist/$ID-$V.plan.txt"
echo "== dist/$ID-$V.zip"
echo "  sha256 $(sha256sum "$ROOT/dist/$ID-$V.zip" | cut -d' ' -f1)"
