fetch(){ curl -fsSL --retry 1 "$2" -o "$1" || exit 1; }
m=https://repo.maven.apache.org/maven2
g=https://dl.google.com/dl/android/maven2/com/android/tools
fetch ecj.jar $m/org/eclipse/jdt/ecj/3.40.0/ecj-3.40.0.jar &
fetch qr.jar $m/com/google/zxing/core/3.5.3/core-3.5.3.jar &
fetch android.jar https://raw.githubusercontent.com/Sable/android-platforms/master/android-36/android.jar &
fetch r8.jar $g/r8/8.7.18/r8-8.7.18.jar &
fetch aapt.zip $g/build/aapt2/8.7.3-12006047/aapt2-8.7.3-12006047-linux.jar &
fetch sign.jar $g/build/apksig/8.7.3/apksig-8.7.3.jar &
wait; ls -lh
