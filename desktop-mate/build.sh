#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
[[ "$(uname -s)" == Darwin ]] || { echo "Build this app on macOS."; exit 1; }
APP="$PWD/build/Orbit.app"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp Info.plist "$APP/Contents/"
cp Assets/Nova*.png "$APP/Contents/Resources/"
cp Assets/Credits.md "$APP/Contents/Resources/"
rm -f "$APP/Contents/Resources/Polybot.vrm"
if [[ "${1:-}" != "--native-only" ]]; then
  command -v npm >/dev/null || { echo "Install Node.js (22+) or build with --native-only."; exit 1; }
  (cd Web && npm install --no-audit --no-fund && npm run build)
  mkdir -p "$APP/Contents/Resources/Web"
  cp Assets/Polybot.vrm "$APP/Contents/Resources/"
  cp Web/index.html Web/dist/orbit.js "$APP/Contents/Resources/Web/"
else
  rm -rf "$APP/Contents/Resources/Web"
fi
SDK="$(xcrun --sdk macosx --show-sdk-path)"
xcrun swiftc -swift-version 5 -O -sdk "$SDK" -target arm64-apple-macos14.0 \
  Sources/*.swift -o "$APP/Contents/MacOS/Orbit" \
  -framework AppKit -framework WebKit -framework ApplicationServices \
  -framework Security -framework Network -framework ServiceManagement -framework AVFoundation -framework Carbon
codesign --force --sign - "$APP"
echo "Built $APP"
echo "Run: open \"$APP\""
