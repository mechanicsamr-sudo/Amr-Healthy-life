import { NextResponse } from "next/server";
import { z } from "zod";
import { getDb } from "@/lib/db/client";
import { users } from "@/lib/db/schema";
import { hashPassword, passwordProblems } from "@/lib/security/password";
import { createSession, clientIp, userCount } from "@/lib/auth/session";
import { assertSameOrigin, enforceRateLimit, handler } from "@/lib/api";
import { audit } from "@/lib/audit";

const Body = z.object({
  name: z.string().trim().min(2).max(100),
  email: z.string().email().max(200),
  password: z.string().min(1).max(200),
});

/** First-run only: creates the Founder & CEO account. Disabled once a user exists. */
export const POST = handler("auth.setup", async (req: Request) => {
  assertSameOrigin(req);
  const ip = await clientIp();
  enforceRateLimit(`setup:${ip}`, 5, 60_000);
  if ((await userCount()) > 0) return NextResponse.json({ error: "Setup already completed" }, { status: 409 });
  const body = Body.parse(await req.json());
  const problems = passwordProblems(body.password);
  if (problems.length) return NextResponse.json({ error: `Password needs ${problems.join(", ")}` }, { status: 400 });
  const db = await getDb();
  const [u] = await db
    .insert(users)
    .values({ name: body.name, email: body.email.toLowerCase(), passwordHash: await hashPassword(body.password), role: "ceo" })
    .returning();
  await createSession(u.id);
  await audit(db, { actor: `ceo:${u.id}`, action: "auth.setup_ceo", ip });
  return NextResponse.json({ ok: true });
});
