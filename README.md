# Soli

Clone enxuto do Discord: **app Android nativo (Kotlin + Jetpack Compose)** + **servidor local (Bun + SQLite)** com **Pix manual (QR Code estático)** apontando para a sua chave Pix (de qualquer banco).

```
soli/
├── server/                  API + WebSocket + banco SQLite (Bun)
│   ├── src/index.ts         rotas REST, uploads, Pix, admin, cargos
│   ├── src/gateway.ts       WebSocket (tempo real)
│   ├── src/pix.ts           gerador de BR Code Pix (EMV + CRC16)
│   ├── src/limits.ts        limites dos planos (grátis x Soli+)
│   ├── src/bot.ts           avisos da conta "Soli Bot"
│   ├── src/db.ts            schema SQLite
│   ├── scripts/e2e.ts       teste ponta a ponta (servidor + banco temporários)
│   ├── .env                 SUA chave Pix fica aqui (não versionar)
│   └── data/soli.db         banco local (criado ao rodar)
├── android/                 app nativo Android
│   └── app/src/main/java/app/soli/android/
│       ├── data/            API HTTP, modelos, sessão, WebSocket
│       └── ui/              telas Compose (login, chat, loja/Pix, admin, perfil)
└── scripts/                 atalhos para rodar/compilar no Termux
```

## 1. Rodar o servidor (local, no Termux)

```bash
cd server
bun install
bun run start          # http://127.0.0.1:8787  (ou: bun run dev, com reload)
```

- O banco fica em `server/data/soli.db` (SQLite). Backup = copiar esse arquivo.
- **O primeiro usuário cadastrado vira administrador** e ganha o servidor padrão **Soli** com o canal `#geral` e o convite `soli`.
- Testes: `bun test` (SemVer compatibilidade, manifesto, BR Code + lembretes do bot) e `bun scripts/e2e.ts` (API completa; sobe sozinho um servidor e um banco temporários, então pode rodar com o servidor real ligado sem medo). Testes do app: `cd android && ./gradlew testReleaseUnitTest` (SemVer + níveis de atualização + fallbacks).

### Configurar o Pix

Edite `server/.env`:

```env
PIX_KEY=sua-chave-pix             # CPF, e-mail, telefone ou chave aleatória (qualquer banco)
PIX_NAME=SEU NOME                 # sem acentos, até 25 caracteres
PIX_CITY=SAO PAULO                # sem acentos, até 15 caracteres
```

Reinicie o servidor depois de alterar. O `.env` vem com uma **chave de teste**; troque antes de receber dinheiro de verdade.

Como funciona o pagamento manual:
1. Na aba **Soli+**, o usuário toca em *Pagar com Pix* → o servidor gera um BR Code com valor, `txid` único e sua chave.
2. O app mostra o QR Code e o *Pix copia e cola*; o usuário paga no app do banco dele.
3. O usuário toca em *Já paguei* e o pagamento fica **Aguardando**.
4. Você (admin) abre a aba **Admin**, confere valor + `txid` no extrato/comprovante do Pix e toca em **Confirmar pagamento**.
5. O benefício é liberado na hora e o app do usuário é avisado em tempo real (WebSocket).

Garantias: só admin confirma (checado no servidor), confirmar duas vezes não dobra o benefício, cobrança cancelada/expirada não pode ser confirmada, e o `txid` é único por cobrança.

## 2. Planos e limites

| | Gratuito | Soli+ (R$ 9,90 / 30 dias) |
|---|---|---|
| Servidores que você é dono | 5 | 25 |
| Cargos por servidor | 20 | 200 |
| Upload de imagem | 8 MB | 25 MB |
| Selo Soli+ no perfil | — | sim |

- Os limites ficam centralizados em `server/src/limits.ts`. Se um Soli+ expirar e você estiver acima do limite gratuito, **nada é apagado**: você só não consegue criar novos servidores/cargos até renovar.
- A descrição do plano no banco também é atualizada ao iniciar o servidor.

## 3. Cargos e permissões

