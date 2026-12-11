import { describe, expect, it } from "vitest";
import { SyncPushRequest, TransactionDto } from "@/lib/contracts";

describe("wire contract with the Android app", () => {
  // As kotlinx.serialization emits it: explicitNulls = false, so null fields are absent.
  const appTx = {
    id: "0b6f3c58-6e0a-4f7e-9d1b-1d1f2e3a4b5c", studentId: "s1", batchId: "b1", amountPaisa: 150000,
    channel: "BKASH", verification: "AUTO_VERIFIED", trxId: "BGT7K2LM9Q", senderPhone: "01712345678",
    rawSms: "You have received Tk 1,500.00 from 01712345678. Ref M10-04. TrxID BGT7K2LM9Q", receiptNo: "R2612-0001",
    receivedAt: 1765400000000, note: "", balanceAfterPaisa: 0, allocationSummary: "Dec 2026 ✓", voided: false,
    createdAt: 1765400000000, updatedAt: 1765400000000, deleted: false,
  };

  it("accepts a transaction with omitted nullable fields", () => {
    const t = TransactionDto.parse(appTx);
    expect(t.voidReason).toBeUndefined();
    expect(t.trxId).toBe("BGT7K2LM9Q");
  });

  it("defaults missing collections to empty", () => {
    const r = SyncPushRequest.parse({ deviceId: "d1", transactions: [appTx] });
    expect(r.batches).toEqual([]);
    expect(r.transactions).toHaveLength(1);
  });

  it("rejects money as a float and unknown enums", () => {
    expect(() => TransactionDto.parse({ ...appTx, amountPaisa: 1500.5 })).toThrow();
    expect(() => TransactionDto.parse({ ...appTx, channel: "PAYPAL" })).toThrow();
  });
});
