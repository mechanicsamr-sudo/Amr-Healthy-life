import { NextResponse } from "next/server";
import { z } from "zod";
import { eq } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import { users } from "@/lib/db/schema";
import { verifyPassword } from "@/lib/security/password";
import { createSession, clientIp } from "@/lib/auth/session";
import { assertSameOrigin, enforceRateLimit, handler } from "@/lib/api";
import { audit } from "@/lib/audit";

const Body = z.object({ email: z.string().email().max(200), password: z.string().min(1).max(200) });

export const POST = handler("auth.login", async (req: Request) => {
  assertSameOrigin(req);
  const ip = await clientIp();
  enforceRateLimit(`login:${ip}`, 8, 60_000);
  const { email, password } = Body.parse(await req.json());
  const db = await getDb();
  const [u] = await db.select().from(users).where(eq(users.email, email.toLowerCase()));
  const ok = u ? await verifyPassword(password, u.passwordHash) : false;
  if (!u || !ok) {
    await audit(db, { actor: "anonymous", action: "auth.login_failed", details: { email }, ip });
    return NextResponse.json({ error: "Invalid email or password" }, { status: 401 });
  }
  await createSession(u.id);
  await audit(db, { actor: `ceo:${u.id}`, action: "auth.login", ip });
  return NextResponse.json({ ok: true });
});
