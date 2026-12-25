import { afterAll, expect, test } from "bun:test";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

// Banco temporário próprio para não tocar no banco real.
const dir = mkdtempSync(join(tmpdir(), "soli-bot-test-"));
process.env.DB_PATH = join(dir, "test.db");

const { db, BOT_ID } = await import("./db");
const { runExpiryReminders } = await import("./bot");
const { newId } = await import("./auth");

const DAY = 24 * 60 * 60 * 1000;
const t = Date.now();

// Cenário: usuário "ana" no servidor "Soli" (convite "soli") com canal #geral.
const userId = newId();
db.query(
  "INSERT INTO users (id, username, display_name, email, password_hash, is_admin, is_bot, created_at) VALUES (?, 'ana', 'Ana', 'ana@test', 'x', 0, 0, ?)",
).run(userId, t);
const guildId = newId();
db.query("INSERT INTO guilds (id, name, owner_id, created_at) VALUES (?, 'Soli', ?, ?)").run(guildId, userId, t);
const channelId = newId();
db.query("INSERT INTO channels (id, guild_id, name, type, position, created_at) VALUES (?, ?, 'geral', 'text', 0, ?)").run(channelId, guildId, t);
db.query("INSERT INTO members (guild_id, user_id, joined_at) VALUES (?, ?, ?)").run(guildId, userId, t);
db.query("INSERT INTO invites (code, guild_id, created_by, created_at) VALUES ('soli', ?, ?, ?)").run(guildId, userId, t);

function addEntitlement(id: string, endsAt: number) {
  const paymentId = newId();
  db.query(
    "INSERT INTO payments (id, user_id, plan_code, amount_cents, txid, status, qr_payload, created_at, expires_at, paid_at) VALUES (?, ?, 'soli_plus', 990, ?, 'paid', 'x', ?, ?, ?)",
  ).run(paymentId, userId, "TX" + id.slice(0, 20), t, t, t);
  db.query(
    "INSERT INTO entitlements (id, user_id, plan_code, starts_at, ends_at, payment_id) VALUES (?, ?, 'soli_plus', ?, ?, ?)",
  ).run(id, userId, t - 28 * DAY, endsAt, paymentId);
}

function botMessages(): string[] {
  return db
    .query<{ content: string }, [string]>("SELECT content FROM messages WHERE author_id = ? ORDER BY id")
    .all(BOT_ID)
    .map((m) => m.content);
}

test("avisa 'renove seu Soli+' quando falta até 3 dias, sem repetir", () => {
  addEntitlement("exp-3d", t + 2 * DAY - 60_000);
  runExpiryReminders();
  const msgs = botMessages();
  expect(msgs.length).toBe(1);
  expect(msgs[0]).toContain("@ana");
  expect(msgs[0]).toContain("expira em 2 dia(s)");
  expect(msgs[0]).toContain("Renove");

  runExpiryReminders();
  expect(botMessages().length).toBe(1);
});

test("avisa quando o Soli+ expira, uma única vez", () => {
  addEntitlement("exp-old", t - 1 * DAY);
  runExpiryReminders();
  const msgs = botMessages();
  expect(msgs.length).toBe(2);
  expect(msgs[1]).toContain("expirou");
  expect(msgs[1]).toContain("@ana");

  runExpiryReminders();
  expect(botMessages().length).toBe(2);
});

test("não avisa benefício que ainda está longe de expirar", () => {
  addEntitlement("exp-far", t + 20 * DAY);
  runExpiryReminders();
  expect(botMessages().length).toBe(2);
});

afterAll(() => {
  db.close();
  rmSync(dir, { recursive: true, force: true });
});
