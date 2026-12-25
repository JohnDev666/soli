/**
 * Geração de BR Code Pix estático (padrão EMV® QRCPS-MPM / Manual de Padrões
 * para Iniciação do Pix do Banco Central).
 *
 * O payload gerado pode ser transformado em QR Code por qualquer app cliente
 * (o nosso app Android usa ZXing) e também funciona como "Pix Copia e Cola".
 */

/** Monta um campo TLV: id (2 dígitos) + tamanho (2 dígitos) + valor. */
function tlv(id: string, value: string): string {
  const len = value.length;
  if (len > 99) throw new Error(`Campo ${id} muito longo (${len} caracteres)`);
  return id + String(len).padStart(2, "0") + value;
}

/** CRC16-CCITT-FALSE (polinômio 0x1021, inicial 0xFFFF), exigido no campo 63. */
export function crc16ccitt(payload: string): string {
  let crc = 0xffff;
  for (let i = 0; i < payload.length; i++) {
    crc ^= payload.charCodeAt(i) << 8;
    for (let j = 0; j < 8; j++) {
      crc = crc & 0x8000 ? ((crc << 1) ^ 0x1021) & 0xffff : (crc << 1) & 0xffff;
    }
  }
  return crc.toString(16).toUpperCase().padStart(4, "0");
}

/** Remove acentos e caracteres que o padrão não aceita, e limita o tamanho. */
export function sanitizeAscii(value: string, max: number): string {
  return value
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/[^A-Za-z0-9 ]/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, max)
    .trim();
}

export interface StaticPixInput {
  /** Chave Pix do recebedor (CPF, e-mail, telefone ou aleatória). */
  key: string;
  /** Nome do recebedor (máx. 25). */
  name: string;
  /** Cidade do recebedor (máx. 15). */
  city: string;
  /** Valor em centavos. 0 = o pagador digita o valor. */
  amountCents: number;
  /** Identificador da cobrança (até 25, letras e números; "***" = sem txid). */
  txid: string;
  /** Descrição opcional exibida no app do banco (máx. 40). */
  description?: string;
}

export function buildStaticPixPayload(input: StaticPixInput): string {
  const key = input.key.trim();
  if (!key) throw new Error("Chave Pix vazia");
  if (!Number.isInteger(input.amountCents) || input.amountCents < 0) {
    throw new Error("Valor inválido");
  }

  const txid = input.txid.replace(/[^A-Za-z0-9]/g, "").slice(0, 25) || "***";
  const name = sanitizeAscii(input.name, 25);
  const city = sanitizeAscii(input.city, 15);
  if (!name) throw new Error("Nome do recebedor vazio");
  if (!city) throw new Error("Cidade do recebedor vazia");

  // Campo 26: Merchant Account Information (GUI + chave + descrição opcional)
  let merchant = tlv("00", "br.gov.bcb.pix") + tlv("01", key);
  if (input.description) {
    const desc = sanitizeAscii(input.description, 40);
    if (desc) merchant += tlv("02", desc);
  }

  let payload = "";
  payload += tlv("00", "01"); // versão do payload
  payload += tlv("26", merchant);
  payload += tlv("52", "0000"); // categoria do estabelecimento
  payload += tlv("53", "986"); // moeda: BRL
  if (input.amountCents > 0) payload += tlv("54", (input.amountCents / 100).toFixed(2));
  payload += tlv("58", "BR");
  payload += tlv("59", name);
  payload += tlv("60", city);
  payload += tlv("62", tlv("05", txid)); // dados adicionais: txid
  payload += "6304"; // cabeçalho do CRC
  payload += crc16ccitt(payload);
  return payload;
}

/** Gera um txid único no formato aceito pelo Pix (até 25, alfanumérico). */
export function makeTxid(): string {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
  const bytes = crypto.getRandomValues(new Uint8Array(6));
  let rand = "";
  for (const b of bytes) rand += alphabet[b % alphabet.length];
  return ("SOLI" + Date.now().toString(36).toUpperCase() + rand).slice(0, 25);
}
