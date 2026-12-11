import { createHash } from "node:crypto";
import {
  errorText,
  fetchWithTimeout,
  type FetchLike,
  type GatewayResult,
  type OutgoingSms,
  type SmsGateway,
} from "./gateway";

export interface SslWirelessConfig { baseUrl: string; apiToken: string; sid: string }

/**
 * SSL Wireless "SMS Plus" API v3.
 *
 * Request:  POST {base}/send-sms/dynamic
 *           { api_token, sid, sms: [{ msisdn, text, csms_id }] }
 * Response: { status: "SUCCESS", status_code: 200, error_message: "",
 *             smsinfo: [{ sms_status: "SUCCESS", csms_id, reference_id, ... }] }
 *
 * csms_id is the gateway's own duplicate guard (unique per account). It is derived
 * deterministically from our idempotency key, so even a retry after an ambiguous timeout
 * cannot deliver the same message twice. Verify against your SSL account's API document.
 */
export class SslWirelessGateway implements SmsGateway {
  readonly name = "sslwireless";

  constructor(private readonly cfg: SslWirelessConfig, private readonly fetchImpl: FetchLike = fetch) {
    if (!cfg.apiToken || !cfg.sid) throw new Error("SSLWIRELESS_API_TOKEN and SSLWIRELESS_SID must be set");
  }

  async send(messages: OutgoingSms[]): Promise<GatewayResult[]> {
    const ids = new Map(messages.map((m) => [csmsId(m.ref), m.ref]));
    try {
      const res = await fetchWithTimeout(this.fetchImpl, `${this.cfg.baseUrl.replace(/\/$/, "")}/send-sms/dynamic`, {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "application/json" },
        body: JSON.stringify({
          api_token: this.cfg.apiToken,
          sid: this.cfg.sid,
          sms: messages.map((m) => ({ msisdn: m.to, text: m.body, csms_id: csmsId(m.ref) })),
        }),
      });
      const parsed = parseSslResponse(res.status, await res.text());
      return messages.map((m) => {
        const r = parsed.perMessage.get(csmsId(m.ref));
        if (r) return { ref: m.ref, ...r };
        return { ref: m.ref, ok: false, error: parsed.error ?? "No status returned for this message" };
      });
    } catch (e) {
      const error = errorText(e);
      return [...ids.values()].map((ref) => ({ ref, ok: false, error }));
    }
  }
}

/** ≤ 20 chars, [a-z0-9], stable for a given idempotency key. */
export const csmsId = (ref: string) => BigInt("0x" + createHash("sha256").update(ref).digest("hex").slice(0, 24)).toString(36).slice(0, 20);

export function parseSslResponse(httpStatus: number, text: string) {
  const perMessage = new Map<string, Omit<GatewayResult, "ref">>();
  let json: {
    status?: string;
    error_message?: string;
    smsinfo?: { sms_status?: string; status_message?: string; csms_id?: string; reference_id?: string }[];
  };
  try {
    json = JSON.parse(text);
  } catch {
    return { perMessage, error: `Unexpected gateway reply (HTTP ${httpStatus})` };
  }
  for (const info of json.smsinfo ?? []) {
    if (!info.csms_id) continue;
    const ok = String(info.sms_status).toUpperCase() === "SUCCESS";
    perMessage.set(info.csms_id, ok ? { ok, gatewayRef: info.reference_id } : { ok, error: info.status_message || "Rejected by gateway" });
  }
  const error = String(json.status).toUpperCase() === "SUCCESS" ? undefined : json.error_message || `Gateway error (HTTP ${httpStatus})`;
  return { perMessage, error };
}
