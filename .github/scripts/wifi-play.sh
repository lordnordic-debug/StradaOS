#!/bin/bash
# 2.58 (#163): el botón de Wi-Fi de la versión de Play abre el panel de Android después de «Apagar»
API=$1; APK=$2; OUT=$3; mkdir -p $OUT
PKG=com.stradaos.launcher.debug; ACT=$PKG/com.stradaos.launcher.Main
adb wait-for-device; sleep 20
adb shell input keyevent 82
adb shell wm size 1024x600; adb shell wm density 160; sleep 5
adb install -r -g "$APK" | tail -1
adb shell svc wifi enable; sleep 12
adb shell am start -n $ACT --es prueba saltar >/dev/null; sleep 25
adb shell am start -n $ACT --es prueba idioma:es >/dev/null; sleep 8
R=$OUT/wifi.txt
top() { adb shell dumpsys activity activities | tr -d '\r' | grep -iE "topResumedActivity|mResumedActivity|ResumedActivity:" | head -2; adb shell dumpsys window | tr -d '\r' | grep -E "mCurrentFocus" | head -1; }
shot() { adb exec-out screencap -p > $OUT/$1.png; }
dump() { adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1; adb pull /data/local/tmp/ui.xml /tmp/ui.xml >/dev/null 2>&1; }
icons() { python3 - <<'P'
import re
for m in re.finditer(r'<node [^>]*>', open('/tmp/ui.xml',encoding='utf-8').read()):
    n=m.group(0); b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
    if not b or 'clickable="true"' not in n: continue
    x1,y1,x2,y2=map(int,b.groups())
    if y1<140 and 24<=x2-x1<=48 and 22<=y2-y1<=42: print((x1+x2)//2,(y1+y2)//2)
P
}
btn() { python3 - "$1" <<'P'
import re,sys
for m in re.finditer(r'<node [^>]*>', open('/tmp/ui.xml',encoding='utf-8').read()):
    n=m.group(0)
    if ' text="%s"'%sys.argv[1] in n:
        x1,y1,x2,y2=map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()); print((x1+x2)//2,(y1+y2)//2); break
P
}
wifi() { adb shell settings get global wifi_on | tr -d '\r'; }
echo "API $API · Wi-Fi al empezar: $(wifi)" | tee $R
shot 1-inicio; dump; icons > /tmp/ic.txt; echo "candidatos: $(tr '\n' ';' < /tmp/ic.txt)" | tee -a $R
found=
while read -r x y <&3; do
  adb shell input tap $x $y </dev/null; sleep 3; dump </dev/null
  if grep -q "Apagar el Wi-Fi" /tmp/ui.xml; then found="$x $y"; break; fi
  adb shell am start -n $ACT </dev/null >/dev/null; sleep 3
done 3< /tmp/ic.txt
echo "aviso «¿Apagar el Wi-Fi?»: ${found:-NO SALIÓ}" | tee -a $R; shot 2-aviso
if [ -n "$found" ]; then
  adb shell input tap $(btn Apagar); sleep 5; shot 3-despues-de-apagar
  echo "DESPUÉS DE «APAGAR»: $(top)" | tee -a $R
  dump; echo "textos: $(grep -o ' text="[^"]\+"' /tmp/ui.xml | head -12 | tr '\n' ' ')" | tee -a $R
  adb shell input keyevent 4; sleep 3; echo "AL VOLVER: $(top)" | tee -a $R; shot 4-vuelve
  adb shell svc wifi disable; sleep 6; adb shell input tap $found; sleep 5; shot 5-encender
  echo "CON EL WI-FI APAGADO, AL TOCAR: $(top)" | tee -a $R
fi
echo "proceso: $(adb shell pidof $PKG)" | tee -a $R
adb logcat -d | grep -A12 "FATAL EXCEPTION" | tee -a $R
exit 0
