import { NextResponse } from "next/server";
import { ZodError } from "zod";
import { AuthError, authenticate, type Caller } from "./auth";
import { connectDb } from "./db";

type Handler = (req: Request, caller: Caller) => Promise<unknown>;

/** Authenticates, connects, runs the handler and maps errors to stable JSON responses. */
export function apiRoute(handler: Handler) {
  return async (req: Request): Promise<Response> => {
    try {
      const caller = authenticate(req.headers);
      await connectDb();
      const body = await handler(req, caller);
      return NextResponse.json(body, { headers: { "Cache-Control": "no-store" } });
    } catch (e) {
      if (e instanceof AuthError) return NextResponse.json({ error: e.message }, { status: 401 });
      if (e instanceof ZodError) {
        return NextResponse.json({ error: "Invalid request", issues: e.issues.slice(0, 20) }, { status: 400 });
      }
      if (e instanceof SyntaxError) return NextResponse.json({ error: "Body is not valid JSON" }, { status: 400 });
      console.error("[api] unhandled", e);
      return NextResponse.json({ error: "Internal error" }, { status: 500 });
    }
  };
}
