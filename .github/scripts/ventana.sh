#!/bin/bash
# Waze/Maps en el lugar del mapa (MapWin, 2.53) dentro de StradaOS Prueba, en un emulador con ventanas libres encendidas:
# se abre, se acomoda al mover el panel de Cristal, se esconde con los diálogos y los Ajustes, vuelve y cambia con el botón
# redondo; en los demás temas no debe aparecer. Con Android 14 y 16 se repite con la ventana SIEMPRE encima, como en Samsung
# (encima/Encima.java). $1 = API, $2 = carpeta de salida
API=${1%%.*}; OUT=$2; mkdir -p "$OUT"   # 37.0 → 37
P=com.stradaos.launcher.debug; A=$P/com.stradaos.launcher.Main; MAPS=com.google.android.apps.maps
[ "$API" = 29 ] && MAPS=com.android.settings   # el Maps viejo de esa imagen se cierra por memoria
espera() { adb wait-for-device; for i in $(seq 1 100); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 3; done; sleep 12; }
foto() { sleep "${2:-1}"; adb exec-out screencap -p > "$OUT/$1.png"; echo "== $1"; }
go() { adb shell am start -n $A --es prueba "$1" >/dev/null; sleep "${2:-4}"; }
hook() { adb shell am start -n $A --es prueba "$1" >/dev/null; sleep "${2:-5}"; }
espera
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0
adb root; sleep 3; adb reboot; sleep 10; espera
adb root; sleep 4; adb wait-for-device
adb shell wm size ${TAM:-1280x720}; adb shell wm density ${DPI:-200}; sleep 3
adb install -r -g app-prueba.apk | tail -1
adb shell pm grant $MAPS android.permission.ACCESS_FINE_LOCATION 2>/dev/null
adb shell pm grant $MAPS android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell input keyevent 82; adb logcat -c
( while true; do adb emu geo fix -74.0836 4.6533 >/dev/null 2>&1; sleep 2; done ) &
GEO=$!
adb logcat -v time -s StradaVentana:I StradaCristal:I ActivityManager:E > "$OUT/registro-completo.txt" &
RC=$!
estado() { adb logcat -d -s StradaVentana:I | tr -d '\r' | grep 'estado ' | tail -1 | sed 's/.*estado //'; }
marco() { adb shell dumpsys window windows | tr -d '\r' | grep -A40 "Window{.*$MAPS/" | grep -oE "(mFrame|frame)=(Rect\()?\[?[0-9-]+, ?[0-9-]+[^ ]*( - [0-9-]+, [0-9-]+)?" | head -1; }
# r3: ¿quedó sacada por la esquina de abajo a la derecha (pantalla de 1280 x 720)?
esq() { marco | grep -qE "=(Rect\()?\[?1[12][0-9][0-9], ?[67][0-9][0-9]"; }
arriba() { adb shell dumpsys activity activities | tr -d '\r' | grep -E "ResumedActivity" | head -1 | grep -oE "[a-z.]+/[A-Za-z.]+" | head -1; }
paso() { hook ventana:info 3; foto "$1" 1; echo "$1 | $(estado) | app: $(marco) | arriba: $(arriba)" | tee -a "$OUT/resumen.txt"; }
vivo() { adb shell pidof $P >/dev/null || echo "CIERRE en $1" | tee -a "$OUT/resumen.txt"; }
boton() { B=$(estado | grep -oE "boton=[0-9]+,[0-9]+" | cut -d= -f2); adb shell input tap ${B%,*} ${B#*,}; sleep "${1:-6}"; }
# ¿La ventana está de verdad donde StradaOS la pidió? (izquierda y derecha, con 20 px de margen)
cuadra() {
  hook ventana:info 3
  local H=$(estado | grep -oE "hueco=\[[0-9-]+,[0-9-]+\]\[[0-9-]+,[0-9-]+\]" | grep -oE "[0-9-]+" | tr '\n' ' ') M=$(marco | sed 's/Rect(//; s/ - /,/' | grep -oE "[0-9-]+" | tr '\n' ' ')
  local r=$(python3 -c "
h='$H'.split(); m='$M'.split()
print('BIEN' if len(h)==4 and len(m)==4 and abs(int(h[0])-int(m[0]))<=20 and abs(int(h[2])-int(m[2]))<=20 else 'FALLA')")
  echo "$r | $1 | pedido: $H| está: $M| $(estado | grep -oE 'tareas=[^ ]*')" | tee -a "$OUT/cuadra.txt"; foto "$1" 1
}
lados() { go cristal:der+ 5; cuadra "$1-derecha"; go cristal:ocultar+ 5; cuadra "$1-oculto"; go cristal:mostrar 4; go cristal:izq+ 5; cuadra "$1-izquierda"; }
numero() { adb shell dumpsys activity activities | tr -d '\r' | grep -E "Task(Record)?\{" | grep "$MAPS" | grep -oE "#[0-9]+" | head -1 | tr -d '#'; }
pila() { adb shell am stack list 2>/dev/null | tr -d '\r' | grep -B6 "$MAPS" | grep -oE "(RootTask|Stack) id=[0-9]+" | tail -1 | grep -oE "[0-9]+"; }
cerrar() { local n=$(pila); echo "cerrar $MAPS: pila $n, tarea $(numero)"; adb shell am stack remove "${n:-$(numero)}" 2>&1 | head -2; sleep 3
  local q=$(numero); if [ -n "$q" ]; then echo "no se cerró (tarea $q): por la fuerza"; adb shell am force-stop $MAPS; fi; sleep "${1:-4}"; }   # como la X de la ventana
# deja a la vista la app (o nuestro mapa, con «false»), como la vería el usuario
deja() { for k in 1 2 3; do hook ventana:info 3; estado | grep -q "quiere=$1 abierta=$1" && return; boton 8; done; echo "no quedó quiere=$1: $(estado)" | tee -a "$OUT/cuadra.txt"; }
go saltar 20; go idioma:es 5; go tema:oscuro 5
go tema-premium:cristal 10; go inicio 8; go pista-demo:Noches_de_carretera 4
foto c00-antes 1
go ventana:app=$MAPS 16; paso c01-abierta
go cristal:ocultar+ 5; paso c02-panel-oculto
go cristal:der+ 5; paso c03-panel-derecha
go cristal:izq+ 5; paso c04-panel-izquierda
hook ventana:info 3; boton 5; paso c05-boton-a-nuestro-mapa
hook ventana:info 3; boton 7; paso c06-boton-a-la-app
go ventana:elegir 4; foto c07-elegir 1; echo "c07 | $(estado)" >> "$OUT/resumen.txt"; adb shell input keyevent 4; sleep 4; paso c08-elegir-atras
go ajustes:8 5; foto c09-ajustes 1; go inicio 4; paso c10-vuelve-de-ajustes
go cajon 4; foto c11-cajon 1; go inicio 4; paso c12-vuelve-del-cajon
adb shell am start -a android.settings.SOUND_SETTINGS >/dev/null; sleep 6; adb shell am start -n $A >/dev/null; sleep 6; paso c13-vuelve-de-otra-app
go ventana:boton=0.5,0.9 4; paso c14-boton-movido
go tema:claro 7; paso c15-claro; go tema:oscuro 6
vivo cristal
# vertical (pantalla girada)
adb shell wm size ${TAMV:-720x1280}; sleep 8; paso v1-vertical; boton 5; paso v2-vertical-nuestro; hook ventana:info 3; boton 6; paso v3-vertical-app
adb shell wm size ${TAM:-1280x720}; sleep 8; paso v4-horizontal
# solo en Cristal: en los demás temas, ni ventana ni botón ni ajuste
for t in tema-gratis:1 tema-premium:aurora tema-premium:cards tema-premium:mirage; do
  n=$(echo $t | sed 's/tema-gratis:1/clasico/; s/tema-premium://')
  go $t 10; go inicio 3; paso t-$n; vivo $n
done
go ajustes:7 5; foto t-ajustes-sin-opcion 1; go inicio 3
go tema-premium:cristal 10; go inicio 5; paso t-cristal-otra-vez
# se abre sola al volver a encender StradaOS
adb shell am force-stop $P; sleep 2; adb shell am start -n $A >/dev/null; sleep 16; paso z1-al-abrir
adb shell am force-stop $P; adb shell am force-stop $MAPS; adb shell am start -n $A >/dev/null; sleep 20; paso z2-al-abrir-sin-la-app
# 16 dic. (r2, S23 Ultra y Huawei): después de cerrar Maps una vez, la ventana ya no seguía al panel
go ventana:boton=0.5,0.9 3; go ventana:flota=-1 3
lados g1-cerrada-y-reabierta
cerrar; hook ventana:info 3; echo "tras la X | $(estado)" | tee -a "$OUT/cuadra.txt"
deja true
lados g2-cerrada-con-la-x
# abierta por fuera de StradaOS (sin su número): avisa, y al cerrarla y volver a abrirla queda bien
go ventana:olvida 3; go ventana:cambiar 5; go ventana:cambiar 8; foto g3-sin-numero 0; hook ventana:info 3; echo "sin número | $(estado)" | tee -a "$OUT/cuadra.txt"
adb logcat -d -s StradaVentana:I | grep -q "aviso: hay que cerrarla" && echo "BIEN | avisa que hay que cerrarla" | tee -a "$OUT/cuadra.txt" || echo "FALLA | no avisó" | tee -a "$OUT/cuadra.txt"
cerrar; hook ventana:info 3
deja true
lados g4-recuperada
echo "cuadran: $(grep -c ^BIEN "$OUT/cuadra.txt") · fallan: $(grep -c ^FALLA "$OUT/cuadra.txt")" | tee -a "$OUT/resumen.txt"
vivo g
corto() { adb shell dumpsys activity activities | tr -d '\r' | grep -E "^ +\* Task\{" | grep -E "$MAPS|stradaos" | head -1 | grep -q stradaos && echo nuestro || echo app; }
# 2.54 r2 (comprador de Cristal con una TS10 / UIS7862): marca que NO está en la lista (flota=0) y la ventana siempre
# encima. Se abre Ajustes, el cajón o un diálogo SIN tocar nada más: la app no debe quedar a la vista. Antes del arreglo
# StradaOS la daba por escondida (Android no avisa) y solo se corregía con el siguiente toque.
if [ "$API" -ge 31 ] && [ "$API" -lt 35 ] && [ -f encima.jar ]; then
  adb push encima.jar /data/local/tmp/encima.jar >/dev/null
  adb shell "CLASSPATH=/data/local/tmp/encima.jar nohup app_process / Encima $MAPS > /data/local/tmp/encima-ts10.txt 2>&1 &" &
  sleep 5
  go ventana:boton=0.5,0.9 3; go ventana:flota=0 3
  # primero como la 2.53 (debe reproducir el fallo: «ANTES»; no cuenta en cuadra.txt) y después con el arreglo
  go ventana:arreglo=0 3; deja true; paso t-antes-app
  go ajustes:8 6; foto t-antes-ajustes 0; echo "ANTES (2.53) | TS10 ajustes sin tocar: arriba $(corto) | app: $(marco)" | tee -a "$OUT/resumen.txt"
  go inicio 5; go ventana:arreglo=1 3; go ventana:flota=0 3; deja true; paso t0-ts10-app
  ts10() { r=$(corto); m=$(marco); v=FALLA; esq && v="BIEN (esquina)"; [ "$v" = FALLA ] && [ "$r" = nuestro ] && v=BIEN; echo "$v | TS10 $1 sin tocar: arriba $r | app: $m | $(adb logcat -d -s StradaVentana:I | tr -d '\r' | grep -E 'escondida|sigue' | tail -1 | sed 's/.*StradaVentana: //')" | tee -a "$OUT/cuadra.txt"; }
  for k in 1 2 3; do
    go ajustes:8 6; foto t$k-ts10-ajustes 0; ts10 "ajustes $k"
    go inicio 5; deja true
  done
  go cajon 5; foto t4-ts10-cajon 0; ts10 cajón; go inicio 5; deja true
  go ventana:elegir 5; foto t5-ts10-dialogo 0; ts10 diálogo; adb shell input keyevent 4; sleep 5; deja true
  hook ventana:info 3; echo "TS10 al final | $(estado)" | tee -a "$OUT/resumen.txt"
  adb shell cat /data/local/tmp/encima-ts10.txt | tr -d '\r' | sort | uniq -c > "$OUT/encima-ts10.txt"
  adb shell pkill -f Encima; sleep 2
  go ventana:flota=-1 3
fi
# 2.54 r2: una marca fuera de la lista y SIN ventana siempre encima (como un emulador normal): sigue escondiéndose igual
if [ "$API" -ge 29 ] && [ "$API" -lt 35 ]; then
  go ventana:flota=0 3; deja true
  go ajustes:8 6; foto n1-normal-ajustes 0; r=$(corto); v=FALLA; esq && v="BIEN (esquina)"; [ "$v" = FALLA ] && [ "$r" = nuestro ] && v=BIEN
  echo "$v | normal ajustes sin tocar: arriba $r | app: $(marco)" | tee -a "$OUT/cuadra.txt"
  go cajon 5; foto n1b-normal-cajon 0; v=FALLA; esq && v="BIEN (esquina)"; [ "$v" = FALLA ] && [ "$(corto)" = nuestro ] && v=BIEN; echo "$v | normal cajón sin tocar | app: $(marco)" | tee -a "$OUT/cuadra.txt"
  go inicio 5; deja true; cuadra n2-normal-vuelve
  go ventana:flota=-1 3
fi
# como en Samsung: la ventana siempre encima
if [ "$API" -ge 34 ] && [ -f encima.jar ]; then
  adb push encima.jar /data/local/tmp/encima.jar >/dev/null
  adb shell "CLASSPATH=/data/local/tmp/encima.jar nohup app_process / Encima $MAPS > /data/local/tmp/encima.txt 2>&1 &" &
  sleep 5
  go ventana:flota=0 3; hook ventana:info 3; paso f0-encima
  hook ventana:info 3; boton 5; paso f1-antes-del-arreglo         # así lo vio Andrés: Maps sigue encima
  hook ventana:info 3; B=$(estado | grep -oE "boton=[0-9]+,[0-9]+" | cut -d= -f2); adb shell input tap 60 640; sleep 5; paso f2-aprende-con-un-toque
  go inicio 4
  hook ventana:info 3; boton 6; paso f3-vuelve-la-app
  go ventana:flota=1 3   # en Android 14 no siempre lo aprende solo: sin esto no se probaba la forma de Samsung
  # 12 cambios seguidos con el botón, sin nada más de por medio
  hook ventana:info 3; B=$(estado | grep -oE "boton=[0-9]+,[0-9]+" | cut -d= -f2); A0=$(corto); ok=0
  for k in $(seq 1 12); do
    adb logcat -c; adb shell input tap ${B%,*} ${B#*,}; sleep 9; A1=$(corto)   # el emulador tarda ~5 s en volver a armar la pantalla
    if [ "$A1" != "$A0" ]; then ok=$((ok+1)); else echo "cambio $k no pasó ($A0): $(adb logcat -d -s StradaVentana:I | tr -d '\r' | grep StradaVentana: | sed 's/.*StradaVentana: //' | tr '\n' ';')" | tee -a "$OUT/resumen.txt"; fi
    A0=$A1
  done
  echo "cambios seguidos bien: $ok de 12" | tee -a "$OUT/resumen.txt"
  deja true; lados f-encima
  # último recurso: sacarla por la esquina
  go ventana:esquina 4; foto f-esquina 0; echo "esquina | app: $(marco) | $(adb logcat -d -s StradaVentana:I | tr -d '\r' | grep -E "escondida|sigue" | tail -2 | sed 's/.*StradaVentana: //' | tr '\n' ';')" | tee -a "$OUT/resumen.txt"
  deja true; cuadra f-vuelve-de-la-esquina
  # con un diálogo abierto, la app no lo puede tapar
  go ventana:elegir 5; foto f-dialogo 0; echo "$( { [ "$(corto)" = nuestro ] || marco | grep -qE "=\[1[12][0-9][0-9],"; } && echo BIEN || echo FALLA) | diálogo a la vista" | tee -a "$OUT/cuadra.txt"; adb shell input keyevent 4; sleep 5; deja true
  echo "cuadran (al final): $(grep -c ^BIEN "$OUT/cuadra.txt") · fallan: $(grep -c ^FALLA "$OUT/cuadra.txt")" | tee -a "$OUT/resumen.txt"
  adb shell screenrecord --time-limit 22 /data/local/tmp/f.mp4 & V=$!
  sleep 2; hook ventana:info 2; boton 4; hook ventana:info 2; boton 5; wait $V
  adb pull /data/local/tmp/f.mp4 "$OUT/f-cambios.mp4" >/dev/null 2>&1
  paso f4-app; hook ventana:info 3; boton 5; paso f5-nuestro-mapa; hook ventana:info 3; boton 6; paso f6-la-app
  go ventana:elegir 4; foto f7-elegir 1; adb shell input keyevent 4; sleep 5; paso f8-elegir-atras
  go ajustes:8 5; foto f9-ajustes 1; go inicio 5; paso f10-vuelve-de-ajustes
  hook ventana:info 3; boton 5; adb shell am force-stop $MAPS; sleep 2; hook ventana:info 3; boton 9; paso f11-la-cerraron
  hook ventana:info 3; adb shell input tap 47 470; sleep 7; foto f12-otra-app 1; echo "f12 | arriba: $(arriba)" | tee -a "$OUT/resumen.txt"
  adb shell input keyevent 4; sleep 2; adb shell am start -n $A >/dev/null; sleep 8; paso f13-vuelve-de-otra-app
  adb shell cat /data/local/tmp/encima.txt | tr -d '\r' | sort | uniq -c > "$OUT/encima.txt"
  adb shell pkill -f Encima
fi
go ventana:app= 5; paso z3-sin-app
kill $GEO $RC
# «no responde»: por qué, y qué estaba haciendo el hilo principal
adb shell 'for f in /data/anr/anr_*; do echo "== $f"; grep -m1 -A1 "Subject" $f; grep -m1 -A32 "\"main\" prio" $f; done' 2>/dev/null | tr -d '\r' > "$OUT/no-responde.txt"
grep -h "Subject" "$OUT/no-responde.txt" | head -8 | tee -a "$OUT/resumen.txt"
adb logcat -d -s StradaVentana:I | tr -d '\r' > "$OUT/registro.txt"
adb logcat -d -v brief | grep -E "AndroidRuntime|FATAL" | head -40 > "$OUT/cierres.txt"
cat "$OUT/cierres.txt"
exit 0
