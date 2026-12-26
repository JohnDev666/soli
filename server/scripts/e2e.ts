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
  headers?: Record<string, string>,
): Promise<{ status: number; json: any }> {
  const res = await fetch(BASE + path, {
    method,
    headers: {
      ...headers,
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

// ---------------- Versão do app / atualização ----------------
const ver = await api("GET", "/app/version");
check(
  "endpoint de versão é público e traz changelog",
  ver.status === 200 &&
    /^\d+\.\d+\.\d+$/.test(ver.json.version ?? "") &&
    typeof ver.json.versionCode === "number" &&
    Array.isArray(ver.json.notes) &&
    ver.json.notes.length >= 1 &&
    ver.json.notes[0].items.length >= 1,
  ver.json,
);
check(
  "versão informa regras de compatibilidade (mínimo e recomendada)",
  ver.status === 200 && typeof ver.json.minimumClientVersion === "string" && typeof ver.json.recommendedClientVersion === "string",
  { min: ver.json.minimumClientVersion, rec: ver.json.recommendedClientVersion },
);

// ---------------- Compatibilidade de versões (gate 426) ----------------
// Cliente abaixo do mínimo é bloqueado em qualquer endpoint funcional…
const oldClient = { "X-Client-Version": "0.4.0" };
const blockedGuilds = await api("GET", "/guilds", adminToken, undefined, oldClient);
check(
  "cliente abaixo do mínimo recebe 426 Upgrade Required",
  blockedGuilds.status === 426 && blockedGuilds.json.code === "upgrade_required",
  blockedGuilds.json,
);
check(
  "426 informa mínimo, versão instalada e link de atualização",
  blockedGuilds.json.minimumClientVersion === ver.json.minimumClientVersion &&
    blockedGuilds.json.installedClientVersion === "0.4.0" &&
    typeof blockedGuilds.json.updateUrl === "string",
  blockedGuilds.json,
);
const blockedLogin = await api("POST", "/auth/login", undefined, { login: `admin${suffix}`, password: "senha-forte-123" }, oldClient);
check("login também respeita o gate de versão", blockedLogin.status === 426, blockedLogin.json);
// …mas as rotas de atualização continuam abertas para ele conseguir atualizar.
const oldStillGetsVersion = await api("GET", "/app/version", undefined, undefined, oldClient);
check("rotas de atualização ficam abertas para cliente velho", oldStillGetsVersion.status === 200);

// Cliente exatamente na versão mínima passa (0.5.0 é mais lenta, mas compatível).
const minOk = await api("GET", "/guilds", adminToken, undefined, { "X-Client-Version": ver.json.minimumClientVersion });
check("cliente exatamente na versão mínima passa", minOk.status === 200, minOk.json);

// Cliente atual passa; sem cabeçalho também (modo padrão "report").
const curOk = await api("GET", "/guilds", adminToken, undefined, { "X-Client-Version": ver.json.version });
check("cliente na versão atual passa", curOk.status === 200);
const noHeaderOk = await api("GET", "/guilds", adminToken);
check("sem cabeçalho não é bloqueado (modo padrão)", noHeaderOk.status === 200);
const garbageOk = await api("GET", "/guilds", adminToken, undefined, { "X-Client-Version": "banana" });
check("cabeçalho inválido não é bloqueado (modo padrão)", garbageOk.status === 200);
const dl = await fetch(BASE + "/app/download");
if (ver.json.apkUrl) {
  const bytes = new Uint8Array(await dl.arrayBuffer());
  const hash = new Bun.CryptoHasher("sha256").update(bytes).digest("hex");
  check(
    "APK publicado é baixado com tipo correto",
    dl.status === 200 && (dl.headers.get("content-type") ?? "").includes("android.package-archive") && bytes.length > 1000,
    { status: dl.status, type: dl.headers.get("content-type"), len: bytes.length },
  );
  check("tamanho e sha256 do /app/version conferem com o APK", hash === ver.json.sha256 && bytes.length === ver.json.sizeBytes);
} else {
  check("sem APK publicado o download responde 404", dl.status === 404, dl.status);
}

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

// Editar mensagens e reações (0.7.0)
const toEdit = await api("POST", `/channels/${channelId}/messages`, adminToken, { content: "editável" });
check("mensagem criada já traz lista de reações vazia", toEdit.status === 201 && Array.isArray(toEdit.json.message.reactions) && toEdit.json.message.reactions.length === 0, toEdit.json);
const notAuthorEdit = await api("PATCH", `/messages/${toEdit.json.message.id}`, userToken, { content: "hack" });
check("outro membro não edita mensagem alheia", notAuthorEdit.status === 403, notAuthorEdit.json);
const emptyEdit = await api("PATCH", `/messages/${toEdit.json.message.id}`, adminToken, { content: "   " });
check("edição vazia é rejeitada", emptyEdit.status === 400, emptyEdit.json);
sock.events.length = 0;
const edited = await api("PATCH", `/messages/${toEdit.json.message.id}`, adminToken, { content: "editada!" });
check("autor edita a própria mensagem", edited.status === 200 && edited.json.message.content === "editada!" && typeof edited.json.message.editedAt === "number", edited.json);
const evEdit = await waitFor(sock.events, (e) => e.type === "message.update" && e.data.id === toEdit.json.message.id && e.data.content === "editada!");
check("edição chega em tempo real", !!evEdit);
sock.events.length = 0;
const react1 = await api("POST", `/messages/${toEdit.json.message.id}/reactions`, adminToken, { emoji: "👍" });
check(
  "adiciona reação",
  react1.status === 200 &&
    react1.json.message.reactions.length === 1 &&
    react1.json.message.reactions[0].emoji === "👍" &&
    react1.json.message.reactions[0].userIds.includes(admin.json.user.id),
  react1.json,
);
const react2 = await api("POST", `/messages/${toEdit.json.message.id}/reactions`, userToken, { emoji: "👍" });
check("duas pessoas reagem com o mesmo emoji", react2.status === 200 && react2.json.message.reactions[0].userIds.length === 2, react2.json);
const evReact = await waitFor(sock.events, (e) => e.type === "message.update" && e.data.id === toEdit.json.message.id && e.data.reactions?.[0]?.userIds?.length === 2);
check("reação chega em tempo real", !!evReact);
const badReact = await api("POST", `/messages/${toEdit.json.message.id}/reactions`, userToken, { emoji: "💩" });
check("rejeita emoji fora da lista", badReact.status === 400, badReact.json);
const react3 = await api("POST", `/messages/${toEdit.json.message.id}/reactions`, adminToken, { emoji: "👍" });
check(
  "tocar de novo remove a reação",
  react3.status === 200 &&
    react3.json.message.reactions[0].userIds.length === 1 &&
    !react3.json.message.reactions[0].userIds.includes(admin.json.user.id),
  react3.json,
);
const historyWithReactions = await api("GET", `/channels/${channelId}/messages?limit=10`, userToken);
const histMsg = historyWithReactions.json.messages.find((m: any) => m.id === toEdit.json.message.id);
check("histórico traz edição e reações", histMsg?.editedAt != null && histMsg?.reactions?.[0]?.emoji === "👍", histMsg);
const editMissing = await api("PATCH", "/messages/nao-existe", adminToken, { content: "x" });
check("editar mensagem inexistente dá 404", editMissing.status === 404);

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

// ---------------- Permissões por cargo e por canal ----------------
const PERM_VIEW = 1, PERM_SEND = 2, PERM_ATTACH = 4, PERM_MANAGE = 8;
const adminPermSock = openSocket(adminToken);
await waitFor(adminPermSock.events, (e) => e.type === "ready");

const channelRes = await api("POST", `/guilds/${guildId}/channels`, adminToken, { name: "secreto" });
check(
  "dono cria canal novo com permissões totais",
  channelRes.status === 201 &&
    channelRes.json.channel.permissions === 15 &&
    Array.isArray(channelRes.json.channel.overwrites) &&
    channelRes.json.channel.overwrites.length === 0,
  channelRes.json,
);
const secretId = channelRes.json.channel.id as string;

const modRole = await api("POST", `/guilds/${guildId}/roles`, adminToken, {
  name: "Moderador",
  color: "#38bdf8",
  manageMessages: true,
});
check(
  "cargo criado com permissão de apagar mensagens",
  modRole.status === 201 && modRole.json.role.manageMessages === true,
  modRole.json,
);
const modRoleId = modRole.json.role.id as string;
const toggleRole = await api("PATCH", `/roles/${modRoleId}`, adminToken, { manageMessages: false });
check("dono altera permissão do cargo", toggleRole.status === 200 && toggleRole.json.role.manageMessages === false, toggleRole.json);
await api("PATCH", `/roles/${modRoleId}`, adminToken, { manageMessages: true });
const notOwnerPatch = await api("PATCH", `/roles/${modRoleId}`, userToken, { manageMessages: false });
check("não-dono não altera permissão do cargo", notOwnerPatch.status === 403);

let permDetail = await api("GET", `/guilds/${guildId}`, userToken);
let secretForUser = permDetail.json.guild.channels.find((c: any) => c.id === secretId);
check(
  "membro comum vê o canal novo com permissões padrão",
  !!secretForUser && secretForUser.permissions === 7 && secretForUser.overwrites === undefined,
  secretForUser,
);
const notOwnerOverwrite = await api("PUT", `/channels/${secretId}/permissions/everyone`, userToken, { allow: 0, deny: PERM_VIEW });
check("não-dono não altera permissões do canal", notOwnerOverwrite.status === 403);
const overlap = await api("PUT", `/channels/${secretId}/permissions/everyone`, adminToken, { allow: PERM_VIEW, deny: PERM_VIEW });
check("rejeita permitir e negar a mesma permissão", overlap.status === 400, overlap.json);
const badRoleTarget = await api("PUT", `/channels/${secretId}/permissions/nao-existe`, adminToken, { allow: 1, deny: 0 });
check("exceção para cargo inexistente é rejeitada", badRoleTarget.status === 404);

const hide = await api("PUT", `/channels/${secretId}/permissions/everyone`, adminToken, { allow: 0, deny: PERM_VIEW });
check(
  "dono esconde o canal de @todos",
  hide.status === 200 && hide.json.channel.overwrites.some((o: any) => o.targetId === "everyone" && o.deny === PERM_VIEW),
  hide.json,
);

permDetail = await api("GET", `/guilds/${guildId}`, userToken);
check("canal escondido some para o membro comum", !permDetail.json.guild.channels.some((c: any) => c.id === secretId));
const permGuilds = await api("GET", "/guilds", userToken);
const listedGuild = permGuilds.json.guilds.find((g: any) => g.id === guildId);
check("lista de servidores também filtra canais invisíveis", listedGuild && !listedGuild.channels.some((c: any) => c.id === secretId));
const hiddenRead = await api("GET", `/channels/${secretId}/messages`, userToken);
check("membro não lê canal escondido", hiddenRead.status === 403 && /permissão/.test(hiddenRead.json.error ?? ""), hiddenRead.json);
const hiddenSend = await api("POST", `/channels/${secretId}/messages`, userToken, { content: "oi" });
check("membro não envia em canal escondido", hiddenSend.status === 403, hiddenSend.json);
const secretMsg = await api("POST", `/channels/${secretId}/messages`, adminToken, { content: "segredo" });
check("dono continua acessando o canal escondido", secretMsg.status === 201, secretMsg.json);
sock.events.length = 0;
const secretMsg2 = await api("POST", `/channels/${secretId}/messages`, adminToken, { content: "segredo 2" });
const leaked = await waitFor(sock.events, (e) => e.type === "message.create" && e.data.channelId === secretId, 400);
check("mensagem de canal escondido não vaza em tempo real", secretMsg2.status === 201 && leaked === null, leaked);
adminPermSock.events.length = 0;
sock.ws.send(JSON.stringify({ op: "typing", channelId: secretId }));
const leakedTyping = await waitFor(adminPermSock.events, (e) => e.type === "typing.start" && e.data.channelId === secretId, 400);
check("digitando em canal escondido não vaza", leakedTyping === null, leakedTyping);

const show = await api("PUT", `/channels/${secretId}/permissions/everyone`, adminToken, { allow: PERM_VIEW, deny: 0 });
check(
  "dono libera ver de novo para @todos",
  show.status === 200 && show.json.channel.overwrites.some((o: any) => o.targetId === "everyone" && o.allow === PERM_VIEW && o.deny === 0),
  show.json,
);
const readAgain = await api("GET", `/channels/${secretId}/messages`, userToken);
check(
  "membro volta a ler o canal",
  readAgain.status === 200 && readAgain.json.messages.some((m: any) => m.content === "segredo"),
  readAgain.json,
);

await api("POST", `/guilds/${guildId}/members/${user.json.user.id}/roles`, adminToken, { roleId: modRoleId });
permDetail = await api("GET", `/guilds/${guildId}`, userToken);
secretForUser = permDetail.json.guild.channels.find((c: any) => c.id === secretId);
check("cargo com apagar mensagens soma permissões", secretForUser?.permissions === 15, secretForUser);
const adminMsg = await api("POST", `/channels/${secretId}/messages`, adminToken, { content: "apague-me" });
const modDelete = await api("DELETE", `/messages/${adminMsg.json.message.id}`, userToken);
check("cargo com permissão apaga mensagem de outro", modDelete.status === 200, modDelete.json);

const denyManage = await api("PUT", `/channels/${secretId}/permissions/${modRoleId}`, adminToken, { allow: 0, deny: PERM_MANAGE });
check("exceção do cargo nega apagar mensagens", denyManage.status === 200, denyManage.json);
const adminMsg2 = await api("POST", `/channels/${secretId}/messages`, adminToken, { content: "não apague" });
const modDeleteBlocked = await api("DELETE", `/messages/${adminMsg2.json.message.id}`, userToken);
check("exceção do canal bloqueia apagar de outros", modDeleteBlocked.status === 403, modDeleteBlocked.json);
const ownMsg = await api("POST", `/channels/${secretId}/messages`, userToken, { content: "minha" });
const ownDel = await api("DELETE", `/messages/${ownMsg.json.message.id}`, userToken);
check("autor ainda apaga a própria mensagem", ownDel.status === 200, ownDel.json);

await api("PUT", `/channels/${secretId}/permissions/${modRoleId}`, adminToken, {
  allow: PERM_MANAGE,
  deny: PERM_SEND | PERM_ATTACH,
});
permDetail = await api("GET", `/guilds/${guildId}`, userToken);
secretForUser = permDetail.json.guild.channels.find((c: any) => c.id === secretId);
check(
  "permissões efetivas refletem negar envio e anexo",
  secretForUser?.permissions === (PERM_VIEW | PERM_MANAGE),
  secretForUser,
);
const noSend = await api("POST", `/channels/${secretId}/messages`, userToken, { content: "sem permissão" });
check("cargo sem envio é bloqueado no POST", noSend.status === 403 && /enviar mensagens/.test(noSend.json.error ?? ""), noSend.json);
const stillReads = await api("GET", `/channels/${secretId}/messages`, userToken);
check("cargo sem envio ainda pode ler", stillReads.status === 200);
adminPermSock.events.length = 0;
sock.ws.send(JSON.stringify({ op: "typing", channelId: secretId }));
const noTypingEv = await waitFor(adminPermSock.events, (e) => e.type === "typing.start" && e.data.channelId === secretId, 400);
check("digitando não é enviado sem permissão de envio", noTypingEv === null, noTypingEv);

await api("PUT", `/channels/${secretId}/permissions/${modRoleId}`, adminToken, {
  allow: PERM_MANAGE | PERM_SEND,
  deny: PERM_ATTACH,
});
const textOk = await api("POST", `/channels/${secretId}/messages`, userToken, { content: "texto ok" });
check("texto passa com envio permitido", textOk.status === 201, textOk.json);
const attachBlocked = await api("POST", `/channels/${secretId}/messages`, userToken, { attachmentUrl: up.url });
check("imagem bloqueada sem permissão de anexo", attachBlocked.status === 403 && /imagens/.test(attachBlocked.json.error ?? ""), attachBlocked.json);
adminPermSock.events.length = 0;
sock.ws.send(JSON.stringify({ op: "typing", channelId: secretId }));
const typingOk = await waitFor(
  adminPermSock.events,
  (e) => e.type === "typing.start" && e.data.channelId === secretId && e.data.userId === user.json.user.id,
);
check("digitando chega quando há permissão de envio", !!typingOk, typingOk);

// @todos negando "ver", mas o cargo do membro permitindo: o cargo libera o canal.
await api("PUT", `/channels/${secretId}/permissions/everyone`, adminToken, { allow: 0, deny: PERM_VIEW });
await api("PUT", `/channels/${secretId}/permissions/${modRoleId}`, adminToken, {
  allow: PERM_VIEW | PERM_SEND | PERM_MANAGE,
  deny: PERM_ATTACH,
});
permDetail = await api("GET", `/guilds/${guildId}`, userToken);
secretForUser = permDetail.json.guild.channels.find((c: any) => c.id === secretId);
check(
  "cargo com permitir vê canal negado a @todos",
  secretForUser?.permissions === (PERM_VIEW | PERM_SEND | PERM_MANAGE),
  secretForUser,
);
const roleViewRead = await api("GET", `/channels/${secretId}/messages`, userToken);
check("cargo liberado consegue ler o canal privado", roleViewRead.status === 200, roleViewRead.json);

await api("PUT", `/channels/${secretId}/permissions/everyone`, adminToken, { allow: 0, deny: 0 });
await api("PUT", `/channels/${secretId}/permissions/${modRoleId}`, adminToken, { allow: 0, deny: 0 });
await api("DELETE", `/guilds/${guildId}/members/${user.json.user.id}/roles/${modRoleId}`, adminToken);
const resetDetail = await api("GET", `/guilds/${guildId}`, adminToken);
const secretForAdmin = resetDetail.json.guild.channels.find((c: any) => c.id === secretId);
check(
  "remover exceções zera overwrites",
  secretForAdmin && Array.isArray(secretForAdmin.overwrites) && secretForAdmin.overwrites.length === 0,
  secretForAdmin,
);
permDetail = await api("GET", `/guilds/${guildId}`, userToken);
check(
  "membro volta às permissões padrão",
  permDetail.json.guild.channels.find((c: any) => c.id === secretId)?.permissions === 7,
);
adminPermSock.ws.close();

// ---------------- Soli Bot ----------------
const botMsgs = await api("GET", `/channels/${channelId}/messages?limit=100`, adminToken);
const botWelcome = botMsgs.json.messages.find((m: any) => m.author.isBot && m.content.includes("Boas-vindas"));
check("Soli Bot dá boas-vindas no #geral", !!botWelcome, botMsgs.json.messages.map((m: any) => m.content.slice(0, 40)));
const botPaid = botMsgs.json.messages.find((m: any) => m.author.isBot && m.content.includes("Pagamento confirmado"));
check("Soli Bot avisa pagamento confirmado", !!botPaid);
const delBot = await api("DELETE", `/messages/${botWelcome.id}`, adminToken);
check("mensagem do bot não pode ser apagada", delBot.status === 403);
const editBot = await api("PATCH", `/messages/${botWelcome.id}`, adminToken, { content: "tentando" });
check("mensagem do bot não pode ser editada", editBot.status === 403, editBot.json);
const botLogin = await api("POST", "/auth/login", undefined, { login: "bot", password: "!" });
check("conta do bot não faz login", botLogin.status === 401);

// ---------------- Amizades e DMs ----------------
const adminSock = openSocket(adminToken);
await waitFor(adminSock.events, (e) => e.type === "ready");

const search = await api("GET", `/users/search?q=user${suffix}`, adminToken);
check(
  "busca encontra usuário comum",
  search.status === 200 &&
    search.json.users.some((u: any) => u.id === user.json.user.id && u.relation === "none"),
  search.json,
);

const fr = await api("POST", "/friends/requests", adminToken, { username: `@user${suffix}` });
check("envia pedido de amizade", fr.status === 201 && fr.json.friendship.status === "pending", fr.json);
const reqId = fr.json.friendship.id as string;
const dup = await api("POST", "/friends/requests", adminToken, { username: `user${suffix}` });
check("pedido duplicado bloqueado", dup.status === 409, dup.json);
const selfReq = await api("POST", "/friends/requests", adminToken, { username: `admin${suffix}` });
check("não adiciona a si mesmo", selfReq.status === 400);
const notFoundUser = await api("POST", "/friends/requests", adminToken, { username: "naoexiste999" });
check("usuário inexistente no pedido", notFoundUser.status === 404);
const botReq = await api("POST", "/friends/requests", adminToken, { username: "bot" });
check("não adiciona o Soli Bot", botReq.status === 404);

const userFriends = await api("GET", "/friends", userToken);
check(
  "pedido aparece para quem recebeu",
  userFriends.status === 200 &&
    userFriends.json.incoming.length === 1 &&
    userFriends.json.incoming[0].user.id === admin.json.user.id,
  userFriends.json,
);
const adminOutgoing = await api("GET", "/friends", adminToken);
check("pedido aparece como enviado", adminOutgoing.json.outgoing.length === 1, adminOutgoing.json);
const searchPending = await api("GET", `/users/search?q=user${suffix}`, adminToken);
check("busca mostra relação 'outgoing'", searchPending.json.users[0]?.relation === "outgoing", searchPending.json);

const dmBlocked = await api("POST", "/dms", adminToken, { userId: user.json.user.id });
check(
  "DM bloqueada antes de aceitar amizade",
  dmBlocked.status === 403 && /amigos/.test(dmBlocked.json.error ?? ""),
  dmBlocked.json,
);

const wrongAccept = await api("POST", `/friends/requests/${reqId}/accept`, adminToken);
check("remetente não aceita o próprio pedido", wrongAccept.status === 403);

const accept = await api("POST", `/friends/requests/${reqId}/accept`, userToken);
check("aceita pedido de amizade", accept.status === 200 && accept.json.ok === true, accept.json);
const evFriends = await waitFor(adminSock.events, (e) => e.type === "friends.update");
check("remetente recebe friends.update em tempo real", !!evFriends);
const acceptAgain = await api("POST", `/friends/requests/${reqId}/accept`, userToken);
check(
  "aceitar de novo é idempotente",
  acceptAgain.status === 200 && acceptAgain.json.alreadyFriends === true,
  acceptAgain.json,
);

const adminFriends = await api("GET", "/friends", adminToken);
check(
  "lista de amigos atualizada",
  adminFriends.json.friends.length === 1 && adminFriends.json.friends[0].id === user.json.user.id,
  adminFriends.json,
);
const searchFriend = await api("GET", `/users/search?q=user${suffix}`, adminToken);
check("busca mostra relação 'friend'", searchFriend.json.users[0]?.relation === "friend");

// Pedido recíproco: quem já tinha recebido um pedido aceita automaticamente ao pedir de volta.
const autoReq1 = await api("POST", "/friends/requests", freeToken, { username: `admin${suffix}` });
check("free envia pedido ao admin", autoReq1.status === 201, autoReq1.json);
const autoReq2 = await api("POST", "/friends/requests", adminToken, { username: `free${suffix}` });
check(
  "pedido recíproco aceita automaticamente",
  autoReq2.status === 200 && autoReq2.json.autoAccepted === true && autoReq2.json.friendship.status === "accepted",
  autoReq2.json,
);

// Cancelar um pedido enviado (recusar do lado de quem recebe usa a mesma rota).
const autoReq3 = await api("POST", "/friends/requests", freeToken, { username: `user${suffix}` });
check("free envia pedido ao user", autoReq3.status === 201, autoReq3.json);
const cancelReq = await api("POST", `/friends/requests/${autoReq3.json.friendship.id}/decline`, freeToken);
check("remetente cancela pedido enviado", cancelReq.status === 200, cancelReq.json);
const afterCancel = await api("GET", "/friends", userToken);
check("pedido cancelado some da lista", afterCancel.json.incoming.length === 0, afterCancel.json);

// Conversa direta
const dm = await api("POST", "/dms", adminToken, { userId: user.json.user.id });
check(
  "abre conversa direta com amigo",
  (dm.status === 200 || dm.status === 201) && !!dm.json.dm.id && dm.json.dm.user.id === user.json.user.id,
  dm.json,
);
const dmId = dm.json.dm.id as string;
const dmSame = await api("POST", "/dms", userToken, { userId: admin.json.user.id });
check("mesma conversa para os dois", dmSame.json.dm.id === dmId, dmSame.json);

const dmSent = await api("POST", `/dms/${dmId}/messages`, adminToken, { content: "oi no privado" });
check("envia mensagem direta", dmSent.status === 201 && dmSent.json.message.dmId === dmId, dmSent.json);
const dmEvUser = await waitFor(
  sock.events,
  (e) => e.type === "dm.message.create" && e.data.id === dmSent.json.message.id,
);
check("outro usuário recebe DM em tempo real", !!dmEvUser && dmEvUser.data.content === "oi no privado", dmEvUser);
const dmEvAdmin = await waitFor(
  adminSock.events,
  (e) => e.type === "dm.message.create" && e.data.id === dmSent.json.message.id,
);
check("remetente também recebe o evento da DM", !!dmEvAdmin);

const dmHist = await api("GET", `/dms/${dmId}/messages`, userToken);
check(
  "histórico da DM",
  dmHist.status === 200 && dmHist.json.messages.length === 1 && dmHist.json.messages[0].content === "oi no privado",
  dmHist.json,
);
// Editar e reagir em DMs (0.7.0)
const dmEditable = await api("POST", `/dms/${dmId}/messages`, adminToken, { content: "vou editar" });
const dmEditWrong = await api("PATCH", `/dm-messages/${dmEditable.json.message.id}`, userToken, { content: "não" });
check("outro participante não edita DM alheia", dmEditWrong.status === 403, dmEditWrong.json);
sock.events.length = 0;
const dmEdited = await api("PATCH", `/dm-messages/${dmEditable.json.message.id}`, adminToken, { content: "editada na DM" });
check(
  "autor edita DM",
  dmEdited.status === 200 && dmEdited.json.message.content === "editada na DM" && dmEdited.json.message.editedAt != null,
  dmEdited.json,
);
const dmEvEdit = await waitFor(
  sock.events,
  (e) => e.type === "dm.message.update" && e.data.id === dmEditable.json.message.id && e.data.content === "editada na DM",
);
check("edição de DM chega em tempo real", !!dmEvEdit);
sock.events.length = 0;
const dmReact = await api("POST", `/dm-messages/${dmEditable.json.message.id}/reactions`, userToken, { emoji: "🔥" });
check(
  "reação em DM",
  dmReact.status === 200 &&
    dmReact.json.message.reactions[0]?.emoji === "🔥" &&
    dmReact.json.message.reactions[0].userIds.includes(user.json.user.id),
  dmReact.json,
);
const dmEvReact = await waitFor(
  adminSock.events,
  (e) => e.type === "dm.message.update" && e.data.id === dmEditable.json.message.id && e.data.reactions?.[0]?.emoji === "🔥",
);
check("reação de DM chega em tempo real", !!dmEvReact);
const dmHistEdited = await api("GET", `/dms/${dmId}/messages`, userToken);
const dmHistMsg = dmHistEdited.json.messages.find((m: any) => m.id === dmEditable.json.message.id);
check("histórico de DM traz edição e reação", dmHistMsg?.content === "editada na DM" && dmHistMsg?.reactions?.[0]?.emoji === "🔥", dmHistMsg);
const dmFreeReact = await api("POST", `/dm-messages/${dmEditable.json.message.id}/reactions`, freeToken, { emoji: "👍" });
check("estranho não reage em DM", dmFreeReact.status === 403);
const dmReactionToggleOff = await api("POST", `/dm-messages/${dmEditable.json.message.id}/reactions`, userToken, { emoji: "🔥" });
check("reação em DM pode ser removida", dmReactionToggleOff.status === 200 && dmReactionToggleOff.json.message.reactions.length === 0, dmReactionToggleOff.json);
// Remove a mensagem extra para os testes seguintes continuarem vendo "oi no privado" como última.
await api("DELETE", `/dm-messages/${dmEditable.json.message.id}`, adminToken);

const dmFreeRead = await api("GET", `/dms/${dmId}/messages`, freeToken);
check("estranho não lê a DM", dmFreeRead.status === 403);
const dmFreeSend = await api("POST", `/dms/${dmId}/messages`, freeToken, { content: "intruso" });
check("estranho não escreve na DM", dmFreeSend.status === 403);

sock.ws.send(JSON.stringify({ op: "dm.typing", dmId }));
const dmTyping = await waitFor(adminSock.events, (e) => e.type === "dm.typing" && e.data.dmId === dmId);
check("dm.typing chega ao outro participante", !!dmTyping && dmTyping.data.userId === user.json.user.id, dmTyping);

const dmList = await api("GET", "/dms", userToken);
check(
  "lista de DMs traz última mensagem",
  dmList.status === 200 &&
    dmList.json.dms.some(
      (d: any) => d.id === dmId && d.lastMessage?.content === "oi no privado" && d.user.id === admin.json.user.id,
    ),
  dmList.json,
);

const dmDelWrong = await api("DELETE", `/dm-messages/${dmSent.json.message.id}`, userToken);
check("outro participante não apaga DM alheia", dmDelWrong.status === 403);
sock.events.length = 0;
const dmDel = await api("DELETE", `/dm-messages/${dmSent.json.message.id}`, adminToken);
check("autor apaga a própria DM", dmDel.status === 200, dmDel.json);
const dmDelEv = await waitFor(sock.events, (e) => e.type === "dm.message.delete" && e.data.id === dmSent.json.message.id);
check("dm.message.delete chega em tempo real", !!dmDelEv);
const dmHist2 = await api("GET", `/dms/${dmId}/messages`, adminToken);
check("DM apagada some do histórico", dmHist2.json.messages.length === 0, dmHist2.json);
const dmList2 = await api("GET", "/dms", adminToken);
check(
  "conversa continua na lista sem última mensagem",
  dmList2.json.dms.some((d: any) => d.id === dmId && d.lastMessage === null),
  dmList2.json,
);

// Desfazer amizade encerra o envio de novas mensagens naquela conversa.
const unfriend = await api("DELETE", `/friends/${user.json.user.id}`, adminToken);
check("desfaz amizade", unfriend.status === 200, unfriend.json);
const dmAfterUnfriend = await api("POST", `/dms/${dmId}/messages`, adminToken, { content: "ainda posso?" });
check("sem amizade não envia nova DM", dmAfterUnfriend.status === 403, dmAfterUnfriend.json);
const dmReopen = await api("POST", "/dms", adminToken, { userId: user.json.user.id });
check("sem amizade não reabre conversa", dmReopen.status === 403, dmReopen.json);
const adminFriendsAfter = await api("GET", "/friends", adminToken);
check("amigo removido da lista", adminFriendsAfter.json.friends.every((f: any) => f.id !== user.json.user.id));

adminSock.ws.close();
sock.ws.close();
serverProc?.kill();
if (tempDir) rmSync(tempDir, { recursive: true, force: true });
console.log(failures === 0 ? "\nTudo certo ✔" : `\n${failures} falha(s) ✘`);
process.exit(failures === 0 ? 0 : 1);
