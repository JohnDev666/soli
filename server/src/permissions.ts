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

export interface RolePermRow {
  id: string;
  permissions: number;
}

export function channelOverwrites(channelId: string): OverwriteRow[] {
  return db
    .query<OverwriteRow, [string]>(
      "SELECT * FROM channel_overwrites WHERE channel_id = ? ORDER BY target_id",
    )
    .all(channelId);
}

/** Aplica uma exceção à máscara atual. */
function applyOverwrite(perms: number, ow: OverwriteRow | undefined): number {
  if (!ow) return perms;
  return (perms | ow.allow) & ~ow.deny;
}

/**
 * Resolve a máscara efetiva a partir dos dados já carregados.
 * Evita repetir consultas quando vamos calcular para vários membros/canais.
 */
export function resolvePermissions(
  ownerId: string,
  userId: string,
  roles: RolePermRow[],
  overwrites: OverwriteRow[],
): number {
  if (ownerId === userId) return ALL_PERMS;
  let perms: number = BASE_PERMS;
  for (const r of roles) perms |= r.permissions;

  const byTarget = new Map<string, OverwriteRow>();
  for (const ow of overwrites) byTarget.set(ow.target_id, ow);
  perms = applyOverwrite(perms, byTarget.get(EVERYONE_TARGET));
  for (const r of roles) perms = applyOverwrite(perms, byTarget.get(r.id));
  return perms & ALL_PERMS;
}

/** Permissões efetivas de um usuário em um canal. */
export function effectivePermissions(guildId: string, channelId: string, userId: string): number {
  const guild = db
    .query<{ owner_id: string }, [string]>("SELECT owner_id FROM guilds WHERE id = ?")
    .get(guildId);
  if (!guild) return 0;
  if (guild.owner_id === userId) return ALL_PERMS;

  const roles = db
    .query<RolePermRow, [string, string]>(
      `SELECT r.id, r.permissions FROM member_roles mr JOIN roles r ON r.id = mr.role_id
       WHERE mr.guild_id = ? AND mr.user_id = ? ORDER BY r.position, r.created_at`,
    )
    .all(guildId, userId);
  return resolvePermissions(guild.owner_id, userId, roles, channelOverwrites(channelId));
}

/** Cargos com permissões de um usuário no servidor (já ordenados). */
export function memberRolePerms(guildId: string, userId: string): RolePermRow[] {
  return db
    .query<RolePermRow, [string, string]>(
      `SELECT r.id, r.permissions FROM member_roles mr JOIN roles r ON r.id = mr.role_id
       WHERE mr.guild_id = ? AND mr.user_id = ? ORDER BY r.position, r.created_at`,
    )
    .all(guildId, userId);
}

/** Ids dos membros do servidor que podem ver o canal (recebem eventos dele). */
export function channelViewerIds(guildId: string, channelId: string): string[] {
  const guild = db
    .query<{ owner_id: string }, [string]>("SELECT owner_id FROM guilds WHERE id = ?")
    .get(guildId);
  if (!guild) return [];

  const members = db
    .query<{ user_id: string }, [string]>("SELECT user_id FROM members WHERE guild_id = ?")
    .all(guildId);
  const overwrites = channelOverwrites(channelId);

  // Carrega todos os cargos dos membros do servidor de uma vez (sem N+1).
  const roleRows = db
    .query<{ user_id: string; id: string; permissions: number }, [string]>(
      `SELECT mr.user_id, r.id, r.permissions
       FROM member_roles mr JOIN roles r ON r.id = mr.role_id
       WHERE mr.guild_id = ? ORDER BY r.position, r.created_at`,
    )
    .all(guildId);
  const rolesByUser = new Map<string, RolePermRow[]>();
  for (const row of roleRows) {
    let list = rolesByUser.get(row.user_id);
    if (!list) {
      list = [];
      rolesByUser.set(row.user_id, list);
    }
    list.push({ id: row.id, permissions: row.permissions });
  }

  return members
    .map((m) => m.user_id)
    .filter(
      (id) =>
        (resolvePermissions(guild.owner_id, id, rolesByUser.get(id) ?? [], overwrites) & PERM.VIEW) !== 0,
    );
}
