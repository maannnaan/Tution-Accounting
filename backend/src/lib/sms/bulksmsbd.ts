import {
  errorText,
  fetchWithTimeout,
  isGsm7,
  mapLimit,
  type FetchLike,
  type GatewayResult,
  type OutgoingSms,
  type SmsGateway,
} from "./gateway";

export interface BulkSmsBdConfig { baseUrl: string; apiKey: string; senderId: string }

/**
 * BulkSMSBD HTTP API (bulksmsbd.net). One request per message so every guardian gets an
 * individual SENT/FAILED, which is what the app's outbox needs.
 *
 * Request:  POST {base}/smsapi  form: api_key, type (text|unicode), number, senderid, message
 * Response: { "response_code": 202, "message_id": 123, "success_message": "...", "error_message": "" }
 * 202 means accepted. Verify field names against the API page in your BulkSMSBD panel before
 * going live; providers do change these.
 */
export class BulkSmsBdGateway implements SmsGateway {
  readonly name = "bulksmsbd";

  constructor(private readonly cfg: BulkSmsBdConfig, private readonly fetchImpl: FetchLike = fetch) {
    if (!cfg.apiKey || !cfg.senderId) throw new Error("BULKSMSBD_API_KEY and BULKSMSBD_SENDER_ID must be set");
  }

  send(messages: OutgoingSms[]): Promise<GatewayResult[]> {
    return mapLimit(messages, 5, (m) => this.sendOne(m));
  }

  private async sendOne(m: OutgoingSms): Promise<GatewayResult> {
    const form = new URLSearchParams({
      api_key: this.cfg.apiKey,
      type: isGsm7(m.body) ? "text" : "unicode",
      number: m.to,
      senderid: this.cfg.senderId,
      message: m.body,
    });
    try {
      const res = await fetchWithTimeout(this.fetchImpl, `${this.cfg.baseUrl.replace(/\/$/, "")}/smsapi`, {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded", Accept: "application/json" },
        body: form.toString(),
      });
      const text = await res.text();
      return { ref: m.ref, ...parseBulkSmsBdResponse(res.status, text) };
    } catch (e) {
      return { ref: m.ref, ok: false, error: errorText(e) };
    }
  }
}

export function parseBulkSmsBdResponse(httpStatus: number, text: string): Omit<GatewayResult, "ref"> {
  let json: { response_code?: number | string; message_id?: number | string; error_message?: string; success_message?: string } = {};
  try {
    json = JSON.parse(text);
  } catch {
    return { ok: false, error: `Unexpected gateway reply (HTTP ${httpStatus})` };
  }
  const code = Number(json.response_code);
  if (code === 202) return { ok: true, gatewayRef: json.message_id != null ? String(json.message_id) : undefined };
  return { ok: false, error: json.error_message || `Gateway error ${json.response_code ?? httpStatus}` };
}
