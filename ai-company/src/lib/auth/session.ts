import { createHash, randomBytes } from "node:crypto";
import { cookies, headers } from "next/headers";
import { redirect } from "next/navigation";
import { and, eq, gt, sql } from "drizzle-orm";
import { getDb } from "../db/client";
import { sessions, users } from "../db/schema";
import { roleCan, type UserPermission } from "../company/permissions";

export const SESSION_COOKIE = "aico_session";
const SESSION_TTL_MS = 7 * 86_400_000;

const sha256 = (s: string) => createHash("sha256").update(s).digest("hex");

export interface SessionUser {
  id: number;
  email: string;
  name: string;
  role: string;
}

export async function createSession(userId: number) {
  const token = randomBytes(32).toString("base64url");
  const db = await getDb();
  const expiresAt = new Date(Date.now() + SESSION_TTL_MS);
  await db.insert(sessions).values({ tokenHash: sha256(token), userId, expiresAt });
  const jar = await cookies();
  jar.set(SESSION_COOKIE, token, {
    httpOnly: true,
    sameSite: "lax",
    // Secure in production. COOKIE_SECURE=false is only for a home/office LAN over plain
    // http (e.g. opening the app from a phone on the same Wi-Fi); never set it on the internet.
    secure: process.env.NODE_ENV === "production" && process.env.COOKIE_SECURE !== "false",
    path: "/",
    expires: expiresAt,
  });
}

export async function destroySession() {
  const jar = await cookies();
  const token = jar.get(SESSION_COOKIE)?.value;
  if (token) {
    const db = await getDb();
    await db.delete(sessions).where(eq(sessions.tokenHash, sha256(token)));
  }
  jar.delete(SESSION_COOKIE);
}

export async function getSessionUser(): Promise<SessionUser | null> {
  const jar = await cookies();
  const token = jar.get(SESSION_COOKIE)?.value;
  if (!token) return null;
  const db = await getDb();
  const [row] = await db
    .select({ id: users.id, email: users.email, name: users.name, role: users.role })
    .from(sessions)
    .innerJoin(users, eq(users.id, sessions.userId))
    .where(and(eq(sessions.tokenHash, sha256(token)), gt(sessions.expiresAt, new Date())))
    .limit(1);
  return row ?? null;
}

export async function userCount() {
  const db = await getDb();
  const [r] = await db.select({ n: sql<number>`count(*)::int` }).from(users);
  return r?.n ?? 0;
}

/** For server components/pages: redirect to /login when not signed in. */
export async function requirePageUser(permission?: UserPermission) {
  const user = await getSessionUser();
  if (!user) redirect("/login");
  if (permission && !roleCan(user.role, permission)) redirect("/?denied=1");
  return user;
}

export class HttpError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

/** For API routes: throws HttpError(401/403). */
export async function requireApiUser(permission?: UserPermission) {
  const user = await getSessionUser();
  if (!user) throw new HttpError(401, "Not authenticated");
  if (permission && !roleCan(user.role, permission)) throw new HttpError(403, "Forbidden");
  return user;
}

export async function clientIp() {
  const h = await headers();
  return h.get("x-forwarded-for")?.split(",")[0]?.trim() || h.get("x-real-ip") || "local";
}
