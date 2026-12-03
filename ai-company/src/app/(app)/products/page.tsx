import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { marginPct } from "@/lib/finance";
import { Badge, Card, DemoBadge, PageHeader, egp } from "@/components/ui";

export const metadata = { title: "Products" };

export default async function ProductsPage() {
  const db = await getDb();
  const products = await db.select().from(s.products).orderBy(s.products.category, s.products.name);
  return (
    <div>
      <PageHeader title="Product Catalog" subtitle={<>Central product database. Automated sourcing from approved WhatsApp/Telegram/Facebook sources, supplier websites and uploaded catalogs arrives in Phase 2. Price changes require CEO approval. {products.some((p) => p.isDemo) && <DemoBadge />}</>} />
      <Card>
        <div className="overflow-x-auto">
          <table className="table-base min-w-[860px]">
            <thead><tr><th>SKU</th><th>Product</th><th>Category</th><th>Supplier</th><th>Source</th><th className="text-right">Cost</th><th className="text-right">Price</th><th className="text-right">Margin</th><th className="text-right">Stock</th></tr></thead>
            <tbody>
              {products.map((p) => {
                const m = marginPct(p.costPrice, p.sellingPrice);
                return (
                  <tr key={p.id}>
                    <td className="font-mono text-xs">{p.sku}</td>
                    <td className="text-slate-200">{p.name}</td>
                    <td>{p.category}</td>
                    <td>{p.supplier}</td>
                    <td><Badge>{p.source}</Badge></td>
                    <td className="text-right tabular-nums">{egp(p.costPrice)}</td>
                    <td className="text-right tabular-nums">{egp(p.sellingPrice)}</td>
                    <td className={`text-right tabular-nums ${m < 30 ? "text-amber-300" : "text-emerald-300"}`}>{m}%</td>
                    <td className={`text-right tabular-nums ${p.stock < 20 ? "text-rose-300" : ""}`}>{p.stock}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  );
}
