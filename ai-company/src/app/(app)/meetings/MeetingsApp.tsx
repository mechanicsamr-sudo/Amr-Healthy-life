"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Send } from "lucide-react";
import { api } from "@/components/client-api";
import { MessageBubble, type ChatMessage } from "@/components/ChatPanel";
import { Avatar, Empty, cx, timeAgo } from "@/components/ui";

type Agent = { id: string; name: string; title: string; avatarColor: string; isManager: boolean };
interface Meeting { id: number; title: string; participants: string[]; updatedAt: string }

export function MeetingsApp({ agents, initialId }: { agents: Agent[]; initialId: number | null }) {
  const byId = useMemo(() => Object.fromEntries(agents.map((a) => [a.id, a])), [agents]);
  const [meetings, setMeetings] = useState<Meeting[]>([]);
  const [activeId, setActiveId] = useState<number | null>(initialId);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [picked, setPicked] = useState<string[]>(["sales_mgr", "marketing_mgr", "finance_mgr"]);
  const [topic, setTopic] = useState("Weekly performance review");
  const [text, setText] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const bottom = useRef<HTMLDivElement>(null);

  const loadList = useCallback(async () => {
    const r = await api<{ meetings: Meeting[] }>("/api/meetings");
    setMeetings(r.meetings);
  }, []);
  const loadMeeting = useCallback(async (id: number) => {
    const r = await api<{ messages: ChatMessage[] }>(`/api/meetings/${id}`);
    setMessages(r.messages);
  }, []);

  useEffect(() => { loadList(); }, [loadList]);
  useEffect(() => { if (activeId) loadMeeting(activeId).catch((e) => setError(e.message)); }, [activeId, loadMeeting]);
  useEffect(() => { bottom.current?.scrollIntoView({ behavior: "smooth", block: "end" }); }, [messages, busy]);

  const active = meetings.find((m) => m.id === activeId);
  const ended = messages.some((m) => m.sender === "system" && m.content.startsWith("Meeting ended"));

  const start = async () => {
    setBusy(true);
    setError(null);
    try {
      const r = await api<{ meeting: Meeting }>("/api/meetings", { method: "POST", body: { topic, participants: picked } });
      await loadList();
      setActiveId(r.meeting.id);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  };

  const say = async () => {
    if (!activeId || !text.trim()) return;
    const t = text.trim();
    setText("");
    setBusy(true);
    setError(null);
    setMessages((m) => [...m, { id: -Date.now(), sender: "ceo", content: t, provider: null, toolsUsed: null, createdAt: new Date().toISOString() }]);
    try {
      const r = await api<{ messages: ChatMessage[] }>(`/api/meetings/${activeId}`, { method: "POST", body: { message: t } });
      setMessages(r.messages);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  };

  const end = async () => {
    if (!activeId) return;
    await api(`/api/meetings/${activeId}`, { method: "DELETE" });
    await loadMeeting(activeId);
  };

  return (
    <div className="grid gap-4 xl:grid-cols-[340px_1fr]">
      <div className="space-y-4">
        <div className="card p-4">
          <h2 className="h-section mb-3">Call a new meeting</h2>
          <label className="label">Topic</label>
          <input className="input mb-3" value={topic} onChange={(e) => setTopic(e.target.value)} />
          <label className="label">Participants (COO always chairs)</label>
          <div className="mb-3 flex flex-wrap gap-1.5">
            {agents.filter((a) => a.id !== "coo").map((a) => (
              <button key={a.id} onClick={() => setPicked((p) => (p.includes(a.id) ? p.filter((x) => x !== a.id) : [...p, a.id]))} className={cx("rounded-full px-2.5 py-1 text-xs ring-1", picked.includes(a.id) ? "bg-violet-500/25 text-violet-100 ring-violet-500/50" : "bg-white/[0.03] text-slate-400 ring-white/10 hover:text-slate-200")}>
                {a.name.split(" ")[0]} · {a.title.replace(" Manager", " Mgr").split(" /")[0]}
              </button>
            ))}
          </div>
          <button className="btn-primary w-full" disabled={busy || picked.length === 0 || topic.trim().length < 3} onClick={start}>Start meeting</button>
        </div>
        <div className="card p-4">
          <h2 className="h-section mb-2">Recent meetings</h2>
          {meetings.length === 0 ? <Empty>No meetings yet.</Empty> : (
            <ul className="space-y-1">
              {meetings.map((m) => (
                <li key={m.id}>
                  <button onClick={() => setActiveId(m.id)} className={cx("w-full rounded-lg px-2.5 py-2 text-left", activeId === m.id ? "bg-brand-600/15" : "hover:bg-white/[0.03]")}>
                    <div className="truncate text-sm text-slate-200">{m.title}</div>
                    <div className="text-[11px] text-slate-500">{m.participants.length} participants · {timeAgo(m.updatedAt)}</div>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>

      <div className="card flex flex-col overflow-hidden" style={{ height: "calc(100vh - 190px)", minHeight: 480 }}>
        {active ? (
          <>
            <div className="flex flex-wrap items-center gap-3 border-b border-white/5 px-4 py-3">
              <div>
                <div className="font-semibold text-white">{active.title}</div>
                <div className="mt-1 flex -space-x-1.5">{active.participants.map((p) => byId[p] && <Avatar key={p} name={byId[p].name} color={byId[p].avatarColor} size={24} />)}</div>
              </div>
              {!ended && <button className="btn-ghost ml-auto" onClick={end}>End meeting</button>}
            </div>
            <div className="flex-1 space-y-4 overflow-y-auto p-4">
              {messages.map((m) => <MessageBubble key={m.id} m={m} agents={byId} />)}
              {busy && <p className="animate-pulseDot text-xs text-slate-500">Participants are preparing their input…</p>}
              <div ref={bottom} />
            </div>
            {error && <p className="mx-4 mb-2 rounded-md bg-rose-500/10 px-3 py-1.5 text-xs text-rose-300">{error}</p>}
            {!ended && (
              <form className="flex gap-2 border-t border-white/5 p-3" onSubmit={(e) => { e.preventDefault(); say(); }}>
                <input className="input" value={text} onChange={(e) => setText(e.target.value)} placeholder="Ask the meeting… e.g. How did we do this week and what should we focus on?" />
                <button className="btn-primary px-3" disabled={busy || !text.trim()} aria-label="Send"><Send className="h-4 w-4" /></button>
              </form>
            )}
          </>
        ) : (
          <div className="flex flex-1 items-center justify-center p-6 text-center text-sm text-slate-500">Start a meeting or open a recent one. In the 3D office, participants walk to the meeting room while the meeting is in session.</div>
        )}
      </div>
    </div>
  );
}
