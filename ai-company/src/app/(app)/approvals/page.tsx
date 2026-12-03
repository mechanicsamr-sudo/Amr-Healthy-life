import { desc } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { APPROVAL_LABEL } from "@/lib/approvals";
import { Avatar, Badge, Card, Empty, PageHeader, SimBadge, StatusBadge, timeAgo } from "@/components/ui";
import { DecisionButtons } from "./DecisionButtons";

export const metadata = { title: "Approvals" };

export default async function ApprovalsPage() {
  const db = await getDb();
  const [all, agents] = await Promise.all([
    db.select().from(s.approvals).orderBy(desc(s.approvals.createdAt)).limit(100),
    db.select().from(s.agents),
  ]);
  const byId = Object.fromEntries(agents.map((a) => [a.id, a]));
  const pending = all.filter((a) => a.status === "pending");
  const decided = all.filter((a) => a.status !== "pending");

  return (
    <div>
      <PageHeader title="Approval Queue" subtitle="AI employees cannot publish posts, change prices, make payments, issue refunds, confirm unusual orders or change policies without your decision." />
      <Card title={`Pending (${pending.length})`}>
        {pending.length === 0 ? <Empty>Nothing waiting for your approval.</Empty> : (
          <ul className="space-y-3">
            {pending.map((a) => {
              const who = byId[a.requestedBy];
              const d = a.details as Record<string, unknown>;
              return (
                <li key={a.id} className="rounded-xl border border-amber-500/20 bg-amber-500/[0.04] p-4">
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge color="amber">{APPROVAL_LABEL[a.type] ?? a.type}</Badge>
                    {a.isSimulated && <SimBadge />}
                    <span className="text-xs text-slate-500">#{a.id} · {timeAgo(a.createdAt)}</span>
                  </div>
                  <h3 className="mt-2 font-medium text-white">{a.title}</h3>
                  <div className="mt-1 flex items-center gap-2 text-xs text-slate-400">
                    {who && <Avatar name={who.name} color={who.avatarColor} size={20} />} Requested by {who?.name ?? a.requestedBy} ({who?.title})
                  </div>
                  <dl className="mt-3 grid gap-1 text-sm">
                    {Object.entries(d).map(([k, v]) => (
                      <div key={k} className="flex gap-2"><dt className="w-28 shrink-0 text-xs capitalize text-slate-500">{k.replace(/([A-Z])/g, " $1")}</dt><dd className="text-slate-300">{Array.isArray(v) ? v.join(", ") : String(v)}</dd></div>
                    ))}
                  </dl>
                  <DecisionButtons id={a.id} />
                </li>
              );
            })}
          </ul>
        )}
      </Card>
      <Card title="Decision history" className="mt-4">
        {decided.length === 0 ? <Empty>No decisions yet.</Empty> : (
          <div className="overflow-x-auto">
            <table className="table-base min-w-[760px]">
              <thead><tr><th>Request</th><th>Type</th><th>By</th><th>Decision</th><th>Result</th><th>When</th></tr></thead>
              <tbody>
                {decided.map((a) => (
                  <tr key={a.id}>
                    <td className="text-slate-200">#{a.id} {a.title}</td>
                    <td>{APPROVAL_LABEL[a.type] ?? a.type}</td>
                    <td>{byId[a.requestedBy]?.name ?? a.requestedBy}</td>
                    <td><StatusBadge status={a.status} /></td>
                    <td className="max-w-[320px] text-xs">{a.executionResult}{a.decisionNote ? <div className="text-slate-500">Note: {a.decisionNote}</div> : null}</td>
                    <td className="text-xs">{a.decidedAt ? timeAgo(a.decidedAt) : ""}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  );
}
