#!/data/data/com.termux/files/usr/bin/bash
# Sobe o Cloudflare Quick Tunnel para a API do Soli e publica o endereço no
# manifesto central (GitHub), para os apps descobrirem o servidor novo.
#
# Uso (a partir de server/, com GITHUB_TOKEN no .env):
#   bash scripts/tunnel.sh            # sobe túnel + publica o endereço
#   bash scripts/tunnel.sh --no-publish   # sobe túnel sem mexer no manifesto
#
# Requisitos: cloudflared instalado (pkg install cloudflared) e a API local
# já rodando em http://127.0.0.1:8787 (bun src/index.ts). Mantenha este script
# rodando: ele encerra o túnel quando você fecha com Ctrl+C.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

PORT="${PORT:-8787}"
PUBLISH=1
if [ "${1:-}" = "--no-publish" ]; then PUBLISH=0; fi

if ! command -v cloudflared >/dev/null 2>&1; then
  echo "cloudflared não encontrado. Instale com: pkg install cloudflared"
  exit 1
fi

if ! curl -sf -m 3 "http://127.0.0.1:$PORT/" >/dev/null; then
  echo "API não está rodando na $PORT. Suba primeiro: cd server && bun src/index.ts"
  exit 1
fi

LOG="$(mktemp)"
echo "Iniciando Cloudflare Quick Tunnel (log: $LOG)…"
cloudflared tunnel --url "http://127.0.0.1:$PORT" >"$LOG" 2>&1 &
TUNNEL_PID=$!
trap 'kill "$TUNNEL_PID" 2>/dev/null || true; echo "Túnel encerrado."' EXIT

URL=""
for _ in $(seq 1 40); do
  URL="$(grep -oE 'https://[a-z0-9-]+\.trycloudflare\.com' "$LOG" | head -1 || true)"
  [ -n "$URL" ] && break
  # cloudflared pode ter morrido (limite de quick tunnels, por exemplo)
  if ! kill -0 "$TUNNEL_PID" 2>/dev/null; then
    echo "cloudflared terminou antes de gerar a URL — veja o log:"
    tail -5 "$LOG"
    exit 1
  fi
  sleep 1
done

if [ -z "$URL" ]; then
  echo "Não encontrei a URL do túnel em 40s — veja $LOG"
  exit 1
fi

echo "Endereço público: $URL"
if [ "$PUBLISH" = "1" ]; then
  echo "Publicando no manifesto (GitHub)…"
  bun scripts/manifest.ts --set-url "$URL"
  echo "Apps vão descobrir o endereço novo na próxima consulta ao manifesto."
else
  echo "(--no-publish: manifesto intacto; rode manualmente: bun scripts/manifest.ts --set-url \"$URL\")"
fi

echo
echo "Túnel ativo: $URL — deixe este terminal aberto. Ctrl+C encerra o túnel."
wait "$TUNNEL_PID"
