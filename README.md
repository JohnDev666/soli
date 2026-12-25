# Soli

Clone enxuto do Discord: **app Android nativo (Kotlin + Jetpack Compose)** + **servidor local (Bun + SQLite)** com **Pix manual (QR Code estático)** apontando para a sua chave do Caixa Tem.

```
soli/
├── server/                  API + WebSocket + banco SQLite (Bun)
│   ├── src/index.ts         rotas REST, uploads, Pix, admin
│   ├── src/gateway.ts       WebSocket (tempo real)
│   ├── src/pix.ts           gerador de BR Code Pix (EMV + CRC16)
│   ├── src/db.ts            schema SQLite
│   ├── scripts/e2e.ts       teste ponta a ponta da API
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
- Testes: `bun test` (BR Code) e `bun scripts/e2e.ts` (API completa, com o servidor rodando).

### Configurar o Pix do Caixa Tem

Edite `server/.env`:

```env
PIX_KEY=sua-chave-pix-do-caixa-tem   # CPF, e-mail, telefone ou chave aleatória
PIX_NAME=SEU NOME                    # sem acentos, até 25 caracteres
PIX_CITY=SAO PAULO                   # sem acentos, até 15 caracteres
```

Reinicie o servidor depois de alterar. O `.env` vem com uma **chave de teste**; troque antes de receber dinheiro de verdade.

Como funciona o pagamento manual:
1. Na aba **Soli+**, o usuário toca em *Pagar com Pix* → o servidor gera um BR Code com valor, `txid` único e sua chave.
2. O app mostra o QR Code e o *Pix copia e cola*; o usuário paga no Caixa Tem.
3. O usuário toca em *Já paguei* e o pagamento fica **Aguardando**.
4. Você (admin) abre a aba **Admin**, confere valor + `txid` no extrato do Caixa Tem e toca em **Confirmar pagamento**.
5. O benefício é liberado na hora e o app do usuário é avisado em tempo real (WebSocket).

Garantias: só admin confirma (checado no servidor), confirmar duas vezes não dobra o benefício, cobrança cancelada/expirada não pode ser confirmada, e o `txid` é único por cobrança.

## 2. Compilar e instalar o app

```bash
./scripts/build-apk.sh          # compila e copia para dist/soli-debug.apk
termux-open dist/soli-debug.apk # instala no celular (permita "apps desconhecidos" para o Termux)
```

Pré-requisitos (já instalados neste Termux): `openjdk-21`, `aapt2`, Android SDK em `~/android-sdk` (platform 35 + build-tools 35.0.0) e Gradle 8.11.1 em `~/tools`. O `android/gradle.properties` já aponta o `aapt2` nativo do Termux (`android.aapt2FromMavenOverride`).

- App e servidor no mesmo celular: o app usa `http://127.0.0.1:8787` por padrão.
- Em outro aparelho na mesma rede Wi-Fi: na tela de login toque em *Servidor* e troque para `http://IP-DO-CELULAR:8787`.
- Na VPS (depois): troque para `https://api.seudominio.com` na mesma tela — nada mais muda.

## 3. O que já funciona

- Cadastro/login (Argon2id, sessão de 30 dias), primeiro usuário admin
- Servidores, canais de texto, convites, membros online
- Mensagens em tempo real, histórico com paginação, apagar mensagem, indicador de "digitando…"
- Upload de imagens (PNG/JPG/GIF/WEBP; 8 MB, ou 25 MB para assinantes Soli+)
- Loja com plano **Soli+ (R$ 9,90 / 30 dias)**, cobrança Pix manual, painel admin
- Tema escuro próprio, ícone próprio, PWA não — 100% nativo

## 4. Próximos passos

- [ ] Voz (LiveKit Android SDK) e compartilhamento de tela
- [ ] DMs e amizades
- [ ] Cargos/permissões por canal
- [ ] Notificações push (FCM) e ícone de não lidas no app
- [ ] Cobrança Pix automática via PSP (webhook) — o modelo de pagamentos já está pronto
- [ ] Deploy em VPS com HTTPS e remover `usesCleartextTraffic`

## Aviso

Projeto de estudo independente. Não usa nome, logo nem identidade visual do Discord. O Pix é gerado localmente a partir da sua chave; o app **não** acessa o Caixa Tem nem automatiza nada — a confirmação é manual pelo extrato.
