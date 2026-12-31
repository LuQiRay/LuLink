#!/bin/bash
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p ios/ADB ios/Notices
curl -fLsS --retry 3 https://codeload.github.com/lionlggnd/ADBClient-iOS/tar.gz/31057ba6defd0d1a7454503e662f49b05ef21c2a |tar xz -C "$tmp" --strip-components=1
cp "$tmp"/ADBClient/Core/{AdbConnection,AdbStream,AdbMessage,AdbKeyStore,SyncClient}.swift ios/ADB/
cp "$tmp"/ADBClient/Native/{AdbNative.c,AdbNative.h,ADBClient-Bridging-Header.h} ios/ADB/
cp "$tmp"/LICENSE ios/Notices/ADB-GPL-3.txt
cp "$tmp"/THIRD_PARTY_NOTICES.md ios/Notices/ADB-Notices.txt
cp LICENSE-Apache-2.0 ios/Notices/scrcpy-Apache-2.txt
curl -fLsS --retry 3 https://github.com/Genymobile/scrcpy/releases/download/v5.1/scrcpy-server-v5.1 -o ios/lulink.bin
echo "7adb82c9634e015df3b34d7eef44a2a0fde4cd2a5d302a886e438e47f15c1739  ios/lulink.bin" |shasum -a 256 -c -
if [ ! -f Vendor/boringssl/lib/libssl.a ]; then
  mkdir "$tmp/ssl"
  curl -fsSL --retry 3 https://codeload.github.com/google/boringssl/tar.gz/698c3e8957d90731def1633e5ffe3445385e04d4 |tar xz -C "$tmp/ssl" --strip-components=1
  cmake -S "$tmp/ssl" -B "$tmp/b" -DCMAKE_SYSTEM_NAME=iOS -DCMAKE_OSX_SYSROOT=iphoneos -DCMAKE_OSX_ARCHITECTURES=arm64 -DCMAKE_OSX_DEPLOYMENT_TARGET=17.0 -DCMAKE_BUILD_TYPE=Release -DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY -DCMAKE_MACOSX_BUNDLE=OFF -DBUILD_TESTING=OFF
  cmake --build "$tmp/b" --target ssl --config Release -j "$(sysctl -n hw.ncpu)"
  mkdir -p Vendor/boringssl/lib
  cp -R "$tmp/ssl/include" Vendor/boringssl/
  cp "$tmp/ssl/LICENSE" Vendor/boringssl/license.txt
  find "$tmp/b" \( -name libcrypto.a -o -name libssl.a \) -exec cp {} Vendor/boringssl/lib/ \;
fi
cp Vendor/boringssl/license.txt ios/Notices/BoringSSL.txt
