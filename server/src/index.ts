import { Hono } from "hono";
import { cors } from "hono/cors";
import { z } from "zod";
import { mkdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { BOT_ID, db } from "./db";
import {
  createSession,
  getUserByToken,
  newId,
  now,
  publicUser,
  requireAdmin,
  requireAuth,
  type AppEnv,
  type UserRow,
} from "./auth";
import { hub, websocketHandlers, type WsData } from "./gateway";
import { buildStaticPixPayload, makeTxid } from "./pix";
import { LIMITS, limitsFor, ownedGuildCount, roleCount } from "./limits";
import { notifyPaymentConfirmed, notifyWelcome, runExpiryReminders } from "./bot";
import { isVersionBelow, parseVersion } from "./version";
import {
  ALL_PERMS,
  EVERYONE_TARGET,
  PERM,
  channelOverwrites,
  channelViewerIds,
  effectivePermissions,
  memberRolePerms,
  resolvePermissions,
  type OverwriteRow,
} from "./permissions";

const app = new Hono<AppEnv>();
app.use(
  "*",
  cors({
    origin: "*",
    allowHeaders: ["Authorization", "Content-Type"],
    allowMethods: ["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"],
  }),
);

// ---------------------------------------------------------------------------
// Compatibilidade de versões do cliente (manifesto central + gate no servidor)
// ---------------------------------------------------------------------------

const API_VERSION = 1;
const CLIENT_VERSION_HEADER = "x-client-version";
/** Rotas sempre liberadas (health check e o próprio atualizador do app). */
const VERSION_GATE_BYPASS = new Set(["/", "/app/version", "/app/download"]);
/**
 * "report" (padrão): bloqueia apenas quem declara uma versão abaixo da mínima —
 * clientes sem cabeçalho (curl, versões antigas do app) continuam passando.
 * "strict" (env CLIENT_VERSION_ENFORCEMENT=strict): exige cabeçalho válido de todo mundo.
 */
const CLIENT_VERSION_ENFORCEMENT = process.env.CLIENT_VERSION_ENFORCEMENT === "strict" ? "strict" : "report";

/** Corpo 426 que o app interpreta para abrir a tela de atualização obrigatória. */
function upgradeRequired(c: { json: (body: unknown, status: 426) => Response }, declared: string | null, rel: ReleaseInfo | null) {
  const minimum = rel?.minimumClientVersion?.trim() ?? "";
  return c.json(
    {
      error:
        "Atualização obrigatória: esta versão do app não é mais compatível com o servidor. " +
        "Toque em \"Atualizar agora\" para continuar usando o Soli.",
      code: "upgrade_required",
      installedClientVersion: declared,
      minimumClientVersion: minimum || null,
      latestClientVersion: rel?.version ?? null,
      updateUrl: "/app/download",
    },
    426,
  );
}

/**
 * O servidor NÃO confia só na verificação do app: toda requisição declara a versão
 * do cliente (X-Client-Version) e versões abaixo de release.json:minimumClientVersion
 * recebem 426 Upgrade Required — exceto nas rotas de atualização, que ficam abertas
 * para o cliente conseguir se atualizar.
 */
app.use(async (c, next) => {
  if (VERSION_GATE_BYPASS.has(c.req.path)) return next();
  const rel = readRelease();
  const minimum = rel?.minimumClientVersion?.trim() ?? "";
  const declared = c.req.header(CLIENT_VERSION_HEADER) ?? null;

  if (declared === null) {
    if (CLIENT_VERSION_ENFORCEMENT === "strict" && parseVersion(minimum)) {
      return upgradeRequired(c, null, rel);
    }
    return next();
  }
  if (parseVersion(declared) === null) {
    // Cabeçalho inválido: no modo padrão deixamos passar (ferramentas/scripts);
    // no modo strict, exigimos uma versão legível.
    if (CLIENT_VERSION_ENFORCEMENT === "strict") return upgradeRequired(c, declared, rel);
    return next();
  }
  if (parseVersion(minimum) && isVersionBelow(declared, minimum)) {
    return upgradeRequired(c, declared, rel);
  }
  return next();
});

const DATA_DIR = join(import.meta.dir, "..", "data");
const UPLOAD_DIR = join(DATA_DIR, "uploads");
mkdirSync(UPLOAD_DIR, { recursive: true });

const RELEASE_FILE = join(import.meta.dir, "..", "release.json");
const RELEASE_DIR = join(DATA_DIR, "releases");
mkdirSync(RELEASE_DIR, { recursive: true });

interface ReleaseNote {
  version: string;
  date?: string;
  items: string[];
}
interface ReleaseInfo {
  version: string;
  versionCode: number;
  apk: string;
  /** Versão mínima compatível do app (abaixo disso o servidor responde 426). */
  minimumClientVersion?: string;
  /** Versão a partir da qual a atualização é "recomendada" (não obrigatória). */
  recommendedClientVersion?: string;
  notes?: ReleaseNote[];
}
function readRelease(): ReleaseInfo | null {
  try {
    const rel = JSON.parse(readFileSync(RELEASE_FILE, "utf8"));
    if (typeof rel?.version !== "string" || typeof rel?.versionCode !== "number") return null;
    if (typeof rel?.apk !== "string" || !/^[A-Za-z0-9._-]+\.apk$/.test(rel.apk)) return null;
    return rel as ReleaseInfo;
  } catch {
    return null;
  }
}
let apkDigestCache: { key: string; sha256: string; size: number } | null = null;
async function apkDigest(path: string) {
  const file = Bun.file(path);
  if (!(await file.exists())) return null;
  const stat = await file.stat();
  const key = `${path}:${stat.mtime.getTime()}:${stat.size}`;
  if (apkDigestCache?.key === key) return apkDigestCache;
  const hash = new Bun.CryptoHasher("sha256");
  hash.update(await file.arrayBuffer());
  apkDigestCache = { key, sha256: hash.digest("hex"), size: stat.size };
  return apkDigestCache;
}

// ---------------------------------------------------------------------------
// Tipos e helpers
// ---------------------------------------------------------------------------

interface GuildRow {
  id: string;
  name: string;
  owner_id: string;
  created_at: number;
}
interface ChannelRow {
  id: string;
  guild_id: string;
  name: string;
  type: string;
  position: number;
  created_at: number;
}
interface MessageRow {
  id: string;
  channel_id: string;
  author_id: string;
  content: string;
  attachment_url: string | null;
  created_at: number;
  edited_at: number | null;
  author_username: string;
  author_display_name: string;
  author_is_bot: number;
}
interface RoleRow {
  id: string;
  guild_id: string;
  name: string;
  color: string;
  position: number;
  permissions: number;
  created_at: number;
}
interface PlanRow {
  code: string;
  name: string;
  description: string;
  price_cents: number;
  duration_days: number;
  active: number;
}
interface PaymentRow {
  id: string;
  user_id: string;
  plan_code: string;
  amount_cents: number;
  txid: string;
  status: string;
  qr_payload: string;
  created_at: number;
  expires_at: number;
  paid_at: number | null;
  confirmed_by: string | null;
  canceled_at: number | null;
}
interface EntitlementRow {
  id: string;
  user_id: string;
  plan_code: string;
  starts_at: number;
  ends_at: number;
  payment_id: string;
}
interface FriendshipRow {
  id: string;
  requester_id: string;
  addressee_id: string;
  status: string;
  created_at: number;
  accepted_at: number | null;
}
interface DmChannelRow {
  id: string;
  user_a: string;
  user_b: string;
  created_at: number;
}
interface DmMessageRow {
  id: string;
  dm_id: string;
  author_id: string;
  content: string;
  attachment_url: string | null;
  created_at: number;
  edited_at: number | null;
  author_username: string;
  author_display_name: string;
  author_is_bot: number;
}

function firstIssue(err: z.ZodError): string {
  const issues = (err as any).issues ?? (err as any).errors ?? [];
  return issues[0]?.message ?? "Dados inválidos";
}

function isMember(guildId: string, userId: string): boolean {
  return !!db.query("SELECT 1 FROM members WHERE guild_id = ? AND user_id = ?").get(guildId, userId);
}

function overwriteDto(o: OverwriteRow) {
  return { targetId: o.target_id, allow: o.allow, deny: o.deny };
}

/**
 * Canal como o usuário pode ver: inclui as permissões efetivas dele e,
 * só para o dono, a lista de exceções (para editar na tela de permissões).
 */
function channelDto(ch: ChannelRow, permissions: number = ALL_PERMS, includeOverwrites = false) {
  return {
    id: ch.id,
    guildId: ch.guild_id,
    name: ch.name,
    type: ch.type,
    position: ch.position,
    permissions,
    ...(includeOverwrites ? { overwrites: channelOverwrites(ch.id).map(overwriteDto) } : {}),
  };
}

function channelDtoFor(ch: ChannelRow, guild: GuildRow, userId: string) {
  return channelDto(
    ch,
    effectivePermissions(guild.id, ch.id, userId),
    guild.owner_id === userId,
  );
}

/** Canais do servidor que o usuário pode ver, já com as permissões dele. */
function guildChannelsFor(guild: GuildRow, userId: string) {
  const isOwner = guild.owner_id === userId;
  // Cargos do membro são carregados uma vez; só as exceções variam por canal.
  const roles = isOwner ? [] : memberRolePerms(guild.id, userId);
  return db
    .query<ChannelRow, [string]>(
      "SELECT * FROM channels WHERE guild_id = ? ORDER BY position, created_at",
    )
    .all(guild.id)
    .map((ch) => ({
      ch,
      perms: isOwner
        ? ALL_PERMS
        : resolvePermissions(guild.owner_id, userId, roles, channelOverwrites(ch.id)),
    }))
    .filter((x) => (x.perms & PERM.VIEW) !== 0)
    .map((x) => channelDto(x.ch, x.perms, isOwner));
}

/** Envia um evento de canal só para os membros que podem vê-lo. */
function sendToChannelViewers(guildId: string, channelId: string, event: { type: string; data: unknown }) {
  hub.sendToUsers(channelViewerIds(guildId, channelId), event);
}

function roleDto(r: RoleRow) {
  return {
    id: r.id,
    guildId: r.guild_id,
    name: r.name,
    color: r.color,
    position: r.position,
    manageMessages: (r.permissions & PERM.MANAGE) !== 0,
  };
}

function guildRoles(guildId: string) {
  return db
    .query<RoleRow, [string]>("SELECT * FROM roles WHERE guild_id = ? ORDER BY position, created_at")
    .all(guildId)
    .map(roleDto);
}

function memberRoles(guildId: string, userId: string) {
  return db
    .query<RoleRow, [string, string]>(
      `SELECT r.* FROM member_roles mr JOIN roles r ON r.id = mr.role_id
       WHERE mr.guild_id = ? AND mr.user_id = ? ORDER BY r.position, r.created_at`,
    )
    .all(guildId, userId)
    .map(roleDto);
}

function guildMembers(guildId: string) {
  return db
    .query<{ id: string; username: string; display_name: string }, [string]>(
      `SELECT u.id, u.username, u.display_name FROM members m
       JOIN users u ON u.id = m.user_id WHERE m.guild_id = ? ORDER BY m.joined_at`,
    )
    .all(guildId)
    .map((u) => ({
      id: u.id,
      username: u.username,
      displayName: u.display_name,
      roles: memberRoles(guildId, u.id),
    }));
}

function guildDto(g: GuildRow, userId: string) {
  return { id: g.id, name: g.name, ownerId: g.owner_id, channels: guildChannelsFor(g, userId) };
}

/** Emojis aceitos nas reações (mesma lista do app). */
const ALLOWED_EMOJIS = ["👍", "❤️", "😂", "😮", "😢", "🔥"] as const;

interface ReactionDto {
  emoji: string;
  userIds: string[];
}

type ReactionTable = "message_reactions" | "dm_message_reactions";

/** Reações de várias mensagens em uma única consulta (evita N+1 no histórico). */
function reactionsMap(table: ReactionTable, ids: string[]): Map<string, ReactionDto[]> {
  const map = new Map<string, ReactionDto[]>();
  if (ids.length === 0) return map;
  const placeholders = ids.map(() => "?").join(",");
  const rows = db
    .query<{ message_id: string; emoji: string; user_id: string }, string[]>(
      `SELECT message_id, emoji, user_id FROM ${table}
       WHERE message_id IN (${placeholders}) ORDER BY created_at`,
    )
    .all(...ids);
  for (const row of rows) {
    let list = map.get(row.message_id);
    if (!list) {
      list = [];
      map.set(row.message_id, list);
    }
    let reaction = list.find((r) => r.emoji === row.emoji);
    if (!reaction) {
      reaction = { emoji: row.emoji, userIds: [] };
      list.push(reaction);
    }
    reaction.userIds.push(row.user_id);
  }
  const order = (e: string) => ALLOWED_EMOJIS.indexOf(e as (typeof ALLOWED_EMOJIS)[number]);
  for (const list of map.values()) list.sort((a, b) => order(a.emoji) - order(b.emoji));
  return map;
}

function reactionsFor(table: ReactionTable, id: string): ReactionDto[] {
  return reactionsMap(table, [id]).get(id) ?? [];
}

function messageDto(m: MessageRow, reactions: ReactionDto[] = []) {
  return {
    id: m.id,
    channelId: m.channel_id,
    author: {
      id: m.author_id,
      username: m.author_username,
      displayName: m.author_display_name,
      isBot: !!m.author_is_bot,
    },
    content: m.content,
    attachmentUrl: m.attachment_url,
    createdAt: m.created_at,
    editedAt: m.edited_at,
    reactions,
  };
}

function getMessage(id: string): MessageRow | null {
  return (
    db
      .query<MessageRow, [string]>(
        `SELECT m.*, u.username AS author_username, u.display_name AS author_display_name,
                u.is_bot AS author_is_bot
         FROM messages m JOIN users u ON u.id = m.author_id WHERE m.id = ?`,
      )
      .get(id) ?? null
  );
}

// ------------------------- Amizades e DMs: helpers -------------------------

function dmMessageDto(m: DmMessageRow, reactions: ReactionDto[] = []) {
  return {
    id: m.id,
    dmId: m.dm_id,
    author: {
      id: m.author_id,
      username: m.author_username,
      displayName: m.author_display_name,
      isBot: !!m.author_is_bot,
    },
    content: m.content,
    attachmentUrl: m.attachment_url,
    createdAt: m.created_at,
    editedAt: m.edited_at,
    reactions,
  };
}

function getDmMessage(id: string): DmMessageRow | null {
  return (
    db
      .query<DmMessageRow, [string]>(
        `SELECT m.*, u.username AS author_username, u.display_name AS author_display_name,
                u.is_bot AS author_is_bot
         FROM dm_messages m JOIN users u ON u.id = m.author_id WHERE m.id = ?`,
      )
      .get(id) ?? null
  );
}

function userById(id: string): UserRow | null {
  return db.query<UserRow, [string]>("SELECT * FROM users WHERE id = ?").get(id) ?? null;
}

/** Amizade aceita entre dois usuários (em qualquer direção). */
function areFriends(a: string, b: string): boolean {
  return !!db
    .query(
      `SELECT 1 FROM friendships WHERE status = 'accepted'
       AND ((requester_id = ? AND addressee_id = ?) OR (requester_id = ? AND addressee_id = ?))`,
    )
    .get(a, b, b, a);
}

function friendshipBetween(a: string, b: string): FriendshipRow | null {
  return (
    db
      .query<FriendshipRow, [string, string, string, string]>(
        `SELECT * FROM friendships
         WHERE (requester_id = ? AND addressee_id = ?) OR (requester_id = ? AND addressee_id = ?)`,
      )
      .get(a, b, b, a) ?? null
  );
}

function relationBetween(me: string, other: string): "friend" | "incoming" | "outgoing" | "none" {
  const f = friendshipBetween(me, other);
  if (!f) return "none";
  if (f.status === "accepted") return "friend";
  return f.requester_id === me ? "outgoing" : "incoming";
}

function notifyFriendsChanged(...userIds: string[]) {
  const event = { type: "friends.update", data: {} };
  for (const id of new Set(userIds)) hub.sendToUser(id, event);
}

function dmConversationDto(dm: DmChannelRow, meId: string) {
  const otherId = dm.user_a === meId ? dm.user_b : dm.user_a;
  const other = userById(otherId);
  const last = db
    .query<DmMessageRow, [string]>(
      `SELECT m.*, u.username AS author_username, u.display_name AS author_display_name,
              u.is_bot AS author_is_bot
       FROM dm_messages m JOIN users u ON u.id = m.author_id
       WHERE m.dm_id = ? ORDER BY m.id DESC LIMIT 1`,
    )
    .get(dm.id);
  return {
    id: dm.id,
    user: other ? publicUser(other) : null,
    lastMessage: last ? dmMessageDto(last) : null,
    createdAt: dm.created_at,
  };
}

function dmAccess(dmId: string, userId: string) {
  const dm = db.query<DmChannelRow, [string]>("SELECT * FROM dm_channels WHERE id = ?").get(dmId);
  if (!dm) return { error: "Conversa não encontrada", status: 404 as const };
  if (dm.user_a !== userId && dm.user_b !== userId) {
    return { error: "Sem acesso a esta conversa", status: 403 as const };
  }
  return { dm };
}

function planDto(p: PlanRow) {
  return {
    code: p.code,
    name: p.name,
    description: p.description,
    priceCents: p.price_cents,
    durationDays: p.duration_days,
  };
}

function paymentDto(p: PaymentRow, planName?: string) {
  return {
    id: p.id,
    planCode: p.plan_code,
    planName: planName ?? null,
    amountCents: p.amount_cents,
    txid: p.txid,
    status: p.status,
    qrPayload: p.qr_payload,
    createdAt: p.created_at,
    expiresAt: p.expires_at,
    paidAt: p.paid_at,
  };
}

function activeEntitlements(userId: string) {
  return db
    .query<
      { id: string; plan_code: string; plan_name: string; starts_at: number; ends_at: number },
      [string, number]
    >(
      `SELECT e.id, e.plan_code, p.name AS plan_name, e.starts_at, e.ends_at
       FROM entitlements e JOIN plans p ON p.code = e.plan_code
       WHERE e.user_id = ? AND e.ends_at > ? ORDER BY e.ends_at DESC`,
    )
    .all(userId, now())
    .map((e) => ({
      id: e.id,
      planCode: e.plan_code,
      planName: e.plan_name,
      startsAt: e.starts_at,
      endsAt: e.ends_at,
    }));
}

function expireOldPayments() {
  db.query("UPDATE payments SET status = 'expired' WHERE status = 'pending' AND expires_at <= ?").run(
    now(),
  );
}

function randomCode(length: number): string {
  const alphabet = "abcdefghjkmnpqrstuvwxyz23456789";
  const bytes = crypto.getRandomValues(new Uint8Array(length));
  let out = "";
  for (const b of bytes) out += alphabet[b % alphabet.length];
  return out;
}

/** Cria o servidor padrão "Soli" com o canal #geral e o convite "soli". */
function seedDefaultGuild(ownerId: string) {
  const t = now();
  const guildId = newId();
  db.query("INSERT INTO guilds (id, name, owner_id, created_at) VALUES (?, ?, ?, ?)").run(
    guildId,
    "Soli",
    ownerId,
    t,
  );
  db.query(
    "INSERT INTO channels (id, guild_id, name, type, position, created_at) VALUES (?, ?, ?, 'text', 0, ?)",
  ).run(newId(), guildId, "geral", t);
  db.query("INSERT INTO members (guild_id, user_id, joined_at) VALUES (?, ?, ?)").run(
    guildId,
    ownerId,
    t,
  );
  db.query(
    "INSERT OR IGNORE INTO invites (code, guild_id, created_by, created_at) VALUES ('soli', ?, ?, ?)",
  ).run(guildId, ownerId, t);
}

// ---------------------------------------------------------------------------
// Status
// ---------------------------------------------------------------------------

app.get("/", (c) => c.json({ name: "Soli API", ok: true, time: now() }));

// ---------------------------------------------------------------------------
// Versão do app e atualização (APK)
// ---------------------------------------------------------------------------

/** Informações públicas da versão mais recente do app + changelog. */
app.get("/app/version", async (c) => {
  const rel = readRelease();
  if (!rel) return c.json({ error: "Informações de versão indisponíveis" }, 500);
  const digest = await apkDigest(join(RELEASE_DIR, rel.apk));
  return c.json({
    version: rel.version,
    versionCode: rel.versionCode,
    apkUrl: digest ? "/app/download" : null,
    sizeBytes: digest?.size ?? 0,
    sha256: digest?.sha256 ?? null,
    notes: rel.notes ?? [],
    apiVersion: API_VERSION,
    minimumClientVersion: rel.minimumClientVersion?.trim() || null,
    recommendedClientVersion: rel.recommendedClientVersion?.trim() || null,
  });
});

/** Baixa o APK publicado da versão mais recente. */
app.get("/app/download", async (c) => {
  const rel = readRelease();
  if (!rel) return c.json({ error: "Informações de versão indisponíveis" }, 500);
  const file = Bun.file(join(RELEASE_DIR, rel.apk));
  if (!(await file.exists())) {
    return c.json({ error: "O APK dessa versão ainda não foi publicado no servidor" }, 404);
  }
  return new Response(file, {
    headers: {
      "Content-Type": "application/vnd.android.package-archive",
      "Content-Disposition": `attachment; filename="${rel.apk}"`,
      "Cache-Control": "no-store",
    },
  });
});

// ---------------------------------------------------------------------------
// Autenticação
// ---------------------------------------------------------------------------

const registerSchema = z.object({
  username: z
    .string()
    .regex(/^[a-z0-9_.]{3,20}$/, "Usuário: 3 a 20 caracteres (letras minúsculas, números, _ ou .)"),
  email: z.string().email("E-mail inválido"),
  password: z.string().min(8, "A senha precisa de pelo menos 8 caracteres").max(200),
  displayName: z.string().trim().min(1).max(40).optional(),
});

app.post("/auth/register", async (c) => {
  const parsed = registerSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);

  const { username, password } = parsed.data;
  const email = parsed.data.email.toLowerCase();
  const displayName = parsed.data.displayName || username;

  const exists = db.query("SELECT 1 FROM users WHERE username = ? OR email = ?").get(username, email);
  if (exists) return c.json({ error: "Usuário ou e-mail já cadastrado" }, 409);

  const count = db.query<{ n: number }, []>("SELECT COUNT(*) AS n FROM users WHERE is_bot = 0").get()!.n;
  const isAdmin = count === 0 ? 1 : 0;
  const id = newId();
  const hash = await Bun.password.hash(password, { algorithm: "argon2id" });
  db.query(
    "INSERT INTO users (id, username, display_name, email, password_hash, is_admin, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
  ).run(id, username, displayName, email, hash, isAdmin, now());

  if (isAdmin) seedDefaultGuild(id);

  const created = db.query<UserRow, [string]>("SELECT * FROM users WHERE id = ?").get(id)!;
  notifyWelcome(created);

  const token = createSession(id);
  return c.json({ token, user: publicUser(created) }, 201);
});

