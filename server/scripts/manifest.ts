/**
 * Mantém o manifesto central (manifest.json no repositório GitHub) em dia.
 *
 * O manifesto é o ponto público de descoberta do Soli: o app consulta ele na
 * inicialização para descobrir o endereço atual do servidor (Cloudflare Quick
 * Tunnel muda a cada início) e as regras de compatibilidade de versão.
 * Nada de tokens no app: quem publica é o servidor, via GITHUB_TOKEN do .env.
 *
 * Uso (a partir de server/):
 *   bun scripts/manifest.ts --print                        # só mostra o manifesto local
 *   bun scripts/manifest.ts --set-url https://x.trycloudflare.com
 *   bun scripts/manifest.ts --status maintenance --message "Volta às 20h"
 *   bun scripts/manifest.ts --status online
 *   bun scripts/manifest.ts --dry-run --set-url ...         # mostra o que mudaria, sem publicar
 *
 * Variáveis de ambiente (server/.env):
 *   GITHUB_TOKEN    token com permissão de escrita no repositório (NUNCA vai para o app)
 *   GITHUB_REPO     padrão "JohnDev666/soli"
 *   MANIFEST_PATH   caminho do arquivo no repo, padrão "manifest.json"
 *   SERVER_URL      server_url usado quando não há --set-url (útil no primeiro publish)
 *
 * Regras:
 *  - Ao atualizar só o endereço (ou o status), os demais campos são preservados
 *    (o script busca o conteúdo e o SHA atuais antes de gravar).
 *  - As versões (latest/recommended/minimum) vêm SEMPRE de server/release.json,
 *    a fonte da verdade de releases — nunca são inventadas aqui.
 */
import { readFileSync } from "node:fs";
import { join } from "node:path";

const GITHUB_API = "https://api.github.com";
const VALID_STATUSES = new Set(["online", "offline", "maintenance"]);

export interface ManifestChanges {
  serverUrl?: string;
  status?: string;
  message?: string;
}

export interface ManifestDoc {
  manifest_version: number;
  status: string;
  server_url: string;
  latest_client_version: string;
  recommended_client_version: string;
  minimum_client_version: string;
  api_version: number;
  minimum_api_version: number;
  update_url: string | null;
  message: string;
  updated_at: string;
  /** Campos futuros são preservados em edições parciais. */
  [key: string]: unknown;
}

/** Lê release.json (mesma fonte que alimenta GET /app/version). */
export function readReleaseInfo(): {
  version: string;
  minimumClientVersion?: string;
  recommendedClientVersion?: string;
} {
  const rel = JSON.parse(readFileSync(join(import.meta.dir, "..", "release.json"), "utf8"));
  if (typeof rel?.version !== "string") throw new Error("release.json sem versão — compile/publish a release primeiro.");
  return rel;
}

/** Constrói o manifesto completo a partir de release.json. */
export function buildManifest(
  release: { version: string; minimumClientVersion?: string; recommendedClientVersion?: string },
  changes: ManifestChanges = {},
  now: () => string = () => new Date().toISOString(),
): ManifestDoc {
  const serverUrl = normalizeUrl(changes.serverUrl ?? process.env.SERVER_URL ?? "");
  const status = validStatus(changes.status) ?? "online";
  return {
    manifest_version: 1,
    status,
    server_url: serverUrl,
    latest_client_version: release.version,
    recommended_client_version: release.recommendedClientVersion?.trim() || release.version,
    minimum_client_version: release.minimumClientVersion?.trim() || "0.0.0",
    api_version: 1,
    minimum_api_version: 1,
    update_url: serverUrl ? `${serverUrl}/app/download` : null,
    message: changes.message ?? "",
    updated_at: now(),
  };
}

/**
 * Edição parcial: só altera os campos pedidos (+ updated_at) e preserva todo o resto,
 * inclusive campos desconhecidos que possam existir no manifesto publicado.
 */
export function mergeManifest(
  current: ManifestDoc,
  changes: ManifestChanges,
  now: () => string = () => new Date().toISOString(),
): ManifestDoc {
  const merged: ManifestDoc = { ...current };
  if (changes.serverUrl !== undefined) {
    const serverUrl = normalizeUrl(changes.serverUrl);
    merged.server_url = serverUrl;
    merged.update_url = serverUrl ? `${serverUrl}/app/download` : null;
  }
  if (changes.status !== undefined) merged.status = validStatus(changes.status) ?? merged.status;
  if (changes.message !== undefined) merged.message = changes.message;
  merged.updated_at = now();
  return merged;
}

function normalizeUrl(raw: string): string {
  return raw.trim().replace(/\/+$/, "");
}

function validStatus(raw: string | undefined): string | null {
  if (!raw) return null;
  const s = raw.trim().toLowerCase();
  return VALID_STATUSES.has(s) ? s : null;
}

// ------------------------------ GitHub API ---------------------------------

interface RemoteFile {
  sha: string | null;
  content: string | null;
}

