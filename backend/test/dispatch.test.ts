import { beforeEach, describe, expect, it, vi } from "vitest";
import type { GatewayResult, OutgoingSms, SmsGateway } from "@/lib/sms/gateway";

// In-memory stand-in for the sms_log collection, implementing exactly the calls dispatch makes.
type Row = Record<string, unknown> & { _id: number; tenantId: string; clientId: string; status: string; claimedAt: Date };
const store: Row[] = [];
let nextId = 1;
const lean = <T>(v: T) => ({ lean: async () => v });
const matches = (row: Row, filter: Record<string, unknown>) =>
  Object.entries(filter).every(([k, v]) => (v instanceof Date ? (row[k] as Date)?.getTime() === v.getTime() : row[k] === v));

vi.mock("@/models/SmsLog", () => ({
  SmsLog: {
    findOneAndUpdate: (filter: Record<string, unknown>, update: Record<string, Record<string, unknown>>, opts?: { upsert?: boolean }) => {
      const row = store.find((r) => matches(r, filter));
      if (!row) {
        if (opts?.upsert) store.push({ _id: nextId++, ...(update.$setOnInsert as object) } as Row);
        return lean(null);
      }
      const before = { ...row };
      if (update.$set) Object.assign(row, update.$set);
      if (update.$inc) for (const [k, n] of Object.entries(update.$inc)) row[k] = Number(row[k] ?? 0) + Number(n);
      return lean(before);
    },
    updateOne: async (filter: Record<string, unknown>, update: { $set: Record<string, unknown> }) => {
      const row = store.find((r) => matches(r, filter));
      if (row) Object.assign(row, update.$set);
    },
  },
}));
vi.mock("@/lib/sms/index", () => ({ getGateway: () => { throw new Error("tests pass a gateway explicitly"); } }));

const { dispatchSms } = await import("@/lib/sms/dispatch");

class FakeGateway implements SmsGateway {
  readonly name = "fake";
  sent: OutgoingSms[] = [];
  failNext = false;
  async send(messages: OutgoingSms[]): Promise<GatewayResult[]> {
    this.sent.push(...messages);
    const fail = this.failNext;
    this.failNext = false;
    return messages.map((m) => (fail ? { ref: m.ref, ok: false, error: "Balance Insufficient" } : { ref: m.ref, ok: true, gatewayRef: `g-${m.ref}` }));
  }
}

const msg = (id: string, to = "8801712345678") => ({ id, to, body: `Payment Received! ${id}`, kind: "PAYMENT_CONFIRMATION" as const });

describe("idempotent SMS dispatch", () => {
  beforeEach(() => { store.length = 0; });

  it("sends once even when the phone retries the same message", async () => {
    const gw = new FakeGateway();
    const first = await dispatchSms("t", "d", [msg("m1")], null, gw);
    const retry = await dispatchSms("t", "d", [msg("m1")], null, gw);
    expect(first).toEqual([{ id: "m1", status: "SENT", gatewayRef: "g-m1" }]);
    expect(retry).toEqual([{ id: "m1", status: "SENT", gatewayRef: "g-m1" }]);
    expect(gw.sent).toHaveLength(1);
  });

  it("retries a message that failed at the gateway", async () => {
    const gw = new FakeGateway();
    gw.failNext = true;
    expect((await dispatchSms("t", "d", [msg("m2")], null, gw))[0]).toMatchObject({ status: "FAILED", error: "Balance Insufficient" });
    expect((await dispatchSms("t", "d", [msg("m2")], null, gw))[0]).toMatchObject({ status: "SENT" });
    expect(gw.sent).toHaveLength(2);
    expect(store[0].attempts).toBe(2);
  });

  it("does not double-send while another request holds the claim", async () => {
    const gw = new FakeGateway();
    store.push({ _id: 99, tenantId: "t", clientId: "m3", status: "PENDING", claimedAt: new Date() });
    expect((await dispatchSms("t", "d", [msg("m3")], null, gw))[0]).toMatchObject({ status: "FAILED", error: "Already being sent" });
    expect(gw.sent).toHaveLength(0);
  });

  it("rejects non-Bangladeshi numbers without calling the gateway", async () => {
    const gw = new FakeGateway();
    expect((await dispatchSms("t", "d", [msg("m4", "01712345678")], null, gw))[0].status).toBe("FAILED");
    expect(gw.sent).toHaveLength(0);
  });

  it("keeps tenants apart", async () => {
    const gw = new FakeGateway();
    await dispatchSms("centre-a", "d", [msg("same-id")], null, gw);
    await dispatchSms("centre-b", "d", [msg("same-id")], null, gw);
    expect(gw.sent).toHaveLength(2);
  });
});
