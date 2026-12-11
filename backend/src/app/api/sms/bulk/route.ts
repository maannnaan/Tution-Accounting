import { SmsBulkRequest } from "@/lib/contracts";
import { apiRoute } from "@/lib/http";
import { dispatchSms } from "@/lib/sms/dispatch";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 60;

/** Due reminders for a batch. Same guarantees as /api/sms/send, grouped under a campaign id. */
export const POST = apiRoute(async (req, caller) => {
  const { campaignId, messages } = SmsBulkRequest.parse(await req.json());
  return { results: await dispatchSms(caller.tenantId, caller.deviceId, messages, campaignId) };
});
