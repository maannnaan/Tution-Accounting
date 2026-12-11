import { Schema, model, models, type Model } from "mongoose";
import { addSyncIndexes, schemaOptions, syncFields } from "./common";

const BatchSchema = new Schema(
  {
    ...syncFields,
    batchCode: { type: String, required: true },
    name: String,
    subject: String,
    classLevel: String,
    scheduleDays: [String],
    startTime: { type: String, default: null },
    endTime: { type: String, default: null },
    feeModel: { type: String, enum: ["MONTHLY", "COURSE_LUMP_SUM", "PER_CLASS"], required: true },
    defaultFeePaisa: { type: Number, required: true },
    sessionStart: String,
    archived: { type: Boolean, default: false },
  },
  schemaOptions,
);
addSyncIndexes(BatchSchema);
// Ref codes are built from batch codes, so a code may exist once per centre.
BatchSchema.index({ tenantId: 1, batchCode: 1 }, { unique: true, partialFilterExpression: { deleted: false } });

export const Batch: Model<Record<string, unknown>> = models.Batch ?? model("Batch", BatchSchema, "batches");
