import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { MongoMemoryServer } from "mongodb-memory-server";
import mongoose from "mongoose";

/*
 * Runs the real sync engine against a throwaway MongoDB, so the parts that depend on Mongo
 * semantics (stale-upsert duplicate keys, partial unique indexes, seq paging) are exercised.
 */
let mongo: MongoMemoryServer;
let sync: typeof import("@/lib/sync");

beforeAll(async () => {
  mongo = await MongoMemoryServer.create();
  process.env.MONGODB_URI = mongo.getUri("batchledger-test");
  process.env.SYNC_SETTLE_MS = "0";
  const { connectDb } = await import("@/lib/db");
  await connectDb();
  sync = await import("@/lib/sync");
  const models = await Promise.all([
    import("@/models/Batch"), import("@/models/Student"), import("@/models/MonthlyFeeRecord"),
    import("@/models/Transaction"), import("@/models/Expense"),
  ]);
  await Promise.all(models.flatMap((m) => Object.values(m)).map((M) => (M as mongoose.Model<unknown>).init()));
}, 120_000);

afterAll(async () => {
  await mongoose.disconnect();
  await mongo?.stop();
});

const T = "centre-a";
const batch = (o = {}) => ({
  id: "b1", batchCode: "M10", name: "Math 10", subject: "Math", classLevel: "10", scheduleDays: ["SATURDAY", "MONDAY"],
  startTime: "16:00", feeModel: "MONTHLY" as const, defaultFeePaisa: 150000, sessionStart: "2026-01", archived: false,
  createdAt: 1, updatedAt: 1, deleted: false, ...o,
});
const student = (o = {}) => ({
  id: "s1", batchId: "b1", name: "Rahim", rollNumber: 4, refCode: "M10-04", guardianName: "Karim", guardianPhone: "01712345678",
  admissionDate: "2026-01-05", customDiscountPaisa: 0, status: "ACTIVE" as const, notes: "", createdAt: 1, updatedAt: 1, deleted: false, ...o,
});
const tx = (o = {}) => ({
  id: "t1", studentId: "s1", batchId: "b1", amountPaisa: 150000, channel: "BKASH" as const, verification: "AUTO_VERIFIED" as const,
  trxId: "BGT7K2LM9Q", receiptNo: "R2612-0001", receivedAt: 10, note: "", balanceAfterPaisa: 0, allocationSummary: "",
  voided: false, createdAt: 10, updatedAt: 10, deleted: false, ...o,
});
const push = (body: Record<string, unknown>, device = "phone-a", tenant = T) =>
  sync.applyPush(tenant, device, { deviceId: device, batches: [], students: [], feeRecords: [], transactions: [], expenses: [], ...body } as never);

type Rows = Record<string, unknown>[];
type Pulled = { batches: Rows; students: Rows; feeRecords: Rows; transactions: Rows; expenses: Rows };

async function pullAll(tenant = T, limit = 500): Promise<Pulled & { cursor: number }> {
  const out: Pulled = { batches: [], students: [], feeRecords: [], transactions: [], expenses: [] };
  let since = 0;
  for (;;) {
    const page = await sync.pullChanges(tenant, since, limit);
    for (const k of Object.keys(out) as (keyof Pulled)[]) out[k].push(...(page as unknown as Pulled)[k]);
    since = Number(page.nextCursor);
    if (!page.hasMore) return { ...out, cursor: since };
  }
}

