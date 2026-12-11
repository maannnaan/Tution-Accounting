import { SmsSendRequest } from "@/lib/contracts";
import { apiRoute } from "@/lib/http";
import { dispatchSms } from "@/lib/sms/dispatch";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 60;

/** Payment confirmations and instructions. Idempotent per message id. */
export const POST = apiRoute(async (req, caller) => {
  const { messages } = SmsSendRequest.parse(await req.json());
  return { results: await dispatchSms(caller.tenantId, caller.deviceId, messages) };
});
