"use client";

import { useEffect, useRef, useState } from "react";
import { api } from "./client-api";
import { Badge, cx, timeAgo } from "./ui";

interface Ev {
  id: number;
  agentId: string | null;
  type: string;
  message: string;
  isSimulated: boolean;
  createdAt: string;
}

const TYPE_COLOR: Record<string, string> = {
  task: "bg-blue-400", chat: "bg-emerald-400", meeting: "bg-violet-400", approval: "bg-amber-400", order: "bg-cyan-400", system: "bg-slate-400",
};

export function LiveActivity({ initial, limit = 12, height = "h-80" }: { initial: Ev[]; limit?: number; height?: string }) {
  const [events, setEvents] = useState<Ev[]>(initial);
  const [fresh, setFresh] = useState<Set<number>>(new Set());
  const maxId = useRef(initial[0]?.id ?? 0);

  useEffect(() => {
    const poll = async () => {
      try {
        const r = await api<{ events: Ev[] }>(`/api/activity?after=${maxId.current}`);
        if (r.events.length) {
          maxId.current = Math.max(maxId.current, ...r.events.map((e) => e.id));
          setFresh(new Set(r.events.map((e) => e.id)));
          setEvents((prev) => [...r.events, ...prev].slice(0, 60));
        }
      } catch {}
    };
    const id = setInterval(poll, 6000);
    return () => clearInterval(id);
  }, []);

  return (
    <ul className={cx("space-y-1 overflow-y-auto pr-1", height)}>
      {events.slice(0, limit * 3).map((e) => (
        <li key={e.id} className={cx("flex gap-2.5 rounded-lg px-2 py-1.5 text-sm transition-colors", fresh.has(e.id) && "bg-brand-500/10")}>
          <span className={cx("mt-1.5 h-2 w-2 shrink-0 rounded-full", TYPE_COLOR[e.type] ?? "bg-slate-400")} />
          <div className="min-w-0 flex-1">
            <p className="text-slate-300">{e.message}</p>
            <div className="mt-0.5 flex items-center gap-2 text-[11px] text-slate-500">
              <span>{timeAgo(e.createdAt)}</span>
              {e.isSimulated && <Badge color="amber">simulated</Badge>}
            </div>
          </div>
        </li>
      ))}
    </ul>
  );
}
