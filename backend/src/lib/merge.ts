import type { TransactionDto } from "./contracts";

/*
 * Pure conflict-resolution rules, kept free of Mongo so they can be unit-tested.
 *
 *  - Last-write-wins on the client's `updatedAt` for every collection.
 *  - A void on a payment always wins: once either side has voided it, the merged row is voided,
 *    even if the other side's (unvoided) edit is newer.
 *  - A provider TrxID can be credited once per centre. If a second phone pushes a different
 *    booking of the same TrxID, it is rejected with the id of the booking the server kept;
 *    the phone then voids its copy and pushes it again, which is stored under a renamed TrxID.
 */

export interface Versioned { updatedAt: number }

export function lwwShouldWrite(existing: Versioned | null, incoming: Versioned): boolean {
  return existing == null || incoming.updatedAt > existing.updatedAt;
}

type Tx = Pick<TransactionDto, "id" | "updatedAt" | "voided" | "voidReason" | "voidedAt" | "trxId"> & Record<string, unknown>;

export type TxMerge<T> = { kind: "write"; doc: T } | { kind: "skip" };

export function mergeTransaction<T extends Tx>(existing: T | null, incoming: T): TxMerge<T> {
  if (!existing) return { kind: "write", doc: incoming };
  const incomingNewer = incoming.updatedAt > existing.updatedAt;
  const addsVoid = incoming.voided && !existing.voided;
  if (!incomingNewer && !addsVoid) return { kind: "skip" };
  const [base, other] = incomingNewer ? [incoming, existing] : [existing, incoming];
  const voided = existing.voided || incoming.voided;
  return {
    kind: "write",
    doc: {
      ...base,
      voided,
      voidReason: voided ? (base.voidReason ?? other.voidReason ?? null) : null,
      voidedAt: voided ? (base.voidedAt ?? other.voidedAt ?? null) : null,
    },
  };
}

export type TrxIdCheck = { kind: "ok" } | { kind: "rename"; trxId: string } | { kind: "conflict"; keptId: string };

/** [holder] is the server's transaction that already owns incoming.trxId, if any. */
export function checkTrxId(incoming: Pick<Tx, "id" | "trxId" | "voided">, holder: { id: string } | null): TrxIdCheck {
  if (!incoming.trxId || !holder || holder.id === incoming.id) return { kind: "ok" };
  if (incoming.voided) return { kind: "rename", trxId: `${incoming.trxId}#DUP-${incoming.id.slice(0, 6)}` };
  return { kind: "conflict", keptId: holder.id };
}

/**
 * Merges per-collection pull pages into one page ordered by the shared change counter.
 * Because every collection draws from the same per-tenant sequence, taking the globally
 * smallest [limit] seqs can never skip a row.
 */
export function mergePullPages<T extends { seq: number }>(
  pages: Record<string, T[]>,
  since: number,
  limit: number,
): { taken: Record<string, T[]>; nextCursor: number; hasMore: boolean } {
  const all = Object.entries(pages).flatMap(([coll, rows]) => rows.map((row) => ({ coll, row })));
  all.sort((a, b) => a.row.seq - b.row.seq);
  const page = all.slice(0, limit);
  const taken: Record<string, T[]> = Object.fromEntries(Object.keys(pages).map((k) => [k, [] as T[]]));
  for (const { coll, row } of page) taken[coll].push(row);
  return {
    taken,
    nextCursor: page.length ? page[page.length - 1].row.seq : since,
    hasMore: all.length > limit,
  };
}
