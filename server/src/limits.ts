import { db } from "./db";
import { now } from "./auth";

export const PLUS_PLAN = "soli_plus";

/** Limites de cada plano. Tudo em um lugar só para facilitar ajustes. */
export const LIMITS = {
  free: {
    maxOwnedGuilds: 5,
    maxRolesPerGuild: 20,
    maxUploadBytes: 8 * 1024 * 1024,
  },
  plus: {
    maxOwnedGuilds: 25,
    maxRolesPerGuild: 200,
    maxUploadBytes: 25 * 1024 * 1024,
  },
} as const;

export function hasPlus(userId: string): boolean {
  const row = db
    .query("SELECT 1 FROM entitlements WHERE user_id = ? AND plan_code = ? AND ends_at > ? LIMIT 1")
    .get(userId, PLUS_PLAN, now());
  return !!row;
}

export function limitsFor(userId: string) {
  return hasPlus(userId) ? LIMITS.plus : LIMITS.free;
}

export function ownedGuildCount(userId: string): number {
  return db
    .query<{ n: number }, [string]>("SELECT COUNT(*) AS n FROM guilds WHERE owner_id = ?")
    .get(userId)!.n;
}

export function roleCount(guildId: string): number {
  return db
    .query<{ n: number }, [string]>("SELECT COUNT(*) AS n FROM roles WHERE guild_id = ?")
    .get(guildId)!.n;
}
