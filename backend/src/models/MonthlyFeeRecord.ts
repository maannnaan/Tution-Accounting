import { Schema, model, models, type Model } from "mongoose";
import { addSyncIndexes, schemaOptions, syncFields } from "./common";

/**
 * One charge on a student's account. Ids are deterministic on the device
 * (fee:<studentId>:<yyyy-MM>:M), so two phones accruing the same month write the same row.
 */
const FeeRecordSchema = new Schema(
  {
    ...syncFields,
    studentId: { type: String, required: true },
    batchId: { type: String, required: true },
    period: { type: String, required: true },
    kind: { type: String, enum: ["COURSE", "MONTHLY", "PER_CLASS", "OTHER"], required: true },
    title: String,
    grossPaisa: { type: Number, required: true },
    discountPaisa: { type: Number, default: 0 },
    waiverPaisa: { type: Number, default: 0 },
    waiverReason: { type: String, default: null },
    waivedAt: { type: Number, default: null },
    classCount: { type: Number, default: 0 },
    accruedAt: Number,
  },
  schemaOptions,
);
addSyncIndexes(FeeRecordSchema);
FeeRecordSchema.index({ tenantId: 1, studentId: 1, period: 1 });

export const MonthlyFeeRecord: Model<Record<string, unknown>> =
  models.MonthlyFeeRecord ?? model("MonthlyFeeRecord", FeeRecordSchema, "monthly_fee_records");
