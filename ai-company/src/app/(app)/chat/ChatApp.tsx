"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { ChatPanel, SUGGESTIONS, type AgentLite } from "@/components/ChatPanel";
import { Avatar, StatusBadge, cx } from "@/components/ui";

export function ChatApp({ agents, initial }: { agents: Array<AgentLite & { departmentId: string; status: string }>; initial: string }) {
  const [active, setActive] = useState(initial);
  const byId = useMemo(() => Object.fromEntries(agents.map((a) => [a.id, a])), [agents]);
  const agent = byId[active];

  return (
    <div className="card flex overflow-hidden" style={{ height: "calc(100vh - 190px)", minHeight: 480 }}>
      <aside className="hidden w-72 shrink-0 overflow-y-auto border-r border-white/5 md:block">
        {agents.map((a) => (
          <button
            key={a.id}
            onClick={() => {
              setActive(a.id);
              window.history.replaceState(null, "", `/chat?agent=${a.id}`);
            }}
            className={cx("flex w-full items-center gap-2.5 border-b border-white/[0.03] px-3 py-2.5 text-left", active === a.id ? "bg-brand-600/15" : "hover:bg-white/[0.03]")}
          >
            <Avatar name={a.name} color={a.avatarColor} size={34} status={a.status} />
            <div className="min-w-0">
              <div className="truncate text-sm text-white">{a.name}</div>
              <div className="truncate text-[11px] text-slate-500">{a.title}</div>
            </div>
          </button>
        ))}
      </aside>
      <section className="flex min-w-0 flex-1 flex-col">
        <div className="flex items-center gap-3 border-b border-white/5 px-4 py-3">
          <select className="input w-auto md:hidden" value={active} onChange={(e) => setActive(e.target.value)} aria-label="Choose employee">
            {agents.map((a) => <option key={a.id} value={a.id}>{a.name} — {a.title}</option>)}
          </select>
          <div className="hidden items-center gap-3 md:flex">
            <Avatar name={agent.name} color={agent.avatarColor} size={36} status={agent.status} />
            <div>
              <div className="font-semibold text-white">{agent.name}</div>
              <div className="text-xs text-slate-400">{agent.title}</div>
            </div>
            <StatusBadge status={agent.status ?? "idle"} />
          </div>
          <Link href={`/employees/${agent.id}`} className="ml-auto text-xs text-brand-400 hover:underline">Profile & permissions →</Link>
        </div>
        <ChatPanel key={agent.id} agent={agent} agents={byId} suggestions={SUGGESTIONS[agent.id]} className="flex-1" />
      </section>
    </div>
  );
}
