import { recentOrders, salesSummary } from "@/lib/metrics";
import { getDb } from "@/lib/db/client";
import { Card, DemoBadge, PageHeader, StatusBadge, egp } from "@/components/ui";

export const metadata = { title: "Orders" };

const PAY: Record<string, string> = { cod: "Cash on delivery", instapay: "InstaPay", vodafone_cash: "Vodafone Cash", card: "Card", bank_transfer: "Bank transfer" };

export default async function OrdersPage() {
  const db = await getDb();
  const [orders, all] = await Promise.all([recentOrders(db, 200), salesSummary(db, "all")]);
  return (
    <div>
      <PageHeader title="Orders" subtitle={<>Read-only order register (Phase 1). Full order management — creation from WhatsApp, deposits, cancellations, returns and policies — arrives in Phase 4. {all.includesDemoData && <DemoBadge />}</>} />
      <Card title={`${all.orders} orders · ${all.pendingOrders} pending · revenue ${egp(all.revenue)} · gross profit ${egp(all.grossProfit)}`}>
        <div className="overflow-x-auto">
          <table className="table-base min-w-[900px]">
            <thead><tr><th>Order #</th><th>Date</th><th>Customer</th><th>City</th><th>Payment</th><th>Deposit</th><th>Status</th><th className="text-right">Total</th><th className="text-right">Profit</th></tr></thead>
            <tbody>
              {orders.map((o) => (
                <tr key={o.id}>
                  <td className="font-mono text-xs text-slate-200">{o.order_number}</td>
                  <td className="whitespace-nowrap text-xs">{new Date(o.created_at).toLocaleDateString("en-GB")}</td>
                  <td>{o.customer}</td>
                  <td>{o.city}</td>
                  <td className="text-xs">{PAY[o.payment_method] ?? o.payment_method}</td>
                  <td><StatusBadge status={o.deposit_status === "paid" ? "approved" : o.deposit_status === "pending" ? "pending" : "idle"} /> <span className="text-[11px] text-slate-500">{o.deposit_status.replace("_", " ")}</span></td>
                  <td><StatusBadge status={o.status} /></td>
                  <td className="text-right tabular-nums">{egp(o.total)}</td>
                  <td className="text-right tabular-nums text-emerald-300">{egp(o.profit)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  );
}
