#!/bin/bash
# 2.58 (#163): el botón de Wi-Fi de la versión de Play abre el panel de Android de una vez; y busca congelamientos (ANR)
API=$1; APK=$2; OUT=$3; mkdir -p $OUT
PKG=com.stradaos.launcher.debug; ACT=$PKG/com.stradaos.launcher.Main; R=$OUT/wifi.txt
adb wait-for-device; sleep 20; adb root; sleep 4; adb wait-for-device
adb shell input keyevent 82; adb shell wm size 1024x600; adb shell wm density 160; sleep 5
adb install -r -g "$APK" | tail -1
adb shell svc wifi enable; sleep 12
adb shell am start -n $ACT --es prueba saltar >/dev/null; sleep 25
adb shell am start -n $ACT --es prueba idioma:es >/dev/null; sleep 10
foco() { adb shell dumpsys window | tr -d '\r' | grep -E "mCurrentFocus" | head -1 | grep -oE "[A-Za-z.]*(Panel|Main|Not Responding|Internet|Settings)[A-Za-z.]*[^}]*" | head -1; }
shot() { adb exec-out screencap -p > $OUT/$1.png; }
case $API in 34) X=732;Y=26;; 35) X=713;Y=28;; *) X=726;Y=30;; esac
echo "API $API" > $R; shot 0-inicio
for n in 1 2 3 4 5; do
  for st in enable disable; do
    adb shell svc wifi $st; sleep 6
    adb shell input tap $X $Y; sleep 5
    echo "vuelta $n · Wi-Fi $st · al tocar: $(foco)" >> $R; [ $n = 1 ] && shot "1-$st"
    if adb shell dumpsys window | grep -q "Not Responding"; then shot "anr-$n-$st"; adb shell input keyevent 4; sleep 8; fi
    adb shell input keyevent 4; sleep 3
    echo "   al volver: $(foco) · carga $(adb shell cat /proc/loadavg | cut -d' ' -f1-3)" >> $R
  done
done
adb logcat -d | grep -E "ANR in|Reason:|FATAL EXCEPTION|Load:|CPU usage|Skipped [0-9]+ frames" | tail -60 >> $R
for f in $(adb shell ls /data/anr 2>/dev/null | tr -d '\r'); do echo "== $f" >> $OUT/anr.txt; adb shell cat /data/anr/$f | tr -d '\r' | awk '/^Subject/||/"main"/{p=60} p-->0' >> $OUT/anr.txt; done
cat $R; exit 0