app.post("/auth/login", async (c) => {
  const body = await c.req.json().catch(() => null);
  const login = typeof body?.login === "string" ? body.login.trim().toLowerCase() : "";
  const password = typeof body?.password === "string" ? body.password : "";
  if (!login || !password) return c.json({ error: "Informe usuário/e-mail e senha" }, 400);

  const user = db
    .query<UserRow, [string]>("SELECT * FROM users WHERE (username = ? OR email = ?) AND is_bot = 0")
    .get(login, login);
  if (!user || !(await Bun.password.verify(password, user.password_hash))) {
    return c.json({ error: "Usuário ou senha inválidos" }, 401);
  }

  const token = createSession(user.id);
  return c.json({ token, user: publicUser(user) });
});

app.post("/auth/logout", requireAuth, (c) => {
  db.query("DELETE FROM sessions WHERE token = ?").run(c.get("token"));
  return c.json({ ok: true });
});

app.get("/auth/me", requireAuth, (c) => {
  const user = c.get("user");
  return c.json({ user: publicUser(user), entitlements: activeEntitlements(user.id) });
});

// ---------------------------------------------------------------------------
// Servidores (guilds), canais e convites
// ---------------------------------------------------------------------------

app.get("/guilds", requireAuth, (c) => {
  const user = c.get("user");
  const rows = db
    .query<GuildRow, [string]>(
      `SELECT g.* FROM guilds g JOIN members m ON m.guild_id = g.id
       WHERE m.user_id = ? ORDER BY m.joined_at`,
    )
    .all(user.id);
  return c.json({ guilds: rows.map((g) => guildDto(g, user.id)) });
});

