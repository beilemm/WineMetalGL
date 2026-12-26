#!/usr/bin/env bash
# Builds the iOS core, the GL bridge and the Fabric mod jar.
#   ios-bridge/scripts/build.sh      (run from anywhere, needs macOS + Xcode, cmake, ninja, JDK 21+)
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
OUT="$ROOT/ios-bridge/out"
WORK="$ROOT/build/ios-bridge"
LOADER_VERSION=${LOADER_VERSION:-0.20.1}
MOD_VERSION=$(sed -n 's/.*"version": *"\([^"]*\)".*/\1/p' "$ROOT/ios-bridge/mod/fabric.mod.json" | head -1)
JAR_NAME="winemetalgl-ios-legacy-$(echo "$MOD_VERSION" | tr '.-' '__').jar"
rm -rf "$OUT" "$WORK"; mkdir -p "$OUT" "$WORK/libs" "$WORK/classes" "$WORK/jar/natives"

echo "== 1/3 iOS core (libwinemetalgl.dylib)"
cmake -S "$ROOT" -B "$ROOT/build/iphoneos-release" -G Ninja -DCMAKE_SYSTEM_NAME=iOS \
    -DCMAKE_OSX_SYSROOT=iphoneos -DCMAKE_BUILD_TYPE=Release -DWMGL_IOS_TESTS=OFF
cmake --build "$ROOT/build/iphoneos-release" --target winemetalgl_core
CORE="$ROOT/build/iphoneos-release/libwinemetalgl.dylib"

echo "== 2/3 GL bridge (libwinemetalgl_gl.dylib)"
cmake -S "$ROOT/ios-bridge" -B "$WORK/bridge" -G Ninja -DCMAKE_SYSTEM_NAME=iOS \
    -DCMAKE_OSX_SYSROOT=iphoneos -DCMAKE_BUILD_TYPE=Release -DWMGL_CORE_DYLIB="$CORE"
cmake --build "$WORK/bridge"
BRIDGE="$WORK/bridge/libwinemetalgl_gl.dylib"
test "$(lipo -archs "$BRIDGE")" = arm64
echo "exported GL functions: $(nm -gU "$BRIDGE" | awk '{print $3}' | grep -c '^_gl')"
otool -L "$BRIDGE"
cp "$CORE" "$WORK/jar/natives/libwinemetalgl.dylib"
cp "$BRIDGE" "$WORK/jar/natives/libwinemetalgl_gl.dylib"
codesign --force --sign - "$WORK/jar/natives/libwinemetalgl.dylib"
codesign --force --sign - "$WORK/jar/natives/libwinemetalgl_gl.dylib"

echo "== 3/3 Fabric mod jar"
curl -fsSL -o "$WORK/libs/fabric-loader.jar" \
    "https://maven.fabricmc.net/net/fabricmc/fabric-loader/$LOADER_VERSION/fabric-loader-$LOADER_VERSION.jar"
curl -fsSL -o "$WORK/libs/mixin-metadata.xml" \
    "https://maven.fabricmc.net/net/fabricmc/sponge-mixin/maven-metadata.xml"
MIXIN_VERSION=$(sed -n 's:.*<release>\(.*\)</release>.*:\1:p' "$WORK/libs/mixin-metadata.xml" | head -1)
curl -fsSL -o "$WORK/libs/sponge-mixin.jar" \
    "https://maven.fabricmc.net/net/fabricmc/sponge-mixin/$MIXIN_VERSION/sponge-mixin-$MIXIN_VERSION.jar"
javac --release 8 -Xlint:-options -proc:none -cp "$WORK/libs/fabric-loader.jar:$WORK/libs/sponge-mixin.jar" \
    -d "$WORK/classes" $(find "$ROOT/ios-bridge/mod/src" -name '*.java')
cp -R "$WORK/classes/." "$WORK/jar/"
cp "$ROOT/ios-bridge/mod/fabric.mod.json" "$ROOT/ios-bridge/mod/winemetalgl_ios.mixins.json" "$WORK/jar/"
(cd "$WORK/jar" && jar cf "$OUT/$JAR_NAME" .)
# Java agent: shader packs see MC_OS_WINDOWS instead of MC_OS_MAC
bash "$ROOT/Game Specific Patched Files/Minecraft (Java Edition)/build-agent.sh" "$OUT/wmgl-shader-os.jar"
cp "$WORK/jar/natives/libwinemetalgl_gl.dylib" "$WORK/jar/natives/libwinemetalgl.dylib" "$OUT/"
echo "jar: $JAR_NAME"
ls -l "$OUT"
