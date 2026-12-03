/**
 * AES-256-GCM encryption for integration credentials stored in the database.
 * The master key comes from APP_ENCRYPTION_KEY (32 bytes, base64 or hex).
 * In development only, a key is generated once into ./.data/dev-encryption.key.
 * Secrets are decrypted on the server only and never sent to the browser.
 */
import { createCipheriv, createDecipheriv, randomBytes } from "node:crypto";
import fs from "node:fs";
import path from "node:path";

let cached: Buffer | null = null;

function parseKey(raw: string): Buffer {
  const t = raw.trim();
  const buf = /^[0-9a-f]{64}$/i.test(t) ? Buffer.from(t, "hex") : Buffer.from(t, "base64");
  if (buf.length !== 32) throw new Error("APP_ENCRYPTION_KEY must decode to exactly 32 bytes");
  return buf;
}

export function getMasterKey(): Buffer {
  if (cached) return cached;
  const env = process.env.APP_ENCRYPTION_KEY;
  if (env && env.trim()) return (cached = parseKey(env));
  if (process.env.NODE_ENV === "production") {
    throw new Error("APP_ENCRYPTION_KEY is required in production");
  }
  const file = path.join(process.cwd(), ".data", "dev-encryption.key");
  if (!fs.existsSync(file)) {
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, randomBytes(32).toString("base64"), { mode: 0o600 });
  }
  return (cached = parseKey(fs.readFileSync(file, "utf8")));
}

/** Output format: v1.<iv b64>.<tag b64>.<ciphertext b64> */
export function encryptSecret(plaintext: string, key: Buffer = getMasterKey()): string {
  const iv = randomBytes(12);
  const cipher = createCipheriv("aes-256-gcm", key, iv);
  const ct = Buffer.concat([cipher.update(plaintext, "utf8"), cipher.final()]);
  const tag = cipher.getAuthTag();
  return ["v1", iv.toString("base64"), tag.toString("base64"), ct.toString("base64")].join(".");
}

export function decryptSecret(payload: string, key: Buffer = getMasterKey()): string {
  const [v, ivB, tagB, ctB] = payload.split(".");
  if (v !== "v1" || !ivB || !tagB || ctB === undefined) throw new Error("Unsupported secret format");
  const decipher = createDecipheriv("aes-256-gcm", key, Buffer.from(ivB, "base64"));
  decipher.setAuthTag(Buffer.from(tagB, "base64"));
  return Buffer.concat([decipher.update(Buffer.from(ctB, "base64")), decipher.final()]).toString("utf8");
}

/** Safe display hint, e.g. "sk-a…9XQ2". Never reveals more than 4+4 chars. */
export function secretHint(secret: string): string {
  const s = secret.trim();
  if (s.length <= 12) return "••••";
  return `${s.slice(0, 4)}…${s.slice(-4)}`;
}
