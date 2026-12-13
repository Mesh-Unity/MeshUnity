#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
cd "$(dirname "$0")/.."
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
src=app/src/main/java/org/meshunity/app
sources=("$src"/{BleProfile,ContactLink,GroupInvite,GroupPacket,Wire,AudioDecClip,LyraClip,Codec2Clip,ImageClip,Voice,ReedSolomon,RadioPackets,Reliable,RadioSession,HardwareNames,PowerPolicy,Gateway,OpenDirect,LoraPlans,AirtimeBudget,BridgeText}.java
    tests/ProtocolTest.java tests/HostSessionTest.java
    tests/host/android/os/*.java tests/host/android/content/*.java tests/host/org/meshunity/app/*.java)
if [[ -n "${MESH_UNITY_ECJ_JAR:-}" ]]; then
    java -jar "$MESH_UNITY_ECJ_JAR" -11 -encoding UTF-8 -d "$work" "${sources[@]}"
else
    javac --release 11 -encoding UTF-8 -d "$work" "${sources[@]}"
fi
java -cp "$work" org.meshunity.app.ProtocolTest
