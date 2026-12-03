/**
 * REAL AI brain — Claude via the official Anthropic SDK (Messages API + tool use).
 * The API key is read on the server only (env var or encrypted DB credential).
 * Tools are filtered by the agent's permission scopes, and executeTool()
 * re-checks the scope before running anything.
 */
import Anthropic from "@anthropic-ai/sdk";
import { z } from "zod";
import { desc, eq } from "drizzle-orm";
import * as s from "../db/schema";
import { executeTool, toolsForAgent, ToolPermissionError, type ToolContext } from "./tools";
import type { BrainReply } from "./simulation-brain";
import { SCOPES } from "../company/permissions";

const MAX_TOOL_ROUNDS = 6;

export function anthropicModel() {
  return process.env.ANTHROPIC_MODEL?.trim() || "claude-opus-5-5";
}

function toolDefinitions(ctx: ToolContext): Anthropic.Beta.BetaTool[] {
  return toolsForAgent(ctx.agent).map((t) => {
    const schema = z.toJSONSchema(t.input, { io: "input" }) as Record<string, unknown>;
    delete schema.$schema;
    return {
      name: t.name,
      description: t.description,
      input_schema: { type: "object", ...schema } as Anthropic.Beta.BetaTool.InputSchema,
    };
  });
}

async function systemPrompt(ctx: ToolContext): Promise<string> {
  const { db, agent } = ctx;
  const memories = await db
    .select({ kind: s.agentMemories.kind, content: s.agentMemories.content })
    .from(s.agentMemories)
    .where(eq(s.agentMemories.agentId, agent.id))
    .orderBy(desc(s.agentMemories.createdAt))
    .limit(20);
  const colleagues = await db.select({ id: s.agents.id, name: s.agents.name, title: s.agents.title, dept: s.agents.departmentId }).from(s.agents);

  return [
    `You are ${agent.name}, the ${agent.title} of an AI-operated e-commerce company based in Egypt (currency: EGP). You are an AI employee; the human you talk to is the Founder & CEO.`,
    `Role: ${agent.roleSummary}`,
    `Responsibilities:\n${agent.responsibilities.map((r) => `- ${r}`).join("\n")}`,
    `Your data permissions:\n${agent.permissions.map((p) => `- ${p}: ${SCOPES[p as keyof typeof SCOPES] ?? p}`).join("\n")}`,
    `Colleagues (id — name — title):\n${colleagues.map((c) => `- ${c.id} — ${c.name} — ${c.title}`).join("\n")}`,
    memories.length ? `Your memory (most recent first):\n${memories.map((m) => `- [${m.kind}] ${m.content}`).join("\n")}` : "",
    `Rules:
- Use your tools to get facts. Never invent numbers, prices, orders, suppliers or results. If a tool cannot provide something, say so plainly.
- If asked about data outside your permissions, say you don't have access and name the colleague who owns it.
- When the CEO gives you an instruction, create a tracked task (create_task) and save the instruction with remember.
- You cannot publish posts, change prices, make payments, issue refunds, confirm unusual orders or change policies yourself. Use request_ceo_approval for those.
- Integrations with Meta, WhatsApp and Telegram are only usable once the IT page shows them as connected; do not claim otherwise.
- Data flagged isDemo / includesDemoData is demo data; mention it when you report figures.
- Be concise and professional. Reply in the language the CEO writes in.`,
  ]
    .filter(Boolean)
    .join("\n\n");
}

export async function anthropicReply(
  ctx: ToolContext,
  apiKey: string,
  history: Array<{ role: "user" | "assistant"; content: string }>,
): Promise<BrainReply> {
  const client = new Anthropic({ apiKey, maxRetries: 2, timeout: 120_000 });
  const tools = toolDefinitions(ctx);
  const system = await systemPrompt(ctx);
  const messages: Anthropic.Beta.BetaMessageParam[] = history.map((m) => ({ role: m.role, content: m.content }));
  const toolsUsed = new Set<string>();

  for (let round = 0; round <= MAX_TOOL_ROUNDS; round++) {
    const response = await client.beta.messages.create({
      // Server-side refusal fallback: if a safety classifier declines, the API
      // re-runs the request on a fallback model chosen by refusal category.
      betas: ["server-side-fallback-2026-07-01"],
      fallbacks: "default",
      model: anthropicModel(),
      max_tokens: 16000,
      system,
      tools,
      output_config: { effort: "low" },
      messages,
    });

    if (response.stop_reason === "refusal") {
      return { content: "I can't help with that request.", toolsUsed: [...toolsUsed] };
    }

    if (response.stop_reason === "pause_turn") {
      messages.push({ role: "assistant", content: response.content });
      continue;
    }

    const toolUses = response.content.filter((b): b is Anthropic.Beta.BetaToolUseBlock => b.type === "tool_use");
    if (response.stop_reason !== "tool_use" || toolUses.length === 0 || round === MAX_TOOL_ROUNDS) {
      const text = response.content
        .filter((b): b is Anthropic.Beta.BetaTextBlock => b.type === "text")
        .map((b) => b.text)
        .join("\n")
        .trim();
      return { content: text || "(no response)", toolsUsed: [...toolsUsed] };
    }

    messages.push({ role: "assistant", content: response.content });
    const results: Anthropic.Beta.BetaToolResultBlockParam[] = [];
    for (const tu of toolUses) {
      try {
        const out = await executeTool(ctx, tu.name, tu.input);
        toolsUsed.add(tu.name);
        results.push({ type: "tool_result", tool_use_id: tu.id, content: JSON.stringify(out) });
      } catch (e) {
        const msg = e instanceof ToolPermissionError ? `Permission denied: ${e.message}` : e instanceof z.ZodError ? `Invalid input: ${e.message}` : `Tool failed: ${(e as Error).message}`;
        results.push({ type: "tool_result", tool_use_id: tu.id, content: msg, is_error: true });
      }
    }
    messages.push({ role: "user", content: results });
  }
  return { content: "(stopped after too many tool rounds)", toolsUsed: [...toolsUsed] };
}

/** Lightweight connectivity check used by the Integrations page. */
export async function testAnthropicKey(apiKey: string) {
  const client = new Anthropic({ apiKey, maxRetries: 0, timeout: 20_000 });
  const m = await client.models.retrieve(anthropicModel());
  return m.id;
}
