import { BOT_ID, db } from "./db";
import { hub } from "./gateway";
import { newId, now } from "./auth";
import { LIMITS, PLUS_PLAN } from "./limits";
import { channelViewerIds } from "./permissions";

/**
 * Avisos automáticos da conta "Soli Bot".
 * O bot não faz login; ele só publica mensagens no primeiro canal dos servidores.
 */

function botAuthor() {
  return { id: BOT_ID, username: "bot", displayName: "Soli Bot", isBot: true };
}

/** Publica uma mensagem do bot no primeiro canal de um servidor. */
export function postBotMessage(guildId: string, content: string): boolean {
  const channel = db
    .query<{ id: string }, [string]>(
      "SELECT id FROM channels WHERE guild_id = ? ORDER BY position, created_at LIMIT 1",
    )
    .get(guildId);
  if (!channel) return false;

  const id = newId();
  const t = now();
  db.query(
    "INSERT INTO messages (id, channel_id, author_id, content, attachment_url, created_at) VALUES (?, ?, ?, ?, NULL, ?)",
  ).run(id, channel.id, BOT_ID, content, t);

  // Só quem pode ver o canal recebe o aviso (canais privados não vazam).
  hub.sendToUsers(channelViewerIds(guildId, channel.id), {
    type: "message.create",
    data: {
      id,
      channelId: channel.id,
      author: botAuthor(),
      content,
      attachmentUrl: null,
      createdAt: t,
      editedAt: null,
    },
  });
  return true;
}

/** Servidor padrão "Soli" (o que tem o convite "soli"), se existir. */
function defaultGuildId(): string | null {
  const row = db
    .query<{ guild_id: string }, []>("SELECT guild_id FROM invites WHERE code = 'soli' LIMIT 1")
    .get();
  return row?.guild_id ?? null;
}

/** Servidor onde avisar um usuário: o padrão (se for membro) ou o primeiro dele. */
function guildForUser(userId: string): string | null {
  const def = defaultGuildId();
  if (def) {
    const isMember = db
      .query("SELECT 1 FROM members WHERE guild_id = ? AND user_id = ?")
      .get(def, userId);
    if (isMember) return def;
  }
  const row = db
    .query<{ guild_id: string }, [string]>(
      "SELECT guild_id FROM members WHERE user_id = ? ORDER BY joined_at LIMIT 1",
    )
    .get(userId);
  return row?.guild_id ?? null;
}

function fmtDate(ms: number): string {
  const d = new Date(ms);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${pad(d.getDate())}/${pad(d.getMonth() + 1)}/${d.getFullYear()}`;
}

export function notifyWelcome(user: { id: string; username: string; display_name: string }) {
  const guildId = defaultGuildId();
  if (!guildId) return;
  postBotMessage(
    guildId,
    `👋 Boas-vindas, @${user.username}! Você entrou no Soli. ` +
      `No plano gratuito você pode criar até ${LIMITS.free.maxOwnedGuilds} servidores e ` +
      `${LIMITS.free.maxRolesPerGuild} cargos por servidor. ` +
      `Conheça o Soli+ na aba Loja: até ${LIMITS.plus.maxOwnedGuilds} servidores, ` +
      `${LIMITS.plus.maxRolesPerGuild} cargos e uploads de 25 MB.`,
  );
}

export function notifyPaymentConfirmed(userId: string, planName: string, endsAt: number) {
  const guildId = guildForUser(userId);
  if (!guildId) return;
  const user = db
    .query<{ username: string }, [string]>("SELECT username FROM users WHERE id = ?")
    .get(userId);
  if (!user) return;
  postBotMessage(
    guildId,
    `✅ Pagamento confirmado, @${user.username}! Seu ${planName} está ativo até ${fmtDate(endsAt)}. ` +
      `Aproveite: até ${LIMITS.plus.maxOwnedGuilds} servidores, ${LIMITS.plus.maxRolesPerGuild} cargos por servidor e uploads de 25 MB. Obrigado por apoiar o Soli!`,
  );
}

function noticeAlreadySent(key: string): boolean {
  return !!db.query("SELECT 1 FROM bot_notices WHERE key = ?").get(key);
}

function markNoticeSent(key: string) {
  db.query("INSERT OR IGNORE INTO bot_notices (key, created_at) VALUES (?, ?)").run(key, now());
}

/**
 * Lembretes de renovação:
 *  - Soli+ expirando em até 3 dias → aviso "renove seu Soli+"
 *  - Soli+ expirado nos últimos 7 dias → aviso de expiração (uma vez por benefício)
 */
export function runExpiryReminders() {
  const t = now();
  const day = 24 * 60 * 60 * 1000;

  const expiring = db
    .query<{ id: string; user_id: string; username: string; ends_at: number }, [number, number]>(
      `SELECT e.id, e.user_id, u.username, e.ends_at
       FROM entitlements e JOIN users u ON u.id = e.user_id
       WHERE e.plan_code = ? AND e.ends_at > ? AND e.ends_at <= ?`,
    )
    .all(PLUS_PLAN, t, t + 3 * day);

  for (const e of expiring) {
    const key = `expiry3d:${e.id}`;
    if (noticeAlreadySent(key)) continue;
    const guildId = guildForUser(e.user_id);
    if (!guildId) continue;
    const daysLeft = Math.max(1, Math.ceil((e.ends_at - t) / day));
    const sent = postBotMessage(
      guildId,
      `⏰ @${e.username}, seu Soli+ expira em ${daysLeft} dia(s) (${fmtDate(e.ends_at)}). ` +
        `Renove na aba Loja para continuar com até ${LIMITS.plus.maxOwnedGuilds} servidores, ` +
        `${LIMITS.plus.maxRolesPerGuild} cargos e uploads de 25 MB.`,
    );
    if (sent) markNoticeSent(key);
  }

  const expired = db
    .query<{ id: string; user_id: string; username: string; ends_at: number }, [string, number, number]>(
      `SELECT e.id, e.user_id, u.username, e.ends_at
       FROM entitlements e JOIN users u ON u.id = e.user_id
       WHERE e.plan_code = ? AND e.ends_at <= ? AND e.ends_at > ?`,
    )
    .all(PLUS_PLAN, t, t - 7 * day);

  for (const e of expired) {
    const key = `expired:${e.id}`;
    if (noticeAlreadySent(key)) continue;
    const guildId = guildForUser(e.user_id);
    if (!guildId) continue;
    const sent = postBotMessage(
      guildId,
      `⚠️ @${e.username}, seu Soli+ expirou em ${fmtDate(e.ends_at)}. ` +
        `Renove na aba Loja para voltar a ter até ${LIMITS.plus.maxOwnedGuilds} servidores, ` +
        `${LIMITS.plus.maxRolesPerGuild} cargos por servidor e uploads de 25 MB. ` +
        `Servidores e cargos que passarem do limite gratuito continuam guardados, mas você não poderá criar novos até renovar.`,
    );
    if (sent) markNoticeSent(key);
  }
}
