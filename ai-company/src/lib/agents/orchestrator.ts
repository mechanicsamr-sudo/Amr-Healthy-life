/**
 * Agent orchestration: routes CEO messages to the right AI employee brain,
 * persists conversations, memory and activity, and runs multi-agent meetings
 * chaired by the COO.
 */
import { desc, eq, inArray } from "drizzle-orm";
import type { DB } from "../db/client";
import * as s from "../db/schema";
import { decryptSecret } from "../security/crypto";
import { logActivity, logError } from "../audit";
import { simulationReply, type BrainReply } from "./simulation-brain";
import { anthropicReply } from "./anthropic-brain";
import type { AgentRow } from "./tools";

export type Provider = "simulation" | "anthropic";

/** Returns the Anthropic API key (server-side only) or null → simulation. */
export async function resolveAiKey(db: DB): Promise<string | null> {
  const env = process.env.ANTHROPIC_API_KEY?.trim();
  if (env) return env;
  const [row] = await db.select().from(s.integrations).where(eq(s.integrations.id, "anthropic"));
  if (row?.encryptedCredentials && (row.status === "connected" || row.status === "configured")) {
    try {
      const creds = JSON.parse(decryptSecret(row.encryptedCredentials)) as { apiKey?: string };
      return creds.apiKey ?? null;
    } catch (e) {
      await logError(db, "resolveAiKey", e);
    }
  }
  return null;
}

export async function activeProvider(db: DB): Promise<Provider> {
  return (await resolveAiKey(db)) ? "anthropic" : "simulation";
}

async function getAgent(db: DB, id: string): Promise<AgentRow> {
  const [a] = await db.select().from(s.agents).where(eq(s.agents.id, id));
  if (!a) throw new Error(`Unknown agent ${id}`);
  return a;
}

async function think(
  db: DB,
  agent: AgentRow,
  message: string,
  history: Array<{ role: "user" | "assistant"; content: string }>,
): Promise<BrainReply & { provider: Provider }> {
  const key = await resolveAiKey(db);
  if (key) {
    try {
      const r = await anthropicReply({ db, agent, simulated: false }, key, history);
      return { ...r, provider: "anthropic" };
    } catch (e) {
      await logError(db, `anthropic:${agent.id}`, e);
      const r = await simulationReply({ db, agent, simulated: true }, message);
      return {
        ...r,
        content: `⚠️ The AI provider returned an error, so this answer comes from the simulation engine. (IT has logged the error.)\n\n${r.content}`,
        provider: "simulation",
      };
    }
  }
  const r = await simulationReply({ db, agent, simulated: true }, message);
  return { ...r, provider: "simulation" };
}

export async function getOrCreateDirectConversation(db: DB, agentId: string) {
  const [c] = await db
    .select()
    .from(s.conversations)
    .where(eq(s.conversations.agentId, agentId))
    .orderBy(desc(s.conversations.updatedAt))
    .limit(1);
  if (c) return c;
  const agent = await getAgent(db, agentId);
  const [created] = await db
    .insert(s.conversations)
    .values({ kind: "direct", agentId, title: `CEO ↔ ${agent.name}`, participants: [agentId] })
    .returning();
  return created;
}

export async function conversationMessages(db: DB, conversationId: number, limit = 100) {
  const r = await db
    .select()
    .from(s.messages)
    .where(eq(s.messages.conversationId, conversationId))
    .orderBy(desc(s.messages.id))
    .limit(limit);
  return r.reverse();
}

export async function chatWithAgent(db: DB, agentId: string, text: string) {
  const agent = await getAgent(db, agentId);
  const conv = await getOrCreateDirectConversation(db, agentId);
  const prev = await conversationMessages(db, conv.id, 20);
  await db.insert(s.messages).values({ conversationId: conv.id, sender: "ceo", content: text });

  const history = [
    ...prev.filter((m) => m.sender !== "system").map((m) => ({ role: (m.sender === "ceo" ? "user" : "assistant") as "user" | "assistant", content: m.content })),
    { role: "user" as const, content: text },
  ];
  // The API requires the first message to be from the user.
  while (history.length && history[0].role !== "user") history.shift();

  await db.update(s.agents).set({ currentActivity: "Responding to the CEO" }).where(eq(s.agents.id, agent.id));
  const reply = await think(db, agent, text, history);
  const [saved] = await db
    .insert(s.messages)
    .values({ conversationId: conv.id, sender: agent.id, content: reply.content, provider: reply.provider, toolsUsed: reply.toolsUsed })
    .returning();
  await db.update(s.conversations).set({ updatedAt: new Date() }).where(eq(s.conversations.id, conv.id));
  await logActivity(db, {
    agentId: agent.id,
    departmentId: agent.departmentId,
    type: "chat",
    message: `${agent.name} answered the CEO${reply.toolsUsed.length ? ` (used: ${reply.toolsUsed.join(", ")})` : ""}`,
    isSimulated: reply.provider === "simulation",
  });
  return { conversationId: conv.id, reply: saved };
}

