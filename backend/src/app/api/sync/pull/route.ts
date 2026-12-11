import { z } from "zod";
import { apiRoute } from "@/lib/http";
import { pullChanges } from "@/lib/sync";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const Query = z.object({
  since: z.coerce.number().int().nonnegative().catch(0),
  limit: z.coerce.number().int().min(1).max(1000).catch(500),
});

/** Changes after the `since` cursor, oldest first. Keep calling with nextCursor while hasMore. */
export const GET = apiRoute(async (req, caller) => {
  const url = new URL(req.url);
  const { since, limit } = Query.parse({ since: url.searchParams.get("since") ?? 0, limit: url.searchParams.get("limit") ?? 500 });
  return pullChanges(caller.tenantId, since, limit);
});
