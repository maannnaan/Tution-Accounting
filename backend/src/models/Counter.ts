import { Schema, model, models, type Model } from "mongoose";

/** Per-tenant change counter. Every synced write takes the next number. */
const CounterSchema = new Schema({ _id: { type: String, required: true }, seq: { type: Number, default: 0 } }, { versionKey: false });

export const Counter: Model<{ _id: string; seq: number }> = models.Counter ?? model("Counter", CounterSchema, "counters");

export async function nextSeq(tenantId: string): Promise<number> {
  const doc = await Counter.findOneAndUpdate({ _id: `sync:${tenantId}` }, { $inc: { seq: 1 } }, { upsert: true, new: true }).lean();
  return doc!.seq;
}
