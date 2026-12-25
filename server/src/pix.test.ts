import { describe, expect, test } from "bun:test";
import { buildStaticPixPayload, crc16ccitt, makeTxid, sanitizeAscii } from "./pix";

describe("Pix BR Code", () => {
  test("CRC16-CCITT-FALSE confere com o vetor padrão", () => {
    expect(crc16ccitt("123456789")).toBe("29B1");
  });

  test("reproduz o exemplo oficial do Banco Central", () => {
    const expected =
      "00020126580014br.gov.bcb.pix0136123e4567-e12b-12d1-a456-4266554400005204000053039865802BR5913Fulano de Tal6008BRASILIA62070503***63041D3D";
    const payload = buildStaticPixPayload({
      key: "123e4567-e12b-12d1-a456-426655440000",
      name: "Fulano de Tal",
      city: "BRASILIA",
      amountCents: 0,
      txid: "***",
    });
    expect(payload).toBe(expected);
  });

  test("inclui valor, txid e descrição com CRC válido", () => {
    const payload = buildStaticPixPayload({
      key: "pix@exemplo.com",
      name: "João da Silva",
      city: "São Paulo",
      amountCents: 990,
      txid: "SOLIABC123",
      description: "Soli+",
    });
    expect(payload).toContain("54049.90");
    expect(payload).toContain("5913Joao da Silva"); // sem acento
    expect(payload).toContain("6009Sao Paulo");
    expect(payload).toContain("62140510SOLIABC123");
    expect(payload).toContain("5303986");
    // CRC dos últimos 4 dígitos precisa bater com o restante do payload
    const body = payload.slice(0, -4);
    expect(payload.slice(-4)).toBe(crc16ccitt(body));
  });

  test("txid é alfanumérico e cabe no limite", () => {
    for (let i = 0; i < 50; i++) {
      const txid = makeTxid();
      expect(txid).toMatch(/^[A-Z0-9]{1,25}$/);
      expect(txid.startsWith("SOLI")).toBe(true);
    }
  });

  test("sanitiza nome e cidade", () => {
    expect(sanitizeAscii("  José   Ávila!! ", 25)).toBe("Jose Avila");
    expect(sanitizeAscii("São Paulo", 15)).toBe("Sao Paulo");
  });

  test("rejeita chave vazia", () => {
    expect(() =>
      buildStaticPixPayload({ key: "  ", name: "A", city: "B", amountCents: 100, txid: "X" }),
    ).toThrow();
  });
});
