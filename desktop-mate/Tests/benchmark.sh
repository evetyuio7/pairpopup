#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build
xcrun swiftc -swift-version 5 Sources/Guardrails.swift Tests/PolicyTests.swift -o build/PolicyTests
build/PolicyTests
export ORBIT_CPU_REPORT="$PWD/build/CPU.md"
rm -f "$ORBIT_CPU_REPORT"
build/Orbit.app/Contents/MacOS/Orbit --orbit-benchmark
test -s "$ORBIT_CPU_REPORT"
