#!/bin/sh
# EQ Engine's HMG-API mod: the build step HMG-API's build-mod.sh runs last, as
#   sh hmgapi/mod/build.sh <out dir>
# with ANDROID_JAR, D8 and BT set (docs/mod-reference.md in HMG-API, "Building a mod outside this
# repo"). Builds into <out dir> what the package needs besides the mod folder's own files:
#   lib/     the filter, the converter tables and the CarPlay layer (native/build.sh with the
#            HMG-API paths and the layer's hook mode; no driver watch)
#   bin/     boot.sh, act.sh, the Lab helpers, rootd.jar (the root channel: hmgapi/rootd)
#   conf/    the md5s act.sh and the hooks check
#   app/     EQEngine.apk, built with Host.HMGAPI = true
# Env: NDK (r25c), EQE_CAR (a folder with the car's framework-res.apk to link the app against; the
# platform's android.jar if there is none), EQE_APK_KS / EQE_APK_PASS_FILE / EQE_APK_ALIAS (the
# APK's key, PKCS12: hmgapi/package.sh; a throwaway key if unset), python3 with numpy (vhq tables).
set -e
O=${1:?usage: build.sh <out dir>}
HERE=$(cd "$(dirname "$0")" && pwd)
R=$(cd "$HERE/../.." && pwd)
[ -n "$ANDROID_JAR" ] && [ -n "$D8" ] && [ -n "$BT" ] || { echo "run by HMG-API's build-mod.sh (ANDROID_JAR, D8, BT)"; exit 1; }
W=$(mktemp -d)
trap 'rm -rf "$W"' EXIT
V=/data/hmgapi/mods/eq-engine/var
mkdir -p "$O/lib" "$O/bin" "$O/conf" "$O/app"

python3 "$R/hmgapi/tools/mkicons.py" "$O/icons"

echo "== native (HMG-API paths)"
EQE_OUT=$W/native EQE_NO_DRV=1 \
EQE_FX_DEFS="-DVHQ_MARK=\"$V/state/vhq_load\" -DVHQ_LIB=\"/data/hmgapi/mods/eq-engine/lib/libaudio-resampler.so\"" \
EQE_CPW_DEFS="-DCPW_HOOK=1 -DCPW_WANT=\"$V/state/cpw_want\" -DCPW_DIR=\"$V/cpw\" -DCPE_OFF=\"$V/state/disabled\" -DCPE_CTL=\"/data/data/com.eqengine.app/eqengine/share/cp_eq.bin\"" \
    sh "$R/native/build.sh" > "$W/native.log" 2>&1 || { cat "$W/native.log"; exit 1; }
cp "$W/native/libeqengine.so" "$W/native/libaudio-resampler.so" "$W/native/eqe_cpwatch.so" "$O/lib/"
cp "$W/native/alsactl_dump" "$W/native/eqe_lab" "$W/native/eqe_shot" "$O/bin/"
for f in libaudio-resampler eqe_cpwatch; do
    set -- $(md5sum "$O/lib/$f.so")
    echo "$1" > "$O/conf/$f.md5"
done
cp "$R/pkg/bin/boot.sh" "$R/pkg/bin/act.sh" "$R/pkg/bin/host.sh" "$O/bin/"

echo "== root channel"
mkdir -p "$W/rootd"
javac --release 8 -Xlint:-options -nowarn -cp "$ANDROID_JAR" -d "$W/rootd" \
    "$R/app/src/com/eqengine/app/ActCommand.java" "$R/hmgapi/rootd/com/eqengine/app/"*.java
"$D8" --release --min-api 19 --lib "$ANDROID_JAR" --output "$W/rootd.zip" $(find "$W/rootd" -name '*.class' | sort)
cp "$W/rootd.zip" "$O/bin/rootd.jar"

echo "== app (HMG-API build)"
A=$W/app
mkdir -p "$A/classes" "$A/dex"
cp -r "$R/app" "$A/src"
grep -q 'static final boolean HMGAPI = false;' "$A/src/src/com/eqengine/app/Host.java" || { echo "Host.java: no HMGAPI switch"; exit 1; }
sed -i 's/static final boolean HMGAPI = false;/static final boolean HMGAPI = true;/' "$A/src/src/com/eqengine/app/Host.java"
FRES=${EQE_CAR:-}/framework-res.apk
[ -n "$EQE_CAR" ] && [ -f "$FRES" ] || FRES=$ANDROID_JAR
"$BT/aapt2" compile --dir "$A/src/res" -o "$A/res.zip"
"$BT/aapt2" link -I "$FRES" --manifest "$A/src/AndroidManifest.xml" --min-sdk-version 19 --target-sdk-version 19 \
    --no-auto-version --java "$A/gen" -o "$A/res.apk" "$A/res.zip"
javac --release 8 -encoding UTF-8 -Xlint:-options -nowarn -cp "$ANDROID_JAR" -d "$A/classes" $(find "$A/src/src" "$A/gen" -name '*.java' | sort)
"$D8" --min-api 19 --release --lib "$ANDROID_JAR" --output "$A/dex" $(find "$A/classes" -name '*.class' | sort)
cp "$A/res.apk" "$A/unsigned.apk"
(cd "$A/dex" && touch -d 2020-01-01T00:00:00Z classes.dex && zip -q -X "$A/unsigned.apk" classes.dex)
"$BT/zipalign" -f 4 "$A/unsigned.apk" "$A/aligned.apk"
if [ -n "$EQE_APK_KS" ]; then
    "$BT/apksigner" sign --ks "$EQE_APK_KS" --ks-type PKCS12 --ks-pass "file:$EQE_APK_PASS_FILE" --ks-key-alias "${EQE_APK_ALIAS:-hmgapi}" \
        --v1-signing-enabled true --v2-signing-enabled true --min-sdk-version 19 --out "$O/app/EQEngine.apk" "$A/aligned.apk"
else
    keytool -genkeypair -keystore "$W/throwaway.p12" -storetype pkcs12 -storepass throwaway -keypass throwaway \
        -alias throwaway -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=EQ Engine test build" > /dev/null 2>&1
    "$BT/apksigner" sign --ks "$W/throwaway.p12" --ks-pass pass:throwaway --min-sdk-version 19 \
        --out "$O/app/EQEngine.apk" "$A/aligned.apk"
    echo "  (signed with a throwaway key: set EQE_APK_KS for a real build)"
fi
rm -f "$O/app/EQEngine.apk.idsig"
"$BT/apksigner" verify --min-sdk-version 19 "$O/app/EQEngine.apk"
"$BT/aapt2" dump badging "$O/app/EQEngine.apk" | grep -q "^application-icon-240:.*res/drawable-hdpi" || { echo "missing launcher icon"; exit 1; }

echo "== licence and source"
cp "$R/LICENSE" "$O/LICENSE"
cp "$R/third_party/LICENSE-APACHE-2.0.txt" "$O/LICENSE-APACHE-2.0.txt"
cp "$R/hmgapi/SOURCE.txt" "$O/SOURCE.txt"
# the complete source of what is built here (AGPL): the commit being built (git archive: only what
# is committed, nothing untracked; the README's pictures left out), so the tree must be clean
if [ -n "$(cd "$R" && git status --porcelain)" ]; then
    echo "the tree has uncommitted or untracked files: commit them (the package carries the commit's source)"
    (cd "$R" && git status --short | head -n 20)
    exit 1
fi
mkdir -p "$O/source"
(cd "$R" && git archive --format=tar --prefix=eq-engine/ HEAD -- . ':(exclude)images') | gzip -n -9 > "$O/source/eq-engine-src.tar.gz"
