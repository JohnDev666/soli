/**
 * Versionamento semântico (SemVer) — base do sistema de compatibilidade.
 *
 * Importante: a comparação é NUMÉRICA. "0.10.0" é maior que "0.9.0",
 * nunca compare versões como texto.
 */

export interface ParsedVersion {
  major: number;
  minor: number;
  patch: number;
}

/**
 * Converte "0.10.2-rc1+build5" em { major: 0, minor: 10, patch: 2 }.
 * Sufixos de pré-lançamento/build são ignorados na comparação.
 * Retorna null para strings inválidas (ex.: "banana", "", "v1").
 */
export function parseVersion(raw: string | null | undefined): ParsedVersion | null {
  if (typeof raw !== "string") return null;
  const base = raw.trim().split("+")[0].split("-")[0];
  if (!/^\d+(\.\d+){0,2}$/.test(base)) return null;
  const parts = base.split(".").map(Number);
  return {
    major: parts[0] ?? 0,
    minor: parts[1] ?? 0,
    patch: parts[2] ?? 0,
  };
}

/**
 * Compara duas versões: negativo se a < b, 0 se iguais, positivo se a > b.
 * Versão inválida é considerada menor que versão válida (mas inválida == inválida).
 * Ex.: compareVersions("0.9.0", "0.10.0") < 0.
 */
export function compareVersions(a: string | null | undefined, b: string | null | undefined): number {
  const va = parseVersion(a);
  const vb = parseVersion(b);
  if (!va && !vb) return 0;
  if (!va) return -1;
  if (!vb) return 1;
  if (va.major !== vb.major) return va.major - vb.major;
  if (va.minor !== vb.minor) return va.minor - vb.minor;
  return va.patch - vb.patch;
}

/** true se `a` é estritamente mais antiga que `b`. */
export function isVersionBelow(a: string | null | undefined, b: string | null | undefined): boolean {
  return compareVersions(a, b) < 0;
}
