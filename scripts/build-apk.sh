#!/data/data/com.termux/files/usr/bin/bash
# Compila o app Android nativo no Termux e copia o APK para dist/.
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="${JAVA_HOME:-$PREFIX/lib/jvm/java-21-openjdk}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export PATH="$JAVA_HOME/bin:$PATH"

cd "$ROOT/android"
./gradlew assembleDebug --console=plain "$@"

mkdir -p "$ROOT/dist"
cp app/build/outputs/apk/debug/app-debug.apk "$ROOT/dist/soli-debug.apk"
echo
echo "APK pronto: $ROOT/dist/soli-debug.apk"
echo "Instale com: termux-open \"$ROOT/dist/soli-debug.apk\""
