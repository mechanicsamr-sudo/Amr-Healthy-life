"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Plus, X } from "lucide-react";
import { api } from "@/components/client-api";
import { Avatar, Badge, Progress, SimBadge, StatusBadge, cx, timeAgo } from "@/components/ui";

interface Task {
  id: number;
  title: string;
  description: string;
  departmentId: string;
  assigneeId: string | null;
  createdBy: string;
  status: string;
  priority: string;
  progress: number;
  dueDate: string | null;
  isSimulated: boolean;
  updatedAt: string;
}
interface Update { id: number; author: string; note: string; progress: number | null; createdAt: string; isSimulated: boolean }
type Agent = { id: string; name: string; title: string; avatarColor: string; departmentId: string };
type Dept = { id: string; name: string; color: string };

const COLUMNS = [
  { id: "todo", label: "To do" },
  { id: "in_progress", label: "In progress" },
  { id: "review", label: "Review" },
  { id: "blocked", label: "Blocked" },
  { id: "done", label: "Done" },
];

export function TaskBoard({ agents, departments, assignTo }: { agents: Agent[]; departments: Dept[]; assignTo?: string }) {
  const [tasks, setTasks] = useState<Task[]>([]);
  const [dept, setDept] = useState("all");
  const [showNew, setShowNew] = useState(Boolean(assignTo));
  const [openId, setOpenId] = useState<number | null>(null);
  const byId = useMemo(() => Object.fromEntries(agents.map((a) => [a.id, a])), [agents]);

  const load = useCallback(async () => {
    const r = await api<{ tasks: Task[] }>("/api/tasks");
    setTasks(r.tasks);
  }, []);
  useEffect(() => {
    load();
    const id = setInterval(load, 8000);
    return () => clearInterval(id);
  }, [load]);

  const filtered = tasks.filter((t) => dept === "all" || t.departmentId === dept);
  const deptColor = (id: string) => departments.find((d) => d.id === id)?.color ?? "#64748b";

  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center gap-2">
        <button onClick={() => setDept("all")} className={cx("rounded-full px-3 py-1 text-xs", dept === "all" ? "bg-white/15 text-white" : "bg-white/[0.04] text-slate-400 hover:text-slate-200")}>All ({tasks.length})</button>
        {departments.map((d) => (
          <button key={d.id} onClick={() => setDept(d.id)} className={cx("rounded-full px-3 py-1 text-xs", dept === d.id ? "bg-white/15 text-white" : "bg-white/[0.04] text-slate-400 hover:text-slate-200")}>
            <span className="mr-1 inline-block h-1.5 w-1.5 rounded-full align-middle" style={{ background: d.color }} />
            {d.name}
          </button>
        ))}
        <button className="btn-primary ml-auto" onClick={() => setShowNew(true)}><Plus className="h-4 w-4" /> New task</button>
      </div>

      <div className="grid gap-3 overflow-x-auto md:grid-cols-5">
        {COLUMNS.map((c) => {
          const items = filtered.filter((t) => t.status === c.id);
          return (
            <div key={c.id} className="min-w-[220px] rounded-xl bg-white/[0.02] p-2 ring-1 ring-white/5">
              <div className="mb-2 flex items-center justify-between px-1 text-xs font-semibold uppercase tracking-wide text-slate-400">
                {c.label}<span className="rounded bg-white/5 px-1.5 text-slate-500">{items.length}</span>
              </div>
              <div className="max-h-[calc(100vh-300px)] space-y-2 overflow-y-auto pr-0.5">
                {items.map((t) => {
                  const a = t.assigneeId ? byId[t.assigneeId] : null;
                  return (
                    <button key={t.id} onClick={() => setOpenId(t.id)} className="card w-full p-3 text-left transition hover:border-white/20">
                      <div className="mb-1.5 flex items-center gap-1.5">
                        <span className="h-1.5 w-1.5 rounded-full" style={{ background: deptColor(t.departmentId) }} />
                        <span className="text-[10px] text-slate-500">#{t.id}</span>
                        <StatusBadge status={t.priority} />
                        {t.isSimulated && <SimBadge label="SIM" />}
                      </div>
                      <div className="text-sm leading-snug text-slate-100">{t.title}</div>
                      <div className="mt-2 flex items-center gap-2">
                        {a && <Avatar name={a.name} color={a.avatarColor} size={20} />}
                        <span className="truncate text-[11px] text-slate-500">{a?.name ?? "Unassigned"}</span>
                        <span className="ml-auto text-[11px] text-slate-500">{t.progress}%</span>
                      </div>
                      <div className="mt-1.5"><Progress value={t.progress} color={deptColor(t.departmentId)} /></div>
                    </button>
                  );
                })}
              </div>
            </div>
          );
        })}
      </div>

      {showNew && <NewTask agents={agents} initialAssignee={assignTo} onClose={() => setShowNew(false)} onCreated={load} />}
      {openId !== null && <TaskDetail id={openId} agents={byId} onClose={() => setOpenId(null)} onChanged={load} allAgents={agents} />}
    </div>
  );
}

function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: React.ReactNode }) {
  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center overflow-y-auto bg-black/60 p-4 pt-[8vh]" onClick={onClose}>
      <div className="card w-full max-w-lg p-5" onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label={title}>
        <div className="mb-4 flex items-center justify-between">
          <h2 className="text-lg font-semibold text-white">{title}</h2>
          <button onClick={onClose} className="rounded p-1 text-slate-500 hover:bg-white/5" aria-label="Close"><X className="h-4 w-4" /></button>
        </div>
        {children}
      </div>
    </div>
  );
}

