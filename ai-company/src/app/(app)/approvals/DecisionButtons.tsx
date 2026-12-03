"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { api } from "@/components/client-api";

export function DecisionButtons({ id }: { id: number }) {
  const router = useRouter();
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const decide = async (decision: "approved" | "rejected") => {
    setBusy(true);
    setError(null);
    try {
      await api(`/api/approvals/${id}`, { method: "POST", body: { decision, note: note.trim() || undefined } });
      router.refresh();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="mt-3">
      <div className="flex flex-wrap gap-2">
        <input className="input max-w-sm flex-1" placeholder="Optional note to the employee…" value={note} onChange={(e) => setNote(e.target.value)} />
        <button className="btn-success" disabled={busy} onClick={() => decide("approved")}>Approve</button>
        <button className="btn-danger" disabled={busy} onClick={() => decide("rejected")}>Reject</button>
      </div>
      {error && <p className="mt-2 text-sm text-rose-300">{error}</p>}
    </div>
  );
}