- No servidor do qual você é dono, toque no ícone de **cargos** (medalha) na barra do topo para criar/apagar cargos (nome + cor).
- Em **Membros**, cada membro tem o botão *Cargos* para marcar/desmarcar cargos.
- Os cargos aparecem como etiquetas coloridas na lista de membros.
- Cada cargo tem a opção **“Pode apagar mensagens de outros”** (marcada ao criar ou na lista de cargos).
- **Permissões por canal (0.6.0)**: com um canal aberto, o dono toca no chip **Permissões** (cadeado) acima das mensagens e escolhe *@todos* ou um cargo. Para cada permissão — **Ver canal**, **Enviar mensagens**, **Anexar imagens** e **Apagar mensagens de outros** — há três opções: *Padrão* (volta ao normal), *Permitir* ou *Negar*.
  - O dono do servidor sempre vê e faz tudo; para os demais, o padrão é ver + enviar + anexar.
  - Exceções do cargo do membro valem mais que as de *@todos* (em conflito de cargos, vence o mais recente).
  - Canal negado para *@todos* mostra um cadeado no chip e some para quem não pode ver — inclusive em tempo real: mensagens, eventos e “digitando…” não vazam para quem não vê o canal.
  - Sem *Enviar*, o campo de texto vira um aviso de canal somente leitura; sem *Anexar*, o botão de imagem some; sem *Apagar mensagens de outros*, só o autor, cargos com essa permissão e o dono apagam mensagens (a própria mensagem o autor sempre pode apagar; mensagens do bot nunca).
- Rotas: `PUT /channels/:id/permissions/:targetId` (dono; `targetId` é `everyone` ou o id de um cargo; corpo `{ allow, deny }` em máscara de bits), `POST/PATCH /guilds/:id/roles` e `PATCH /roles/:id` (`manageMessages`).

## 4. Soli Bot

- Conta oficial `@bot` / **Soli Bot** (não faz login e as mensagens dela não podem ser apagadas).
- Mensagens automáticas no primeiro canal do servidor padrão (ou do primeiro servidor do usuário):
  - boas-vindas ao se cadastrar;
  - confirmação de pagamento Soli+ (com a data de validade);
  - **“seu Soli+ expira em X dia(s), renove”** — enviado uma vez quando faltam até 3 dias;
  - **“seu Soli+ expirou, renove”** — enviado uma vez quando expira.
- O servidor verifica os lembretes ao iniciar e a cada hora. Os avisos enviados ficam registrados em `bot_notices` para não repetir.

## 5. Amigos e mensagens diretas (DMs)

- Aba **Amigos** no app: busque uma pessoa pelo `@usuário` (ou nome), envie o pedido e, do outro lado, aceite ou recuse em *Pedidos recebidos*.
- Se as duas pessoas se pedirem ao mesmo tempo, o segundo pedido **aceita automaticamente**. Quem enviou pode cancelar em *Pedidos enviados*.
- Só amigos trocam DMs: o servidor bloqueia conversa com quem não é amigo (inclusive depois de desfazer a amizade).
- Conversas diretas têm histórico paginado, imagens (mesmo upload e limites do plano), “digitando…”, apagar e **editar a própria mensagem** e chegam em tempo real pelo WebSocket (`dm.message.create`, `dm.message.update`, `dm.message.delete`, `dm.typing`).
- A aba **Amigos** mostra um contador no ícone quando há pedidos recebidos ou DMs não lidas.
- Contas do bot não podem ser adicionadas nem recebem DM.

Rotas principais: `GET /friends`, `GET /users/search?q=`, `POST /friends/requests`, `POST /friends/requests/:id/accept`, `POST /friends/requests/:id/decline`, `DELETE /friends/:userId`, `GET /dms`, `POST /dms`, `GET/POST /dms/:id/messages`, `PATCH /dm-messages/:id`, `POST /dm-messages/:id/reactions`, `DELETE /dm-messages/:id`.

## 6. Atualização dentro do app

