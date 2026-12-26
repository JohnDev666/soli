import { describe, expect, test } from "bun:test";
import { compareVersions, isVersionBelow, parseVersion } from "./version";

describe("parseVersion", () => {
  test("aceita MAJOR.MINOR.PATCH", () => {
    expect(parseVersion("0.7.0")).toEqual({ major: 0, minor: 7, patch: 0 });
    expect(parseVersion("1.2.3")).toEqual({ major: 1, minor: 2, patch: 3 });
  });

  test("completa segmentos ausentes com 0", () => {
    expect(parseVersion("0.8")).toEqual({ major: 0, minor: 8, patch: 0 });
    expect(parseVersion("2")).toEqual({ major: 2, minor: 0, patch: 0 });
  });

  test("ignora sufixos de pré-lançamento e build", () => {
    expect(parseVersion("0.8.0-rc1")).toEqual({ major: 0, minor: 8, patch: 0 });
    expect(parseVersion("0.8.0+build.5")).toEqual({ major: 0, minor: 8, patch: 0 });
  });

  test("rejeita formatos inválidos", () => {
    expect(parseVersion("banana")).toBeNull();
    expect(parseVersion("")).toBeNull();
    expect(parseVersion("v1.2.3")).toBeNull();
    expect(parseVersion("1.2.3.4.5")).toBeNull();
    expect(parseVersion(null)).toBeNull();
  });
});

describe("compareVersions (SemVer numérico, nunca texto)", () => {
  test("0.10.0 É MAIOR que 0.9.0", () => {
    expect(compareVersions("0.10.0", "0.9.0")).toBeGreaterThan(0);
    expect(compareVersions("0.9.0", "0.10.0")).toBeLessThan(0);
    expect(isVersionBelow("0.9.0", "0.10.0")).toBe(true);
  });

  test("igualdades e ordens básicas", () => {
    expect(compareVersions("0.5.0", "0.5.0")).toBe(0);
    expect(compareVersions("0.5.0", "0.5")).toBe(0);
    expect(compareVersions("0.5.0", "0.6.0")).toBeLessThan(0);
    expect(compareVersions("1.0.0", "0.99.99")).toBeGreaterThan(0);
    expect(compareVersions("0.10.1", "0.10.0")).toBeGreaterThan(0);
    expect(compareVersions("0.5.0", "0.7.0")).toBeLessThan(0);
  });

  test("versões inválidas perdem de versões válidas", () => {
    expect(compareVersions("banana", "0.1.0")).toBeLessThan(0);
    expect(compareVersions("0.1.0", "banana")).toBeGreaterThan(0);
    expect(compareVersions("banana", "outra")).toBe(0);
  });
});
