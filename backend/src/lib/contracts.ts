import { z } from "zod";

/*
 * Wire format shared with the Android app (data/remote/Dto.kt). Money is integer poisha,
 * timestamps are epoch millis from the device clock, calendar dates are ISO strings, enums
 * travel by name. The app serialises with explicitNulls = false, so absent == null.
 */

const id = z.string().min(1).max(80);
const millis = z.number().int().nonnegative();
const poisha = z.number().int();
const isoDate = z.string().regex(/^\d{4}-\d{2}-\d{2}$/);
const period = z.string().regex(/^\d{4}-\d{2}(-\d{2})?$/);
const text = (max: number) => z.string().max(max);

const syncMeta = { createdAt: millis, updatedAt: millis, deleted: z.boolean() };

export const BatchDto = z.object({
  id,
  batchCode: z.string().min(1).max(16),
  name: text(120),
  subject: text(120),
  classLevel: text(60),
  scheduleDays: z.array(z.enum(["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"])).max(7),
  startTime: z.string().max(8).nullish(),
  endTime: z.string().max(8).nullish(),
  feeModel: z.enum(["MONTHLY", "COURSE_LUMP_SUM", "PER_CLASS"]),
  defaultFeePaisa: poisha.nonnegative(),
  sessionStart: period,
  archived: z.boolean(),
  ...syncMeta,
});

export const StudentDto = z.object({
  id,
  batchId: id,
  name: text(120),
  rollNumber: z.number().int().nonnegative(),
  refCode: z.string().min(1).max(24),
  guardianName: text(120),
  guardianPhone: text(20),
  studentPhone: text(20).nullish(),
  admissionDate: isoDate,
  customDiscountPaisa: poisha.nonnegative(),
  status: z.enum(["ACTIVE", "LEFT"]),
  leftDate: isoDate.nullish(),
  notes: text(2000).default(""),
  ...syncMeta,
});

export const FeeRecordDto = z.object({
  id,
  studentId: id,
  batchId: id,
  period: text(16),
  kind: z.enum(["COURSE", "MONTHLY", "PER_CLASS", "OTHER"]),
  title: text(120),
  grossPaisa: poisha.nonnegative(),
  discountPaisa: poisha.nonnegative(),
  waiverPaisa: poisha.nonnegative(),
  waiverReason: text(300).nullish(),
  waivedAt: millis.nullish(),
  classCount: z.number().int().nonnegative().default(0),
  accruedAt: millis,
  ...syncMeta,
});

export const TransactionDto = z.object({
  id,
  studentId: id,
  batchId: id,
  amountPaisa: poisha.positive(),
  channel: z.enum(["CASH", "BKASH", "NAGAD", "ROCKET", "BANK", "OTHER"]),
  verification: z.enum(["AUTO_VERIFIED", "MANUALLY_MATCHED", "MANUAL_ENTRY"]),
  trxId: text(64).nullish(),
  senderPhone: text(20).nullish(),
  rawSms: text(2000).nullish(),
  receiptNo: text(32),
  receivedAt: millis,
  note: text(500).default(""),
  balanceAfterPaisa: poisha,
  allocationSummary: text(1000).default(""),
  voided: z.boolean(),
  voidReason: text(300).nullish(),
  voidedAt: millis.nullish(),
  ...syncMeta,
});

export const ExpenseDto = z.object({
  id,
  category: z.enum(["RENT", "UTILITIES", "PRINTING", "SNACKS", "SALARY", "TRANSPORT", "MARKETING", "OTHER"]),
  amountPaisa: poisha.positive(),
  spentOn: isoDate,
  note: text(500).default(""),
  paidTo: text(120).default(""),
  ...syncMeta,
});

const MAX_PER_PUSH = 500;

export const SyncPushRequest = z.object({
  deviceId: z.string().min(1).max(64),
  batches: z.array(BatchDto).max(MAX_PER_PUSH).default([]),
  students: z.array(StudentDto).max(MAX_PER_PUSH).default([]),
  feeRecords: z.array(FeeRecordDto).max(MAX_PER_PUSH).default([]),
  transactions: z.array(TransactionDto).max(MAX_PER_PUSH).default([]),
  expenses: z.array(ExpenseDto).max(MAX_PER_PUSH).default([]),
});

export const SmsMessage = z.object({
  /** Client outbox id: the idempotency key. */
  id,
  /** International format, 8801XXXXXXXXX. */
  to: z.string().max(20),
  body: z.string().min(1).max(1000),
  kind: z.enum(["PAYMENT_CONFIRMATION", "DUE_REMINDER", "PAYMENT_INSTRUCTIONS"]),
});

export const SmsSendRequest = z.object({ messages: z.array(SmsMessage).min(1).max(100) });
export const SmsBulkRequest = z.object({ campaignId: z.string().min(1).max(80), messages: z.array(SmsMessage).min(1).max(100) });

export type BatchDto = z.infer<typeof BatchDto>;
export type StudentDto = z.infer<typeof StudentDto>;
export type FeeRecordDto = z.infer<typeof FeeRecordDto>;
export type TransactionDto = z.infer<typeof TransactionDto>;
export type ExpenseDto = z.infer<typeof ExpenseDto>;
export type SyncPushRequest = z.infer<typeof SyncPushRequest>;
export type SmsMessage = z.infer<typeof SmsMessage>;

export interface Ack { id: string; updatedAt: number }
export interface Conflict { collection: Collection; id: string; reason: string; keptId?: string }
export interface SmsResult { id: string; status: "SENT" | "FAILED"; gatewayRef?: string; error?: string }

export type Collection = "batches" | "students" | "feeRecords" | "transactions" | "expenses";

/** Field names of each DTO: what the server stores and returns, nothing else. */
export const DTO_FIELDS: Record<Collection, string[]> = {
  batches: Object.keys(BatchDto.shape),
  students: Object.keys(StudentDto.shape),
  feeRecords: Object.keys(FeeRecordDto.shape),
  transactions: Object.keys(TransactionDto.shape),
  expenses: Object.keys(ExpenseDto.shape),
};