- O servidor expõe `GET /app/version` (público): versão mais recente, `versionCode`, tamanho, SHA-256, link do APK e o **changelog** de todas as versões.
- `GET /app/download` entrega o APK publicado em `server/data/releases/`.
- No app, **Perfil → Aplicativo** mostra a versão instalada, a versão mais recente, um botão *Verificar* e *Ver novidades*.
- Ao entrar (e ao abrir o Perfil) o app consulta a versão. Se houver uma mais nova, aparece uma **faixa no topo** e um diálogo com “Sua versão / Versão mais recente”, o changelog de cada versão e o botão **Atualizar agora**.
- *Atualizar agora* baixa o APK direto do servidor (com barra de progresso), confere o SHA-256, abre o instalador do Android e o app se atualiza. Na primeira vez o Android pede permissão para “instalar apps desconhecidos” do Soli; nas próximas o instalador abre direto. Seus dados (login, servidores, conversas) são mantidos.
- `release.json` (na raiz de `server/`) é o arquivo que anuncia a versão nova: `version`, `versionCode`, `apk` e `notes` (lista por versão). O `versionCode` precisa ser maior que o do app instalado para o aviso aparecer.
- O `scripts/build-apk.sh` copia automaticamente o APK compilado para `server/data/releases/soli-<versão>.apk` e avisa se o `release.json` ainda não anuncia a versão compilada.

## 6.6. Compatibilidade de versões e manifesto central (0.8.0)

O Soli tem um **manifesto público** (`manifest.json` na raiz do repositório GitHub) que o app consulta na inicialização. Ele serve para duas coisas: descobrir o **endereço atual do servidor** (o Cloudflare Quick Tunnel muda a cada início) e conhecer as **regras de compatibilidade** de versão. O atualizador antigo (`release.json` + `/app/version` + tela de atualização) continua sendo o mecanismo de download/instalação — o manifesto é a camada de descoberta e decisão.

```json
{
  "manifest_version": 1,
  "status": "online",
  "server_url": "https://algo.trycloudflare.com",
  "latest_client_version": "0.8.0",
  "recommended_client_version": "0.8.0",
  "minimum_client_version": "0.5.0",
  "api_version": 1,
  "minimum_api_version": 1,
  "update_url": "https://algo.trycloudflare.com/app/download",
  "message": "",
  "updated_at": "2026-12-26T00:00:00.000Z"
}
```

### Níveis de atualização

| Nível | Quando | O que o usuário vê |
|---|---|---|
| **Opcional** | instalada ≥ `recommended_client_version`, mas < `latest` | Faixa discreta "Novidades na versão X". Não bloqueia nada. |
| **Recomendada** | instalada ≥ `minimum_client_version`, mas < `recommended` | Faixa destacada "Atualização recomendada" + diálogo ao abrir. Não bloqueia. |
| **Obrigatória** | instalada < `minimum_client_version` | Tela de atualização obrigatória: o app não entra até atualizar. |

Exemplo: a 0.5.0 é mais lenta que a 0.8.0, mas funciona — recebe "recomendada". Uma 0.4.x recebe "obrigatória".

A comparação é **semântica e numérica** nos dois lados (0.10.0 > 0.9.0), com testes dedicados (`server/src/version.test.ts` e `android/app/src/test/…/VersionTest.kt`).

### Como definir uma atualização opcional, recomendada ou obrigatória

Edite `server/release.json` (é lido a cada requisição, sem reiniciar o servidor):

- `minimumClientVersion` — abaixo disso: obrigatória. Só suba esse valor quando a versão antiga realmente quebrar (incompatibilidade, bug crítico, falha de segurança).
- `recommendedClientVersion` — abaixo disso: recomendada. Ou seja: para lançar uma versão **opcional**, publique com `recommendedClientVersion` menor que `latest` (ex.: latest 0.8.1, recommended 0.8.0).
- `minimumClientVersion: "0.0.0"` = ninguém é obrigado a atualizar.

Depois, sincronize o manifesto no GitHub (passo abaixo) para o app aprender as regras novas. Mesmo sem manifesto, o app recebe as regras de `/app/version` quando conecta.

### Atualizar o manifesto manualmente

O manifesto é público (sem tokens nele); para editar, use o script a partir de `server/`:

```bash
bun scripts/manifest.ts --print                      # só mostra o que seria publicado
bun scripts/manifest.ts --status maintenance --message "Volta às 20h"
bun scripts/manifest.ts --status online
bun scripts/manifest.ts --set-url https://x.trycloudflare.com --dry-run  # mostra o diff
bun scripts/manifest.ts --set-url https://x.trycloudflare.com             # publica
```

