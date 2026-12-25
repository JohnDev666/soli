/**
 * Teste ponta a ponta da API.
 * Sem argumentos: sobe um servidor temporário na porta 8799 com banco próprio
 * (não mexe no banco real). Com argumento: roda contra a URL informada.
 * Uso: bun scripts/e2e.ts [baseUrl]
 */
import { spawn } from "bun";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

let BASE = process.argv[2] ?? "";
let serverProc: ReturnType<typeof spawn> | null = null;
let tempDir: string | null = null;

if (!BASE) {
  tempDir = mkdtempSync(join(tmpdir(), "soli-e2e-"));
  const port = 20000 + Math.floor(Math.random() * 20000);
  BASE = `http://127.0.0.1:${port}`;
  serverProc = spawn(["bun", "src/index.ts"], {
    cwd: join(import.meta.dir, ".."),
    env: { ...process.env, PORT: String(port), DB_PATH: join(tempDir, "e2e.db") },
    stdout: "ignore",
    stderr: "ignore",
  });
  // Garante que o servidor temporário morra mesmo se o teste falhar no meio.
  process.on("exit", () => serverProc?.kill());
  for (let i = 0; i < 60; i++) {
    try {
      const r = await fetch(BASE + "/");
      if (r.ok) break;
    } catch {}
    await Bun.sleep(100);
  }
}

const suffix = Date.now().toString(36).slice(-6);

let failures = 0;
function check(name: string, cond: unknown, extra?: unknown) {
  if (cond) {
    console.log(`  ok  ${name}`);
  } else {
    failures++;
    console.error(`FAIL  ${name}`, extra ?? "");
  }
}

