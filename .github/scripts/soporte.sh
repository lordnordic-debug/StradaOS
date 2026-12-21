#!/bin/bash
# 2.54, bloque de soporte: ventana tardía, OBD que se reconecta solo, caja de apps, Bluetooth NWD y exportador.
# Uso: soporte.sh API APK_NUEVO APK_ANTES CARPETA_APPS SALIDA PARTE (1 = caja de apps, 2 = lo demás)
API=$1; APK=$2; OLD=$3; APPS=$4; OUT=${5:?falta la carpeta}; mkdir -p "$OUT"; R=$OUT/resumen.txt; : > $R
PKG=com.stradaos.launcher.debug; ACT=$PKG/com.stradaos.launcher.Main; HERE=$(dirname "$0")
say() { echo "$*" | tee -a $R; }
PART=$6
adb() { timeout 90 "$(which adb)" "$@"; }     # nada se queda esperando para siempre
adb wait-for-device
for i in $(seq 1 100); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ] && break; sleep 3; done
sleep 15; adb shell input keyevent 82 || true
if [ "$API" -ge 18 ]; then adb shell wm size 1024x600; adb shell wm density 160
else adb shell am display-size 1024x600; adb shell am display-density 160; fi
# con la pantalla apagada el emulador viejo duerme el procesador y adb se queda colgado: se le pide que siga despierto
[ "$API" -lt 28 ] && { adb root >/dev/null 2>&1; sleep 4; adb wait-for-device; adb shell 'echo strada > /sys/power/wake_lock' 2>&1 | head -1; }
adb shell svc power stayon true     # si la pantalla se apaga sola, las teclas de apagar y prender quedan al revés
sleep 5
G=""; [ "$API" -ge 23 ] && G="-g"
inst() { for t in 1 2 3; do timeout 180 adb install -r $G "$1" 2>&1 | grep -q Success && return 0; sleep 5; done; say "FALLA: no se instaló $1"; }
pid() { local p=$(adb shell ps 2>/dev/null | tr -d '\r' | awk -v p=$PKG '$NF==p {print $2}' | head -1); [ -z "$p" ] && p=$(adb shell ps -A 2>/dev/null | tr -d '\r' | awk -v p=$PKG '$NF==p {print $2}' | head -1); echo "$p"; }
shot() {
  rm -f /tmp/shot.png; mkdir -p /tmp/emushot
  adb shell screencap -p /data/local/tmp/s.png >/dev/null 2>&1 && adb pull /data/local/tmp/s.png /tmp/shot.png >/dev/null 2>&1
  if [ ! -s /tmp/shot.png ] || [ "$(stat -c %s /tmp/shot.png)" -lt 15000 ]; then
    adb emu screenrecord screenshot /tmp/emushot >/dev/null 2>&1; sleep 2
    f=$(ls -t /tmp/emushot/*.png 2>/dev/null | head -1); [ -n "$f" ] && cp "$f" /tmp/shot.png
  fi
  [ -s /tmp/shot.png ] && cp /tmp/shot.png "$OUT/$1.png"
}
go() { adb shell am start -n $ACT --es prueba "$1" >/dev/null 2>&1; sleep "${2:-4}"; }
back() { adb shell input keyevent 4; sleep 2; }
logn() { adb logcat -d -v time 2>/dev/null | tr -d '\r'; }
cuenta() { logn | grep "$1" | grep -c -- "$2"; }
# espera hasta $3 s a que la cuenta de «$2» en la etiqueta $1 pase de $4; anota cuánto tardó
espera() { local t=0; while [ $t -lt $3 ]; do [ "$(cuenta "$1" "$2")" -gt "$4" ] && { echo $t; return 0; }; sleep 2; t=$((t+2)); done; echo no; return 1; }
# en Android 4.2 el emulador entero se congela con la pantalla apagada: se mandan solo los avisos que recibe la app
apagar() { [ "$API" -lt 19 ] && { adb shell am broadcast -a android.intent.action.SCREEN_OFF >/dev/null; sleep 3; return; }; if [ "$API" -ge 20 ]; then adb shell input keyevent 223; else adb shell input keyevent 26; fi; sleep 3; }
prender() { [ "$API" -lt 19 ] && { adb shell am broadcast -a android.intent.action.SCREEN_ON | tail -1 | grep -qi 'completed' || say "  aviso SCREEN_ON no permitido"; sleep 1; return; }; if [ "$API" -ge 20 ]; then adb shell input keyevent 224; else adb shell input keyevent 26; fi; sleep 1; adb shell input keyevent 82; }

if [ "$PART" = 1 ]; then
# ════ 1. caja de apps: antes y después, con muchas apps ════
n=0; for f in "$APPS"/*.apk; do timeout 120 adb install -r "$f" >/dev/null 2>&1 && n=$((n+1)); done; say "apps de relleno instaladas: $n"
medir() {   # nombre, apk
  inst "$2"; adb shell am start -n $ACT --es prueba saltar >/dev/null; sleep 35
  go idioma:es 5; adb shell am force-stop $PKG; sleep 2; adb logcat -c
  adb shell am start -n $ACT >/dev/null; sleep 9; go cajon 5; shot c-$1-primera; back
  sleep 12
  for k in 1 2 3; do go cajon 4; [ $k = 1 ] && for j in 1 2 3 4; do adb shell input swipe 500 500 500 120 120; sleep 0.4; done; back; go inicio 1; done
  logn | grep StradaMide | sed "s/.*StradaMide[^:]*: /$1 · /" | tee -a $R
  say "$1 · cuadros perdidos: $(logn | grep -o 'Skipped [0-9]* frames' | awk '{s+=$2} END {print s+0}')"
}
medir antes "$OLD"
medir ahora "$APK"
for c in "4 0" "4 1" "4 2" "5 1" "7 1" "8 0" "8 1" "8 2"; do set -- $c
  go pref:drawer_cols=$1 3; go pref:drawer_icon=$2 3; go cajon 4; shot c-col$1-ico$2; back; done
go pref:drawer_cols= 3; go pref:drawer_icon= 3; go cajon 4; shot c-auto; back
go cajon-tamano 4; shot c-ventana; back; back
for p in 4 5 6; do go ajustes:$p 4; for j in 1 2 3 4 5 6; do adb shell input swipe 600 520 600 120 300; sleep 1; done; shot c-ajustes-$p; done
go idioma:de 5; go cajon 4; shot c-aleman; back; go cajon-tamano 4; shot c-aleman-ventana; back; back; go idioma:es 5
go tema:claro 5; go cajon 4; shot c-claro; back; go tema:oscuro 5
go elegir:0 4; shot c-elegir; back; go ocultas 4; shot c-ocultas; back
# una app que se quita con la caja cerrada: la lista se pone al día
adb uninstall com.relleno.a1 >/dev/null; sleep 3; go cajon 4; shot c-sin-a1; back
if [ "$API" -ge 18 ]; then adb shell wm size 600x1024; else adb shell am display-size 600x1024; fi; sleep 8
go cajon 4; shot c-vertical; back; go cajon-tamano 4; shot c-vertical-ventana; back; back
if [ "$API" -ge 18 ]; then adb shell wm size 1024x600; else adb shell am display-size 1024x600; fi; sleep 8
else
inst "$APK"; adb shell am start -n $ACT --es prueba saltar >/dev/null; sleep 35; go idioma:es 5
# ════ 2. ventana que se pide tarde ════
go inicio 3; a=$(pid); adb logcat -c; go obd-ventana-tarde 7; b=$(pid)
if [ -n "$a" ] && [ "$a" = "$b" ] && [ "$(cuenta StradaOS 'ventana tarde: bien')" -ge 1 ]; then say "BIEN ventana tarde ($a)"; else say "FALLA ventana tarde ($a→$b)"; fi
adb shell am start -n $ACT >/dev/null; sleep 8

# ════ 3. OBD que se reconecta solo ════
echo multi > /tmp/elm-mode; rm -f /tmp/elm-log.jsonl
sim() { python3 -u $HERE/elm327sim.py > "$OUT/elm.txt" 2>&1 & SIM=$!; sleep 2; }
sim; adb logcat -c
go obd-addr:tcp:10.0.2.2:35000 3; t=$(espera StradaOBD conectado: 40 0); say "OBD conectado al principio: $t s"
c=$(cuenta StradaOBD conectado:); go obd-matar 3; apagar; prender
t=$(espera StradaOBD conectado: 30 $c); [ "$t" != no ] && say "BIEN la radio cerró el servicio y la pantalla despertó: $t s" || say "FALLA tras cerrar el servicio"
go inicio 3; c=$(cuenta StradaOBD conectado:); go obd-colgar 5
t=$(espera StradaOBD conectado: 130 $c); [ "$t" != no ] && say "BIEN conexión colgada: volvió en $t s" || say "FALLA conexión colgada"
say "  reinicios por colgada: $(cuenta StradaOBD 'se reinicia')"
logn | grep StradaOBD > "$OUT/obd-log.txt"; sleep 45; say "  líneas de error tras volver: $(cuenta StradaOBD 'error:')"
kill $SIM; sleep 60; c=$(cuenta StradaOBD conectado:); say "  sin escáner 60 s: $(cuenta StradaOBD 'error:') errores"
sim; apagar; prender; t=$(espera StradaOBD conectado: 30 $c); [ "$t" != no ] && say "BIEN vuelve el escáner y se enciende la pantalla: $t s" || say "FALLA vuelve el escáner"
go inicio 3; n1=$(wc -l < /tmp/elm-log.jsonl); sleep 5; n2=$(wc -l < /tmp/elm-log.jsonl); say "  consultas en 5 s: $((n2-n1))"
[ $((n2-n1)) -gt 5 ] && say "BIEN sigue leyendo" || say "FALLA no está leyendo"
go pref:obd_autostart=false 4; go obd-matar 4; adb logcat -c; m1=$(wc -l < /tmp/elm-log.jsonl); apagar; prender; sleep 70
m2=$(wc -l < /tmp/elm-log.jsonl); say "  consultas al escáner con el arranque apagado: $((m2-m1))"; logn | grep StradaOBD | tee -a $R
[ "$(cuenta StradaOBD conectado:)" = 0 ] && [ $m1 = $m2 ] && say "BIEN con el arranque apagado no se enciende" || say "FALLA se encendió con el arranque apagado"
go pref:obd_autostart=true 3; go obd-off 3; adb logcat -c; apagar; prender; sleep 10
[ "$(cuenta StradaOBD conectado:)" = 0 ] && say "BIEN apagado a mano no se enciende" || say "FALLA se encendió apagado a mano"
kill $SIM 2>/dev/null

# ════ 4. Bluetooth NWD, avisos de Z-Link y exportador ════
go inicio 3
adb shell am broadcast -a com.bt.ACTION_AVRCP_ESTABLISHED >/dev/null 2>&1
adb shell am broadcast -a com.bt.ACTION_AVRCP_MUSIC_ID3 --es extra_avrcp_id3_title Cancion_NWD --es extra_avrcp_id3_artist Artista_NWD >/dev/null 2>&1
adb shell am broadcast -a com.zjinnova.zlink --es status CONNECTED --es phoneMode carplay_wireless >/dev/null 2>&1; sleep 3
shot n-cancion; go diag-reproductor 4; shot n-diag
for j in 1 2; do adb shell input swipe 500 420 500 150 400; sleep 1; shot n-diag-$j; done; back
adb shell am broadcast -a com.bt.ACTION_AVRCP_RELEASE >/dev/null 2>&1; sleep 3; shot n-suelta
revisar() {   # nombre, carpeta
  local z=$(adb shell ls $2/ 2>/dev/null | tr -d '\r' | grep 'apps-bluetooth.*\.zip$' | head -1)
  adb shell ls -l $2/ | tr -d '\r' | grep apps-bluetooth | tee -a $R
  adb pull "$2/$z" /tmp/$1.zip >/dev/null 2>&1
  if python3 -c "import sys, zipfile; z=zipfile.ZipFile(sys.argv[1]); assert z.testzip() is None; print(len(z.namelist()), 'archivos; último', z.namelist()[-1])" /tmp/$1.zip 2>&1 | tail -1 | tee -a $R | grep -q final.txt; then say "BIEN exportador ($1)"; else say "FALLA exportador ($1)"; fi
}
D=/sdcard/StradaDiag; [ "$API" -ge 29 ] && D=/sdcard/Android/data/$PKG/files/StradaDiag
go exportar-bt-todas 5; for i in $(seq 1 40); do adb shell ls $D/ 2>/dev/null | tr -d '\r' | grep -q '\.zip$' && break; sleep 3; done; sleep 2; shot n-exportado
revisar memoria $D; back
tocar() {   # toca lo primero que diga $1
  adb shell uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1; adb pull /data/local/tmp/ui.xml /tmp/ui.xml >/dev/null 2>&1
  local xy=$(python3 - "$1" <<'PY'
import re, sys
x = open('/tmp/ui.xml', encoding='utf-8').read()
for m in re.finditer(r'<node [^>]*>', x):
    n = m.group(0); t = re.search(r' text="([^"]*)"', n)
    if t and re.search(sys.argv[1], t.group(1), re.I):
        a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups()); print((a + c) // 2, (b + d) // 2); break
PY
); [ -n "$xy" ] && adb shell input tap $xy || say "  no se encontró «$1»"; sleep 4; }
if [ "$API" -ge 29 ]; then    # Android 10+: por el selector de archivos, como lo hace el usuario
  go exportar-bt 4; tocar 'Todas las de Bluetooth'; shot n-selector; tocar '^(save|guardar)$'; sleep 25; shot n-selector-listo
  revisar selector /sdcard/Download; back
fi
fi

logn | grep -E "FATAL EXCEPTION|AndroidRuntime" | tail -40 > "$OUT/cierres.txt"
grep -q "com.stradaos" "$OUT/cierres.txt" && say "FALLA hubo un cierre (cierres.txt)"
adb shell cat /sdcard/StradaDiag/fallos.txt 2>/dev/null | tail -60 > "$OUT/fallos.txt"
cat $R; ! grep -q FALLA $R