O script busca o conteúdo e o **SHA atuais antes de gravar** (nada de sobrescrever o que não deve), preserva todos os campos não alterados (só o pedido + `updated_at` mudam), e as versões vêm sempre de `release.json`. Precisa de `GITHUB_TOKEN` no `server/.env` (veja `.env.example`) — o token fica **só no servidor**, o app baixa o manifesto de `raw.githubusercontent.com` sem credencial nenhuma.

### Atualização automática pelo servidor (Cloudflare Quick Tunnel)

```bash
cd server
bun src/index.ts &            # 1. API no ar (porta 8787)
bash scripts/tunnel.sh         # 2. sobe o túnel → 3. captura a URL → 4. publica no manifesto → 5. fica rodando
```

O `tunnel.sh` espera o `https://…trycloudflare.com` aparecer no log do `cloudflared`, publica no manifesto com `--set-url` e mantém o túnel aberto. Apps que estavam com o endereço antigo (`.trycloudflare.com`) adotam o novo sozinho na próxima abertura; quem usa endereço local (`127.0.0.1:8787` ou LAN) não é mexido. Se não quiser publicar, use `bash scripts/tunnel.sh --no-publish`.

### Validação no servidor (não confiamos só no app)

Todo request da API envia `X-Client-Version: <versão>`; o servidor compara com `release.json:minimumClientVersion` e responde **426 Upgrade Required** para quem está abaixo — exceto `/`, `/app/version` e `/app/download`, que ficam abertas para o cliente conseguir se atualizar:

```json
{
  "error": "Atualização obrigatória: …",
  "code": "upgrade_required",
  "installedClientVersion": "0.4.0",
  "minimumClientVersion": "0.5.0",
  "latestClientVersion": "0.8.0",
  "updateUrl": "/app/download"
}
```

O app interpreta esse corpo e abre a tela de atualização obrigatória. No modo padrão (`report`), clientes sem cabeçalho (curl, versões antigas) passam — use `CLIENT_VERSION_ENFORCEMENT=strict` no `.env` para exigir o cabeçalho de todo mundo.

### Disponibilidade e fallback

- **Manifesto indisponível / 404 / JSON inválido / timeout**: o app **não** se considera incompatível (fallback aberto) — segue com o endereço salvo e aprende as regras via `/app/version`.
- **Manifesto diz offline/manutenção**: aviso na tela de login (não bloqueia; manifesto pode estar defasado).
- **Servidor fora do ar**: estado "Não foi possível conectar" na tela de login com "Tentar de novo".
- **Túnel girou**: manifesto traz o endereço novo; telas de login oferecem "usar endereço atual" e o app adota sozinho quando o salvo era um túnel antigo.
- `api_version`/`minimum_api_version` estão no manifesto para migrações futuras (hoje: 1/1); a API segue sem prefixo de versão nas rotas.

## 6.5. Editar mensagens e reações (0.7.0)

- **Segure uma mensagem**: além de copiar/apagar, quem escreveu pode **Editar** (a mensagem ganha a marca “(editada)”) e qualquer pessoa com permissão de enviar pode **reagir** com 👍 ❤️ 😂 😮 😢 🔥.
- Tocar em uma reação marca/remove a sua (o chip fica destacado quando você já reagiu); segurar abre a lista de emojis de novo.
- Tudo em tempo real (`message.update` / `dm.message.update`) e funciona em canais **e nas DMs**.
- Regras do servidor: só o autor edita (mensagens do bot, nunca), quem reage precisa de permissão de envio no canal (ou amizade na DM), e a lista de emojis é fixa para evitar abuso.
- Rotas: `PATCH /messages/:id`, `POST /messages/:id/reactions`, `PATCH /dm-messages/:id`, `POST /dm-messages/:id/reactions`.

## 7. Compilar e instalar o app

```bash
./scripts/build-apk.sh          # compila (build release assinada), copia para dist/ e publica em server/data/releases/
termux-open dist/soli-debug.apk # instala no celular (permita "apps desconhecidos" para o Termux)
```

> Desde a 0.7.0 o `build-apk.sh` gera a variante **release** (assinada com a chave de debug, por isso instala por cima das versões anteriores). Builds de debug do Compose são bem mais pesadas no celular — a release é a que roda liso, como os apps distribuídos na loja.

Pré-requisitos (já instalados neste Termux): `openjdk-21`, `aapt2`, Android SDK em `~/android-sdk` (platform 35 + build-tools 35.0.0) e Gradle 8.11.1 em `~/tools`. O `android/gradle.properties` já aponta o `aapt2` nativo do Termux (`android.aapt2FromMavenOverride`).

