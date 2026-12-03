/**
 * In-memory sliding-window rate limiter (per process).
 * For multi-instance deployments replace with a shared store (Redis/Postgres).
 */
type Bucket = { hits: number[] };
const g = globalThis as unknown as { __rl?: Map<string, Bucket> };
const buckets: Map<string, Bucket> = (g.__rl ??= new Map());

export function rateLimit(key: string, limit: number, windowMs: number, now = Date.now()) {
  const b = buckets.get(key) ?? { hits: [] };
  b.hits = b.hits.filter((t) => now - t < windowMs);
  if (b.hits.length >= limit) {
    buckets.set(key, b);
    return { ok: false as const, retryAfterMs: windowMs - (now - b.hits[0]) };
  }
  b.hits.push(now);
  buckets.set(key, b);
  return { ok: true as const, remaining: limit - b.hits.length };
}

export function resetRateLimits() {
  buckets.clear();
}