function githubConfig() {
  const token = process.env.GITHUB_TOKEN;
  if (!token) throw new Error("GITHUB_TOKEN não configurado no ambiente (server/.env).");
  return {
    token,
    repo: process.env.GITHUB_REPO ?? "JohnDev666/soli",
    path: process.env.MANIFEST_PATH ?? "manifest.json",
  };
}

/** Busca o manifesto atual (content + sha). Retorna null se ainda não existir. */
export async function fetchRemoteManifest(): Promise<RemoteFile | null> {
  const { token, repo, path } = githubConfig();
  let res: Response;
  try {
    res = await fetch(`${GITHUB_API}/repos/${repo}/contents/${path}`, {
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: "application/vnd.github+json",
        "User-Agent": "soli-manifest",
      },
    });
  } catch {
    throw new Error("Falha de conexão com a API do GitHub (internet?).");
  }
  if (res.status === 404) return null;
  if (res.status === 401 || res.status === 403) throw new Error("Token do GitHub inválido ou sem permissão (401/403).");
  if (!res.ok) throw new Error(`GitHub respondeu ${res.status} ao ler o manifesto.`);
  const json: any = await res.json();
  const content = typeof json.content === "string" ? Buffer.from(json.content, "base64").toString("utf8") : null;
  return { sha: typeof json.sha === "string" ? json.sha : null, content };
}

/** Grava o manifesto no GitHub (cria ou atualiza pelo sha). */
export async function publishManifest(doc: ManifestDoc, sha: string | null): Promise<void> {
  const { token, repo, path } = githubConfig();
  let res: Response;
  try {
    res = await fetch(`${GITHUB_API}/repos/${repo}/contents/${path}`, {
      method: "PUT",
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: "application/vnd.github+json",
        "Content-Type": "application/json",
        "User-Agent": "soli-manifest",
      },
      body: JSON.stringify({
        message: `manifest: ${doc.status} (server ${doc.server_url || "sem url"}) [skip ci]`,
        content: Buffer.from(JSON.stringify(doc, null, 2) + "\n", "utf8").toString("base64"),
        sha: sha ?? undefined,
      }),
    });
  } catch {
    throw new Error("Falha de conexão com a API do GitHub ao publicar.");
  }
  if (res.status === 401 || res.status === 403) throw new Error("Token do GitHub inválido ou sem permissão (401/403).");
  if (res.status === 409) throw new Error("Conflito de SHA: o manifesto mudou desde a leitura. Rode de novo.");
  if (!res.ok && res.status !== 201) throw new Error(`GitHub respondeu ${res.status} ao publicar o manifesto.`);
}

// --------------------------------- CLI -------------------------------------

function parseArgs(argv: string[]): { changes: ManifestChanges; print: boolean; dryRun: boolean } {
  const changes: ManifestChanges = {};
  let print = false;
  let dryRun = false;
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === "--set-url") changes.serverUrl = argv[++i] ?? "";
    else if (arg === "--status") changes.status = argv[++i] ?? "";
    else if (arg === "--message") changes.message = argv[++i] ?? "";
    else if (arg === "--print") print = true;
    else if (arg === "--dry-run") dryRun = true;
    else {
      console.error(`Argumento desconhecido: ${arg}`);
      console.error("Use: --set-url URL | --status online|offline|maintenance | --message TEXTO | --print | --dry-run");
      process.exit(2);
    }
  }
  if (changes.status !== undefined && !validStatus(changes.status)) {
    console.error(`Status inválido "${changes.status}". Use online, offline ou maintenance.`);
    process.exit(2);
  }
  return { changes, print, dryRun };
}

async function main() {
  const { changes, print, dryRun } = parseArgs(process.argv.slice(2));
  const release = readReleaseInfo();
  const hasChanges = changes.serverUrl !== undefined || changes.status !== undefined || changes.message !== undefined;

  if (print) {
    console.log(JSON.stringify(buildManifest(release, changes), null, 2));
    return;
  }

  const remote = await fetchRemoteManifest();
  let doc: ManifestDoc;
  if (remote?.content) {
    let current: ManifestDoc;
    try {
      current = JSON.parse(remote.content);
    } catch {
      throw new Error("O manifesto publicado no GitHub não é um JSON válido; corrija o arquivo antes de atualizar.");
    }
    doc = hasChanges ? mergeManifest(current, changes) : current;
    if (!hasChanges) {
      console.log("Nenhuma mudança pedida; manifesto atual no GitHub:");
      console.log(JSON.stringify(doc, null, 2));
      return;
    }
  } else {
    // Primeira publicação: manifesto completo a partir de release.json.
    doc = buildManifest(release, changes);
  }

  console.log("Novo manifesto:");
  console.log(JSON.stringify(doc, null, 2));
  if (dryRun) {
    console.log("(dry-run: nada foi publicado)");
    return;
  }
  await publishManifest(doc, remote?.sha ?? null);
  console.log("✓ manifest.json publicado no GitHub.");
}

if (import.meta.main) {
  try {
    await main();
  } catch (e) {
    console.error(`Erro: ${e instanceof Error ? e.message : e}`);
    process.exit(1);
  }
}
