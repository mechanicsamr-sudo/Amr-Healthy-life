"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useCallback, useEffect, useState, type ReactNode } from "react";
import {
  Activity, Box, Building2, CircleCheck, CirclePause, CirclePlay, Crown, LayoutDashboard, LogOut, Menu,
  MessageSquare, Network, Package, Plug, ShoppingCart, SquareKanban, Users, Video, X,
} from "lucide-react";
import { cx } from "./ui";
import { api } from "./client-api";

const NAV: Array<{ section: string; items: Array<{ href: string; label: string; icon: typeof Box }> }> = [
  { section: "Command", items: [
    { href: "/", label: "Executive Dashboard", icon: LayoutDashboard },
    { href: "/office", label: "3D Headquarters", icon: Building2 },
    { href: "/approvals", label: "Approvals", icon: CircleCheck },
  ] },
  { section: "Company", items: [
    { href: "/org", label: "Org Structure", icon: Network },
    { href: "/departments", label: "Departments", icon: Box },
    { href: "/employees", label: "AI Employees", icon: Users },
  ] },
  { section: "Work", items: [
    { href: "/chat", label: "Employee Chat", icon: MessageSquare },
    { href: "/meetings", label: "Meetings", icon: Video },
    { href: "/tasks", label: "Tasks", icon: SquareKanban },
    { href: "/activity", label: "Activity & Audit", icon: Activity },
  ] },
  { section: "Commerce", items: [
    { href: "/orders", label: "Orders", icon: ShoppingCart },
    { href: "/products", label: "Products", icon: Package },
  ] },
  { section: "System", items: [{ href: "/integrations", label: "Integrations", icon: Plug }] },
];

interface Live {
  pendingApprovals: number;
  provider: "simulation" | "anthropic";
  simulation: boolean;
}