app.post("/guilds", requireAuth, async (c) => {
  const user = c.get("user");
  const body = await c.req.json().catch(() => null);
  const name = typeof body?.name === "string" ? body.name.trim() : "";
  if (name.length < 2 || name.length > 50) {
    return c.json({ error: "Nome do servidor: 2 a 50 caracteres" }, 400);
  }

  const limits = limitsFor(user.id);
  const owned = ownedGuildCount(user.id);
  if (owned >= limits.maxOwnedGuilds) {
    return c.json(
      {
        error:
          `Você já é dono de ${owned} servidores (limite do plano ${limits === LIMITS.plus ? "Soli+" : "gratuito"}).` +
          (limits === LIMITS.plus
            ? ""
            : ` Assine o Soli+ para criar até ${LIMITS.plus.maxOwnedGuilds} servidores.`),
      },
      403,
    );
  }

  const t = now();
  const guildId = newId();
  db.query("INSERT INTO guilds (id, name, owner_id, created_at) VALUES (?, ?, ?, ?)").run(
    guildId,
    name,
    user.id,
    t,
  );
  db.query(
    "INSERT INTO channels (id, guild_id, name, type, position, created_at) VALUES (?, ?, ?, 'text', 0, ?)",
  ).run(newId(), guildId, "geral", t);
  db.query("INSERT INTO members (guild_id, user_id, joined_at) VALUES (?, ?, ?)").run(
    guildId,
    user.id,
    t,
  );
  const code = randomCode(8);
  db.query("INSERT INTO invites (code, guild_id, created_by, created_at) VALUES (?, ?, ?, ?)").run(
    code,
    guildId,
    user.id,
    t,
  );

  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(guildId)!;
  return c.json({ guild: { ...guildDto(guild, user.id), inviteCode: code } }, 201);
});

app.get("/guilds/:id", requireAuth, (c) => {
  const user = c.get("user");
  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(c.req.param("id"));
  if (!guild) return c.json({ error: "Servidor não encontrado" }, 404);
  if (!isMember(guild.id, user.id)) return c.json({ error: "Você não é membro deste servidor" }, 403);
  return c.json({
    guild: {
      ...guildDto(guild, user.id),
      members: guildMembers(guild.id),
      online: hub.onlineUserIds(),
      roles: guildRoles(guild.id),
      roleLimit: limitsFor(guild.owner_id).maxRolesPerGuild,
    },
  });
});

