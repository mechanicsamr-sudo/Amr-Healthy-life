import type { ReactNode } from "react";
import Link from "next/link";

export function cx(...c: Array<string | false | null | undefined>) {
  return c.filter(Boolean).join(" ");
}

export function PageHeader({ title, subtitle, actions }: { title: string; subtitle?: ReactNode; actions?: ReactNode }) {
  return (
    <div className="mb-5 flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 className="text-xl font-semibold tracking-tight text-white sm:text-2xl">{title}</h1>
        {subtitle && <p className="mt-1 text-sm text-slate-400">{subtitle}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  );
}

export function Card({ title, action, children, className }: { title?: ReactNode; action?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={cx("card card-pad", className)}>
      {(title || action) && (
        <div className="mb-3 flex items-center justify-between gap-2">
          {title && <h2 className="h-section">{title}</h2>}
          {action}
        </div>
      )}
      {children}
    </section>
  );
}

const BADGE: Record<string, string> = {
  gray: "bg-slate-500/15 text-slate-300 ring-slate-500/25",
  blue: "bg-blue-500/15 text-blue-300 ring-blue-500/25",
  green: "bg-emerald-500/15 text-emerald-300 ring-emerald-500/25",
  amber: "bg-amber-500/15 text-amber-300 ring-amber-500/25",
  red: "bg-rose-500/15 text-rose-300 ring-rose-500/25",
  purple: "bg-violet-500/15 text-violet-300 ring-violet-500/25",
  cyan: "bg-cyan-500/15 text-cyan-300 ring-cyan-500/25",
};

export function Badge({ children, color = "gray", className }: { children: ReactNode; color?: keyof typeof BADGE; className?: string }) {
  return <span className={cx("inline-flex items-center gap-1 whitespace-nowrap rounded-md px-1.5 py-0.5 text-[11px] font-medium ring-1 ring-inset", BADGE[color], className)}>{children}</span>;
}

export function SimBadge({ label = "SIMULATION" }: { label?: string }) {
  return (
    <Badge color="amber" className="tracking-wide">
      <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
      {label}
    </Badge>
  );
}

export function DemoBadge() {
  return <Badge color="purple">DEMO DATA</Badge>;
}

export const STATUS_COLOR: Record<string, keyof typeof BADGE> = {
  todo: "gray", in_progress: "blue", blocked: "red", review: "amber", done: "green",
  working: "green", idle: "gray", in_meeting: "purple", offline: "gray",
  pending: "amber", approved: "green", rejected: "red", confirmed: "blue", shipped: "cyan", delivered: "green", cancelled: "red", returned: "red",
  not_connected: "gray", configured: "amber", connected: "green", error: "red",
  low: "gray", medium: "blue", high: "amber", urgent: "red",
};

export function StatusBadge({ status }: { status: string }) {
  return <Badge color={STATUS_COLOR[status] ?? "gray"}>{status.replace(/_/g, " ")}</Badge>;
}

export function Progress({ value, color }: { value: number; color?: string }) {
  return (
    <div className="h-1.5 w-full overflow-hidden rounded-full bg-white/[0.06]">
      <div className="h-full rounded-full bg-brand-500 transition-all" style={{ width: `${Math.max(0, Math.min(100, value))}%`, background: color }} />
    </div>
  );
}

export function Avatar({ name, color, size = 32, status }: { name: string; color: string; size?: number; status?: string }) {
  const initials = name.split(" ").map((p) => p[0]).slice(0, 2).join("");
  const dot = status === "working" ? "bg-emerald-400" : status === "in_meeting" ? "bg-violet-400" : status === "idle" ? "bg-slate-400" : null;
  return (
    <span className="relative inline-flex shrink-0">
      <span
        className="inline-flex items-center justify-center rounded-full font-semibold text-white ring-2 ring-ink-950"
        style={{ width: size, height: size, background: `linear-gradient(135deg, ${color}, ${color}99)`, fontSize: size * 0.36 }}
      >
        {initials}
      </span>
      {dot && <span className={cx("absolute -bottom-0.5 -right-0.5 h-2.5 w-2.5 rounded-full ring-2 ring-ink-900", dot)} />}
    </span>
  );
}

export function Stat({ label, value, hint, accent }: { label: string; value: ReactNode; hint?: ReactNode; accent?: string }) {
  return (
    <div className="card relative overflow-hidden p-4">
      <div className="absolute inset-x-0 top-0 h-0.5" style={{ background: accent ?? "#3b82f6" }} />
      <div className="text-xs font-medium text-slate-400">{label}</div>
      <div className="mt-1.5 text-xl font-semibold tabular-nums text-white sm:text-2xl">{value}</div>
      {hint && <div className="mt-1 text-xs text-slate-500">{hint}</div>}
    </div>
  );
}

export function Empty({ children }: { children: ReactNode }) {
  return <div className="rounded-lg border border-dashed border-white/10 px-4 py-6 text-center text-sm text-slate-500">{children}</div>;
}

export function AgentLink({ id, name }: { id: string; name: string }) {
  return (
    <Link href={`/employees/${id}`} className="font-medium text-slate-100 hover:text-brand-400">
      {name}
    </Link>
  );
}

export function timeAgo(d: Date | string) {
  const t = typeof d === "string" ? new Date(d) : d;
  const s = Math.round((Date.now() - t.getTime()) / 1000);
  if (s < 60) return `${Math.max(s, 0)}s ago`;
  if (s < 3600) return `${Math.round(s / 60)}m ago`;
  if (s < 86400) return `${Math.round(s / 3600)}h ago`;
  return `${Math.round(s / 86400)}d ago`;
}

export function egp(n: number) {
  return `EGP ${Math.round(n).toLocaleString("en-US")}`;
}