describe("sync engine on MongoDB", () => {
  it("stores a first push and returns it on pull, in the app's DTO shape", async () => {
    const r = await push({ batches: [batch()], students: [student()], transactions: [tx()] });
    expect(r.conflicts).toEqual([]);
    expect(r.accepted.map((a) => a.id)).toEqual(["b1", "s1", "t1"]);
    const p = await pullAll();
    expect(p.transactions).toHaveLength(1);
    expect(Object.keys(p.transactions[0])).not.toContain("tenantId");
    expect(p.transactions[0]).toMatchObject({ id: "t1", trxId: "BGT7K2LM9Q", amountPaisa: 150000 });
  });

  it("acks a replay and a stale push without overwriting newer data", async () => {
    await push({ batches: [batch({ name: "Math 10 (new)", updatedAt: 5 })] });
    const stale = await push({ batches: [batch({ name: "Old name", updatedAt: 3 })] });
    expect(stale.accepted).toEqual([{ id: "b1", updatedAt: 3 }]);
    const replay = await push({ batches: [batch({ name: "Math 10 (new)", updatedAt: 5 })] });
    expect(replay.accepted).toEqual([{ id: "b1", updatedAt: 5 }]);
    const p = await pullAll();
    expect(p.batches).toHaveLength(1);
    expect(p.batches[0].name).toBe("Math 10 (new)");
  });

  it("credits a TrxID once across phones and renames the loser's voided copy", async () => {
    const clash = await push({ transactions: [tx({ id: "t2", receiptNo: "R2612-0009" })] }, "phone-b");
    expect(clash.accepted).toEqual([]);
    expect(clash.conflicts).toEqual([expect.objectContaining({ collection: "transactions", id: "t2", keptId: "t1" })]);
    const voided = await push({ transactions: [tx({ id: "t2", voided: true, voidReason: "Duplicate", voidedAt: 20, updatedAt: 20 })] }, "phone-b");
    expect(voided.accepted).toEqual([{ id: "t2", updatedAt: 20 }]);
    const p = await pullAll();
    const byId = Object.fromEntries(p.transactions.map((t) => [t.id, t]));
    expect(byId.t1.trxId).toBe("BGT7K2LM9Q");
    expect(byId.t2.trxId).toBe("BGT7K2LM9Q#DUP-t2");
    expect(byId.t2.voided).toBe(true);
  });

  it("a void is never undone by a later edit", async () => {
    await push({ transactions: [tx({ voided: true, voidReason: "Wrong student", voidedAt: 30, updatedAt: 30 })] });
    await push({ transactions: [tx({ note: "edited on the other phone", updatedAt: 40 })] }, "phone-b");
    const p = await pullAll();
    const t1 = p.transactions.find((t) => t.id === "t1")!;
    expect(t1).toMatchObject({ voided: true, voidReason: "Wrong student", note: "edited on the other phone", updatedAt: 40 });
  });

  it("rejects a second student with the same ref code", async () => {
    const r = await push({ students: [student({ id: "s9", name: "Someone else" })] }, "phone-b");
    expect(r.conflicts).toEqual([expect.objectContaining({ collection: "students", id: "s9" })]);
  });

  it("pages through changes in seq order without gaps or repeats", async () => {
    const fees = Array.from({ length: 7 }, (_, i) => ({
      id: `fee:s1:2026-0${i + 1}:M`, studentId: "s1", batchId: "b1", period: `2026-0${i + 1}`, kind: "MONTHLY" as const,
      title: "Monthly fee", grossPaisa: 150000, discountPaisa: 0, waiverPaisa: 0, classCount: 0, accruedAt: 1,
      createdAt: 1, updatedAt: 1, deleted: false,
    }));
    await push({ feeRecords: fees, expenses: [{ id: "e1", category: "RENT", amountPaisa: 800000, spentOn: "2026-12-01", note: "", paidTo: "", createdAt: 1, updatedAt: 1, deleted: false }] });
    const all = await pullAll(T, 3);
    const ids = [...all.batches, ...all.students, ...all.feeRecords, ...all.transactions, ...all.expenses].map((d) => d.id);
    expect(new Set(ids).size).toBe(ids.length);
    expect(all.feeRecords).toHaveLength(7);
    expect(all.expenses).toHaveLength(1);
    const after = await sync.pullChanges(T, all.cursor, 500);
    expect(after.hasMore).toBe(false);
    expect(after.feeRecords).toHaveLength(0);
  });

  it("keeps centres apart", async () => {
    const other = await pullAll("centre-b");
    expect(other.batches.length + other.transactions.length + other.feeRecords.length).toBe(0);
    const r = await push({ batches: [batch()] }, "phone-z", "centre-b"); // same id and code, different centre
    expect(r.conflicts).toEqual([]);
  });
});