async function api(
  method: string,
  path: string,
  token?: string,
  body?: unknown,
): Promise<{ status: number; json: any }> {
  const res = await fetch(BASE + path, {
    method,
    headers: {
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  let json: any = null;
  try {
    json = await res.json();
  } catch {}
  return { status: res.status, json };
}

function openSocket(token: string) {
  const events: any[] = [];
  const ws = new WebSocket(`${BASE.replace(/^http/, "ws")}/gateway?token=${token}`);
  ws.addEventListener("message", (ev) => events.push(JSON.parse(String(ev.data))));
  const opened = new Promise<void>((resolve, reject) => {
    ws.addEventListener("open", () => resolve());
    ws.addEventListener("error", () => reject(new Error("ws error")));
  });
  return { ws, events, opened };
}

async function waitFor(events: any[], predicate: (e: any) => boolean, timeoutMs = 3000) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    const found = events.find(predicate);
    if (found) return found;
    await Bun.sleep(25);
  }
  return null;
}

// 1x1 PNG válido
const PNG_1X1 = Uint8Array.from(
  atob(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
  ),
  (c) => c.charCodeAt(0),
);

const admin = await api("POST", "/auth/register", undefined, {
  username: `admin${suffix}`,
  email: `admin${suffix}@soli.test`,
  password: "senha-forte-123",
  displayName: "Admin",
});
check("registra admin", admin.status === 201 && admin.json.user.isAdmin === true, admin.json);
const adminToken = admin.json.token as string;

const user = await api("POST", "/auth/register", undefined, {
  username: `user${suffix}`,
  email: `user${suffix}@soli.test`,
  password: "senha-forte-123",
  displayName: "Usuário Teste",
});
check("registra usuário comum", user.status === 201 && user.json.user.isAdmin === false, user.json);
const userToken = user.json.token as string;

const badLogin = await api("POST", "/auth/login", undefined, { login: `user${suffix}`, password: "errada" });
check("rejeita senha errada", badLogin.status === 401);

const login = await api("POST", "/auth/login", undefined, { login: `user${suffix}`, password: "senha-forte-123" });
check("login por usuário", login.status === 200 && !!login.json.token);

const noAuth = await api("GET", "/guilds");
check("bloqueia rota sem token", noAuth.status === 401);

// Convite padrão "soli"
const invite = await api("GET", "/invites/soli", userToken);
check("consulta convite soli", invite.status === 200 && invite.json.guild.name === "Soli", invite.json);
const joined = await api("POST", "/invites/soli/join", userToken);
check("entra no servidor Soli", joined.status === 200 && joined.json.guild.channels.length >= 1, joined.json);
const guildId = joined.json.guild.id as string;
const channelId = joined.json.guild.channels[0].id as string;

const guilds = await api("GET", "/guilds", userToken);
check("lista servidores do usuário", guilds.json.guilds.some((g: any) => g.id === guildId));

// WebSocket: usuário comum escuta enquanto admin envia
const sock = openSocket(userToken);
await sock.opened;
const ready = await waitFor(sock.events, (e) => e.type === "ready");
check("gateway envia ready", !!ready);

const sent = await api("POST", `/channels/${channelId}/messages`, adminToken, { content: "olá, mundo!" });
check("admin envia mensagem", sent.status === 201 && sent.json.message.content === "olá, mundo!", sent.json);
const evMsg = await waitFor(sock.events, (e) => e.type === "message.create" && e.data.id === sent.json.message.id);
check("usuário recebe message.create em tempo real", !!evMsg);

// Typing
sock.ws.send(JSON.stringify({ op: "ping" }));
check("gateway responde pong", !!(await waitFor(sock.events, (e) => e.type === "pong")));

// Upload
const form = new FormData();
form.append("file", new File([PNG_1X1], "pixel.png", { type: "image/png" }));
const upRes = await fetch(`${BASE}/upload`, {
  method: "POST",
  headers: { Authorization: `Bearer ${adminToken}` },
  body: form,
});
const up = await upRes.json();
check("upload de imagem", upRes.status === 201 && /^\/uploads\/.+\.png$/.test(up.url), up);
const imgRes = await fetch(BASE + up.url);
check("imagem servida publicamente", imgRes.status === 200 && imgRes.headers.get("content-type")?.includes("image/png"));

const withImage = await api("POST", `/channels/${channelId}/messages`, adminToken, { attachmentUrl: up.url });
check("mensagem só com imagem", withImage.status === 201 && withImage.json.message.attachmentUrl === up.url, withImage.json);

const evil = await api("POST", `/channels/${channelId}/messages`, adminToken, { attachmentUrl: "https://evil.example/x.png" });
check("rejeita anexo externo", evil.status === 400);

const history = await api("GET", `/channels/${channelId}/messages?limit=10`, userToken);
check("histórico em ordem cronológica", history.status === 200 && history.json.messages.length >= 2 &&
  history.json.messages[0].id < history.json.messages[history.json.messages.length - 1].id);

const outsider = await api("POST", "/auth/register", undefined, {
  username: `out${suffix}`,
  email: `out${suffix}@soli.test`,
  password: "senha-forte-123",
});
const outsiderToken = outsider.json.token as string;
const forbidden = await api("GET", `/channels/${channelId}/messages`, outsiderToken);
check("não-membro não lê mensagens", forbidden.status === 403);

const del = await api("DELETE", `/messages/${sent.json.message.id}`, adminToken);
check("dono do servidor apaga mensagem", del.status === 200);
const evDel = await waitFor(sock.events, (e) => e.type === "message.delete" && e.data.id === sent.json.message.id);
check("evento message.delete chega em tempo real", !!evDel);

// ---------------- Pix manual ----------------
const plans = await api("GET", "/plans", userToken);
check("lista planos", plans.status === 200 && plans.json.plans.some((p: any) => p.code === "soli_plus" && p.priceCents === 990), plans.json);

const pay = await api("POST", "/payments", userToken, { planCode: "soli_plus" });
check("cria cobrança Pix pendente", pay.status === 201 && pay.json.payment.status === "pending", pay.json);
const payment = pay.json.payment;
check("BR Code contém valor 9,90 e txid", payment.qrPayload.includes("54049.90") && payment.qrPayload.includes(payment.txid), payment.qrPayload);
check("txid tem formato válido", /^[A-Z0-9]{1,25}$/.test(payment.txid));

const notAdmin = await api("POST", `/admin/payments/${payment.id}/confirm`, userToken);
check("usuário comum não confirma pagamento", notAdmin.status === 403);

const pending = await api("GET", "/admin/payments?status=pending", adminToken);
check("admin vê cobrança pendente", pending.status === 200 && pending.json.payments.some((p: any) => p.id === payment.id && p.user.username === `user${suffix}`), pending.json);

const confirm = await api("POST", `/admin/payments/${payment.id}/confirm`, adminToken);
check("admin confirma pagamento", confirm.status === 200 && confirm.json.payment.status === "paid" && confirm.json.alreadyPaid === false, confirm.json);
check("benefício liberado por 30 dias", confirm.json.entitlements.length === 1 &&
  Math.abs(confirm.json.entitlements[0].endsAt - confirm.json.entitlements[0].startsAt - 30 * 86400000) < 1000, confirm.json.entitlements);
const evPay = await waitFor(sock.events, (e) => e.type === "payment.update" && e.data.id === payment.id);
check("usuário recebe payment.update em tempo real", !!evPay);

const confirmAgain = await api("POST", `/admin/payments/${payment.id}/confirm`, adminToken);
check("confirmar de novo é idempotente", confirmAgain.status === 200 && confirmAgain.json.alreadyPaid === true && confirmAgain.json.entitlements.length === 1, confirmAgain.json);

const me = await api("GET", "/auth/me", userToken);
check("/auth/me mostra Soli+ ativo", me.json.entitlements.some((e: any) => e.planCode === "soli_plus"), me.json);

const pay2 = await api("POST", "/payments", userToken, { planCode: "soli_plus" });
const cancel = await api("POST", `/admin/payments/${pay2.json.payment.id}/cancel`, adminToken);
check("admin cancela cobrança pendente", cancel.status === 200);
const confirmCanceled = await api("POST", `/admin/payments/${pay2.json.payment.id}/confirm`, adminToken);
check("não confirma cobrança cancelada", confirmCanceled.status === 409);

// ---------------- Limites dos planos (servidores e cargos) ----------------
const free = await api("POST", "/auth/register", undefined, {
  username: `free${suffix}`,
  email: `free${suffix}@soli.test`,
  password: "senha-forte-123",
});
const freeToken = free.json.token as string;

let freeGuilds = 0;
for (let i = 0; i < 5; i++) {
  const g = await api("POST", "/guilds", freeToken, { name: `G ${i}` });
  if (g.status === 201) freeGuilds++;
}
check("plano gratuito cria até 5 servidores", freeGuilds === 5, freeGuilds);
const sixth = await api("POST", "/guilds", freeToken, { name: "Sexta" });
check("6º servidor bloqueado no plano gratuito", sixth.status === 403 && /Soli\+/.test(sixth.json.error ?? ""), sixth.json);

const freePay = await api("POST", "/payments", freeToken, { planCode: "soli_plus" });
await api("POST", `/admin/payments/${freePay.json.payment.id}/confirm`, adminToken);
const sixthPlus = await api("POST", "/guilds", freeToken, { name: "Sexta" });
check("Soli+ libera o 6º servidor", sixthPlus.status === 201, sixthPlus.json);

// Cargos: admin (dono do servidor Soli) ainda está no plano gratuito
const roleIds: string[] = [];
for (let i = 0; i < 20; i++) {
  const r = await api("POST", `/guilds/${guildId}/roles`, adminToken, { name: `Cargo ${i}`, color: "#ff8800" });
  if (r.status === 201) roleIds.push(r.json.role.id);
}
check("plano gratuito cria até 20 cargos", roleIds.length === 20, roleIds.length);
const role21 = await api("POST", `/guilds/${guildId}/roles`, adminToken, { name: "Cargo 21" });
check("21º cargo bloqueado no plano gratuito", role21.status === 403 && /Soli\+/.test(role21.json.error ?? ""), role21.json);

const adminPay = await api("POST", "/payments", adminToken, { planCode: "soli_plus" });
const adminConfirm = await api("POST", `/admin/payments/${adminPay.json.payment.id}/confirm`, adminToken);
check("admin assina Soli+", adminConfirm.status === 200, adminConfirm.json);
const role21Plus = await api("POST", `/guilds/${guildId}/roles`, adminToken, { name: "Cargo 21" });
check("Soli+ libera o 21º cargo", role21Plus.status === 201, role21Plus.json);

const assign = await api("POST", `/guilds/${guildId}/members/${user.json.user.id}/roles`, adminToken, { roleId: roleIds[0] });
check("atribui cargo ao membro", assign.status === 200 && assign.json.roles.length === 1 && assign.json.roles[0].name === "Cargo 0", assign.json);
const detail = await api("GET", `/guilds/${guildId}`, userToken);
const member = detail.json.guild.members.find((m: any) => m.id === user.json.user.id);
check("detalhe traz cargos, cargo do membro e limite", detail.json.guild.roles.length === 21 && member.roles.length === 1 && detail.json.guild.roleLimit === 200, { roles: detail.json.guild.roles.length, roleLimit: detail.json.guild.roleLimit });
const notOwner = await api("POST", `/guilds/${guildId}/roles`, userToken, { name: "Hack" });
check("não-dono não cria cargo", notOwner.status === 403);
const unassign = await api("DELETE", `/guilds/${guildId}/members/${user.json.user.id}/roles/${roleIds[0]}`, adminToken);
check("remove cargo do membro", unassign.status === 200 && unassign.json.roles.length === 0, unassign.json);
const delRole = await api("DELETE", `/roles/${roleIds[1]}`, adminToken);
check("dono apaga cargo", delRole.status === 200);

// ---------------- Soli Bot ----------------
const botMsgs = await api("GET", `/channels/${channelId}/messages?limit=100`, adminToken);
const botWelcome = botMsgs.json.messages.find((m: any) => m.author.isBot && m.content.includes("Boas-vindas"));
check("Soli Bot dá boas-vindas no #geral", !!botWelcome, botMsgs.json.messages.map((m: any) => m.content.slice(0, 40)));
const botPaid = botMsgs.json.messages.find((m: any) => m.author.isBot && m.content.includes("Pagamento confirmado"));
check("Soli Bot avisa pagamento confirmado", !!botPaid);
const delBot = await api("DELETE", `/messages/${botWelcome.id}`, adminToken);
check("mensagem do bot não pode ser apagada", delBot.status === 403);
const botLogin = await api("POST", "/auth/login", undefined, { login: "bot", password: "!" });
check("conta do bot não faz login", botLogin.status === 401);

sock.ws.close();
serverProc?.kill();
if (tempDir) rmSync(tempDir, { recursive: true, force: true });
console.log(failures === 0 ? "\nTudo certo ✔" : `\n${failures} falha(s) ✘`);
process.exit(failures === 0 ? 0 : 1);
