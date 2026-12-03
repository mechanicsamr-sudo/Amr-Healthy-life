import { NextResponse } from "next/server";
import { ZodError } from "zod";
import { HttpError } from "./auth/session";
import { getDb } from "./db/client";
import { logError } from "./audit";
import { rateLimit } from "./security/rate-limit";

/** Wraps an API handler with uniform error handling + error logging. */
export function handler<A extends unknown[]>(source: string, fn: (...args: A) => Promise<Response>) {
  return async (...args: A): Promise<Response> => {
    try {
      return await fn(...args);
    } catch (err) {
      if (err instanceof HttpError) return NextResponse.json({ error: err.message }, { status: err.status });
      if (err instanceof ZodError) {
        return NextResponse.json({ error: "Invalid input", issues: err.issues.map((i) => `${i.path.join(".")}: ${i.message}`) }, { status: 400 });
      }
      let db = null;
      try { db = await getDb(); } catch { /* db unavailable */ }
      await logError(db, source, err);
      return NextResponse.json({ error: "Internal error — logged for the IT Manager." }, { status: 500 });
    }
  };
}

export function enforceRateLimit(key: string, limit: number, windowMs: number) {
  const r = rateLimit(key, limit, windowMs);
  if (!r.ok) throw new HttpError(429, `Too many requests. Try again in ${Math.ceil(r.retryAfterMs / 1000)}s.`);
}

/**
 * CSRF defence for state-changing requests: require a JSON body and, when the
 * browser sends an Origin header, require it to match the Host.
 * (Session cookie is also SameSite=Lax + HttpOnly.)
 */
export function assertSameOrigin(req: Request) {
  const ct = req.headers.get("content-type") ?? "";
  if (!ct.includes("application/json")) throw new HttpError(415, "Content-Type must be application/json");
  const origin = req.headers.get("origin");
  if (origin) {
    const host = req.headers.get("x-forwarded-host") ?? req.headers.get("host");
    try {
      if (new URL(origin).host !== host) throw new HttpError(403, "Cross-origin request blocked");
    } catch (e) {
      if (e instanceof HttpError) throw e;
      throw new HttpError(403, "Invalid origin");
    }
  }
}
