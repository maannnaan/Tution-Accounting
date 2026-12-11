import { describe, expect, it } from "vitest";
import { checkTrxId, lwwShouldWrite, mergePullPages, mergeTransaction } from "@/lib/merge";

const tx = (o: Partial<Record<string, unknown>> = {}) =>
  ({ id: "t1", updatedAt: 100, voided: false, voidReason: null, voidedAt: null, trxId: "BGT7K2LM9Q", amountPaisa: 150000, ...o }) as {
    id: string; updatedAt: number; voided: boolean; voidReason: string | null; voidedAt: number | null; trxId: string | null; amountPaisa: number;
  };

describe("last-write-wins", () => {
  it("writes when new or newer, skips equal or older", () => {
    expect(lwwShouldWrite(null, { updatedAt: 1 })).toBe(true);
    expect(lwwShouldWrite({ updatedAt: 1 }, { updatedAt: 2 })).toBe(true);
    expect(lwwShouldWrite({ updatedAt: 2 }, { updatedAt: 2 })).toBe(false);
    expect(lwwShouldWrite({ updatedAt: 3 }, { updatedAt: 2 })).toBe(false);
  });
});

describe("transaction merge: void always wins", () => {
  it("inserts when the server has nothing", () => {
    expect(mergeTransaction(null, tx())).toEqual({ kind: "write", doc: tx() });
  });

  it("skips a replay of the same version (idempotent push)", () => {
    expect(mergeTransaction(tx(), tx())).toEqual({ kind: "skip" });
  });

  it("an older void still voids a newer unvoided row", () => {
    const server = tx({ updatedAt: 200, amountPaisa: 160000 });
    const incoming = tx({ updatedAt: 150, voided: true, voidReason: "Wrong student", voidedAt: 150 });
    const r = mergeTransaction(server, incoming);
    expect(r.kind).toBe("write");
    if (r.kind === "write") {
      expect(r.doc.voided).toBe(true);
      expect(r.doc.voidReason).toBe("Wrong student");
      expect(r.doc.amountPaisa).toBe(160000); // newer non-void fields kept
      expect(r.doc.updatedAt).toBe(200);
    }
  });

  it("a newer unvoided edit cannot un-void", () => {
    const server = tx({ updatedAt: 100, voided: true, voidReason: "Duplicate", voidedAt: 100 });
    const r = mergeTransaction(server, tx({ updatedAt: 300, note: "edited" }));
    expect(r.kind).toBe("write");
    if (r.kind === "write") {
      expect(r.doc.voided).toBe(true);
      expect(r.doc.voidReason).toBe("Duplicate");
      expect(r.doc.updatedAt).toBe(300);
    }
  });

  it("an older unvoided edit is ignored", () => {
    expect(mergeTransaction(tx({ updatedAt: 300 }), tx({ updatedAt: 100 }))).toEqual({ kind: "skip" });
  });
});

describe("TrxID uniqueness across phones", () => {
  it("accepts when nobody else holds the TrxID", () => {
    expect(checkTrxId(tx(), null)).toEqual({ kind: "ok" });
    expect(checkTrxId(tx(), { id: "t1" })).toEqual({ kind: "ok" });
    expect(checkTrxId(tx({ trxId: null }), { id: "other" })).toEqual({ kind: "ok" });
  });

  it("rejects a second live booking and names the one kept", () => {
    expect(checkTrxId(tx({ id: "phone-b" }), { id: "phone-a" })).toEqual({ kind: "conflict", keptId: "phone-a" });
  });

  it("stores the loser's voided copy under a renamed TrxID", () => {
    expect(checkTrxId(tx({ id: "abcdef123", voided: true }), { id: "phone-a" })).toEqual({ kind: "rename", trxId: "BGT7K2LM9Q#DUP-abcdef" });
  });
});

describe("pull paging across collections", () => {
  const rows = (...seqs: number[]) => seqs.map((seq) => ({ seq }));

  it("takes the globally smallest seqs and never skips", () => {
    const r = mergePullPages({ a: rows(1, 4, 7), b: rows(2, 3, 9) }, 0, 4);
    expect(r.taken.a.map((x) => x.seq)).toEqual([1, 4]);
    expect(r.taken.b.map((x) => x.seq)).toEqual([2, 3]);
    expect(r.nextCursor).toBe(4);
    expect(r.hasMore).toBe(true);
  });

  it("keeps the cursor when there is nothing new", () => {
    const r = mergePullPages({ a: [], b: [] }, 42, 10);
    expect(r).toEqual({ taken: { a: [], b: [] }, nextCursor: 42, hasMore: false });
  });
});
