import { NextResponse } from "next/server";
import { connectDb } from "@/lib/db";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

/** Unauthenticated liveness check; reveals nothing but whether the database answers. */
export async function GET() {
  try {
    const m = await connectDb();
    await m.connection.db!.admin().ping();
    return NextResponse.json({ ok: true, time: Date.now() });
  } catch {
    return NextResponse.json({ ok: false }, { status: 503 });
  }
}