app.post("/guilds/:id/channels", requireAuth, async (c) => {
  const user = c.get("user");
  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(c.req.param("id"));
  if (!guild) return c.json({ error: "Servidor não encontrado" }, 404);
  if (guild.owner_id !== user.id) return c.json({ error: "Só o dono pode criar canais" }, 403);

  const body = await c.req.json().catch(() => null);
  const raw = typeof body?.name === "string" ? body.name.trim().toLowerCase() : "";
  const name = raw
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^a-z0-9-]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 30);
  if (name.length < 1) return c.json({ error: "Nome do canal inválido" }, 400);

  const count = db
    .query<{ n: number }, [string]>("SELECT COUNT(*) AS n FROM channels WHERE guild_id = ?")
    .get(guild.id)!.n;
  const id = newId();
  db.query(
    "INSERT INTO channels (id, guild_id, name, type, position, created_at) VALUES (?, ?, ?, 'text', ?, ?)",
  ).run(id, guild.id, name, count, now());

  const channel = db.query<ChannelRow, [string]>("SELECT * FROM channels WHERE id = ?").get(id)!;
  // Cada membro recebe o canal com as próprias permissões (só quem pode ver).
  for (const memberId of channelViewerIds(guild.id, channel.id)) {
    hub.sendToUser(memberId, {
      type: "channel.create",
      data: channelDtoFor(channel, guild, memberId),
    });
  }
  return c.json({ channel: channelDtoFor(channel, guild, user.id) }, 201);
});

app.post("/guilds/:id/invites", requireAuth, (c) => {
  const user = c.get("user");
  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(c.req.param("id"));
  if (!guild) return c.json({ error: "Servidor não encontrado" }, 404);
  if (guild.owner_id !== user.id) return c.json({ error: "Só o dono pode gerar convites" }, 403);

  const code = randomCode(8);
  db.query("INSERT INTO invites (code, guild_id, created_by, created_at) VALUES (?, ?, ?, ?)").run(
    code,
    guild.id,
    user.id,
    now(),
  );
  return c.json({ code }, 201);
});

app.get("/invites/:code", requireAuth, (c) => {
  const invite = db
    .query<{ guild_id: string; expires_at: number | null; max_uses: number | null; uses: number }, [string]>(
      "SELECT guild_id, expires_at, max_uses, uses FROM invites WHERE code = ?",
    )
    .get(c.req.param("code").toLowerCase());
  if (!invite) return c.json({ error: "Convite inválido" }, 404);
  if (invite.expires_at && invite.expires_at < now()) return c.json({ error: "Convite expirado" }, 410);
  if (invite.max_uses && invite.uses >= invite.max_uses) {
    return c.json({ error: "Convite esgotado" }, 410);
  }
  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(invite.guild_id)!;
  const members = db
    .query<{ n: number }, [string]>("SELECT COUNT(*) AS n FROM members WHERE guild_id = ?")
    .get(guild.id)!.n;
  return c.json({ guild: { id: guild.id, name: guild.name, memberCount: members } });
});

app.post("/invites/:code/join", requireAuth, (c) => {
  const user = c.get("user");
  const invite = db
    .query<{ guild_id: string; expires_at: number | null; max_uses: number | null; uses: number }, [string]>(
      "SELECT guild_id, expires_at, max_uses, uses FROM invites WHERE code = ?",
    )
    .get(c.req.param("code").toLowerCase());
  if (!invite) return c.json({ error: "Convite inválido" }, 404);
  if (invite.expires_at && invite.expires_at < now()) return c.json({ error: "Convite expirado" }, 410);
  if (invite.max_uses && invite.uses >= invite.max_uses) {
    return c.json({ error: "Convite esgotado" }, 410);
  }

  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(invite.guild_id)!;
  if (!isMember(guild.id, user.id)) {
    db.query("INSERT INTO members (guild_id, user_id, joined_at) VALUES (?, ?, ?)").run(
      guild.id,
      user.id,
      now(),
    );
    db.query("UPDATE invites SET uses = uses + 1 WHERE code = ?").run(c.req.param("code").toLowerCase());
    hub.broadcastGuild(guild.id, {
      type: "member.join",
      data: { guildId: guild.id, user: publicUser(user) },
    });
  }
  return c.json({ guild: guildDto(guild, user.id) });
});

app.post("/guilds/:id/leave", requireAuth, (c) => {
  const user = c.get("user");
  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(c.req.param("id"));
  if (!guild) return c.json({ error: "Servidor não encontrado" }, 404);
  if (guild.owner_id === user.id) return c.json({ error: "O dono não pode sair do próprio servidor" }, 400);
  db.query("DELETE FROM members WHERE guild_id = ? AND user_id = ?").run(guild.id, user.id);
  hub.broadcastGuild(guild.id, {
    type: "member.leave",
    data: { guildId: guild.id, userId: user.id },
  });
  return c.json({ ok: true });
});

// ---------------------------------------------------------------------------
// Cargos (roles)
// ---------------------------------------------------------------------------

function ownedGuild(guildId: string, userId: string) {
  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(guildId);
  if (!guild) return { error: "Servidor não encontrado", status: 404 as const };
  if (guild.owner_id !== userId) return { error: "Só o dono pode gerenciar cargos", status: 403 as const };
  return { guild };
}

