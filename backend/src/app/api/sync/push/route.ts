import { SyncPushRequest } from "@/lib/contracts";
import { apiRoute } from "@/lib/http";
import { applyPush } from "@/lib/sync";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

/**
 * Idempotent push. Replaying the same request is harmless: rows already stored with the same
 * updatedAt are acknowledged without a write. Returns acks (id + the client's updatedAt) and
 * conflicts the phone must resolve (duplicate TrxID, ref code or batch code).
 */
export const POST = apiRoute(async (req, caller) => {
  const body = SyncPushRequest.parse(await req.json());
  const deviceId = caller.deviceId !== "unknown" ? caller.deviceId : body.deviceId;
  return applyPush(caller.tenantId, deviceId, body);
});
