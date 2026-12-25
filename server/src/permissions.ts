import { db } from "./db";

/**
 * Permissões por cargo (máscara de bits).
 *
 * Regras:
 *  - O dono do servidor sempre tem todas as permissões.
 *  - Todo membro começa com VER | ENVIAR | ANEXAR.
 *  - Cargos podem acrescentar APAGAR_OUTROS (definido no cadastro do cargo).
 *  - Exceções por canal ("overwrites") podem permitir ou negar cada permissão
 *    para "@todos" e para cargos. Elas são aplicadas nesta ordem:
 *    @todos primeiro, depois os cargos do membro do mais antigo para o mais novo
 *    (em conflito, vale o cargo mais recente).
 */
export const PERM = {
  VIEW: 1,
  SEND: 2,
  ATTACH: 4,
  MANAGE: 8,
} as const;

export const ALL_PERMS = PERM.VIEW | PERM.SEND | PERM.ATTACH | PERM.MANAGE;
export const BASE_PERMS = PERM.VIEW | PERM.SEND | PERM.ATTACH;
export const EVERYONE_TARGET = "everyone";

export interface OverwriteRow {
  channel_id: string;
  target_id: string;
  allow: number;
  deny: number;
}

export function channelOverwrites(channelId: string): OverwriteRow[] {
  return db
    .query<OverwriteRow, [string]>(
      "SELECT * FROM channel_overwrites WHERE channel_id = ? ORDER BY target_id",
    )
    .all(channelId);
}

/** Permissões efetivas de um usuário em um canal. */
export function effectivePermissions(guildId: string, channelId: string, userId: string): number {
  const guild = db
    .query<{ owner_id: string }, [string]>("SELECT owner_id FROM guilds WHERE id = ?")
    .get(guildId);
  if (!guild) return 0;
  if (guild.owner_id === userId) return ALL_PERMS;

  let perms: number = BASE_PERMS;
  const roles = db
    .query<{ id: string; permissions: number }, [string, string]>(
      `SELECT r.id, r.permissions FROM member_roles mr JOIN roles r ON r.id = mr.role_id
       WHERE mr.guild_id = ? AND mr.user_id = ? ORDER BY r.position, r.created_at`,
    )
    .all(guildId, userId);
  for (const r of roles) perms |= r.permissions;

  const overwrites = channelOverwrites(channelId);
  const applyOverwrite = (targetId: string) => {
    const ow = overwrites.find((o) => o.target_id === targetId);
    if (!ow) return;
    perms = (perms | ow.allow) & ~ow.deny;
  };
  applyOverwrite(EVERYONE_TARGET);
  for (const r of roles) applyOverwrite(r.id);

  return perms & ALL_PERMS;
}

/** Ids dos membros do servidor que podem ver o canal (recebem eventos dele). */
export function channelViewerIds(guildId: string, channelId: string): string[] {
  const members = db
    .query<{ user_id: string }, [string]>("SELECT user_id FROM members WHERE guild_id = ?")
    .all(guildId);
  return members
    .map((m) => m.user_id)
    .filter((id) => (effectivePermissions(guildId, channelId, id) & PERM.VIEW) !== 0);
}