const roleSchema = z.object({
  name: z.string().trim().min(1, "Informe o nome do cargo").max(30, "Nome do cargo: até 30 caracteres"),
  color: z.string().regex(/^#[0-9A-Fa-f]{6}$/, "Cor inválida (use #RRGGBB)").optional(),
  manageMessages: z.boolean().optional(),
});

app.post("/guilds/:id/roles", requireAuth, async (c) => {
  const user = c.get("user");
  const access = ownedGuild(c.req.param("id"), user.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const parsed = roleSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);

  const limits = limitsFor(access.guild.owner_id);
  const count = roleCount(access.guild.id);
  if (count >= limits.maxRolesPerGuild) {
    return c.json(
      {
        error:
          `Limite de ${limits.maxRolesPerGuild} cargos por servidor no plano ${limits === LIMITS.plus ? "Soli+" : "gratuito"}.` +
          (limits === LIMITS.plus ? "" : ` Assine o Soli+ para ter até ${LIMITS.plus.maxRolesPerGuild} cargos.`),
      },
      403,
    );
  }

  const id = newId();
  db.query(
    "INSERT INTO roles (id, guild_id, name, color, position, permissions, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
  ).run(
    id,
    access.guild.id,
    parsed.data.name,
    (parsed.data.color ?? "#7C6CFF").toUpperCase(),
    count,
    parsed.data.manageMessages ? PERM.MANAGE : 0,
    now(),
  );
  const role = db.query<RoleRow, [string]>("SELECT * FROM roles WHERE id = ?").get(id)!;
  const dto = roleDto(role);
  hub.broadcastGuild(access.guild.id, { type: "role.create", data: dto });
  return c.json({ role: dto, roleLimit: limits.maxRolesPerGuild }, 201);
});

const roleUpdateSchema = z.object({
  manageMessages: z.boolean({ message: "Informe manageMessages (true ou false)" }),
});

/** Liga/desliga permissões gerais do cargo (por enquanto: apagar mensagens de outros). */
app.patch("/roles/:id", requireAuth, async (c) => {
  const user = c.get("user");
  const role = db.query<RoleRow, [string]>("SELECT * FROM roles WHERE id = ?").get(c.req.param("id"));
  if (!role) return c.json({ error: "Cargo não encontrado" }, 404);
  const access = ownedGuild(role.guild_id, user.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const parsed = roleUpdateSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);

  const permissions = parsed.data.manageMessages
    ? role.permissions | PERM.MANAGE
    : role.permissions & ~PERM.MANAGE;
  db.query("UPDATE roles SET permissions = ? WHERE id = ?").run(permissions, role.id);
  const updated = db.query<RoleRow, [string]>("SELECT * FROM roles WHERE id = ?").get(role.id)!;
  hub.broadcastGuild(role.guild_id, { type: "guild.refresh", data: { guildId: role.guild_id } });
  return c.json({ role: roleDto(updated) });
});

app.delete("/roles/:id", requireAuth, (c) => {
  const user = c.get("user");
  const role = db.query<RoleRow, [string]>("SELECT * FROM roles WHERE id = ?").get(c.req.param("id"));
  if (!role) return c.json({ error: "Cargo não encontrado" }, 404);
  const access = ownedGuild(role.guild_id, user.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  db.query("DELETE FROM channel_overwrites WHERE target_id = ?").run(role.id);
  db.query("DELETE FROM roles WHERE id = ?").run(role.id);
  hub.broadcastGuild(role.guild_id, {
    type: "role.delete",
    data: { id: role.id, guildId: role.guild_id },
  });
  return c.json({ ok: true });
});

app.post("/guilds/:id/members/:userId/roles", requireAuth, async (c) => {
  const user = c.get("user");
  const guildId = c.req.param("id");
  const targetId = c.req.param("userId");
  const access = ownedGuild(guildId, user.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);
  if (!isMember(guildId, targetId)) return c.json({ error: "Esse usuário não é membro do servidor" }, 404);

  const body = await c.req.json().catch(() => null);
  const roleId = typeof body?.roleId === "string" ? body.roleId : "";
  const role = db
    .query<RoleRow, [string, string]>("SELECT * FROM roles WHERE id = ? AND guild_id = ?")
    .get(roleId, guildId);
  if (!role) return c.json({ error: "Cargo não encontrado neste servidor" }, 404);

  db.query(
    "INSERT OR IGNORE INTO member_roles (guild_id, user_id, role_id, assigned_at) VALUES (?, ?, ?, ?)",
  ).run(guildId, targetId, role.id, now());
  const roles = memberRoles(guildId, targetId);
  hub.broadcastGuild(guildId, { type: "member.update", data: { guildId, userId: targetId, roles } });
  return c.json({ roles });
});

app.delete("/guilds/:id/members/:userId/roles/:roleId", requireAuth, (c) => {
  const user = c.get("user");
  const guildId = c.req.param("id");
  const targetId = c.req.param("userId");
  const roleId = c.req.param("roleId");
  const access = ownedGuild(guildId, user.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  db.query("DELETE FROM member_roles WHERE guild_id = ? AND user_id = ? AND role_id = ?").run(
    guildId,
    targetId,
    roleId,
  );
  const roles = memberRoles(guildId, targetId);
  hub.broadcastGuild(guildId, { type: "member.update", data: { guildId, userId: targetId, roles } });
  return c.json({ roles });
});

// ---------------------------------------------------------------------------
// Mensagens
// ---------------------------------------------------------------------------

/**
 * Confere se o usuário é membro, pode VER o canal e tem as permissões extras pedidas.
 * Sempre exige VER; `required` é a máscara do que a ação precisa além de VER.
 */
function channelAccess(channelId: string, userId: string, required: number = 0) {
  const channel = db.query<ChannelRow, [string]>("SELECT * FROM channels WHERE id = ?").get(channelId);
  if (!channel) return { error: "Canal não encontrado", status: 404 as const };
  if (!isMember(channel.guild_id, userId)) {
    return { error: "Você não é membro deste servidor", status: 403 as const };
  }
  const perms = effectivePermissions(channel.guild_id, channel.id, userId);
  if ((perms & PERM.VIEW) === 0) {
    return { error: "Você não tem permissão para ver este canal", status: 403 as const };
  }
  if ((perms & required) !== required) {
    const message =
      (required & PERM.SEND) !== 0
        ? "Você não tem permissão para enviar mensagens neste canal"
        : (required & PERM.ATTACH) !== 0
          ? "Você não tem permissão para enviar imagens neste canal"
          : (required & PERM.MANAGE) !== 0
            ? "Você não tem permissão para apagar mensagens de outros neste canal"
            : "Você não tem permissão para fazer isso neste canal";
    return { error: message, status: 403 as const };
  }
  return { channel, perms };
}

app.get("/channels/:id/messages", requireAuth, (c) => {
  const user = c.get("user");
  const access = channelAccess(c.req.param("id"), user.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const rawLimit = Number.parseInt(c.req.query("limit") ?? "50", 10);
  const limit = Math.min(Math.max(Number.isFinite(rawLimit) ? rawLimit : 50, 1), 100);
  const before = c.req.query("before");

  const baseSelect = `SELECT m.*, u.username AS author_username, u.display_name AS author_display_name,
                             u.is_bot AS author_is_bot
                      FROM messages m JOIN users u ON u.id = m.author_id`;
  const rows = before
    ? db
        .query<MessageRow, [string, string, number]>(
          `${baseSelect} WHERE m.channel_id = ? AND m.id < ? ORDER BY m.id DESC LIMIT ?`,
        )
        .all(access.channel.id, before, limit)
    : db
        .query<MessageRow, [string, number]>(
          `${baseSelect} WHERE m.channel_id = ? ORDER BY m.id DESC LIMIT ?`,
        )
        .all(access.channel.id, limit);

  rows.reverse();
  const rmap = reactionsMap("message_reactions", rows.map((m) => m.id));
  return c.json({ messages: rows.map((m) => messageDto(m, rmap.get(m.id) ?? [])) });
});

const messageSchema = z
  .object({
    content: z.string().max(4000, "Mensagem muito longa (máximo 4000 caracteres)").optional(),
    attachmentUrl: z
      .string()
      .regex(/^\/uploads\/[A-Za-z0-9-]+\.(png|jpg|gif|webp)$/, "Anexo inválido")
      .optional(),
  })
  .refine((v) => (v.content?.trim().length ?? 0) > 0 || !!v.attachmentUrl, {
    message: "Escreva uma mensagem ou envie uma imagem",
  });

app.post("/channels/:id/messages", requireAuth, async (c) => {
  const user = c.get("user");
  const access = channelAccess(c.req.param("id"), user.id, PERM.SEND);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const parsed = messageSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);
  if (parsed.data.attachmentUrl && (access.perms & PERM.ATTACH) === 0) {
    return c.json({ error: "Você não tem permissão para enviar imagens neste canal" }, 403);
  }

  const id = newId();
  db.query(
    "INSERT INTO messages (id, channel_id, author_id, content, attachment_url, created_at) VALUES (?, ?, ?, ?, ?, ?)",
  ).run(
    id,
    access.channel.id,
    user.id,
    parsed.data.content?.trim() ?? "",
    parsed.data.attachmentUrl ?? null,
    now(),
  );

  const dto = messageDto(getMessage(id)!);
  sendToChannelViewers(access.channel.guild_id, access.channel.id, {
    type: "message.create",
    data: dto,
  });
  return c.json({ message: dto }, 201);
});

const editMessageSchema = z.object({
  content: z
    .string()
    .trim()
    .min(1, "Escreva a mensagem")
    .max(4000, "Mensagem muito longa (máximo 4000 caracteres)"),
});

app.patch("/messages/:id", requireAuth, async (c) => {
  const user = c.get("user");
  const msg = db.query<MessageRow, [string]>("SELECT * FROM messages WHERE id = ?").get(c.req.param("id"));
  if (!msg) return c.json({ error: "Mensagem não encontrada" }, 404);
  if (msg.author_id === BOT_ID) {
    return c.json({ error: "Mensagens do Soli Bot não podem ser editadas" }, 403);
  }
  if (msg.author_id !== user.id) {
    return c.json({ error: "Só o autor pode editar esta mensagem" }, 403);
  }
  const access = channelAccess(msg.channel_id, user.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const parsed = editMessageSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);

  db.query("UPDATE messages SET content = ?, edited_at = ? WHERE id = ?").run(
    parsed.data.content,
    now(),
    msg.id,
  );
  const dto = messageDto(getMessage(msg.id)!, reactionsFor("message_reactions", msg.id));
  sendToChannelViewers(access.channel.guild_id, msg.channel_id, {
    type: "message.update",
    data: dto,
  });
  return c.json({ message: dto });
});

const reactionSchema = z.object({
  emoji: z
    .string()
    .refine((e) => (ALLOWED_EMOJIS as readonly string[]).includes(e), "Emoji não suportado"),
});

/** Liga/desliga a reação do usuário em uma mensagem do canal (precisa poder enviar). */
app.post("/messages/:id/reactions", requireAuth, async (c) => {
  const user = c.get("user");
  const msg = db.query<MessageRow, [string]>("SELECT * FROM messages WHERE id = ?").get(c.req.param("id"));
  if (!msg) return c.json({ error: "Mensagem não encontrada" }, 404);
  const access = channelAccess(msg.channel_id, user.id, PERM.SEND);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const parsed = reactionSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);
  const emoji = parsed.data.emoji;

  const existing = db
    .query("SELECT 1 FROM message_reactions WHERE message_id = ? AND user_id = ? AND emoji = ?")
    .get(msg.id, user.id, emoji);
  if (existing) {
    db.query("DELETE FROM message_reactions WHERE message_id = ? AND user_id = ? AND emoji = ?").run(
      msg.id,
      user.id,
      emoji,
    );
  } else {
    db.query(
      "INSERT INTO message_reactions (message_id, user_id, emoji, created_at) VALUES (?, ?, ?, ?)",
    ).run(msg.id, user.id, emoji, now());
  }

  const dto = messageDto(getMessage(msg.id)!, reactionsFor("message_reactions", msg.id));
  sendToChannelViewers(access.channel.guild_id, msg.channel_id, {
    type: "message.update",
    data: dto,
  });
  return c.json({ message: dto });
});

app.delete("/messages/:id", requireAuth, (c) => {
  const user = c.get("user");
  const msg = db.query<MessageRow, [string]>("SELECT * FROM messages WHERE id = ?").get(c.req.param("id"));
  if (!msg) return c.json({ error: "Mensagem não encontrada" }, 404);
  if (msg.author_id === BOT_ID) {
    return c.json({ error: "Mensagens do Soli Bot não podem ser apagadas" }, 403);
  }

  const channel = db.query<ChannelRow, [string]>("SELECT * FROM channels WHERE id = ?").get(msg.channel_id)!;
  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(channel.guild_id)!;
  const perms = effectivePermissions(guild.id, channel.id, user.id);
  if ((perms & PERM.VIEW) === 0) {
    return c.json({ error: "Você não tem permissão para ver este canal" }, 403);
  }
  // Pode apagar: quem escreveu, o dono do servidor ou um cargo com "apagar mensagens de outros".
  if (msg.author_id !== user.id && (perms & PERM.MANAGE) === 0) {
    return c.json({ error: "Sem permissão para apagar esta mensagem" }, 403);
  }

  db.query("DELETE FROM message_reactions WHERE message_id = ?").run(msg.id);
  db.query("DELETE FROM messages WHERE id = ?").run(msg.id);
  sendToChannelViewers(guild.id, channel.id, {
    type: "message.delete",
    data: { id: msg.id, channelId: msg.channel_id },
  });
  return c.json({ ok: true });
});

// ---------------------------------------------------------------------------
// Permissões do canal (exceções por cargo / @todos)
// ---------------------------------------------------------------------------

const overwriteSchema = z
  .object({
    allow: z.number().int().min(0).max(ALL_PERMS),
    deny: z.number().int().min(0).max(ALL_PERMS),
  })
  .refine((v) => (v.allow & v.deny) === 0, {
    message: "Uma permissão não pode ser permitida e negada ao mesmo tempo",
  });

/**
 * Define a exceção de um cargo (ou de "@todos") em um canal.
 * `allow` e `deny` são máscaras de bits; 0/0 remove a exceção (volta ao padrão).
 * Só o dono do servidor pode alterar.
 */
app.put("/channels/:id/permissions/:targetId", requireAuth, async (c) => {
  const user = c.get("user");
  const channel = db.query<ChannelRow, [string]>("SELECT * FROM channels WHERE id = ?").get(c.req.param("id"));
  if (!channel) return c.json({ error: "Canal não encontrado" }, 404);
  const guild = db.query<GuildRow, [string]>("SELECT * FROM guilds WHERE id = ?").get(channel.guild_id);
  if (!guild) return c.json({ error: "Servidor não encontrado" }, 404);
  if (guild.owner_id !== user.id) {
    return c.json({ error: "Só o dono pode alterar permissões de canais" }, 403);
  }

  const targetId = c.req.param("targetId");
  if (targetId !== EVERYONE_TARGET) {
    const role = db
      .query<RoleRow, [string, string]>("SELECT * FROM roles WHERE id = ? AND guild_id = ?")
      .get(targetId, guild.id);
    if (!role) return c.json({ error: "Cargo não encontrado neste servidor" }, 404);
  }

  const parsed = overwriteSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);
  const { allow, deny } = parsed.data;

  if (allow === 0 && deny === 0) {
    db.query("DELETE FROM channel_overwrites WHERE channel_id = ? AND target_id = ?").run(
      channel.id,
      targetId,
    );
  } else {
    db.query(
      `INSERT INTO channel_overwrites (channel_id, target_id, allow, deny) VALUES (?, ?, ?, ?)
       ON CONFLICT(channel_id, target_id) DO UPDATE SET allow = excluded.allow, deny = excluded.deny`,
    ).run(channel.id, targetId, allow, deny);
  }

  // Cada membro precisa recalcular o que vê (quem perdeu "ver" deixa de receber o canal).
  hub.broadcastGuild(guild.id, { type: "guild.refresh", data: { guildId: guild.id } });
  return c.json({ channel: channelDto(channel, ALL_PERMS, true) });
});

// ---------------------------------------------------------------------------
// Amizades
// ---------------------------------------------------------------------------

/** Busca usuários pelo @username ou nome (para adicionar amigos). */
app.get("/users/search", requireAuth, (c) => {
  const me = c.get("user");
  const q = (c.req.query("q") ?? "").trim().replace(/^@/, "").slice(0, 40);
  if (q.length < 1) return c.json({ users: [] });
  const like = `%${q.replace(/[%_]/g, "")}%`;
  const rows = db
    .query<UserRow, [string, string, string]>(
      `SELECT * FROM users
       WHERE id != ? AND is_bot = 0 AND (username LIKE ? COLLATE NOCASE OR display_name LIKE ? COLLATE NOCASE)
       ORDER BY username LIMIT 12`,
    )
    .all(me.id, like, like);
  return c.json({
    users: rows.map((u) => ({ ...publicUser(u), relation: relationBetween(me.id, u.id) })),
  });
});

/** Lista amigos, pedidos recebidos e pedidos enviados. */
app.get("/friends", requireAuth, (c) => {
  const me = c.get("user");
  const friends = db
    .query<UserRow & { since: number }, [string, string, string]>(
      `SELECT u.*, f.accepted_at AS since
       FROM friendships f
       JOIN users u ON u.id = CASE WHEN f.requester_id = ? THEN f.addressee_id ELSE f.requester_id END
       WHERE f.status = 'accepted' AND (f.requester_id = ? OR f.addressee_id = ?)
       ORDER BY u.display_name COLLATE NOCASE, u.username`,
    )
    .all(me.id, me.id, me.id)
    .map((u) => ({ ...publicUser(u), since: u.since ?? 0 }));

  const incoming = db
    .query<UserRow & { request_id: string; request_created_at: number }, [string]>(
      `SELECT u.*, f.id AS request_id, f.created_at AS request_created_at
       FROM friendships f JOIN users u ON u.id = f.requester_id
       WHERE f.addressee_id = ? AND f.status = 'pending'
       ORDER BY f.created_at DESC`,
    )
    .all(me.id)
    .map((r) => ({ id: r.request_id, user: publicUser(r), createdAt: r.request_created_at }));

  const outgoing = db
    .query<UserRow & { request_id: string; request_created_at: number }, [string]>(
      `SELECT u.*, f.id AS request_id, f.created_at AS request_created_at
       FROM friendships f JOIN users u ON u.id = f.addressee_id
       WHERE f.requester_id = ? AND f.status = 'pending'
       ORDER BY f.created_at DESC`,
    )
    .all(me.id)
    .map((r) => ({ id: r.request_id, user: publicUser(r), createdAt: r.request_created_at }));

  return c.json({ friends, incoming, outgoing });
});

/** Envia um pedido de amizade pelo @username. Se a pessoa já te pediu, aceita na hora. */
app.post("/friends/requests", requireAuth, async (c) => {
  const me = c.get("user");
  const body = await c.req.json().catch(() => null);
  const username =
    typeof body?.username === "string" ? body.username.trim().replace(/^@/, "").toLowerCase() : "";
  if (!username) return c.json({ error: "Informe o nome de usuário" }, 400);

  const target = db
    .query<UserRow, [string]>("SELECT * FROM users WHERE username = ? AND is_bot = 0")
    .get(username);
  if (!target) return c.json({ error: "Usuário não encontrado" }, 404);
  if (target.id === me.id) return c.json({ error: "Você não pode adicionar a si mesmo" }, 400);

  const existing = friendshipBetween(me.id, target.id);
  if (existing) {
    if (existing.status === "accepted") {
      return c.json({ error: "Vocês já são amigos" }, 409);
    }
    if (existing.requester_id === me.id) {
      return c.json({ error: "Você já enviou um pedido para essa pessoa" }, 409);
    }
    // A pessoa já tinha mandado pedido: aceita automaticamente.
    const t = now();
    db.query("UPDATE friendships SET status = 'accepted', accepted_at = ? WHERE id = ?").run(
      t,
      existing.id,
    );
    notifyFriendsChanged(me.id, target.id);
    return c.json({
      friendship: { id: existing.id, status: "accepted", user: publicUser(target) },
      autoAccepted: true,
    });
  }

  const id = newId();
  db.query(
    "INSERT INTO friendships (id, requester_id, addressee_id, status, created_at) VALUES (?, ?, ?, 'pending', ?)",
  ).run(id, me.id, target.id, now());
  notifyFriendsChanged(me.id, target.id);
  return c.json(
    { friendship: { id, status: "pending", user: publicUser(target) }, autoAccepted: false },
    201,
  );
});

/** Aceita um pedido de amizade recebido. */
app.post("/friends/requests/:id/accept", requireAuth, (c) => {
  const me = c.get("user");
  const f = db
    .query<FriendshipRow, [string]>("SELECT * FROM friendships WHERE id = ?")
    .get(c.req.param("id"));
  if (!f) return c.json({ error: "Pedido não encontrado" }, 404);
  if (f.addressee_id !== me.id) {
    return c.json({ error: "Só quem recebeu o pedido pode aceitar" }, 403);
  }
  if (f.status === "accepted") {
    return c.json({ ok: true, alreadyFriends: true, since: f.accepted_at });
  }
  if (f.status !== "pending") return c.json({ error: "Pedido não está mais pendente" }, 409);

  const t = now();
  db.query("UPDATE friendships SET status = 'accepted', accepted_at = ? WHERE id = ?").run(t, f.id);
  notifyFriendsChanged(f.requester_id, f.addressee_id);
  const requester = userById(f.requester_id);
  return c.json({ ok: true, since: t, friend: requester ? { ...publicUser(requester), since: t } : null });
});

/** Recusa um pedido recebido ou cancela um pedido enviado. */
app.post("/friends/requests/:id/decline", requireAuth, (c) => {
  const me = c.get("user");
  const f = db
    .query<FriendshipRow, [string]>("SELECT * FROM friendships WHERE id = ?")
    .get(c.req.param("id"));
  if (!f) return c.json({ error: "Pedido não encontrado" }, 404);
  if (f.requester_id !== me.id && f.addressee_id !== me.id) {
    return c.json({ error: "Pedido não pertence a você" }, 403);
  }
  if (f.status !== "pending") {
    return c.json({ error: "Só é possível cancelar pedidos pendentes" }, 409);
  }
  db.query("DELETE FROM friendships WHERE id = ?").run(f.id);
  notifyFriendsChanged(f.requester_id, f.addressee_id);
  return c.json({ ok: true });
});

/** Desfaz uma amizade. */
app.delete("/friends/:userId", requireAuth, (c) => {
  const me = c.get("user");
  const otherId = c.req.param("userId");
  const res = db
    .query(
      `DELETE FROM friendships WHERE status = 'accepted'
       AND ((requester_id = ? AND addressee_id = ?) OR (requester_id = ? AND addressee_id = ?))`,
    )
    .run(me.id, otherId, otherId, me.id);
  if (res.changes === 0) return c.json({ error: "Amizade não encontrada" }, 404);
  notifyFriendsChanged(me.id, otherId);
  return c.json({ ok: true });
});

// ---------------------------------------------------------------------------
// Mensagens diretas (DMs)
// ---------------------------------------------------------------------------

/** Lista as conversas diretas do usuário, da mais recente para a mais antiga. */
app.get("/dms", requireAuth, (c) => {
  const me = c.get("user");
  const rows = db
    .query<DmChannelRow, [string, string]>(
      `SELECT c.* FROM dm_channels c
       LEFT JOIN (
         SELECT dm_id, MAX(created_at) AS last_at FROM dm_messages GROUP BY dm_id
       ) m ON m.dm_id = c.id
       WHERE c.user_a = ? OR c.user_b = ?
       ORDER BY COALESCE(m.last_at, c.created_at) DESC`,
    )
    .all(me.id, me.id);
  return c.json({ dms: rows.map((d) => dmConversationDto(d, me.id)) });
});

/** Abre (ou cria) a conversa direta com um amigo. */
app.post("/dms", requireAuth, async (c) => {
  const me = c.get("user");
  const body = await c.req.json().catch(() => null);
  const otherId = typeof body?.userId === "string" ? body.userId : "";
  if (!otherId) return c.json({ error: "Informe o usuário" }, 400);
  if (otherId === me.id) return c.json({ error: "Você não pode conversar consigo mesmo" }, 400);

  const other = userById(otherId);
  if (!other || other.is_bot) return c.json({ error: "Usuário não encontrado" }, 404);
  if (!areFriends(me.id, otherId)) {
    return c.json(
      { error: "Só é possível mandar mensagem para amigos. Envie um pedido de amizade primeiro." },
      403,
    );
  }

  const [a, b] = me.id < otherId ? [me.id, otherId] : [otherId, me.id];
  let dm = db
    .query<DmChannelRow, [string, string]>("SELECT * FROM dm_channels WHERE user_a = ? AND user_b = ?")
    .get(a, b);
  const created = !dm;
  if (!dm) {
    const id = newId();
    db.query("INSERT INTO dm_channels (id, user_a, user_b, created_at) VALUES (?, ?, ?, ?)").run(
      id,
      a,
      b,
      now(),
    );
    dm = db.query<DmChannelRow, [string]>("SELECT * FROM dm_channels WHERE id = ?").get(id)!;
  }
  return c.json({ dm: dmConversationDto(dm, me.id) }, created ? 201 : 200);
});

app.get("/dms/:id/messages", requireAuth, (c) => {
  const me = c.get("user");
  const access = dmAccess(c.req.param("id"), me.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const rawLimit = Number.parseInt(c.req.query("limit") ?? "50", 10);
  const limit = Math.min(Math.max(Number.isFinite(rawLimit) ? rawLimit : 50, 1), 100);
  const before = c.req.query("before");

  const baseSelect = `SELECT m.*, u.username AS author_username, u.display_name AS author_display_name,
                             u.is_bot AS author_is_bot
                      FROM dm_messages m JOIN users u ON u.id = m.author_id`;
  const rows = before
    ? db
        .query<DmMessageRow, [string, string, number]>(
          `${baseSelect} WHERE m.dm_id = ? AND m.id < ? ORDER BY m.id DESC LIMIT ?`,
        )
        .all(access.dm.id, before, limit)
    : db
        .query<DmMessageRow, [string, number]>(
          `${baseSelect} WHERE m.dm_id = ? ORDER BY m.id DESC LIMIT ?`,
        )
        .all(access.dm.id, limit);

  rows.reverse();
  const rmap = reactionsMap("dm_message_reactions", rows.map((m) => m.id));
  return c.json({ messages: rows.map((m) => dmMessageDto(m, rmap.get(m.id) ?? [])) });
});

app.post("/dms/:id/messages", requireAuth, async (c) => {
  const me = c.get("user");
  const access = dmAccess(c.req.param("id"), me.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const otherId = access.dm.user_a === me.id ? access.dm.user_b : access.dm.user_a;
  if (!areFriends(me.id, otherId)) {
    return c.json({ error: "Vocês não são mais amigos. Envie um novo pedido de amizade." }, 403);
  }

  const parsed = messageSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);

  const id = newId();
  db.query(
    "INSERT INTO dm_messages (id, dm_id, author_id, content, attachment_url, created_at) VALUES (?, ?, ?, ?, ?, ?)",
  ).run(
    id,
    access.dm.id,
    me.id,
    parsed.data.content?.trim() ?? "",
    parsed.data.attachmentUrl ?? null,
    now(),
  );

  const dto = dmMessageDto(getDmMessage(id)!);
  hub.sendToUsers([access.dm.user_a, access.dm.user_b], { type: "dm.message.create", data: dto });
  return c.json({ message: dto }, 201);
});

app.patch("/dm-messages/:id", requireAuth, async (c) => {
  const me = c.get("user");
  const msg = db
    .query<DmMessageRow, [string]>("SELECT * FROM dm_messages WHERE id = ?")
    .get(c.req.param("id"));
  if (!msg) return c.json({ error: "Mensagem não encontrada" }, 404);
  if (msg.author_id !== me.id) {
    return c.json({ error: "Só o autor pode editar esta mensagem" }, 403);
  }
  const access = dmAccess(msg.dm_id, me.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);

  const parsed = editMessageSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);

  db.query("UPDATE dm_messages SET content = ?, edited_at = ? WHERE id = ?").run(
    parsed.data.content,
    now(),
    msg.id,
  );
  const dto = dmMessageDto(getDmMessage(msg.id)!, reactionsFor("dm_message_reactions", msg.id));
  hub.sendToUsers([access.dm.user_a, access.dm.user_b], { type: "dm.message.update", data: dto });
  return c.json({ message: dto });
});

/** Liga/desliga a reação do usuário em uma mensagem direta (só entre amigos). */
app.post("/dm-messages/:id/reactions", requireAuth, async (c) => {
  const me = c.get("user");
  const msg = db
    .query<DmMessageRow, [string]>("SELECT * FROM dm_messages WHERE id = ?")
    .get(c.req.param("id"));
  if (!msg) return c.json({ error: "Mensagem não encontrada" }, 404);
  const access = dmAccess(msg.dm_id, me.id);
  if ("error" in access) return c.json({ error: access.error }, access.status);
  const otherId = access.dm.user_a === me.id ? access.dm.user_b : access.dm.user_a;
  if (!areFriends(me.id, otherId)) {
    return c.json({ error: "Vocês não são mais amigos. Envie um novo pedido de amizade." }, 403);
  }

  const parsed = reactionSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) return c.json({ error: firstIssue(parsed.error) }, 400);
  const emoji = parsed.data.emoji;

  const existing = db
    .query("SELECT 1 FROM dm_message_reactions WHERE message_id = ? AND user_id = ? AND emoji = ?")
    .get(msg.id, me.id, emoji);
  if (existing) {
    db.query(
      "DELETE FROM dm_message_reactions WHERE message_id = ? AND user_id = ? AND emoji = ?",
    ).run(msg.id, me.id, emoji);
  } else {
    db.query(
      "INSERT INTO dm_message_reactions (message_id, user_id, emoji, created_at) VALUES (?, ?, ?, ?)",
    ).run(msg.id, me.id, emoji, now());
  }

  const dto = dmMessageDto(getDmMessage(msg.id)!, reactionsFor("dm_message_reactions", msg.id));
  hub.sendToUsers([access.dm.user_a, access.dm.user_b], { type: "dm.message.update", data: dto });
  return c.json({ message: dto });
});

