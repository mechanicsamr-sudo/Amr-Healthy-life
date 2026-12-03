"use client";

import { useEffect, useRef, useState } from "react";
import { Send } from "lucide-react";
import { api } from "./client-api";
import { Markdown } from "./Markdown";
import { Avatar, Badge, cx } from "./ui";

export interface ChatMessage {
  id: number;
  sender: string;
  content: string;
  provider: string | null;
  toolsUsed: string[] | null;
  createdAt: string;
}

export interface AgentLite {
  id: string;
  name: string;
  title: string;
  avatarColor: string;
  status?: string;
}

export function MessageBubble({ m, agents }: { m: ChatMessage; agents: Record<string, AgentLite> }) {
  if (m.sender === "system") {
    return <div className="my-2 text-center text-[11px] text-slate-500">{m.content}</div>;
  }
  const mine = m.sender === "ceo";
  const a = agents[m.sender];
  return (
    <div className={cx("flex gap-2.5", mine && "flex-row-reverse")}>
      {mine ? (
        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-amber-500/20 text-[10px] font-bold text-amber-300">CEO</div>
      ) : (
        <Avatar name={a?.name ?? m.sender} color={a?.avatarColor ?? "#64748b"} size={32} />
      )}
      <div className={cx("max-w-[85%] min-w-0", mine && "text-right")}>
        <div className={cx("mb-0.5 flex items-center gap-2 text-[11px] text-slate-500", mine && "justify-end")}>
          <span className="font-medium text-slate-400">{mine ? "You (CEO)" : `${a?.name ?? m.sender} · ${a?.title ?? ""}`}</span>
          {m.provider === "simulation" && <Badge color="amber">simulation</Badge>}
          {m.provider === "anthropic" && <Badge color="green">Claude</Badge>}
        </div>
        <div className={cx("inline-block rounded-2xl px-3.5 py-2.5 text-left text-sm leading-relaxed", mine ? "rounded-tr-sm bg-brand-600 text-white" : "rounded-tl-sm bg-white/[0.05] text-slate-200 ring-1 ring-white/5")}>
          {mine ? <p className="whitespace-pre-wrap">{m.content}</p> : <div className="space-y-1"><Markdown text={m.content} /></div>}
        </div>
        {!mine && m.toolsUsed && m.toolsUsed.length > 0 && (
          <div className="mt-1 flex flex-wrap gap-1">
            {m.toolsUsed.map((t) => <span key={t} className="rounded bg-white/[0.04] px-1.5 py-0.5 font-mono text-[10px] text-slate-500">⚙ {t}</span>)}
          </div>
        )}
      </div>
    </div>
  );
}

export function ChatPanel({ agent, agents, suggestions, className }: { agent: AgentLite; agents: Record<string, AgentLite>; suggestions?: string[]; className?: string }) {
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [text, setText] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const bottom = useRef<HTMLDivElement>(null);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setMessages([]);
    api<{ messages: ChatMessage[] }>(`/api/chat?agent=${agent.id}`)
      .then((r) => alive && setMessages(r.messages))
      .catch((e) => alive && setError(e.message))
      .finally(() => alive && setLoading(false));
    return () => {
      alive = false;
    };
  }, [agent.id]);

  useEffect(() => {
    bottom.current?.scrollIntoView({ behavior: "smooth", block: "end" });
  }, [messages, busy]);

  const send = async (msg: string) => {
    const t = msg.trim();
    if (!t || busy) return;
    setBusy(true);
    setError(null);
    setText("");
    const optimistic: ChatMessage = { id: -Date.now(), sender: "ceo", content: t, provider: null, toolsUsed: null, createdAt: new Date().toISOString() };
    setMessages((m) => [...m, optimistic]);
    try {
      const r = await api<{ reply: ChatMessage }>("/api/chat", { method: "POST", body: { agentId: agent.id, message: t } });
      setMessages((m) => [...m, r.reply]);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className={cx("flex min-h-0 flex-col", className)}>
      <div className="flex-1 space-y-4 overflow-y-auto p-4">
        {loading && <p className="text-center text-sm text-slate-500">Loading conversation…</p>}
        {!loading && messages.length === 0 && (
          <div className="py-6 text-center text-sm text-slate-500">
            Start a conversation with {agent.name}. Ask about tasks and progress, or give an instruction — it becomes a tracked task.
          </div>
        )}
        {messages.map((m) => <MessageBubble key={m.id} m={m} agents={agents} />)}
        {busy && (
          <div className="flex items-center gap-2 text-xs text-slate-500">
            <Avatar name={agent.name} color={agent.avatarColor} size={24} />
            <span className="animate-pulseDot">{agent.name} is working on it…</span>
          </div>
        )}
        <div ref={bottom} />
      </div>
      {error && <p className="mx-4 mb-2 rounded-md bg-rose-500/10 px-3 py-1.5 text-xs text-rose-300">{error}</p>}
      {suggestions && suggestions.length > 0 && (
        <div className="flex gap-1.5 overflow-x-auto px-4 pb-2">
          {suggestions.map((s) => (
            <button key={s} onClick={() => send(s)} disabled={busy} className="shrink-0 rounded-full border border-white/10 bg-white/[0.03] px-3 py-1 text-xs text-slate-300 hover:bg-white/[0.08]">
              {s}
            </button>
          ))}
        </div>
      )}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          send(text);
        }}
        className="flex gap-2 border-t border-white/5 p-3"
      >
        <textarea
          value={text}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && !e.shiftKey) {
              e.preventDefault();
              send(text);
            }
          }}
          rows={1}
          placeholder={`Message ${agent.name}…`}
          className="input max-h-32 min-h-[40px] resize-none"
          aria-label="Message"
        />
        <button className="btn-primary px-3" disabled={busy || !text.trim()} aria-label="Send">
          <Send className="h-4 w-4" />
        </button>
      </form>
    </div>
  );
}

export const SUGGESTIONS: Record<string, string[]> = {
  coo: ["Give me a consolidated company report", "What are you working on?", "Prepare an Instagram campaign for our best seller"],
  product_mgr: ["Show product margins", "What's our inventory status?", "Source 5 new kitchen products from approved suppliers"],
  product_analyst: ["What are you working on?", "Show the product catalog"],
  marketing_mgr: ["Prepare a campaign for the best-selling product", "How is marketing performing?", "What are you working on?"],
  content_creator: ["Write captions for the top 3 products", "What are you working on?"],
  sales_mgr: ["How many orders did we receive today?", "Show the latest pending orders", "What are our best sellers?"],
  sales_rep: ["Show the latest orders", "What are you working on?"],
  cs_mgr: ["What are you working on?", "Draft FAQ answers for delivery and returns"],
  cs_agent: ["What are you working on?", "Show product prices"],
  finance_mgr: ["Calculate our net profit this month", "What were our expenses this week?", "Today's revenue?"],
  accountant: ["Net profit this month?", "What are you working on?"],
  hr_mgr: ["Report employee performance", "Who has overdue tasks?"],
  it_mgr: ["Check system and integration health", "Any recent errors?"],
};
