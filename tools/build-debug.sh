#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_SDK_ROOT:?Configure ANDROID_SDK_ROOT}"
android_jar="$ANDROID_SDK_ROOT/platforms/android-35/android.jar"
build_tools="$ANDROID_SDK_ROOT/build-tools/35.0.0"
project="$PWD"
zxing="$project/app/libs/zxing-core-3.5.3.jar"
build_dir="$(mktemp -d)"
trap 'rm -rf "$build_dir"' EXIT
mkdir -p "$build_dir"/{generated,classes,dex,apk/lib} dist
"$build_tools/aapt2" compile --dir app/src/main/res -o "$build_dir/resources.zip"
"$build_tools/aapt2" link -I "$android_jar" --manifest app/src/main/AndroidManifest.xml \
    --java "$build_dir/generated" --version-code 100 --version-name 'Build 100' \
    -o "$build_dir/resources.apk" "$build_dir/resources.zip"
mapfile -t sources < <(find app/src/main/java "$build_dir/generated" -name '*.java' | sort)
if [[ -n "${MESH_UNITY_ECJ_JAR:-}" ]]; then
    # ECJ on a JRE uses java.base, java.xml and other runtime modules directly.
    # The SDK also contains stubs for those packages, so keep only platform types here.
    cp "$android_jar" "$build_dir/android-api.jar"
    zip -dq "$build_dir/android-api.jar" 'java/*' 'javax/*' 'org/w3c/*' 'org/xml/sax/*' 'org/ietf/*'
    java -jar "$MESH_UNITY_ECJ_JAR" -nowarn -11 -encoding UTF-8 -classpath "$build_dir/android-api.jar:$zxing" -d "$build_dir/classes" "${sources[@]}"
else
    javac --release 11 -encoding UTF-8 -classpath "$android_jar:$zxing" -d "$build_dir/classes" "${sources[@]}"
fi
mapfile -t classes < <(find "$build_dir/classes" -name '*.class' | sort)
"$build_tools/d8" --min-api 26 --lib "$android_jar" --output "$build_dir/dex" "${classes[@]}" "$zxing"
cp "$build_dir/resources.apk" "$build_dir/unsigned.apk"
(cd "$build_dir/dex" && zip -q "$build_dir/unsigned.apk" classes*.dex)
(cd "$build_dir/apk" && zip -qr "$build_dir/unsigned.apk" lib)
"$build_tools/zipalign" -f 4 "$build_dir/unsigned.apk" "$build_dir/aligned.apk"
keyfile="${MESH_UNITY_DEBUG_KEY:-$project/dist/debug.jks}"
if [[ ! -f "$keyfile" ]]; then
    keytool -genkeypair -storetype JKS -keystore "$keyfile" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Android Debug,O=Android,C=US'
fi
"$build_tools/apksigner" sign --ks "$keyfile" --ks-pass pass:android --key-pass pass:android \
    --v4-signing-enabled false --out dist/Mesh-Unity-debug.apk "$build_dir/aligned.apk"
"$build_tools/apksigner" verify --verbose dist/Mesh-Unity-debug.apk
