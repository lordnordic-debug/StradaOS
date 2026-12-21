#!/bin/bash
# Crea N apps de mentira (solo nombre e ícono grande) para llenar la caja de apps. Uso: apps-relleno.sh N CARPETA
set -e
N=$1; OUT=${2:?falta la carpeta}; mkdir -p "$OUT"
SDK=${ANDROID_HOME:-$ANDROID_SDK_ROOT}; BT=$(ls -d $SDK/build-tools/* | sort -V | tail -1); JAR=$(ls -d $SDK/platforms/android-3* | sort -V | tail -1)/android.jar
pip install -q pillow 2>/dev/null || pip install -q --break-system-packages pillow
W=$(mktemp -d); keytool -genkeypair -keystore $W/k.jks -storepass relleno -keypass relleno -alias a -keyalg RSA -keysize 2048 -validity 3650 -dname CN=relleno 2>/dev/null
for i in $(seq 1 $N); do
  d=$W/$i; mkdir -p $d/res/values $d/res/drawable-nodpi
  python3 - "$i" "$d/res/drawable-nodpi/icono.png" <<'PY'
import sys, colorsys, random
from PIL import Image, ImageDraw
i = int(sys.argv[1]); random.seed(i)
c = tuple(int(x * 255) for x in colorsys.hsv_to_rgb((i * 0.618) % 1, 0.7, 0.9))
im = Image.new('RGBA', (432, 432)); d = ImageDraw.Draw(im)
d.rounded_rectangle((8, 8, 424, 424), 96, fill=c)
for _ in range(60):
    x, y, r = random.randint(40, 390), random.randint(40, 390), random.randint(5, 40)
    d.ellipse((x - r, y - r, x + r, y + r), fill=tuple(random.randint(0, 255) for _ in range(3)) + (255,))
im.save(sys.argv[2])
PY
  nombre="App $i"; [ $((i % 9)) = 0 ] && nombre="Aplicación de nombre larguísimo número $i"
  echo "<resources><string name=\"n\">$nombre</string></resources>" > $d/res/values/s.xml
  cat > $d/AndroidManifest.xml <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.relleno.a$i" android:versionCode="1" android:versionName="1">
<uses-sdk android:minSdkVersion="14" android:targetSdkVersion="28"/>
<application android:hasCode="false" android:label="@string/n" android:icon="@drawable/icono"><activity android:name="android.app.Activity" android:exported="true">
<intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>
X
  $BT/aapt2 compile --dir $d/res -o $d/r.zip
  $BT/aapt2 link -o $d/a.apk -I $JAR --manifest $d/AndroidManifest.xml $d/r.zip
  $BT/apksigner sign --ks $W/k.jks --ks-pass pass:relleno --min-sdk-version 14 --v4-signing-enabled false --out "$OUT/a$i.apk" $d/a.apk
done
ls "$OUT" | wc -l