/* ── Meetings ─────────────────────────────────────────────────────────── */

export async function startMeeting(db: DB, participantIds: string[], topic: string) {
  const ids = [...new Set(participantIds)];
  if (!ids.includes("coo")) ids.unshift("coo"); // COO chairs every meeting
  const [conv] = await db
    .insert(s.conversations)
    .values({ kind: "meeting", title: topic, participants: ids })
    .returning();
  await db.update(s.agents).set({ status: "in_meeting", currentActivity: `In meeting: ${topic}` }).where(inArrayIds(ids));
  await db.insert(s.messages).values({ conversationId: conv.id, sender: "system", content: `Meeting started: “${topic}”. Participants: ${ids.join(", ")}.` });
  await logActivity(db, { agentId: "coo", departmentId: "executive", type: "meeting", message: `CEO called a meeting: “${topic}” (${ids.length} participants)` });
  return conv;
}

function inArrayIds(ids: string[]) {
  return inArray(s.agents.id, ids);
}

export async function endMeeting(db: DB, conversationId: number) {
  const [conv] = await db.select().from(s.conversations).where(eq(s.conversations.id, conversationId));
  if (!conv || conv.kind !== "meeting") throw new Error("Meeting not found");
  await db.update(s.agents).set({ status: "working", currentActivity: "Back at desk after meeting" }).where(inArrayIds(conv.participants));
  await db.insert(s.messages).values({ conversationId, sender: "system", content: "Meeting ended. Participants returned to their desks." });
}

/** CEO speaks in a meeting: each participant answers, then the COO consolidates. */
export async function meetingTurn(db: DB, conversationId: number, text: string) {
  const [conv] = await db.select().from(s.conversations).where(eq(s.conversations.id, conversationId));
  if (!conv || conv.kind !== "meeting") throw new Error("Meeting not found");
  await db.insert(s.messages).values({ conversationId, sender: "ceo", content: text });

  const others = conv.participants.filter((p) => p !== "coo");
  const replies: Array<{ agent: AgentRow; content: string; provider: Provider }> = [];
  for (const id of others) {
    const agent = await getAgent(db, id);
    const transcript = replies.map((r) => `${r.agent.name} (${r.agent.title}): ${r.content}`).join("\n\n");
    const prompt = `[Meeting “${conv.title}” chaired by the COO. Give your department's input briefly.]${transcript ? `\n\nEarlier in this meeting:\n${transcript}` : ""}\n\nCEO: ${text}`;
    const r = await think(db, agent, text, [{ role: "user", content: prompt }]);
    replies.push({ agent, content: r.content, provider: r.provider });
    await db.insert(s.messages).values({ conversationId, sender: id, content: r.content, provider: r.provider, toolsUsed: r.toolsUsed });
  }

  const coo = await getAgent(db, "coo");
  const provider = (await resolveAiKey(db)) ? "anthropic" : "simulation";
  let summary: string;
  if (provider === "anthropic" && replies.length) {
    const transcript = replies.map((r) => `${r.agent.name} (${r.agent.title}): ${r.content}`).join("\n\n");
    const r = await think(db, coo, text, [
      { role: "user", content: `[You chair the meeting “${conv.title}”. Consolidate the department inputs below into a short summary for the CEO: key facts, decisions needed, and next actions with owners.]\n\nCEO asked: ${text}\n\n${transcript}` },
    ]);
    summary = r.content;
  } else if (replies.length) {
    summary = `**COO summary for the CEO:**\n${replies
      .map((r) => `- **${r.agent.title}:** ${firstLine(r.content)}`)
      .join("\n")}\n\nNext step: each manager will track their part as tasks; I'll report progress in the daily consolidated report.`;
  } else {
    const r = await think(db, coo, text, [{ role: "user", content: text }]);
    summary = r.content;
  }
  await db.insert(s.messages).values({ conversationId, sender: "coo", content: summary, provider });
  await db.update(s.conversations).set({ updatedAt: new Date() }).where(eq(s.conversations.id, conversationId));
  return conversationMessages(db, conversationId);
}

/** Key point of a reply: first meaningful line(s), skipping bare headings like "Summary:". */
function firstLine(t: string) {
  const lines = t.split("\n").map((l) => l.replace(/\*\*/g, "").replace(/^[-•]\s*/, "").trim()).filter(Boolean);
  let out = "";
  for (const l of lines) {
    out = out ? `${out} ${l}` : l;
    if (!out.endsWith(":") && out.length >= 40) break;
  }
  return out.length > 260 ? out.slice(0, 257) + "…" : out;
}

export async function listMeetings(db: DB) {
  return db.select().from(s.conversations).where(eq(s.conversations.kind, "meeting")).orderBy(desc(s.conversations.updatedAt)).limit(20);
}

