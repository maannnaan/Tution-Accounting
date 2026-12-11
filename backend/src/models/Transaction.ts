import { Schema, model, models, type Model } from "mongoose";
import { addSyncIndexes, schemaOptions, syncFields } from "./common";

const TransactionSchema = new Schema(
  {
    ...syncFields,
    studentId: { type: String, required: true },
    batchId: { type: String, required: true },
    amountPaisa: { type: Number, required: true },
    channel: { type: String, enum: ["CASH", "BKASH", "NAGAD", "ROCKET", "BANK", "OTHER"], required: true },
    verification: { type: String, enum: ["AUTO_VERIFIED", "MANUALLY_MATCHED", "MANUAL_ENTRY"], required: true },
    trxId: { type: String, default: null },
    senderPhone: { type: String, default: null },
    rawSms: { type: String, default: null },
    receiptNo: String,
    receivedAt: Number,
    note: { type: String, default: "" },
    balanceAfterPaisa: Number,
    allocationSummary: { type: String, default: "" },
    voided: { type: Boolean, default: false },
    voidReason: { type: String, default: null },
    voidedAt: { type: Number, default: null },
  },
  schemaOptions,
);
addSyncIndexes(TransactionSchema);
// A bKash/Nagad TrxID can be credited once per centre, no matter how many phones saw the SMS.
TransactionSchema.index({ tenantId: 1, trxId: 1 }, { unique: true, partialFilterExpression: { trxId: { $type: "string" } } });
TransactionSchema.index({ tenantId: 1, studentId: 1, receivedAt: -1 });

export const Transaction: Model<Record<string, unknown>> = models.Transaction ?? model("Transaction", TransactionSchema, "transactions");
