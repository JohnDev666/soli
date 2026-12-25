#!/data/data/com.termux/files/usr/bin/bash
# Inicia a API do Soli localmente (http://127.0.0.1:8787).
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/server"
[ -d node_modules ] || bun install
exec bun src/index.ts
