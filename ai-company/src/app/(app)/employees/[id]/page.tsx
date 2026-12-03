import Link from "next/link";
import { notFound } from "next/navigation";
import { desc, eq } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { SCOPES } from "@/lib/company/permissions";
import { toolsForAgent } from "@/lib/agents/tools";
import { Avatar, Badge, Card, Empty, PageHeader, Progress, SimBadge, StatusBadge, timeAgo } from "@/components/ui";

export default async function EmployeePage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const db = await getDb();
  const [a] = await db.select().from(s.agents).where(eq(s.agents.id, id));
  if (!a) notFound();
  const [dept] = await db.select().from(s.departments).where(eq(s.departments.id, a.departmentId));
  const [tasks, memories, events, manager, reports] = await Promise.all([
    db.select().from(s.tasks).where(eq(s.tasks.assigneeId, id)).orderBy(desc(s.tasks.updatedAt)).limit(30),
    db.select().from(s.agentMemories).where(eq(s.agentMemories.agentId, id)).orderBy(desc(s.agentMemories.createdAt)).limit(20),
    db.select().from(s.activityEvents).where(eq(s.activityEvents.agentId, id)).orderBy(desc(s.activityEvents.id)).limit(15),
    a.reportsTo && a.reportsTo !== "ceo" ? db.select().from(s.agents).where(eq(s.agents.id, a.reportsTo)) : Promise.resolve([]),
    db.select().from(s.agents).where(eq(s.agents.reportsTo, id)),
  ]);
  const tools = toolsForAgent(a);
  const done = tasks.filter((t) => t.status === "done").length;

  return (
    <div>
      <PageHeader
        title={a.name}
        subtitle={<>{a.title} · <Link className="hover:text-white" href={`/departments/${a.departmentId}`}>{dept?.name}</Link></>}
        actions={<><Link className="btn-ghost" href={`/tasks?assign=${a.id}`}>Assign task</Link><Link className="btn-primary" href={`/chat?agent=${a.id}`}>Open conversation</Link></>}
      />
      <div className="grid gap-4 xl:grid-cols-3">
        <Card>
          <div className="flex items-center gap-4">
            <Avatar name={a.name} color={a.avatarColor} size={64} status={a.status} />
            <div>
              <div className="flex flex-wrap gap-1.5"><StatusBadge status={a.status} />{a.isManager && <Badge color="blue">Manager</Badge>}</div>
              <p className="mt-2 text-sm text-slate-300">{a.currentActivity}</p>
            </div>
          </div>
          <p className="mt-4 text-sm text-slate-400">{a.roleSummary}</p>
          <dl className="mt-4 grid grid-cols-2 gap-3 text-sm">
            <div><dt className="text-xs text-slate-500">Reports to</dt><dd className="text-slate-200">{a.reportsTo === "ceo" ? "CEO (you)" : manager[0] ? <Link href={`/employees/${manager[0].id}`} className="hover:text-brand-400">{manager[0].name}</Link> : "—"}</dd></div>
            <div><dt className="text-xs text-slate-500">Direct reports</dt><dd className="text-slate-200">{reports.length ? reports.map((r) => r.name).join(", ") : "—"}</dd></div>
            <div><dt className="text-xs text-slate-500">Tasks completed</dt><dd className="text-slate-200">{a.tasksCompleted}</dd></div>
            <div><dt className="text-xs text-slate-500">Active hours <SimBadge label="SIM" /></dt><dd className="text-slate-200">{a.hoursActive}</dd></div>
          </dl>
          <div className="mt-4">
            <div className="mb-1 flex justify-between text-xs text-slate-400"><span>Performance score <span className="text-slate-600">(simulated)</span></span><span>{a.performanceScore}/100</span></div>
            <Progress value={a.performanceScore} color={a.avatarColor} />
          </div>
        </Card>

        <Card title="Responsibilities">
          <ul className="list-disc space-y-1 pl-5 text-sm text-slate-300">
            {a.responsibilities.map((r) => <li key={r}>{r}</li>)}
          </ul>
          <h3 className="h-section mb-2 mt-5">Authorised data access</h3>
          <div className="flex flex-wrap gap-1.5">
            {a.permissions.map((p) => <span key={p} title={SCOPES[p as keyof typeof SCOPES]} className="rounded-md bg-white/[0.05] px-2 py-0.5 font-mono text-[11px] text-slate-300">{p}</span>)}
          </div>
          <h3 className="h-section mb-2 mt-5">Tools available ({tools.length})</h3>
          <div className="flex flex-wrap gap-1.5">
            {tools.map((t) => <span key={t.name} title={t.description} className="rounded-md bg-brand-500/10 px-2 py-0.5 font-mono text-[11px] text-brand-300">{t.name}</span>)}
          </div>
        </Card>

        <Card title={`Memory (${memories.length})`}>
          {memories.length === 0 ? <Empty>No memories yet.</Empty> : (
            <ul className="max-h-80 space-y-2 overflow-y-auto pr-1 text-sm">
              {memories.map((m) => (
                <li key={m.id} className="rounded-lg bg-white/[0.03] p-2.5">
                  <div className="mb-0.5 flex items-center gap-2 text-[11px] text-slate-500"><Badge color={m.kind === "instruction" ? "amber" : m.kind === "event" ? "cyan" : "gray"}>{m.kind}</Badge>{timeAgo(m.createdAt)}</div>
                  <p className="text-slate-300">{m.content}</p>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      <div className="mt-4 grid gap-4 xl:grid-cols-3">
        <Card title={`Tasks (${done}/${tasks.length} done)`} className="xl:col-span-2">
          {tasks.length === 0 ? <Empty>No tasks assigned.</Empty> : (
            <table className="table-base">
              <thead><tr><th>Task</th><th>Priority</th><th>Status</th><th className="w-40">Progress</th><th>Due</th></tr></thead>
              <tbody>
                {tasks.map((t) => (
                  <tr key={t.id}>
                    <td className="text-slate-200">#{t.id} {t.title} {t.isSimulated && <SimBadge label="SIM" />}</td>
                    <td><StatusBadge status={t.priority} /></td>
                    <td><StatusBadge status={t.status} /></td>
                    <td><div className="flex items-center gap-2"><Progress value={t.progress} color={a.avatarColor} /><span className="w-8 text-xs">{t.progress}%</span></div></td>
                    <td className="text-xs">{t.dueDate ? t.dueDate.toLocaleDateString("en-GB") : "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </Card>
        <Card title="Recent activity">
          {events.length === 0 ? <Empty>No activity yet.</Empty> : (
            <ul className="space-y-2 text-sm">
              {events.map((e) => <li key={e.id} className="text-slate-300">{e.message} <span className="text-xs text-slate-500">· {timeAgo(e.createdAt)}</span> {e.isSimulated && <Badge color="amber">sim</Badge>}</li>)}
            </ul>
          )}
        </Card>
      </div>
    </div>
  );
}