app.delete("/dm-messages/:id", requireAuth, (c) => {
  const me = c.get("user");
  const msg = db
    .query<DmMessageRow, [string]>("SELECT * FROM dm_messages WHERE id = ?")
    .get(c.req.param("id"));
  if (!msg) return c.json({ error: "Mensagem não encontrada" }, 404);
  if (msg.author_id !== me.id) {
    return c.json({ error: "Só o autor pode apagar esta mensagem" }, 403);
  }
  const dm = db.query<DmChannelRow, [string]>("SELECT * FROM dm_channels WHERE id = ?").get(msg.dm_id);
  if (!dm) return c.json({ error: "Conversa não encontrada" }, 404);

  db.query("DELETE FROM dm_message_reactions WHERE message_id = ?").run(msg.id);
  db.query("DELETE FROM dm_messages WHERE id = ?").run(msg.id);
  hub.sendToUsers([dm.user_a, dm.user_b], {
    type: "dm.message.delete",
    data: { id: msg.id, dmId: dm.id },
  });
  return c.json({ ok: true });
});

// ---------------------------------------------------------------------------
// Upload de imagens
// ---------------------------------------------------------------------------

const ALLOWED_TYPES: Record<string, string> = {
  "image/png": "png",
  "image/jpeg": "jpg",
  "image/gif": "gif",
  "image/webp": "webp",
};

