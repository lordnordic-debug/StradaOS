#!/usr/bin/env bash
# UI smoke test on an Android emulator only. Opens the main screens through the debug test
# hooks, captures a screenshot of each and fails if the app crashes.
#
# Usage: scripts/emulator-smoke.sh [serial] [apk] [output-dir]
# Default serial: emulator-5554
set -euo pipefail

SERIAL="${1:-emulator-5554}"
APK="${2:-}"
OUT="${3:-build/emulator-smoke}"
PKG=com.stradaos.launcher.debug
ACT="$PKG/com.stradaos.launcher.Main"
ADB=(adb -s "$SERIAL")

if [ -z "$APK" ]; then
    APK=$(ls -t app/build/outputs/apk/debug/*.apk | head -1)
fi

# Safety: never touch a physical device (the TV incident).
if [ "$("${ADB[@]}" shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r')" != "1" ]; then
    echo "Refusing to run: $SERIAL is not an emulator." >&2
    exit 2
fi

mkdir -p "$OUT"
echo "Device: $SERIAL · APK: $APK"
"${ADB[@]}" wait-for-device
for _ in $(seq 1 120); do
    [ "$("${ADB[@]}" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
    sleep 2
done

"${ADB[@]}" install -r -g "$APK" >/dev/null
"${ADB[@]}" shell wm size 1024x600 >/dev/null 2>&1 || true
"${ADB[@]}" shell wm density 160 >/dev/null 2>&1 || true
"${ADB[@]}" logcat -c

shot() {
    local name=$1
    "${ADB[@]}" shell screencap -p /data/local/tmp/_smoke.png >/dev/null 2>&1
    "${ADB[@]}" pull /data/local/tmp/_smoke.png "$OUT/$name.png" >/dev/null 2>&1 || true
    if [ ! -s "$OUT/$name.png" ]; then
        echo "FAIL: no screenshot for $name" >&2
        return 1
    fi
    local size
    size=$(wc -c < "$OUT/$name.png" | tr -d ' ')
    if [ "$size" -lt 15000 ]; then
        echo "FAIL: $name looks blank ($size bytes)" >&2
        return 1
    fi
    echo "  $name ($size bytes)"
}

go() {
    local hook=$1 name=$2 wait=${3:-6}
    "${ADB[@]}" shell am start -n "$ACT" --es prueba "$hook" >/dev/null 2>&1 || true
    sleep "$wait"
    shot "$name"
}

echo "Screens:"
go saltar 01-home 10
go boton:3 02-dock-menu
go elegir:3 03-pick-app
go cajon 04-app-drawer 8
go ajustes:2 05-settings-look 8
go ajustes:4 06-settings-vehicle 8
go pista-demo 07-now-playing 5
go diag-mapa 08-map-diagnostics 5
go sim:3 09-sim-wide 5
go diseno:lateral 10-side-dock 6
go diseno:base 11-back-to-base 5
go inicio 12-home-again 8

sleep 2
echo "Crashes:"
if "${ADB[@]}" logcat -d 2>/dev/null | grep -E 'FATAL EXCEPTION|Process: com\.stradaos\.launcher' | head -20; then
    echo "FAIL: the app crashed (see above)." >&2
    exit 1
fi

RESUMED=$("${ADB[@]}" shell dumpsys activity activities 2>/dev/null | grep -m1 -E 'topResumedActivity|mResumedActivity' || true)
case "$RESUMED" in
    *"$PKG"*) echo "OK: $RESUMED" ;;
    *)
        FOCUS=$("${ADB[@]}" shell dumpsys window 2>/dev/null | grep -m1 'mCurrentFocus' || true)
        case "$FOCUS" in
            *"$PKG"*) echo "OK: $FOCUS" ;;
            *) echo "FAIL: app is not on top: $RESUMED $FOCUS" >&2; exit 1 ;;
        esac
        ;;
esac
echo "All screens captured in $OUT"
