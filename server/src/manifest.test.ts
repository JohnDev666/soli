import { describe, expect, test } from "bun:test";
import { buildManifest, mergeManifest, readReleaseInfo, type ManifestDoc } from "../scripts/manifest";

const RELEASE = { version: "0.8.0", minimumClientVersion: "0.5.0", recommendedClientVersion: "0.8.0" };
const FIXED_NOW = () => "2026-12-26T12:00:00.000Z";

describe("buildManifest (primeira publicação)", () => {
  test("monta o manifesto a partir de release.json", () => {
    const doc = buildManifest(RELEASE, { serverUrl: "https://x.trycloudflare.com" }, FIXED_NOW);
    expect(doc.manifest_version).toBe(1);
    expect(doc.status).toBe("online");
    expect(doc.server_url).toBe("https://x.trycloudflare.com");
    expect(doc.latest_client_version).toBe("0.8.0");
    expect(doc.recommended_client_version).toBe("0.8.0");
    expect(doc.minimum_client_version).toBe("0.5.0");
    expect(doc.api_version).toBe(1);
    expect(doc.minimum_api_version).toBe(1);
    expect(doc.update_url).toBe("https://x.trycloudflare.com/app/download");
    expect(doc.updated_at).toBe(FIXED_NOW());
  });

  test("sem server_url fica update_url null", () => {
    const doc = buildManifest(RELEASE, {}, FIXED_NOW);
    expect(doc.server_url).toBe("");
    expect(doc.update_url).toBeNull();
  });

  test("release.json real tem versão e regras de compatibilidade", () => {
    const rel = readReleaseInfo();
    expect(typeof rel.version).toBe("string");
    expect(rel.minimumClientVersion).toBeDefined();
    expect(rel.recommendedClientVersion).toBeDefined();
  });
});

describe("mergeManifest (edição parcial preserva o resto)", () => {
  const current: ManifestDoc = {
    manifest_version: 1,
    status: "online",
    server_url: "https://velho.trycloudflare.com",
    latest_client_version: "0.8.0",
    recommended_client_version: "0.8.0",
    minimum_client_version: "0.5.0",
    api_version: 1,
    minimum_api_version: 1,
    update_url: "https://velho.trycloudflare.com/app/download",
    message: "mensagem do operador",
    updated_at: "2026-12-25T00:00:00.000Z",
    // campo extra "do futuro" — precisa sobreviver à edição
    future_field: "não mexa aqui",
  };

  test("trocar server_url NÃO altera status, message, versões nem campos desconhecidos", () => {
    const doc = mergeManifest(current, { serverUrl: "https://novo.trycloudflare.com" }, FIXED_NOW);
    expect(doc.server_url).toBe("https://novo.trycloudflare.com");
    expect(doc.update_url).toBe("https://novo.trycloudflare.com/app/download");
    expect(doc.status).toBe("online");
    expect(doc.message).toBe("mensagem do operador");
    expect(doc.latest_client_version).toBe("0.8.0");
    expect(doc.minimum_client_version).toBe("0.5.0");
    expect(doc.future_field).toBe("não mexa aqui");
    expect(doc.updated_at).toBe(FIXED_NOW());
  });

  test("trocar status não altera server_url nem versões", () => {
    const doc = mergeManifest(current, { status: "maintenance" }, FIXED_NOW);
    expect(doc.status).toBe("maintenance");
    expect(doc.server_url).toBe("https://velho.trycloudflare.com");
    expect(doc.latest_client_version).toBe("0.8.0");
  });

  test("status inválido é rejeitado silenciosamente (mantém o atual)", () => {
    const doc = mergeManifest(current, { status: "queijo" }, FIXED_NOW);
    expect(doc.status).toBe("online");
  });

  test("server_url sem barra final é normalizada", () => {
    const doc = mergeManifest(current, { serverUrl: "https://novo.trycloudflare.com/" }, FIXED_NOW);
    expect(doc.server_url).toBe("https://novo.trycloudflare.com");
    expect(doc.update_url).toBe("https://novo.trycloudflare.com/app/download");
  });
});
