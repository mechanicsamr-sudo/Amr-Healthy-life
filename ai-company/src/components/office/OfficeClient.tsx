"use client";

import dynamic from "next/dynamic";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useCallback, useEffect, useMemo, useState } from "react";
import { MessageSquare, Video, X, UserRound, Plus } from "lucide-react";
import { api } from "../client-api";
import { Avatar, Badge, Progress, SimBadge, StatusBadge, cx } from "../ui";
import { ChatPanel, SUGGESTIONS, type AgentLite } from "../ChatPanel";
import type { Focus, OfficeAgent } from "./OfficeScene";
import { DEPARTMENTS, MEETING_ROOM, CEO_DESK } from "@/lib/company/org";

const OfficeScene = dynamic(() => import("./OfficeScene"), {
  ssr: false,
  loading: () => <div className="flex h-full items-center justify-center text-sm text-slate-500">Loading 3D headquarters…</div>,
});

const OVERVIEW = { x: 2, z: -1, dist: 24 };
/** Portrait phone screens need the camera further back to fit the whole floor. */
const OVERVIEW_COMPACT = { x: 2, z: -1, dist: 40 };

export function OfficeClient() {
  const router = useRouter();
  const [agents, setAgents] = useState<OfficeAgent[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [focus, setFocusState] = useState<Focus>({ ...OVERVIEW, key: 0 });
  const [mode, setMode] = useState<"info" | "chat">("info");
  const [meetingCall, setMeetingCall] = useState<string[]>([]);
  const [topic, setTopic] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [webgl, setWebgl] = useState(true);
  const [compact, setCompact] = useState(false);
  const overview = compact ? OVERVIEW_COMPACT : OVERVIEW;

  const setFocus = useCallback((f: Omit<Focus, "key">) => setFocusState({ ...f, key: Date.now() }), []);

  const load = useCallback(async () => {
    try {
      const r = await api<{ agents: OfficeAgent[] }>("/api/office");
      setAgents(r.agents);
    } catch (e) {
      setError((e as Error).message);
    }
  }, []);

  useEffect(() => {
    const mq = window.matchMedia("(max-width: 767px)");
    const apply = () => {
      setCompact(mq.matches);
      if (mq.matches) setFocusState({ ...OVERVIEW_COMPACT, key: Date.now() });
    };
    apply();
    mq.addEventListener("change", apply);
    return () => mq.removeEventListener("change", apply);
  }, []);

  useEffect(() => {
    try {
      const c = document.createElement("canvas");
      setWebgl(Boolean(c.getContext("webgl2") || c.getContext("webgl")));
    } catch {
      setWebgl(false);
    }
    load();
    const id = setInterval(load, 5000);
    return () => clearInterval(id);
  }, [load]);

  const selected = agents.find((a) => a.id === selectedId) ?? null;
  const lite = useMemo(() => Object.fromEntries(agents.map((a) => [a.id, { id: a.id, name: a.name, title: a.title, avatarColor: a.avatarColor } satisfies AgentLite])), [agents]);

  const select = (id: string | null) => {
    setSelectedId(id);
    setMode("info");
    // On phones the details panel sits below the 3D view: bring it into view.
    if (id && compact) setTimeout(() => document.getElementById("office-panel")?.scrollIntoView({ behavior: "smooth", block: "start" }), 150);
  };

  const toggleCall = (id: string) => setMeetingCall((m) => (m.includes(id) ? m.filter((x) => x !== id) : [...m, id]));

  const startMeeting = async () => {
    if (!meetingCall.length || topic.trim().length < 3) return;
    setBusy(true);
    setError(null);
    try {
      const r = await api<{ meeting: { id: number } }>("/api/meetings", { method: "POST", body: { topic: topic.trim(), participants: meetingCall } });
      await load();
      setFocus({ x: MEETING_ROOM.x, z: MEETING_ROOM.z, dist: 10 });
      setTimeout(() => router.push(`/meetings?id=${r.meeting.id}`), 2500);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  };

  const working = agents.filter((a) => a.status === "working").length;

  return (
    <div className="flex flex-col gap-3 xl:flex-row">
      <div className="relative h-[62vh] min-h-[360px] overflow-hidden rounded-xl border border-white/[0.07] bg-ink-950 xl:h-[calc(100vh-170px)] xl:min-h-[420px] xl:flex-1">
        {webgl ? (
          <OfficeScene agents={agents} selectedId={selectedId} onSelect={select} focus={focus} setFocus={setFocus} meetingCall={meetingCall} compact={compact} />
        ) : (
          <div className="flex h-full items-center justify-center p-6 text-center text-sm text-slate-400">WebGL is not available in this browser, so the 3D office cannot render. All other features work normally.</div>
        )}

        {/* camera shortcuts */}
        <div className="absolute left-3 right-3 top-3 flex gap-1.5 overflow-x-auto pb-1 [scrollbar-width:none] md:flex-wrap md:overflow-visible">
          <button className="shrink-0 whitespace-nowrap rounded-md bg-ink-950/80 px-2.5 py-1 text-xs text-slate-200 ring-1 ring-white/10 hover:bg-ink-800" onClick={() => setFocus(overview)}>Overview</button>
          <button className="shrink-0 whitespace-nowrap rounded-md bg-amber-500/20 px-2.5 py-1 text-xs text-amber-200 ring-1 ring-amber-500/30 hover:bg-amber-500/30" onClick={() => setFocus({ x: CEO_DESK.x, z: CEO_DESK.z + 1, dist: 8 })}>CEO Office</button>
          <button className="shrink-0 whitespace-nowrap rounded-md bg-violet-500/20 px-2.5 py-1 text-xs text-violet-200 ring-1 ring-violet-500/30 hover:bg-violet-500/30" onClick={() => setFocus({ x: MEETING_ROOM.x, z: MEETING_ROOM.z, dist: 10 })}>Meeting Room</button>
          {DEPARTMENTS.filter((d) => d.id !== "executive").map((d) => (
            <button key={d.id} className="shrink-0 whitespace-nowrap rounded-md bg-ink-950/80 px-2.5 py-1 text-xs text-slate-300 ring-1 ring-white/10 hover:bg-ink-800" onClick={() => setFocus({ x: d.zone.x, z: d.zone.z, dist: 11 })}>
              <span className="mr-1 inline-block h-1.5 w-1.5 rounded-full align-middle" style={{ background: d.color }} />
              {d.name}
            </button>
          ))}
        </div>
        <div className="pointer-events-none absolute bottom-3 left-3 flex flex-wrap items-center gap-2 text-[11px] text-slate-400">
          <SimBadge label="SIMULATED ACTIVITY" />
          <span className="rounded bg-ink-950/70 px-2 py-0.5">{working}/{agents.length} working · {compact ? "drag to rotate · pinch to zoom · tap an employee" : "drag to rotate · scroll to zoom · right-drag to pan · click an employee"}</span>
        </div>
      </div>

      <aside id="office-panel" className="card flex w-full shrink-0 scroll-mt-16 flex-col overflow-hidden xl:max-h-[calc(100vh-170px)] xl:w-[380px]">
        {selected ? (
          <>
            <div className="flex items-start gap-3 border-b border-white/5 p-4">
              <Avatar name={selected.name} color={selected.avatarColor} size={44} status={selected.status} />
              <div className="min-w-0 flex-1">
                <div className="font-semibold text-white">{selected.name}</div>
                <div className="text-xs text-slate-400">{selected.title}</div>
                <div className="mt-1.5 flex flex-wrap gap-1.5"><StatusBadge status={selected.status} />{selected.isManager && <Badge color="blue">Manager</Badge>}</div>
              </div>
              <button onClick={() => select(null)} className="rounded p-1 text-slate-500 hover:bg-white/5" aria-label="Close"><X className="h-4 w-4" /></button>
            </div>
            <div className="flex border-b border-white/5 text-sm">
              {(["info", "chat"] as const).map((m) => (
                <button key={m} onClick={() => setMode(m)} className={cx("flex-1 py-2 capitalize", mode === m ? "border-b-2 border-brand-500 text-white" : "text-slate-500 hover:text-slate-300")}>
                  {m === "info" ? "Status & tasks" : "Conversation"}
                </button>
              ))}
            </div>
            {mode === "info" ? (
              <div className="space-y-4 overflow-y-auto p-4 text-sm">
                <div>
                  <div className="h-section mb-1">Current activity</div>
                  <p className="text-slate-200">{selected.currentActivity ?? "—"}</p>
                </div>
                <div>
                  <div className="h-section mb-1.5">Current task</div>
                  {selected.currentTask ? (
                    <div className="rounded-lg bg-white/[0.03] p-3">
                      <div className="flex items-center justify-between gap-2"><span className="text-slate-200">#{selected.currentTask.id} {selected.currentTask.title}</span><StatusBadge status={selected.currentTask.status} /></div>
                      <div className="mt-2 flex items-center gap-2"><Progress value={selected.currentTask.progress} /><span className="text-xs text-slate-400">{selected.currentTask.progress}%</span></div>
                    </div>
                  ) : (
                    <p className="text-slate-500">No open task.</p>
                  )}
                </div>
                <div className="flex items-center justify-between"><span className="text-slate-400">Performance score</span><span className="font-semibold text-white">{selected.performanceScore}/100</span></div>
                <div className="grid grid-cols-2 gap-2">
                  <button className="btn-primary" onClick={() => setMode("chat")}><MessageSquare className="h-4 w-4" /> Talk</button>
                  <button className={meetingCall.includes(selected.id) ? "btn-success" : "btn-ghost"} onClick={() => toggleCall(selected.id)}>
                    <Video className="h-4 w-4" /> {meetingCall.includes(selected.id) ? "Invited" : "Call to meeting"}
                  </button>
                  <Link href={`/employees/${selected.id}`} className="btn-ghost"><UserRound className="h-4 w-4" /> Profile</Link>
                  <Link href={`/tasks?assign=${selected.id}`} className="btn-ghost"><Plus className="h-4 w-4" /> Assign task</Link>
                </div>
              </div>
            ) : (
              <ChatPanel agent={lite[selected.id]} agents={lite} suggestions={SUGGESTIONS[selected.id]} className="min-h-[320px] flex-1" />
            )}
          </>
        ) : (
          <div className="overflow-y-auto p-4">
            <div className="h-section mb-2">Headquarters</div>
            <p className="mb-3 text-sm text-slate-400">Select an employee in the 3D office or from the list to see what they are doing, talk to them, or call them into a meeting.</p>
            <ul className="space-y-1">
              {agents.map((a) => (
                <li key={a.id}>
                  <button onClick={() => { select(a.id); }} className="flex w-full items-center gap-2.5 rounded-lg px-2 py-1.5 text-left hover:bg-white/[0.04]">
                    <Avatar name={a.name} color={a.avatarColor} size={28} status={a.status} />
                    <div className="min-w-0 flex-1">
                      <div className="truncate text-sm text-slate-200">{a.name}</div>
                      <div className="truncate text-[11px] text-slate-500">{a.currentActivity}</div>
                    </div>
                    {meetingCall.includes(a.id) && <Badge color="purple">invited</Badge>}
                  </button>
                </li>
              ))}
            </ul>
          </div>
        )}

        {meetingCall.length > 0 && (
          <div className="border-t border-white/5 bg-violet-500/[0.06] p-3">
            <div className="mb-2 flex items-center justify-between text-xs">
              <span className="font-semibold text-violet-200">Virtual meeting ({meetingCall.length} + COO chair)</span>
              <button onClick={() => setMeetingCall([])} className="text-slate-500 hover:text-slate-300">clear</button>
            </div>
            <div className="mb-2 flex flex-wrap gap-1">
              {meetingCall.map((id) => (
                <button key={id} onClick={() => toggleCall(id)} className="rounded-full bg-violet-500/20 px-2 py-0.5 text-[11px] text-violet-100 hover:bg-violet-500/30">{lite[id]?.name ?? id} ✕</button>
              ))}
            </div>
            <div className="flex gap-2">
              <input className="input" placeholder="Meeting topic…" value={topic} onChange={(e) => setTopic(e.target.value)} />
              <button className="btn-primary shrink-0" disabled={busy || topic.trim().length < 3} onClick={startMeeting}>Start</button>
            </div>
          </div>
        )}
        {error && <p className="m-3 rounded-md bg-rose-500/10 px-3 py-1.5 text-xs text-rose-300">{error}</p>}
      </aside>
    </div>
  );
}