function NewTask({ agents, initialAssignee, onClose, onCreated }: { agents: Agent[]; initialAssignee?: string; onClose: () => void; onCreated: () => void }) {
  const [form, setForm] = useState({ title: "", description: "", assigneeId: initialAssignee && agents.some((a) => a.id === initialAssignee) ? initialAssignee : "coo", priority: "medium", dueDate: "" });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api("/api/tasks", { method: "POST", body: form });
      onCreated();
      onClose();
    } catch (err) {
      setError((err as Error).message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal title="Assign a new task" onClose={onClose}>
      <form onSubmit={submit} className="space-y-3">
        <div><label className="label">Title</label><input className="input" required minLength={3} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} placeholder="e.g. Prepare Black Friday campaign" /></div>
        <div><label className="label">Description / instructions</label><textarea className="input min-h-[90px]" value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></div>
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="label">Assign to</label>
            <select className="input" value={form.assigneeId} onChange={(e) => setForm({ ...form, assigneeId: e.target.value })}>
              {agents.map((a) => <option key={a.id} value={a.id}>{a.name} — {a.title}</option>)}
            </select>
          </div>
          <div>
            <label className="label">Priority</label>
            <select className="input" value={form.priority} onChange={(e) => setForm({ ...form, priority: e.target.value })}>
              {["low", "medium", "high", "urgent"].map((p) => <option key={p}>{p}</option>)}
            </select>
          </div>
        </div>
        <div><label className="label">Due date</label><input type="date" className="input" value={form.dueDate} onChange={(e) => setForm({ ...form, dueDate: e.target.value })} /></div>
        {error && <p className="rounded-md bg-rose-500/10 px-3 py-2 text-sm text-rose-300">{error}</p>}
        <div className="flex justify-end gap-2"><button type="button" className="btn-ghost" onClick={onClose}>Cancel</button><button className="btn-primary" disabled={busy}>Assign task</button></div>
      </form>
    </Modal>
  );
}

function TaskDetail({ id, agents, allAgents, onClose, onChanged }: { id: number; agents: Record<string, Agent>; allAgents: Agent[]; onClose: () => void; onChanged: () => void }) {
  const [data, setData] = useState<{ task: Task; updates: Update[] } | null>(null);
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const load = useCallback(() => api<{ task: Task; updates: Update[] }>(`/api/tasks/${id}`).then(setData).catch((e) => setError(e.message)), [id]);
  useEffect(() => { load(); }, [load]);

  const patch = async (body: Record<string, unknown>) => {
    setError(null);
    try {
      await api(`/api/tasks/${id}`, { method: "PATCH", body });
      await load();
      onChanged();
    } catch (e) {
      setError((e as Error).message);
    }
  };

  if (!data) return <Modal title={`Task #${id}`} onClose={onClose}><p className="text-sm text-slate-500">Loading…</p></Modal>;
  const { task, updates } = data;
  const a = task.assigneeId ? agents[task.assigneeId] : null;
  return (
    <Modal title={`Task #${task.id}`} onClose={onClose}>
      <h3 className="text-base font-medium text-white">{task.title}</h3>
      <div className="mt-2 flex flex-wrap gap-1.5"><StatusBadge status={task.status} /><StatusBadge status={task.priority} />{task.isSimulated && <SimBadge />}<Badge>created by {task.createdBy === "ceo" ? "CEO" : agents[task.createdBy]?.name ?? task.createdBy}</Badge></div>
      {task.description && <p className="mt-3 whitespace-pre-wrap text-sm text-slate-400">{task.description}</p>}
      <div className="mt-3 flex items-center gap-2"><Progress value={task.progress} /><span className="text-xs text-slate-400">{task.progress}%</span></div>
      <div className="mt-4 grid grid-cols-3 gap-2">
        <div>
          <label className="label">Status</label>
          <select className="input" value={task.status} onChange={(e) => patch({ status: e.target.value })}>
            {COLUMNS.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
          </select>
        </div>
        <div>
          <label className="label">Priority</label>
          <select className="input" value={task.priority} onChange={(e) => patch({ priority: e.target.value })}>
            {["low", "medium", "high", "urgent"].map((p) => <option key={p}>{p}</option>)}
          </select>
        </div>
        <div>
          <label className="label">Assignee</label>
          <select className="input" value={task.assigneeId ?? ""} onChange={(e) => patch({ assigneeId: e.target.value })}>
            {allAgents.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
          </select>
        </div>
      </div>
      <h4 className="h-section mb-2 mt-5">Progress updates</h4>
      <ul className="max-h-48 space-y-2 overflow-y-auto pr-1">
        {updates.length === 0 && <li className="text-sm text-slate-500">No updates yet.</li>}
        {updates.map((u) => (
          <li key={u.id} className="flex gap-2 text-sm">
            {u.author === "ceo" ? <span className="flex h-6 w-6 items-center justify-center rounded-full bg-amber-500/20 text-[9px] font-bold text-amber-300">CEO</span> : <Avatar name={agents[u.author]?.name ?? u.author} color={agents[u.author]?.avatarColor ?? "#64748b"} size={24} />}
            <div><p className="text-slate-300">{u.note}</p><p className="text-[11px] text-slate-500">{timeAgo(u.createdAt)} {u.isSimulated && "· simulated"}</p></div>
          </li>
        ))}
      </ul>
      <form className="mt-3 flex gap-2" onSubmit={(e) => { e.preventDefault(); if (note.trim()) { patch({ note: note.trim() }); setNote(""); } }}>
        <input className="input" placeholder={`Add a note for ${a?.name ?? "the assignee"}…`} value={note} onChange={(e) => setNote(e.target.value)} />
        <button className="btn-primary shrink-0">Add</button>
      </form>
      {error && <p className="mt-2 rounded-md bg-rose-500/10 px-3 py-2 text-sm text-rose-300">{error}</p>}
    </Modal>
  );
}
