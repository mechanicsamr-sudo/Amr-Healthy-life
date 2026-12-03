/**
 * Integration registry. Credentials are encrypted (AES-256-GCM) before they
 * reach the database and are only decrypted server-side. The browser only
 * ever receives status + a masked hint.
 *
 * Status meanings (never faked):
 *  - not_connected : no credentials saved
 *  - configured    : credentials saved, connection NOT verified
 *  - connected     : a live test call to the official API succeeded
 *  - error         : the last live test failed (see lastError)
 */
import { eq } from "drizzle-orm";
import { z } from "zod";
import type { DB } from "./db/client";
import * as s from "./db/schema";
import { decryptSecret, encryptSecret, secretHint } from "./security/crypto";
import { testAnthropicKey } from "./agents/anthropic-brain";

export const INTEGRATION_FIELDS = {
  anthropic: {
    label: "Claude AI (Anthropic API)",
    purpose: "Gives AI employees a real reasoning brain. Without it they run in simulation mode.",
    docs: "https://platform.claude.com/docs",
    fields: [{ key: "apiKey", label: "API key", secret: true, required: true }],
    phase: 1,
  },
  meta: {
    label: "Meta — Facebook Page & Instagram Professional",
    purpose: "Publish approved posts, read comments and engagement (official Graph API + OAuth).",
    docs: "https://developers.facebook.com/docs/graph-api",
    fields: [
      { key: "pageId", label: "Facebook Page ID", secret: false, required: true },
      { key: "pageAccessToken", label: "Page access token", secret: true, required: true },
      { key: "instagramBusinessId", label: "Instagram business account ID", secret: false, required: false },
    ],
    phase: 3,
  },
  whatsapp: {
    label: "WhatsApp Business Cloud API",
    purpose: "Receive customer messages, auto-answer FAQs, send order confirmations and CEO alerts.",
    docs: "https://developers.facebook.com/docs/whatsapp/cloud-api",
    fields: [
      { key: "phoneNumberId", label: "Phone number ID", secret: false, required: true },
      { key: "businessAccountId", label: "WhatsApp Business Account ID", secret: false, required: true },
      { key: "accessToken", label: "Permanent access token", secret: true, required: true },
      { key: "webhookVerifyToken", label: "Webhook verify token", secret: true, required: false },
      { key: "ceoPhone", label: "CEO WhatsApp number (for alerts)", secret: false, required: false },
    ],
    phase: 4,
  },
  telegram: {
    label: "Telegram Bot API",
    purpose: "Read product posts from channels/groups where your bot was added by an admin (authorised access only).",
    docs: "https://core.telegram.org/bots/api",
    fields: [{ key: "botToken", label: "Bot token (from @BotFather)", secret: true, required: true }],
    phase: 2,
  },
} as const;

export type IntegrationId = keyof typeof INTEGRATION_FIELDS;
export const INTEGRATION_IDS = Object.keys(INTEGRATION_FIELDS) as IntegrationId[];

export function validateCredentials(id: IntegrationId, input: Record<string, string>) {
  const def = INTEGRATION_FIELDS[id];
  const shape: Record<string, z.ZodType> = {};
  for (const f of def.fields) {
    shape[f.key] = f.required ? z.string().trim().min(3).max(4000) : z.string().trim().max(4000).optional().or(z.literal(""));
  }
  return z.object(shape).strict().parse(input) as Record<string, string>;
}

export async function saveCredentials(db: DB, id: IntegrationId, creds: Record<string, string>) {
  const def = INTEGRATION_FIELDS[id];
  const primarySecret = def.fields.find((f) => f.secret && f.required);
  const hint = primarySecret ? secretHint(creds[primarySecret.key] ?? "") : null;
  await db
    .update(s.integrations)
    .set({ encryptedCredentials: encryptSecret(JSON.stringify(creds)), credentialHint: hint, status: "configured", lastError: null, updatedAt: new Date() })
    .where(eq(s.integrations.id, id));
}

export async function removeCredentials(db: DB, id: IntegrationId) {
  await db
    .update(s.integrations)
    .set({ encryptedCredentials: null, credentialHint: null, status: "not_connected", lastError: null, lastTestedAt: null, updatedAt: new Date() })
    .where(eq(s.integrations.id, id));
}

async function readCredentials(db: DB, id: IntegrationId) {
  const [row] = await db.select().from(s.integrations).where(eq(s.integrations.id, id));
  if (!row?.encryptedCredentials) return null;
  return JSON.parse(decryptSecret(row.encryptedCredentials)) as Record<string, string>;
}

async function getJson(url: string, headers: Record<string, string> = {}) {
  const res = await fetch(url, { headers, signal: AbortSignal.timeout(15_000) });
  const body = (await res.json().catch(() => ({}))) as Record<string, unknown>;
  if (!res.ok) {
    const err = (body.error as { message?: string } | undefined)?.message ?? (body.description as string | undefined) ?? `HTTP ${res.status}`;
    throw new Error(err);
  }
  return body;
}

/** Performs a real, read-only call against the official API. */
export async function testIntegration(db: DB, id: IntegrationId) {
  const creds = await readCredentials(db, id);
  if (!creds) throw new Error("No credentials saved");
  let detail: string;
  try {
    switch (id) {
      case "anthropic":
        detail = `Model available: ${await testAnthropicKey(creds.apiKey)}`;
        break;
      case "telegram": {
        const r = await getJson(`https://api.telegram.org/bot${encodeURIComponent(creds.botToken)}/getMe`);
        detail = `Bot: @${(r.result as { username?: string })?.username ?? "unknown"}`;
        break;
      }
      case "meta": {
        const r = await getJson(`https://graph.facebook.com/${encodeURIComponent(creds.pageId)}?fields=id,name`, { Authorization: `Bearer ${creds.pageAccessToken}` });
        detail = `Page: ${String(r.name ?? r.id)}`;
        break;
      }
      case "whatsapp": {
        const r = await getJson(`https://graph.facebook.com/${encodeURIComponent(creds.phoneNumberId)}?fields=display_phone_number,verified_name`, { Authorization: `Bearer ${creds.accessToken}` });
        detail = `Number: ${String(r.display_phone_number ?? r.verified_name ?? "ok")}`;
        break;
      }
    }
    await db.update(s.integrations).set({ status: "connected", lastTestedAt: new Date(), lastError: null }).where(eq(s.integrations.id, id));
    return { ok: true as const, detail };
  } catch (e) {
    const message = (e as Error).message.replace(/bot[0-9]+:[A-Za-z0-9_-]+/g, "bot<redacted>");
    await db.update(s.integrations).set({ status: "error", lastTestedAt: new Date(), lastError: message.slice(0, 500) }).where(eq(s.integrations.id, id));
    return { ok: false as const, detail: message };
  }
}
