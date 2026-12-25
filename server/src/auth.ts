import { createMiddleware } from "hono/factory";
import { db } from "./db";

export interface UserRow {
  id: string;
  username: string;
  display_name: string;
  email: string;
  password_hash: string;
  is_admin: number;
  is_bot: number;
  created_at: number;
}

export type AppEnv = {
  Variables: {
    user: UserRow;
    token: string;
  };
};

export function newId(): string {
  return Bun.randomUUIDv7();
}

export function now(): number {
  return Date.now();
}

export function publicUser(u: UserRow) {
  return {
    id: u.id,
    username: u.username,
    displayName: u.display_name,
    isAdmin: !!u.is_admin,
    isBot: !!u.is_bot,
    createdAt: u.created_at,
  };
}

const SESSION_TTL_MS = 30 * 24 * 60 * 60 * 1000;

export function createSession(userId: string): string {
  const token = Buffer.from(crypto.getRandomValues(new Uint8Array(32))).toString("hex");
  const t = now();
  db.query("INSERT INTO sessions (token, user_id, created_at, expires_at) VALUES (?, ?, ?, ?)").run(
    token,
    userId,
    t,
    t + SESSION_TTL_MS,
  );
  return token;
}

export function getUserByToken(token: string): UserRow | null {
  const row = db
    .query<UserRow, [string, number]>(
      `SELECT u.* FROM sessions s JOIN users u ON u.id = s.user_id
       WHERE s.token = ? AND s.expires_at > ?`,
    )
    .get(token, now());
  return row ?? null;
}

export const requireAuth = createMiddleware<AppEnv>(async (c, next) => {
  const header = c.req.header("Authorization") ?? "";
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : "";
  const user = token ? getUserByToken(token) : null;
  if (!user) return c.json({ error: "Não autenticado" }, 401);
  c.set("user", user);
  c.set("token", token);
  await next();
});

export const requireAdmin = createMiddleware<AppEnv>(async (c, next) => {
  const user = c.get("user");
  if (!user?.is_admin) return c.json({ error: "Acesso restrito ao administrador" }, 403);
  await next();
});