export function Shell({ user, children }: { user: { name: string; role: string }; children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [live, setLive] = useState<Live | null>(null);

  const refresh = useCallback(async () => {
    try {
      const r = await api<Live>("/api/activity?after=999999999");
      setLive({ pendingApprovals: r.pendingApprovals, provider: r.provider, simulation: r.simulation });
    } catch {
      /* ignore transient errors */
    }
  }, []);

  // Drive the simulation engine while the CEO has the app open (server-throttled).
  useEffect(() => {
    refresh();
    const tick = async () => {
      if (document.visibilityState !== "visible") return;
      try {
        await api("/api/simulation/tick", { method: "POST", body: {} });
      } catch {}
      refresh();
    };
    const id = setInterval(tick, 12_000);
    return () => clearInterval(id);
  }, [refresh]);

  useEffect(() => setOpen(false), [pathname]);

  const toggleSim = async () => {
    if (!live) return;
    await api("/api/simulation/toggle", { method: "POST", body: { enabled: !live.simulation } });
    refresh();
  };

  const logout = async () => {
    await api("/api/auth/logout", { method: "POST", body: {} });
    router.push("/login");
    router.refresh();
  };

  const nav = (
    <nav className="flex h-full flex-col">
      <div className="flex items-center gap-2.5 px-4 py-4">
        <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-gradient-to-br from-amber-400 to-orange-600 shadow-lg shadow-orange-900/40">
          <Crown className="h-5 w-5 text-white" />
        </div>
        <div>
          <div className="text-sm font-semibold text-white">AI Company HQ</div>
          <div className="text-[11px] text-slate-500">Autonomous e-commerce</div>
        </div>
      </div>
      <div className="flex-1 space-y-4 overflow-y-auto px-2 pb-4">
        {NAV.map((g) => (
          <div key={g.section}>
            <div className="px-3 pb-1 text-[10px] font-semibold uppercase tracking-widest text-slate-600">{g.section}</div>
            {g.items.map((it) => {
              const active = it.href === "/" ? pathname === "/" : pathname.startsWith(it.href);
              const Icon = it.icon;
              return (
                <Link
                  key={it.href}
                  href={it.href}
                  className={cx(
                    "group flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm transition",
                    active ? "bg-brand-600/15 text-white" : "text-slate-400 hover:bg-white/[0.04] hover:text-slate-200",
                  )}
                >
                  <Icon className={cx("h-4 w-4", active ? "text-brand-400" : "text-slate-500 group-hover:text-slate-300")} />
                  <span className="flex-1">{it.label}</span>
                  {it.href === "/approvals" && live && live.pendingApprovals > 0 && (
                    <span className="rounded-full bg-amber-500 px-1.5 text-[10px] font-bold text-ink-950">{live.pendingApprovals}</span>
                  )}
                </Link>
              );
            })}
          </div>
        ))}
      </div>
      <div className="border-t border-white/5 p-3">
        <div className="flex items-center gap-2 rounded-lg px-2 py-1.5">
          <div className="flex h-8 w-8 items-center justify-center rounded-full bg-amber-500/20 text-xs font-bold text-amber-300">CEO</div>
          <div className="min-w-0 flex-1">
            <div className="truncate text-sm font-medium text-white">{user.name}</div>
            <div className="text-[11px] text-slate-500">Founder & CEO</div>
          </div>
          <button onClick={logout} className="rounded-md p-1.5 text-slate-500 hover:bg-white/5 hover:text-slate-200" title="Sign out" aria-label="Sign out">
            <LogOut className="h-4 w-4" />
          </button>
        </div>
      </div>
    </nav>
  );

  return (
    <div className="min-h-screen bg-[radial-gradient(1200px_600px_at_80%_-10%,rgba(59,130,246,0.08),transparent),radial-gradient(800px_500px_at_0%_100%,rgba(245,158,11,0.05),transparent)]">
      <aside className="fixed inset-y-0 left-0 z-30 hidden w-60 border-r border-white/5 bg-ink-950/90 backdrop-blur lg:block">{nav}</aside>
      {open && (
        <div className="fixed inset-0 z-40 lg:hidden">
          <div className="absolute inset-0 bg-black/60" onClick={() => setOpen(false)} />
          <aside className="absolute inset-y-0 left-0 w-64 border-r border-white/5 bg-ink-950">{nav}</aside>
        </div>
      )}
      <div className="lg:pl-60">
        <header className="sticky top-0 z-20 flex items-center gap-3 border-b border-white/5 bg-ink-950/80 px-4 py-2.5 backdrop-blur sm:px-6">
          <button className="rounded-md p-1.5 text-slate-400 hover:bg-white/5 lg:hidden" onClick={() => setOpen(true)} aria-label="Open menu">
            {open ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
          </button>
          <div className="flex flex-1 flex-wrap items-center gap-2 text-xs">
            {live && (
              <>
                <span
                  className={cx(
                    "inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 font-medium ring-1",
                    live.provider === "anthropic" ? "bg-emerald-500/10 text-emerald-300 ring-emerald-500/30" : "bg-amber-500/10 text-amber-300 ring-amber-500/30",
                  )}
                  title={live.provider === "anthropic" ? "AI employees answer with Claude (Anthropic API)" : "No AI provider connected: AI employees use the rule-based simulation brain"}
                >
                  <span className={cx("h-1.5 w-1.5 animate-pulseDot rounded-full", live.provider === "anthropic" ? "bg-emerald-400" : "bg-amber-400")} />
                  AI brain: {live.provider === "anthropic" ? "Claude (live)" : "Simulation"}
                </span>
                <button
                  onClick={toggleSim}
                  disabled={user.role !== "ceo"}
                  className="inline-flex items-center gap-1.5 rounded-full bg-white/[0.04] px-2.5 py-1 font-medium text-slate-300 ring-1 ring-white/10 hover:bg-white/[0.08]"
                  title="Simulated background activity (clearly labelled). Toggle on/off."
                >
                  {live.simulation ? <CirclePause className="h-3.5 w-3.5" /> : <CirclePlay className="h-3.5 w-3.5" />}
                  Activity simulation: {live.simulation ? "ON" : "OFF"}
                </button>
              </>
            )}
          </div>
          <div className="hidden text-xs text-slate-500 sm:block">{new Date().toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short", year: "numeric" })}</div>
        </header>
        <main className="mx-auto max-w-[1500px] px-4 py-5 sm:px-6 sm:py-6">{children}</main>
      </div>
    </div>
  );
}
