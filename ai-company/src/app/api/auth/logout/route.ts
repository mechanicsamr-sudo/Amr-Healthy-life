import { NextResponse } from "next/server";
import { destroySession } from "@/lib/auth/session";
import { assertSameOrigin, handler } from "@/lib/api";

export const POST = handler("auth.logout", async (req: Request) => {
  assertSameOrigin(req);
  await destroySession();
  return NextResponse.json({ ok: true });
});
