#!/data/data/com.termux/files/usr/bin/bash
# Compila o app Android nativo no Termux, copia o APK para dist/ e publica no servidor local.
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="${JAVA_HOME:-$PREFIX/lib/jvm/java-21-openjdk}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export PATH="$JAVA_HOME/bin:$PATH"

cd "$ROOT/android"
# Build release (assinada com a chave de debug): mais leve e fluida que a build de debug.
./gradlew assembleRelease --console=plain "$@"

# Versão declarada no build.gradle.kts (versionName / versionCode).
VERSION="$(grep -oE 'versionName = "[^"]+"' "$ROOT/android/app/build.gradle.kts" | head -1 | cut -d'"' -f2)"
VERSION_CODE="$(grep -oE 'versionCode = [0-9]+' "$ROOT/android/app/build.gradle.kts" | head -1 | grep -oE '[0-9]+')"

mkdir -p "$ROOT/dist"
cp app/build/outputs/apk/release/app-release.apk "$ROOT/dist/soli-debug.apk"

# Publica o APK para o atualizador embutido no app (GET /app/download).
mkdir -p "$ROOT/server/data/releases"
cp "$ROOT/dist/soli-debug.apk" "$ROOT/server/data/releases/soli-$VERSION.apk"

echo
echo "APK pronto: $ROOT/dist/soli-debug.apk (versão $VERSION, código $VERSION_CODE)"
echo "Publicado no servidor local: server/data/releases/soli-$VERSION.apk"
if [ -f "$ROOT/server/release.json" ]; then
  REL_VERSION="$(grep -oE '"version": *"[^"]+"' "$ROOT/server/release.json" | head -1 | cut -d'"' -f4)"
  REL_CODE="$(grep -oE '"versionCode": *[0-9]+' "$ROOT/server/release.json" | head -1 | grep -oE '[0-9]+')"
  if [ "$REL_VERSION" != "$VERSION" ] || [ "$REL_CODE" != "$VERSION_CODE" ]; then
    echo "AVISO: server/release.json está em $REL_VERSION (código $REL_CODE) e o app em $VERSION (código $VERSION_CODE)."
    echo "       Ajuste server/release.json para anunciar a versão nova aos apps antigos."
  else
    echo "server/release.json já anuncia a versão $VERSION."
  fi
fi
echo "Instale com: termux-open \"$ROOT/dist/soli-debug.apk\""
