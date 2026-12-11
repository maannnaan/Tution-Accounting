import { describe, expect, it, vi } from "vitest";
import { isBdMobile, isGsm7 } from "@/lib/sms/gateway";
import { BulkSmsBdGateway, parseBulkSmsBdResponse } from "@/lib/sms/bulksmsbd";
import { SslWirelessGateway, csmsId, parseSslResponse } from "@/lib/sms/sslwireless";

const ok = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });

describe("encoding and numbers", () => {
  it("detects when Unicode (UCS-2) is required", () => {
    expect(isGsm7("Payment Received! Paid: Tk 1,500")).toBe(true);
    expect(isGsm7("Paid ৳1,500")).toBe(false);
    expect(isGsm7("পেমেন্ট গৃহীত")).toBe(false);
  });

  it("accepts only Bangladeshi mobile numbers in 880 format", () => {
    expect(isBdMobile("8801712345678")).toBe(true);
    expect(isBdMobile("01712345678")).toBe(false);
    expect(isBdMobile("8801212345678")).toBe(false);
  });
});

describe("BulkSMSBD", () => {
  it("parses accepted and rejected replies", () => {
    expect(parseBulkSmsBdResponse(200, '{"response_code":202,"message_id":991,"success_message":"SMS Submitted Successfully","error_message":""}'))
      .toEqual({ ok: true, gatewayRef: "991" });
    expect(parseBulkSmsBdResponse(200, '{"response_code":1007,"error_message":"Balance Insufficient"}'))
      .toEqual({ ok: false, error: "Balance Insufficient" });
    expect(parseBulkSmsBdResponse(502, "<html>Bad gateway</html>").ok).toBe(false);
  });

  it("sends one form request per message and picks unicode for Bangla", async () => {
    const fetchMock = vi.fn(async () => ok({ response_code: 202, message_id: 7 }));
    const gw = new BulkSmsBdGateway({ baseUrl: "https://gw.test/api/", apiKey: "k", senderId: "8809600000000" }, fetchMock);
    const res = await gw.send([
      { ref: "m1", to: "8801712345678", body: "Paid Tk 500" },
      { ref: "m2", to: "8801812345678", body: "৳৫০০ পরিশোধিত" },
    ]);
    expect(res).toEqual([{ ref: "m1", ok: true, gatewayRef: "7" }, { ref: "m2", ok: true, gatewayRef: "7" }]);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    const calls = fetchMock.mock.calls as unknown as [string, RequestInit][];
    expect(calls[0][0]).toBe("https://gw.test/api/smsapi");
    const types = calls.map(([, init]) => new URLSearchParams(String(init.body)).get("type")).sort();
    expect(types).toEqual(["text", "unicode"]);
  });

  it("turns network failures into per-message failures", async () => {
    const gw = new BulkSmsBdGateway({ baseUrl: "https://gw.test/api", apiKey: "k", senderId: "s" }, async () => { throw new Error("ECONNRESET"); });
    expect(await gw.send([{ ref: "m1", to: "8801712345678", body: "x" }])).toEqual([{ ref: "m1", ok: false, error: "ECONNRESET" }]);
  });
});

describe("SSL Wireless", () => {
  it("derives a short, stable csms_id", () => {
    const a = csmsId("3f2b8c1e-0000-4000-8000-000000000001");
    expect(a).toMatch(/^[0-9a-z]{1,20}$/);
    expect(csmsId("3f2b8c1e-0000-4000-8000-000000000001")).toBe(a);
    expect(csmsId("3f2b8c1e-0000-4000-8000-000000000002")).not.toBe(a);
  });

  it("maps per-message statuses back by csms_id", async () => {
    const fetchMock = vi.fn(async (_url: string, init?: RequestInit) => {
      const sent = JSON.parse(String(init!.body)) as { sms: { csms_id: string }[] };
      return ok({
        status: "SUCCESS", status_code: 200, error_message: "",
        smsinfo: [
          { sms_status: "SUCCESS", csms_id: sent.sms[0].csms_id, reference_id: "ref-1" },
          { sms_status: "FAILED", status_message: "Invalid MSISDN", csms_id: sent.sms[1].csms_id },
        ],
      });
    });
    const gw = new SslWirelessGateway({ baseUrl: "https://ssl.test/api/v3", apiToken: "t", sid: "SID" }, fetchMock);
    const res = await gw.send([
      { ref: "a", to: "8801712345678", body: "one" },
      { ref: "b", to: "8801812345678", body: "two" },
    ]);
    expect(res).toEqual([{ ref: "a", ok: true, gatewayRef: "ref-1" }, { ref: "b", ok: false, error: "Invalid MSISDN" }]);
    expect(fetchMock.mock.calls[0][0]).toBe("https://ssl.test/api/v3/send-sms/dynamic");
  });

  it("reports an account-level error for every message", () => {
    const r = parseSslResponse(200, '{"status":"FAILED","status_code":4001,"error_message":"Unauthorized"}');
    expect(r.error).toBe("Unauthorized");
    expect(r.perMessage.size).toBe(0);
  });
});
