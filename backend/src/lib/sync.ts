import type { Model } from "mongoose";
import {
  DTO_FIELDS,
  type Ack,
  type Collection,
  type Conflict,
  type SyncPushRequest,
  type TransactionDto,
} from "./contracts";
import { checkTrxId, mergePullPages, mergeTransaction } from "./merge";
import { Batch } from "@/models/Batch";
import { Student } from "@/models/Student";
import { MonthlyFeeRecord } from "@/models/MonthlyFeeRecord";
import { Transaction } from "@/models/Transaction";
import { Expense } from "@/models/Expense";
import { nextSeq } from "@/models/Counter";

type Doc = Record<string, unknown>;

const MODELS: Record<Collection, Model<Doc>> = {
  batches: Batch,
  students: Student,
  feeRecords: MonthlyFeeRecord,
  transactions: Transaction,
  expenses: Expense,
};

/** Push order matters only for readability of the audit trail; there are no foreign keys. */
const ORDER: Collection[] = ["batches", "students", "feeRecords", "transactions", "expenses"];

/**
 * Rows younger than this are not handed out by pull yet. A seq is reserved a moment before
 * its row is written; waiting this long guarantees no lower seq can still appear behind the
 * cursor, so incremental pull never skips a row.
 */
export const settleMs = () => Number(process.env.SYNC_SETTLE_MS ?? 5_000);

interface MongoDupError { code?: number; keyPattern?: Record<string, unknown> }
const dupKey = (e: unknown): Record<string, unknown> | null => {
  const err = e as MongoDupError;
  return err?.code === 11000 ? (err.keyPattern ?? {}) : null;
};

function pick(coll: Collection, dto: Doc): Doc {
  const out: Doc = {};
  for (const f of DTO_FIELDS[coll]) out[f] = dto[f] === undefined ? null : dto[f];
  return out;
}

export function toDto(coll: Collection, doc: Doc): Doc {
  const out: Doc = {};
  for (const f of DTO_FIELDS[coll]) if (doc[f] !== undefined) out[f] = doc[f];
  return out;
}

async function stamp(tenantId: string, deviceId: string) {
  return { seq: await nextSeq(tenantId), serverUpdatedAt: new Date(), lastDeviceId: deviceId };
}

/**
 * Last-write-wins upsert in a single atomic statement: the filter only matches an older
 * version, so a stale push turns into a duplicate-key insert attempt, which we read as
 * "the server already has something newer".
 */
async function upsertLww(coll: Collection, tenantId: string, deviceId: string, dto: Doc): Promise<"ok" | Conflict> {
  const model = MODELS[coll];
  try {
    await model.updateOne(
      { tenantId, id: dto.id, updatedAt: { $lt: dto.updatedAt } },
      { $set: { ...pick(coll, dto), ...(await stamp(tenantId, deviceId)) } },
      { upsert: true },
    );
    return "ok";
  } catch (e) {
    const key = dupKey(e);
    if (!key) throw e;
    if ("batchCode" in key) return { collection: coll, id: String(dto.id), reason: `Batch code ${dto.batchCode} is already used by another batch` };
    if ("refCode" in key) return { collection: coll, id: String(dto.id), reason: `Ref code ${dto.refCode} is already used by another student` };
    return "ok"; // same id with an equal or newer updatedAt already stored
  }
}

async function applyTransaction(tenantId: string, deviceId: string, input: TransactionDto): Promise<"ok" | Conflict> {
  const model = MODELS.transactions;
  for (let attempt = 0; attempt < 4; attempt++) {
    let incoming = pick("transactions", input) as TransactionDto & Doc;
    if (incoming.trxId) {
      const holder = await model.findOne({ tenantId, trxId: incoming.trxId, id: { $ne: incoming.id } }, { id: 1 }).lean<{ id: string }>();
      const check = checkTrxId(incoming, holder);
      if (check.kind === "conflict") {
        return { collection: "transactions", id: incoming.id, reason: `TrxID ${incoming.trxId} was already credited`, keptId: check.keptId };
      }
      if (check.kind === "rename") incoming = { ...incoming, trxId: check.trxId };
    }
    const existing = await model.findOne({ tenantId, id: incoming.id }).lean<TransactionDto & Doc>();
    const merged = mergeTransaction(existing ? (pick("transactions", existing) as TransactionDto & Doc) : null, incoming);
    if (merged.kind === "skip") return "ok";
    const set = { ...merged.doc, ...(await stamp(tenantId, deviceId)) };
    try {
      if (!existing) {
        await model.create({ tenantId, ...set });
        return "ok";
      }
      // Optimistic concurrency: only replace the exact version we merged with.
      const res = await model.updateOne({ tenantId, id: incoming.id, updatedAt: existing.updatedAt, voided: existing.voided }, { $set: set });
      if (res.matchedCount === 1) return "ok";
    } catch (e) {
      const key = dupKey(e);
      if (!key) throw e;
      // Lost a race: either the same id was inserted, or another booking grabbed the TrxID.
    }
  }
  throw new Error(`Could not apply transaction ${input.id} after concurrent updates`);
}

export async function applyPush(tenantId: string, deviceId: string, req: SyncPushRequest) {
  const accepted: Ack[] = [];
  const conflicts: Conflict[] = [];
  for (const coll of ORDER) {
    for (const dto of req[coll] as Doc[]) {
      const outcome = coll === "transactions"
        ? await applyTransaction(tenantId, deviceId, dto as TransactionDto)
        : await upsertLww(coll, tenantId, deviceId, dto);
      // The ack echoes the client's own updatedAt: the phone marks the row clean only if it
      // has not been edited again since it was sent.
      if (outcome === "ok") accepted.push({ id: String(dto.id), updatedAt: Number(dto.updatedAt) });
      else conflicts.push(outcome);
    }
  }
  return { accepted, conflicts, serverTime: Date.now() };
}

export async function pullChanges(tenantId: string, since: number, limit: number) {
  const settled = new Date(Date.now() - settleMs());
  const pages = Object.fromEntries(
    await Promise.all(
      ORDER.map(async (coll) => {
        const rows = await MODELS[coll]
          .find({ tenantId, seq: { $gt: since }, serverUpdatedAt: { $lte: settled } })
          .sort({ seq: 1 })
          .limit(limit + 1)
          .lean<(Doc & { seq: number })[]>();
        return [coll, rows] as const;
      }),
    ),
  ) as Record<Collection, (Doc & { seq: number })[]>;
  const { taken, nextCursor, hasMore } = mergePullPages(pages, since, limit);
  return {
    batches: taken.batches.map((d) => toDto("batches", d)),
    students: taken.students.map((d) => toDto("students", d)),
    feeRecords: taken.feeRecords.map((d) => toDto("feeRecords", d)),
    transactions: taken.transactions.map((d) => toDto("transactions", d)),
    expenses: taken.expenses.map((d) => toDto("expenses", d)),
    nextCursor: String(nextCursor),
    hasMore,
  };
}
