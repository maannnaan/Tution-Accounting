import { createHash, timingSafeEqual } from "node:crypto";

export class AuthError extends Error {}

export interface Caller { tenantId: string; deviceId: string }

interface KeyEntry { tenantId: string; digest: Buffer }

let cache: { raw: string; entries: KeyEntry[] } | undefined;

const digest = (s: string) => createHash("sha256").update(s, "utf8").digest();

/** API_KEYS="tenantA:key1,tenantB:key2". Parsed once per value; keys compared in constant time. */
function entries(): KeyEntry[] {
  const raw = process.env.API_KEYS ?? "";
  if (cache?.raw === raw) return cache.entries;
  const parsed = raw
    .split(",")
    .map((p) => p.trim())
    .filter(Boolean)
    .map((p) => {
      const i = p.indexOf(":");
      if (i <= 0 || i === p.length - 1) throw new Error("API_KEYS entries must look like tenantId:key");
      const key = p.slice(i + 1);
      if (key.length < 24) throw new Error(`API key for ${p.slice(0, i)} is too short (min 24 chars)`);
      return { tenantId: p.slice(0, i), digest: digest(key) };
    });
  cache = { raw, entries: parsed };
  return parsed;
}

export function authenticate(headers: Headers): Caller {
  const header = headers.get("authorization") ?? "";
  const m = /^Bearer\s+(.+)$/i.exec(header);
  if (!m) throw new AuthError("Missing bearer token");
  const presented = digest(m[1].trim());
  let tenantId: string | undefined;
  for (const e of entries()) {
    // Check every entry so timing does not reveal which tenant matched.
    if (timingSafeEqual(presented, e.digest)) tenantId = e.tenantId;
  }
  if (!tenantId) throw new AuthError("Invalid API key");
  const deviceId = (headers.get("x-device-id") ?? "unknown").slice(0, 64);
  return { tenantId, deviceId };
}
