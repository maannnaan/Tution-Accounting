import type { SmsMessage, SmsResult } from "../contracts";
import { SmsLog } from "@/models/SmsLog";
import { getGateway } from "./index";
import { isBdMobile, type GatewayResult, type SmsGateway } from "./gateway";

/** A claim older than this is assumed to belong to a crashed request and may be retried. */
const STALE_CLAIM_MS = 10 * 60_000;

interface LogRow { _id: unknown; status: "PENDING" | "SENT" | "FAILED"; claimedAt: Date; gatewayRef?: string | null }

/**
 * Idempotent send. Each message id is claimed in sms_log before the gateway is called:
 *  - first time → claimed, sent, outcome recorded;
 *  - already SENT → reported SENT again, nothing sent;
 *  - FAILED (or a claim abandoned by a crash) → re-claimed atomically and retried;
 *  - claimed by a request still in flight → reported FAILED "in progress"; the phone retries
 *    later and then sees the final status.
 */
export async function dispatchSms(
  tenantId: string,
  deviceId: string,
  messages: SmsMessage[],
  campaignId: string | null = null,
  gateway: SmsGateway = getGateway(),
): Promise<SmsResult[]> {
  const results = new Map<string, SmsResult>();
  const toSend: SmsMessage[] = [];
  const unique = [...new Map(messages.map((m) => [m.id, m])).values()];

  for (const m of unique) {
    if (!isBdMobile(m.to)) {
      results.set(m.id, { id: m.id, status: "FAILED", error: "Not a valid Bangladeshi mobile number" });
      continue;
    }
    const now = new Date();
    let prev: LogRow | null;
    try {
      prev = await SmsLog.findOneAndUpdate(
        { tenantId, clientId: m.id },
        {
          $setOnInsert: {
            tenantId, clientId: m.id, deviceId, campaignId, kind: m.kind, to: m.to, body: m.body,
            status: "PENDING", provider: gateway.name, attempts: 1, claimedAt: now,
          },
        },
        { upsert: true, new: false },
      ).lean<LogRow>();
    } catch (e) {
      if ((e as { code?: number }).code === 11000) {
        results.set(m.id, { id: m.id, status: "FAILED", error: "Already being sent" });
        continue;
      }
      throw e;
    }
    if (!prev) { toSend.push(m); continue; }
    if (prev.status === "SENT") {
      results.set(m.id, { id: m.id, status: "SENT", gatewayRef: prev.gatewayRef ?? undefined });
      continue;
    }
    const stale = now.getTime() - new Date(prev.claimedAt).getTime() > STALE_CLAIM_MS;
    if (prev.status === "PENDING" && !stale) {
      results.set(m.id, { id: m.id, status: "FAILED", error: "Already being sent" });
      continue;
    }
    const reclaimed = await SmsLog.findOneAndUpdate(
      { _id: prev._id, status: prev.status, claimedAt: prev.claimedAt },
      { $set: { status: "PENDING", claimedAt: now, to: m.to, body: m.body, provider: gateway.name, error: null }, $inc: { attempts: 1 } },
    ).lean();
    if (reclaimed) toSend.push(m);
    else results.set(m.id, { id: m.id, status: "FAILED", error: "Already being sent" });
  }

  if (toSend.length) {
    let outcomes: GatewayResult[];
    try {
      outcomes = await gateway.send(toSend.map((m) => ({ ref: m.id, to: m.to, body: m.body })));
    } catch (e) {
      const error = e instanceof Error ? e.message : String(e);
      outcomes = toSend.map((m) => ({ ref: m.id, ok: false, error }));
    }
    const byRef = new Map(outcomes.map((o) => [o.ref, o]));
    await Promise.all(
      toSend.map(async (m) => {
        const o = byRef.get(m.id) ?? { ref: m.id, ok: false, error: "Gateway returned no result" };
        await SmsLog.updateOne(
          { tenantId, clientId: m.id },
          o.ok
            ? { $set: { status: "SENT", gatewayRef: o.gatewayRef ?? null, sentAt: new Date(), error: null } }
            : { $set: { status: "FAILED", error: o.error ?? "Failed" } },
        );
        results.set(m.id, o.ok
          ? { id: m.id, status: "SENT", gatewayRef: o.gatewayRef }
          : { id: m.id, status: "FAILED", error: o.error ?? "Failed" });
      }),
    );
  }

  return messages.map((m) => results.get(m.id)!);
}
