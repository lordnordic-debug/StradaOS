#!/bin/bash
# Capturas para la ficha de Google Play (dic. 2026), en Android 14: horizontales a 2048x1200 y verticales a 1200x2048,
# en español e inglés. Medellín de ejemplo, sin nombre de marca del carro. Lo llama capturas.sh con MODO=play.
PKG=com.stradaos.launcher.debug; ACT=$PKG/com.stradaos.launcher.Main; OUT=capturas; mkdir -p $OUT
espera() { adb wait-for-device; for i in $(seq 1 100); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 3; done; sleep 12; }
shot() { adb shell screencap -p /data/local/tmp/s.png && adb pull /data/local/tmp/s.png "$OUT/$1.png" >/dev/null; echo "captura $1"; }
go() { adb shell am start -n $ACT --es prueba "$1" >/dev/null; sleep "${2:-5}"; }
espera
adb shell settings put secure immersive_mode_confirmations confirmed
adb root; sleep 4; adb wait-for-device
adb shell sysctl -w net.ipv6.conf.all.disable_ipv6=1 >/dev/null 2>&1; adb shell sysctl -w net.ipv6.conf.default.disable_ipv6=1 >/dev/null 2>&1
adb shell wm size 2048x1200; adb shell wm density 320; sleep 6
zona() { local h=$(date -u +%H); local d=$(( $1 - 10#$h )); [ $d -gt 12 ] && d=$((d-24)); [ $d -lt -11 ] && d=$((d+24)); local z; [ $d -ge 0 ] && z="Etc/GMT-$d" || z="Etc/GMT+$((-d))"
  adb shell service call alarm 3 s16 $z >/dev/null 2>&1; adb shell setprop persist.sys.timezone $z; adb shell cmd alarm set-timezone $z >/dev/null 2>&1; adb shell date; sleep 3; }
adb shell cmd time_zone_detector set_auto_detection_enabled false >/dev/null 2>&1
adb install -r -g prueba.apk | tail -1
adb shell input keyevent 82
( while true; do adb emu geo fix -75.5680 6.2442 1495 8 26 >/dev/null 2>&1; sleep 2; done ) & GEO=$!
adb shell am start -n $ACT --es prueba saltar >/dev/null; sleep 20
if [ -s colombia.map ]; then adb push colombia.map /sdcard/Download/colombia.map | tail -1; go mapa-archivo:/sdcard/Download/colombia.map 8; fi
go idioma:es 8; go unidad:kmh 4; go tema:oscuro 6; go pref:hide_navbar=true 4; go pref:nav_app=internal 4; go demo-aceite 4; go demo-mant 4
go pref:nav_alternatives=false 3
song() { go pista-demo:Night_Drive 3; }
foto() { song; go vel:62 2; go arco-vel:62 1; sleep 10; shot $1; }
for L in pt it; do
  adb shell wm size 2048x1200; sleep 8; zona 21; go idioma:$L 9; go tema:oscuro 8; go inicio 3
  for t in mirage faro cristal; do go tema-premium:$t 10; foto $L-h-$t-oscuro; done
  go cristal:maint 4; foto $L-h-cristal-mant; go cristal:music 3
  go 'nav-ir:6.2702,-75.5660,Parque\ Explora' 25; foto $L-h-nav-cristal; go nav-salir 4
  adb shell wm size 1200x2048; sleep 10
  for t in cristal mirage; do go tema-premium:$t 10; foto $L-v-$t-oscuro; done
  zona 10; go tema:claro 8; go inicio 3; go tema-premium:arco 10; foto $L-v-arco-claro
  adb shell wm size 2048x1200; sleep 10
  for t in cristal mirage faro; do go tema-premium:$t 10; foto $L-h-$t-claro; done
done
zona 21; go tema:oscuro 8; go tema-premium:mirage 10; go obd-demo 10; sleep 45
for L in pt it; do go idioma:$L 9; go inicio 3; go obd-panel 8; shot $L-h-obdp; adb shell input keyevent 4; sleep 2; done
kill $GEO; adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime" | tail -40 > $OUT/registro.txt; ls $OUT; exit 0