- App e servidor no mesmo celular: o app usa `http://127.0.0.1:8787` por padrão.
- Em outro aparelho na mesma rede Wi-Fi: na tela de login toque em *Servidor* e troque para `http://IP-DO-CELULAR:8787`.
- Na VPS (depois): troque para `https://api.seudominio.com` na mesma tela — nada mais muda.

## 8. O que já funciona

- Cadastro/login (Argon2id, sessão de 30 dias), primeiro usuário admin
- Servidores, canais de texto, convites, membros online
- Mensagens em tempo real, histórico com paginação, apagar mensagem, indicador de "digitando…"
- **Editar mensagens e reações de emoji (0.7.0)**: segure uma mensagem para editar (só o autor, com marca “(editada)”) ou reagir com 👍 ❤️ 😂 😮 😢 🔥; tocar na reação liga/desliga a sua, em canais e nas DMs, tudo em tempo real
- **Desempenho e teclado (0.7.0)**: build release (muito mais fluida que a debug), rolagem instantânea ao abrir canal/receber mensagem, decodificação de respostas e eventos fora da thread principal, menu de mensagem e formatadores de data sem criação por mensagem, servidor sem consultas N+1 por membro; ao abrir o teclado o campo sobe junto (a barra de abas some enquanto digita) e a conversa pula para a última mensagem
- **Cargos** com cor, atribuição a membros, limites por plano e **permissões (0.6.0)**: exceções por @todos/cargo em cada canal para ver, enviar, anexar e apagar mensagens de outros, com canal privado e “somente leitura” aplicados no servidor e no app
- **Amigos** (busca por @usuário, pedidos, aceitar/recusar/cancelar, desfazer) e **DMs** em tempo real com imagens e “digitando…”. Na tela de Amigos há abas internas **Conversas / Amigos / Pedidos** com contadores
- **Visual e experiência (0.5.0)**: tema **claro, escuro ou seguir o sistema** (Perfil → Aparência), cores/tipografia/formas próprias, splash com a marca, mensagens agrupadas por autor com separadores de data (Hoje/Ontem), avatar e balões com degradê, envio otimista (“enviando…” / “falhou — toque para tentar de novo”), segurar mensagem para copiar/apagar, tocar na imagem para ampliar, prévia do anexo antes de enviar, indicador “digitando…” animado, botão de ir para o fim, estados vazios e skeletons, confirmação antes de ações destrutivas e feedback “Copiado!”
- Upload de imagens (PNG/JPG/GIF/WEBP; 8 MB, ou 25 MB para assinantes Soli+)
- Loja com plano **Soli+ (R$ 9,90 / 30 dias)**, cobrança Pix manual, painel admin
- **Soli Bot** com boas-vindas, confirmação de pagamento e lembretes de renovação/expiração
- **Atualização dentro do app**: aviso de versão nova, changelog, download do APK pelo servidor com SHA-256 e instalador do Android
- **Compatibilidade de versões (0.8.0)**: manifesto central no GitHub (descoberta do servidor/túnel + regras), atualizações nos níveis opcional/recomendada/obrigatória (SemVer numérico), gate no servidor com 426 e tela de bloqueio no app, script que publica o manifesto pelo túnel e fallbacks seguros (manifesto off-line nunca bloqueia)
- Tema escuro próprio, ícone próprio — 100% nativo

## 9. Próximos passos

- [ ] Voz (LiveKit Android SDK) e compartilhamento de tela
- [ ] Mais permissões por cargo (criar canais, gerenciar cargos, mencionar @todos etc.)
- [ ] Notificações push (FCM) e ícone de não lidas no app (hoje o contador de DMs/pedidos só aparece com o app aberto)
- [ ] Cobrança Pix automática via PSP (webhook) — o modelo de pagamentos já está pronto
- [ ] Deploy em VPS com HTTPS e remover `usesCleartextTraffic`

## Aviso

Projeto de estudo independente. Não usa nome, logo nem identidade visual do Discord. O Pix é gerado localmente a partir da sua chave; o app **não** acessa o app do banco nem automatiza nada — a confirmação é manual pelo extrato/comprovante.
