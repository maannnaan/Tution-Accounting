import { Schema, model, models, type Model } from "mongoose";

/**
 * One row per client outbox message. (tenantId, clientId) is unique, which is what makes
 * /api/sms/send idempotent: a retry after a timeout finds the row and never texts twice.
 */
const SmsLogSchema = new Schema(
  {
    tenantId: { type: String, required: true },
    clientId: { type: String, required: true },
    deviceId: String,
    campaignId: { type: String, default: null },
    kind: String,
    to: String,
    body: String,
    status: { type: String, enum: ["PENDING", "SENT", "FAILED"], required: true },
    provider: String,
    gatewayRef: { type: String, default: null },
    error: { type: String, default: null },
    attempts: { type: Number, default: 0 },
    claimedAt: { type: Date, required: true },
    sentAt: { type: Date, default: null },
  },
  { versionKey: false, timestamps: true },
);
SmsLogSchema.index({ tenantId: 1, clientId: 1 }, { unique: true });
SmsLogSchema.index({ tenantId: 1, createdAt: -1 });

export const SmsLog: Model<Record<string, unknown>> = models.SmsLog ?? model("SmsLog", SmsLogSchema, "sms_log");
