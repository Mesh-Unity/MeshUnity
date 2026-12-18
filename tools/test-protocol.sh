#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
cd "$(dirname "$0")/.."
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
src=app/src/main/java/org/meshunity/app
sources=("$src"/{BleProfile,ContactLink,GroupInvite,GroupPacket,Wire,AudioDecClip,LyraClip,MimiClip,Codec2Clip,ImageClip,Voice,ReedSolomon,RadioPackets,Reliable,RadioSession,HardwareNames,PowerPolicy,Gateway,OpenDirect,LoraPlans,AirtimeBudget,BridgeText,UsageHistory,Seal,PublicChannel}.java
    tests/ProtocolTest.java tests/HostSessionTest.java
    tests/host/android/os/*.java tests/host/android/content/*.java tests/host/org/meshunity/app/*.java)
compile() {
    if [[ -n "${MESH_UNITY_ECJ_JAR:-}" ]]; then
        java -jar "$MESH_UNITY_ECJ_JAR" -11 -encoding UTF-8 "$@"
    else
        javac --release 11 -encoding UTF-8 "$@"
    fi
}
# R and the Portuguese texts for tests/host/.../Text.java, from res/values-pt (see tests/gen/StringsGen.java).
compile -d "$work/gen" tests/gen/StringsGen.java
java -cp "$work/gen" StringsGen app/src/main/res/values-pt/strings.xml "$work/src"
sources+=("$work"/src/org/meshunity/app/*.java)
compile -d "$work" "${sources[@]}"
java -cp "$work" org.meshunity.app.ProtocolTest
