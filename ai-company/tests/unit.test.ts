import { describe, expect, it } from "vitest";
import { orderTotals, priceForMargin, marginPct, netProfit } from "@/lib/finance";
import { encryptSecret, decryptSecret, secretHint } from "@/lib/security/crypto";
import { hashPassword, verifyPassword, passwordProblems } from "@/lib/security/password";
import { rateLimit, resetRateLimits } from "@/lib/security/rate-limit";
import { roleCan, taskReadLevel, taskWriteLevel } from "@/lib/company/permissions";
import { detectIntents, detectPeriod, isInstruction, approvalTypeFor, routeInstruction } from "@/lib/agents/simulation-brain";
import { cairoMidnight } from "@/lib/metrics";
import { randomBytes } from "node:crypto";

describe("finance", () => {
  it("computes order totals including delivery fee", () => {
    const t = orderTotals([{ quantity: 2, unitPrice: 500, unitCost: 300 }, { quantity: 1, unitPrice: 200, unitCost: 120 }], 50);
    expect(t).toEqual({ productSales: 1200, cogs: 720, revenue: 1250, grossProfit: 530, marginPct: 42.4 });
  });
  it("prices for a target margin", () => {
    expect(priceForMargin(600, 40)).toBe(1000);
    expect(() => priceForMargin(100, 100)).toThrow();
    expect(marginPct(600, 1000)).toBe(40);
    expect(netProfit(10000, 6000, 1500)).toBe(2500);
  });
});

describe("security", () => {
  it("encrypts and decrypts secrets with AES-256-GCM", () => {
    const key = randomBytes(32);
    const enc = encryptSecret("sk-test-secret-value", key);
    expect(enc.startsWith("v1.")).toBe(true);
    expect(enc).not.toContain("sk-test");
    expect(decryptSecret(enc, key)).toBe("sk-test-secret-value");
    const tampered = enc.slice(0, -2) + (enc.endsWith("A") ? "B" : "A") + "=";
    expect(() => decryptSecret(tampered, key)).toThrow();
    expect(() => decryptSecret(enc, randomBytes(32))).toThrow();
  });
  it("masks secrets", () => {
    expect(secretHint("sk-ant-abcdefghijklmnop1234")).toBe("sk-a…1234");
    expect(secretHint("short")).toBe("••••");
  });
  it("hashes and verifies passwords", async () => {
    const h = await hashPassword("Correct-Horse-9");
    expect(await verifyPassword("Correct-Horse-9", h)).toBe(true);
    expect(await verifyPassword("wrong-password", h)).toBe(false);
    expect(passwordProblems("short")).toHaveLength(3);
    expect(passwordProblems("LongEnough123")).toHaveLength(0);
  });
  it("rate-limits within a window", () => {
    resetRateLimits();
    const now = 1_000_000;
    for (let i = 0; i < 3; i++) expect(rateLimit("k", 3, 1000, now + i).ok).toBe(true);
    expect(rateLimit("k", 3, 1000, now + 10).ok).toBe(false);
    expect(rateLimit("k", 3, 1000, now + 1500).ok).toBe(true);
  });
  it("enforces role-based access", () => {
    expect(roleCan("ceo", "approvals:decide")).toBe(true);
    expect(roleCan("viewer", "approvals:decide")).toBe(false);
    expect(roleCan("viewer", "dashboard:view")).toBe(true);
    expect(roleCan("hacker", "dashboard:view")).toBe(false);
    expect(taskReadLevel(["tasks:read:own", "tasks:read:all"])).toBe("all");
    expect(taskWriteLevel(["tasks:write:own"])).toBe("own");
  });
});

describe("simulation language understanding", () => {
  it("detects intents and periods (English + Arabic)", () => {
    expect(detectIntents("How many orders did we receive today?")).toContain("sales");
    expect(detectPeriod("How many orders did we receive today?")).toBe("today");
    expect(detectIntents("Calculate our net profit this month")).toContain("finance");
    expect(detectIntents("كام طلب النهارده؟")).toContain("sales");
    expect(detectPeriod("كام طلب النهارده؟")).toBe("today");
    expect(detectIntents("prepare a campaign for the best-selling product")).toContain("best_sellers");
  });
  it("separates instructions from questions", () => {
    expect(isInstruction("Marketing Manager, prepare a campaign for the best-selling product")).toBe(true);
    expect(isInstruction("How many orders did we receive today?")).toBe(false);
    expect(isInstruction("Can you draft the FAQ?")).toBe(true);
  });
  it("flags actions that need CEO approval and routes work", () => {
    expect(approvalTypeFor("Publish the new post")).toBe("publish_post");
    expect(approvalTypeFor("Change the price of the air fryer")).toBe("price_change");
    expect(approvalTypeFor("Prepare a report")).toBeNull();
    expect(routeInstruction("Prepare an Instagram campaign")).toBe("marketing_mgr");
    expect(routeInstruction("Follow up on supplier catalog")).toBe("product_mgr");
  });
  it("computes Cairo midnight", () => {
    const m = cairoMidnight(new Date("2026-07-15T10:00:00Z")); // Egypt summer time UTC+3
    expect(m.toISOString()).toBe("2026-07-14T21:00:00.000Z");
    const w = cairoMidnight(new Date("2026-01-15T10:00:00Z")); // winter UTC+2
    expect(w.toISOString()).toBe("2026-01-14T22:00:00.000Z");
  });
});
