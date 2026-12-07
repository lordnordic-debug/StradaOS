#!/usr/bin/env bash
# Instala el SDK de Android necesario para compilar StradaOS sin Android Studio.
# Uso: ./scripts/setup-android-sdk.sh [ruta-del-sdk]
set -euo pipefail

case "$(uname -s)" in
    Darwin) platform="mac"; default_sdk="$HOME/Library/Android/sdk" ;;
    Linux)  platform="linux"; default_sdk="$HOME/Android/Sdk" ;;
    *) echo "Sistema no soportado: $(uname -s). Instala el SDK a mano y define ANDROID_HOME." >&2; exit 1 ;;
esac

SDK="${1:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$default_sdk}}}"
TOOLS_VERSION="11076708"
ZIP="commandlinetools-${platform}-${TOOLS_VERSION}_latest.zip"
URL="https://dl.google.com/android/repository/${ZIP}"
SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager"

command -v java >/dev/null 2>&1 || { echo "Falta Java. Instala un JDK 17 o superior." >&2; exit 1; }

echo "SDK de Android: $SDK"

if [ ! -x "$SDKMANAGER" ]; then
    echo "Descargando las herramientas de línea de comandos…"
    mkdir -p "$SDK/cmdline-tools"
    tmp="$(mktemp -d)"
    # La limpieza solo toca el directorio temporal que acaba de crear este script.
    trap 'rm -rf "$tmp"' EXIT
    curl -fL --retry 3 -o "$tmp/tools.zip" "$URL"
    unzip -q "$tmp/tools.zip" -d "$tmp"
    # sdkmanager espera la carpeta en cmdline-tools/latest/
    if [ -d "$tmp/cmdline-tools" ]; then
        mv "$tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
    else
        mkdir -p "$SDK/cmdline-tools/latest"
        mv "$tmp"/* "$SDK/cmdline-tools/latest/"
    fi
fi

echo "Aceptando licencias e instalando plataformas…"
# «yes» termina con SIGPIPE cuando sdkmanager cierra la entrada: eso no es un error.
(yes | "$SDKMANAGER" --sdk_root="$SDK" --licenses >/dev/null) || true
"$SDKMANAGER" --sdk_root="$SDK" \
    "platform-tools" \
    "platforms;android-35" \
    "build-tools;35.0.0" >/dev/null

# local.properties está en .gitignore: cada equipo tiene su propia ruta.
printf 'sdk.dir=%s\n' "$SDK" > local.properties

echo
echo "Listo. Ahora:"
echo "  ./gradlew assembleDebug"
