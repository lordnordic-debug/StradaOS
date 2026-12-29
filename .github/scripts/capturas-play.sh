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
L=${MODO#play-}
[ $L = pt ] && LL="Pneus novos" || LL="Pneumatici nuovi"
# clima real de Medellín (bajado aquí, por si el emulador no llega) y el mantenimiento de ejemplo en su idioma
for i in 1 2 3 4 5; do curl -fsS -m 20 "https://api.open-meteo.com/v1/forecast?latitude=6.2442&longitude=-75.568&current=temperature_2m,weather_code,is_day,apparent_temperature,relative_humidity_2m,wind_speed_10m&hourly=temperature_2m,weather_code,precipitation_probability,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=5&timezone=auto" -o w.json && break; sleep 15; done
ls -la w.json; python3 -c "import json,time;print(json.dumps({'at':int(time.time()*1000)-60000,'lat':6.2442,'lon':-75.568,'f':False,'data':json.load(open('w.json'))}))" > weather_cache.json
adb shell am force-stop $PKG; sleep 2; D=/data/data/$PKG; adb push weather_cache.json /data/local/tmp/ >/dev/null
adb shell "cp /data/local/tmp/weather_cache.json $D/files/weather_cache.json; chown \$(stat -c %u:%g $D/files) $D/files/weather_cache.json; chmod 600 $D/files/weather_cache.json; restorecon $D/files/weather_cache.json; sed -i 's/Llantas nuevas/$LL/' $D/shared_prefs/launcher.xml; ls -la $D/files/weather_cache.json; grep -c '$LL' $D/shared_prefs/launcher.xml"
adb shell am start -n $ACT --es prueba inicio >/dev/null; sleep 25
  adb shell wm size 2048x1200; sleep 8; zona 21; go idioma:$L 9; go tema:oscuro 8; go inicio 3
  for t in mirage faro cristal; do go tema-premium:$t 10; foto $L-h-$t-oscuro; done
  go cristal:maint 4; foto $L-h-cristal-mant; go cristal:music 3
  go 'nav-ir:6.2702,-75.5660,Parque\ Explora' 25; foto $L-h-nav-cristal; go nav-salir 4
  adb shell wm size 1200x2048; sleep 10
  for t in cristal mirage; do go tema-premium:$t 10; foto $L-v-$t-oscuro; done
  zona 10; go tema:claro 8; go inicio 3; go tema-premium:arco 10; foto $L-v-arco-claro
  adb shell wm size 2048x1200; sleep 10
  for t in cristal mirage faro; do go tema-premium:$t 10; foto $L-h-$t-claro; done
kill $GEO; adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime" | tail -40 > $OUT/registro.txt; ls $OUT; exit 0
