#!/bin/bash
set -eu
cd "$(dirname "$0")"
src=$PWD
mkdir -p "${BUILD_DIR:-build}"
cd "${BUILD_DIR:-build}"
if ! sha256sum -c "$src/hashes" >/dev/null 2>&1; then bash "$src/tools.sh"; fi
sha256sum -c "$src/hashes"
mkdir -p "$src/src/main/assets"
test -f "$src/src/main/assets/server.jar" || curl -fsSL --retry 2 https://github.com/Genymobile/scrcpy/releases/download/v5.1/scrcpy-server-v5.1 -o "$src/src/main/assets/server.jar"
echo "7adb82c9634e015df3b34d7eef44a2a0fde4cd2a5d302a886e438e47f15c1739  $src/src/main/assets/server.jar" | sha256sum -c -
unzip -oq aapt.zip aapt2
chmod +x aapt2
mkdir -p out
java -jar ecj.jar -17 -proc:none -d . "$src/Test.java" "$src/src/main/java/dev/luqi/link/Controls.java" "$src/src/main/java/dev/luqi/link/Peer.java" "$src/src/main/java/dev/luqi/link/VideoPipe.java" "$src/src/main/java/dev/luqi/link/Changes.java" "$src/src/main/java/dev/luqi/link/Hotspot.java" "$src/src/main/java/dev/luqi/link/Rule.java"
java -cp . dev.luqi.link.Test
cp android.jar sdk.jar
zip -qd sdk.jar "java/*" "javax/*" "org/w3c/*" "org/xml/*" "org/ietf/*"
java -jar ecj.jar -17 -proc:none -cp sdk.jar:qr.jar -d out "$src/src/main/java"
(cd out && zip -qr ../app.zip .)
java -cp r8.jar com.android.tools.r8.D8 --min-api 31 --lib android.jar app.zip qr.jar
./aapt2 compile --dir "$src/src/main/res" -o resources.zip
./aapt2 link -I android.jar --manifest "$src/src/main/AndroidManifest.xml" -A "$src/src/main/assets" -o base.apk resources.zip
zip -q base.apk classes.dex
test -e debug.p12 || keytool -genkeypair -keystore debug.p12 -alias dev -storepass android -keyalg RSA -validity 3650 -dname CN=LuLink
java -jar ecj.jar -17 -proc:none -cp sign.jar -d . "$src/Sign.java"
java -cp .:sign.jar Sign
test -s LuLink-0.3.2.apk
./aapt2 dump badging LuLink-0.3.2.apk | sed -n "1,10p"