app.post("/upload", requireAuth, async (c) => {
  const user = c.get("user");
  const form = await c.req.parseBody().catch(() => null);
  const file = form?.file;
  if (!(file instanceof File)) return c.json({ error: "Envie um arquivo no campo 'file'" }, 400);

  const ext = ALLOWED_TYPES[file.type];
  if (!ext) return c.json({ error: "Formato não suportado (use PNG, JPG, GIF ou WEBP)" }, 415);

  const max = limitsFor(user.id).maxUploadBytes;
  if (file.size > max) {
    return c.json(
      { error: `Arquivo muito grande (máximo ${Math.round(max / 1024 / 1024)} MB no seu plano)` },
      413,
    );
  }

  const name = `${newId()}.${ext}`;
  await Bun.write(join(UPLOAD_DIR, name), file);
  return c.json({ url: `/uploads/${name}`, size: file.size, contentType: file.type }, 201);
});

// ---------------------------------------------------------------------------
// Planos, Pix manual e assinaturas
// ---------------------------------------------------------------------------

app.get("/plans", requireAuth, (c) => {
  const plans = db
    .query<PlanRow, []>("SELECT * FROM plans WHERE active = 1 ORDER BY price_cents")
    .all()
    .map(planDto);
  return c.json({ plans });
});

