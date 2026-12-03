/**
 * Pure financial calculations (unit-tested).
 *
 * Definitions used across the app:
 *  - Product sales  = Σ quantity × unit selling price
 *  - Revenue        = product sales + delivery fees collected
 *  - COGS           = Σ quantity × unit cost
 *  - Gross profit   = revenue − COGS
 *  - Net profit     = gross profit − operating expenses (ads, courier, packaging, ...)
 *  Cancelled and returned orders are excluded from revenue.
 */

export interface LineItem {
  quantity: number;
  unitPrice: number;
  unitCost: number;
}

export const round2 = (n: number) => Math.round((n + Number.EPSILON) * 100) / 100;

export function orderTotals(items: LineItem[], deliveryFee = 0) {
  const productSales = items.reduce((t, i) => t + i.quantity * i.unitPrice, 0);
  const cogs = items.reduce((t, i) => t + i.quantity * i.unitCost, 0);
  const revenue = productSales + deliveryFee;
  const grossProfit = revenue - cogs;
  return {
    productSales: round2(productSales),
    cogs: round2(cogs),
    revenue: round2(revenue),
    grossProfit: round2(grossProfit),
    marginPct: revenue > 0 ? round2((grossProfit / revenue) * 100) : 0,
  };
}

/** Suggested selling price for a target gross margin (as % of selling price). */
export function priceForMargin(cost: number, targetMarginPct: number) {
  if (targetMarginPct >= 100 || targetMarginPct < 0) throw new Error("Target margin must be between 0 and 99.99%");
  return round2(cost / (1 - targetMarginPct / 100));
}

export function marginPct(cost: number, price: number) {
  return price > 0 ? round2(((price - cost) / price) * 100) : 0;
}

export function netProfit(revenue: number, cogs: number, expenses: number) {
  return round2(revenue - cogs - expenses);
}

export const EXCLUDED_STATUSES = ["cancelled", "returned"] as const;

export function formatMoney(n: number, currency = "EGP") {
  return `${currency} ${n.toLocaleString("en-US", { maximumFractionDigits: 0 })}`;
}
