import { afterEach, describe, expect, it } from "vitest";
import { AuthError, authenticate } from "@/lib/auth";

const KEY_A = "a".repeat(32);
const KEY_B = "b".repeat(40);
const headers = (h: Record<string, string>) => new Headers(h);

describe("API key auth", () => {
  afterEach(() => { delete process.env.API_KEYS; });

  it("maps a key to its tenant and passes the device id through", () => {
    process.env.API_KEYS = `centre-a:${KEY_A}, centre-b:${KEY_B}`;
    expect(authenticate(headers({ authorization: `Bearer ${KEY_B}`, "x-device-id": "dev-1" }))).toEqual({ tenantId: "centre-b", deviceId: "dev-1" });
  });

  it("rejects missing and wrong keys", () => {
    process.env.API_KEYS = `centre-a:${KEY_A}`;
    expect(() => authenticate(headers({}))).toThrow(AuthError);
    expect(() => authenticate(headers({ authorization: `Bearer ${"x".repeat(32)}` }))).toThrow(AuthError);
  });

  it("refuses to start with a weak key", () => {
    process.env.API_KEYS = "centre-a:short";
    expect(() => authenticate(headers({ authorization: "Bearer short" }))).toThrow(/too short/);
  });
});