app.post("/payments", requireAuth, async (c) => {
  const user = c.get("user");
  const body = await c.req.json().catch(() => null);
  const planCode = typeof body?.planCode === "string" ? body.planCode : "";
  const plan = db.query<PlanRow, [string]>("SELECT * FROM plans WHERE code = ? AND active = 1").get(planCode);
  if (!plan) return c.json({ error: "Plano não encontrado" }, 404);

  const key = process.env.PIX_KEY?.trim();
  if (!key || key === "coloque-sua-chave-pix-aqui") {
    return c.json({ error: "Pix não configurado no servidor (defina PIX_KEY no .env)" }, 503);
  }

  const id = newId();
  const txid = makeTxid();
  const t = now();
  const expiresAt = t + 24 * 60 * 60 * 1000;
  const qrPayload = buildStaticPixPayload({
    key,
    name: process.env.PIX_NAME ?? "SOLI",
    city: process.env.PIX_CITY ?? "BRASIL",
    amountCents: plan.price_cents,
    txid,
    description: plan.name,
  });

  db.query(
    `INSERT INTO payments (id, user_id, plan_code, amount_cents, txid, status, qr_payload, created_at, expires_at)
     VALUES (?, ?, ?, ?, ?, 'pending', ?, ?, ?)`,
  ).run(id, user.id, plan.code, plan.price_cents, txid, qrPayload, t, expiresAt);

  const payment = db.query<PaymentRow, [string]>("SELECT * FROM payments WHERE id = ?").get(id)!;
  return c.json({ payment: paymentDto(payment, plan.name) }, 201);
});

app.get("/payments/mine", requireAuth, (c) => {
  const user = c.get("user");
  expireOldPayments();
  const rows = db
    .query<PaymentRow & { plan_name: string }, [string]>(
      `SELECT p.*, pl.name AS plan_name FROM payments p JOIN plans pl ON pl.code = p.plan_code
       WHERE p.user_id = ? ORDER BY p.created_at DESC LIMIT 30`,
    )
    .all(user.id);
  return c.json({ payments: rows.map((p) => paymentDto(p, p.plan_name)) });
});

app.get("/me/entitlements", requireAuth, (c) => {
  return c.json({ entitlements: activeEntitlements(c.get("user").id) });
});

// ------------------------------- Admin -------------------------------------

app.get("/admin/payments", requireAuth, requireAdmin, (c) => {
  expireOldPayments();
  const status = c.req.query("status");
  const base = `SELECT p.*, u.username, u.display_name, pl.name AS plan_name
                FROM payments p JOIN users u ON u.id = p.user_id JOIN plans pl ON pl.code = p.plan_code`;
  const rows = status
    ? db
        .query<PaymentRow & { username: string; display_name: string; plan_name: string }, [string]>(
          `${base} WHERE p.status = ? ORDER BY p.created_at DESC LIMIT 100`,
        )
        .all(status)
    : db
        .query<PaymentRow & { username: string; display_name: string; plan_name: string }, []>(
          `${base} ORDER BY p.created_at DESC LIMIT 100`,
        )
        .all();
  return c.json({
    payments: rows.map((p) => ({
      ...paymentDto(p, p.plan_name),
      user: { id: p.user_id, username: p.username, displayName: p.display_name },
    })),
  });
});

app.post("/admin/payments/:id/confirm", requireAuth, requireAdmin, (c) => {
  const admin = c.get("user");
  const id = c.req.param("id");

  const result = db.transaction(() => {
    const p = db.query<PaymentRow, [string]>("SELECT * FROM payments WHERE id = ?").get(id);
    if (!p) return { status: 404 as const, error: "Pagamento não encontrado" };
    if (p.status === "paid") {
      return { status: 200 as const, payment: p, alreadyPaid: true, planName: "", endsAt: 0 };
    }
    if (p.status !== "pending") {
      return { status: 409 as const, error: `Pagamento está como '${p.status}' e não pode ser confirmado` };
    }

    const plan = db.query<PlanRow, [string]>("SELECT * FROM plans WHERE code = ?").get(p.plan_code)!;
    const t = now();
    const updated = db
      .query("UPDATE payments SET status = 'paid', paid_at = ?, confirmed_by = ? WHERE id = ? AND status = 'pending'")
      .run(t, admin.id, id);
    if (updated.changes !== 1) return { status: 409 as const, error: "Pagamento alterado por outra requisição" };

    const duration = plan.duration_days * 24 * 60 * 60 * 1000;
    const active = db
      .query<EntitlementRow, [string, string, number]>(
        "SELECT * FROM entitlements WHERE user_id = ? AND plan_code = ? AND ends_at > ? ORDER BY ends_at DESC LIMIT 1",
      )
      .get(p.user_id, p.plan_code, t);
    let endsAt: number;
    if (active) {
      endsAt = active.ends_at + duration;
      db.query("UPDATE entitlements SET ends_at = ends_at + ? WHERE id = ?").run(duration, active.id);
    } else {
      endsAt = t + duration;
      db.query(
        "INSERT INTO entitlements (id, user_id, plan_code, starts_at, ends_at, payment_id) VALUES (?, ?, ?, ?, ?, ?)",
      ).run(newId(), p.user_id, p.plan_code, t, endsAt, p.id);
    }

    return {
      status: 200 as const,
      payment: { ...p, status: "paid", paid_at: t, confirmed_by: admin.id },
      alreadyPaid: false,
      planName: plan.name,
      endsAt,
    };
  })();

  if (result.status !== 200) return c.json({ error: result.error }, result.status);

  if (!result.alreadyPaid) {
    hub.sendToUser(result.payment.user_id, {
      type: "payment.update",
      data: paymentDto(result.payment),
    });
    notifyPaymentConfirmed(result.payment.user_id, result.planName, result.endsAt);
  }
  return c.json({
    payment: paymentDto(result.payment),
    alreadyPaid: result.alreadyPaid,
    entitlements: activeEntitlements(result.payment.user_id),
  });
});

app.post("/admin/payments/:id/cancel", requireAuth, requireAdmin, (c) => {
  const id = c.req.param("id");
  const p = db.query<PaymentRow, [string]>("SELECT * FROM payments WHERE id = ?").get(id);
  if (!p) return c.json({ error: "Pagamento não encontrado" }, 404);
  if (p.status !== "pending") {
    return c.json({ error: `Pagamento está como '${p.status}' e não pode ser cancelado` }, 409);
  }
  db.query("UPDATE payments SET status = 'canceled', canceled_at = ? WHERE id = ? AND status = 'pending'").run(
    now(),
    id,
  );
  return c.json({ ok: true });
});

// ---------------------------------------------------------------------------
// Servidor HTTP + WebSocket
// ---------------------------------------------------------------------------

const port = Number(process.env.PORT ?? 8787);

const server = Bun.serve<WsData>({
  port,
  hostname: "0.0.0.0",
  async fetch(req, srv) {
    const url = new URL(req.url);

    if (url.pathname === "/gateway") {
      const token = url.searchParams.get("token") ?? "";
      const user = token ? getUserByToken(token) : null;
      if (!user) return Response.json({ error: "Não autenticado" }, { status: 401 });
      if (srv.upgrade(req, { data: { userId: user.id } })) return undefined as unknown as Response;
      return new Response("Falha no upgrade para WebSocket", { status: 400 });
    }

    if (url.pathname.startsWith("/uploads/")) {
      const name = url.pathname.slice("/uploads/".length);
      if (!/^[A-Za-z0-9-]+\.(png|jpg|gif|webp)$/.test(name)) return new Response("Not found", { status: 404 });
      const file = Bun.file(join(UPLOAD_DIR, name));
      if (!(await file.exists())) return new Response("Not found", { status: 404 });
      return new Response(file);
    }

    return app.fetch(req);
  },
  websocket: websocketHandlers(),
});

console.log(`Soli API rodando em http://localhost:${server.port}`);

// Avisos do Soli Bot: lembretes de renovação do Soli+ ao iniciar e a cada hora.
runExpiryReminders();
setInterval(runExpiryReminders, 60 * 60 * 1000);
