/**
 * Database schema (PostgreSQL via Drizzle ORM).
 * Migrations are generated from this file with `npx drizzle-kit generate`
 * and applied automatically at startup (see ./client.ts).
 */
import {
  pgTable,
  text,
  integer,
  serial,
  boolean,
  timestamp,
  jsonb,
  numeric,
  index,
  primaryKey,
} from "drizzle-orm/pg-core";

const createdAt = () => timestamp("created_at", { withTimezone: true }).notNull().defaultNow();

/* ── Identity & security ─────────────────────────────────────────────── */

export const users = pgTable("users", {
  id: serial("id").primaryKey(),
  email: text("email").notNull().unique(),
  name: text("name").notNull(),
  passwordHash: text("password_hash").notNull(),
  role: text("role").notNull().default("ceo"), // ceo | viewer
  createdAt: createdAt(),
});

export const sessions = pgTable("sessions", {
  tokenHash: text("token_hash").primaryKey(),
  userId: integer("user_id").notNull().references(() => users.id, { onDelete: "cascade" }),
  expiresAt: timestamp("expires_at", { withTimezone: true }).notNull(),
  createdAt: createdAt(),
});

export const auditLogs = pgTable(
  "audit_logs",
  {
    id: serial("id").primaryKey(),
    actor: text("actor").notNull(), // "ceo:<id>" | "agent:<id>" | "system"
    action: text("action").notNull(),
    entity: text("entity"),
    entityId: text("entity_id"),
    details: jsonb("details").$type<Record<string, unknown>>(),
    ip: text("ip"),
    createdAt: createdAt(),
  },
  (t) => [index("audit_created_idx").on(t.createdAt)],
);

export const errorLogs = pgTable("error_logs", {
  id: serial("id").primaryKey(),
  source: text("source").notNull(),
  message: text("message").notNull(),
  stack: text("stack"),
  createdAt: createdAt(),
});

export const settings = pgTable("settings", {
  key: text("key").primaryKey(),
  value: jsonb("value").$type<unknown>().notNull(),
  updatedAt: createdAt(),
});

/* ── Organisation ────────────────────────────────────────────────────── */

export const departments = pgTable("departments", {
  id: text("id").primaryKey(),
  name: text("name").notNull(),
  description: text("description").notNull(),
  color: text("color").notNull(),
  headAgentId: text("head_agent_id"),
  sortOrder: integer("sort_order").notNull().default(0),
});

export const agents = pgTable("agents", {
  id: text("id").primaryKey(),
  name: text("name").notNull(),
  title: text("title").notNull(),
  departmentId: text("department_id").notNull().references(() => departments.id),
  reportsTo: text("reports_to"), // agent id, or "ceo"
  isManager: boolean("is_manager").notNull().default(false),
  roleSummary: text("role_summary").notNull(),
  responsibilities: jsonb("responsibilities").$type<string[]>().notNull(),
  permissions: jsonb("permissions").$type<string[]>().notNull(),
  status: text("status").notNull().default("idle"), // working | idle | in_meeting | offline
  currentActivity: text("current_activity"),
  avatarColor: text("avatar_color").notNull(),
  performanceScore: integer("performance_score").notNull().default(80),
  tasksCompleted: integer("tasks_completed").notNull().default(0),
  hoursActive: integer("hours_active").notNull().default(0), // simulated attendance
  createdAt: createdAt(),
});

export const agentMemories = pgTable(
  "agent_memories",
  {
    id: serial("id").primaryKey(),
    agentId: text("agent_id").notNull().references(() => agents.id, { onDelete: "cascade" }),
    kind: text("kind").notNull(), // instruction | fact | event
    content: text("content").notNull(),
    createdAt: createdAt(),
  },
  (t) => [index("memories_agent_idx").on(t.agentId)],
);

/* ── Work management ─────────────────────────────────────────────────── */

export const tasks = pgTable(
  "tasks",
  {
    id: serial("id").primaryKey(),
    title: text("title").notNull(),
    description: text("description").notNull().default(""),
    departmentId: text("department_id").notNull().references(() => departments.id),
    assigneeId: text("assignee_id").references(() => agents.id),
    createdBy: text("created_by").notNull(), // "ceo" | agent id
    status: text("status").notNull().default("todo"), // todo | in_progress | blocked | review | done
    priority: text("priority").notNull().default("medium"), // low | medium | high | urgent
    progress: integer("progress").notNull().default(0),
    dueDate: timestamp("due_date", { withTimezone: true }),
    isSimulated: boolean("is_simulated").notNull().default(false),
    createdAt: createdAt(),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
    completedAt: timestamp("completed_at", { withTimezone: true }),
  },
  (t) => [index("tasks_assignee_idx").on(t.assigneeId), index("tasks_status_idx").on(t.status)],
);

export const taskUpdates = pgTable("task_updates", {
  id: serial("id").primaryKey(),
  taskId: integer("task_id").notNull().references(() => tasks.id, { onDelete: "cascade" }),
  author: text("author").notNull(),
  note: text("note").notNull(),
  progress: integer("progress"),
  isSimulated: boolean("is_simulated").notNull().default(false),
  createdAt: createdAt(),
});

export const approvals = pgTable("approvals", {
  id: serial("id").primaryKey(),
  type: text("type").notNull(), // publish_post | price_change | payment | refund | unusual_order | policy_change
  title: text("title").notNull(),
  details: jsonb("details").$type<Record<string, unknown>>().notNull(),
  requestedBy: text("requested_by").notNull(), // agent id
  status: text("status").notNull().default("pending"), // pending | approved | rejected
  decisionNote: text("decision_note"),
  executionResult: text("execution_result"),
  isSimulated: boolean("is_simulated").notNull().default(false),
  createdAt: createdAt(),
  decidedAt: timestamp("decided_at", { withTimezone: true }),
});

/* ── Communication ───────────────────────────────────────────────────── */

export const conversations = pgTable("conversations", {
  id: serial("id").primaryKey(),
  kind: text("kind").notNull(), // direct | meeting
  agentId: text("agent_id"), // for direct conversations
  title: text("title").notNull(),
  participants: jsonb("participants").$type<string[]>().notNull(),
  createdAt: createdAt(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

export const messages = pgTable(
  "messages",
  {
    id: serial("id").primaryKey(),
    conversationId: integer("conversation_id")
      .notNull()
      .references(() => conversations.id, { onDelete: "cascade" }),
    sender: text("sender").notNull(), // "ceo" | agent id | "system"
    content: text("content").notNull(),
    provider: text("provider"), // simulation | anthropic
    toolsUsed: jsonb("tools_used").$type<string[]>(),
    createdAt: createdAt(),
  },
  (t) => [index("messages_conv_idx").on(t.conversationId)],
);

export const activityEvents = pgTable(
  "activity_events",
  {
    id: serial("id").primaryKey(),
    agentId: text("agent_id"),
    departmentId: text("department_id"),
    type: text("type").notNull(), // task | chat | meeting | approval | order | system
    message: text("message").notNull(),
    isSimulated: boolean("is_simulated").notNull().default(false),
    createdAt: createdAt(),
  },
  (t) => [index("activity_created_idx").on(t.createdAt)],
);

/* ── Commerce (Phase 1: demo data; real sourcing arrives in Phase 2) ── */

export const products = pgTable("products", {
  id: serial("id").primaryKey(),
  sku: text("sku").notNull().unique(),
  name: text("name").notNull(),
  category: text("category").notNull(),
  supplier: text("supplier").notNull(),
  source: text("source").notNull(), // manual | catalog | whatsapp | telegram | website ...
  costPrice: numeric("cost_price", { precision: 12, scale: 2, mode: "number" }).notNull(),
  sellingPrice: numeric("selling_price", { precision: 12, scale: 2, mode: "number" }).notNull(),
  stock: integer("stock").notNull().default(0),
  isDemo: boolean("is_demo").notNull().default(false),
  createdAt: createdAt(),
});

export const customers = pgTable("customers", {
  id: serial("id").primaryKey(),
  name: text("name").notNull(),
  phone: text("phone").notNull(),
  city: text("city").notNull(),
  isDemo: boolean("is_demo").notNull().default(false),
  createdAt: createdAt(),
});

export const orders = pgTable(
  "orders",
  {
    id: serial("id").primaryKey(),
    orderNumber: text("order_number").notNull().unique(),
    customerId: integer("customer_id").notNull().references(() => customers.id),
    status: text("status").notNull().default("pending"), // pending | confirmed | shipped | delivered | cancelled | returned
    paymentMethod: text("payment_method").notNull(), // cod | instapay | vodafone_cash | card | bank_transfer
    depositStatus: text("deposit_status").notNull().default("not_required"), // not_required | pending | paid
    deliveryAddress: text("delivery_address").notNull(),
    deliveryFee: numeric("delivery_fee", { precision: 12, scale: 2, mode: "number" }).notNull().default(0),
    isDemo: boolean("is_demo").notNull().default(false),
    createdAt: createdAt(),
  },
  (t) => [index("orders_created_idx").on(t.createdAt)],
);

export const orderItems = pgTable(
  "order_items",
  {
    orderId: integer("order_id").notNull().references(() => orders.id, { onDelete: "cascade" }),
    productId: integer("product_id").notNull().references(() => products.id),
    quantity: integer("quantity").notNull(),
    unitPrice: numeric("unit_price", { precision: 12, scale: 2, mode: "number" }).notNull(),
    unitCost: numeric("unit_cost", { precision: 12, scale: 2, mode: "number" }).notNull(),
  },
  (t) => [primaryKey({ columns: [t.orderId, t.productId] })],
);

export const expenses = pgTable("expenses", {
  id: serial("id").primaryKey(),
  category: text("category").notNull(), // advertising | delivery | subscriptions | packaging | other
  amount: numeric("amount", { precision: 12, scale: 2, mode: "number" }).notNull(),
  note: text("note").notNull().default(""),
  spentAt: timestamp("spent_at", { withTimezone: true }).notNull().defaultNow(),
  isDemo: boolean("is_demo").notNull().default(false),
});

/* ── Integrations (credentials are AES-256-GCM encrypted at rest) ───── */

export const integrations = pgTable("integrations", {
  id: text("id").primaryKey(), // anthropic | meta | whatsapp | telegram
  name: text("name").notNull(),
  status: text("status").notNull().default("not_connected"), // not_connected | configured | connected | error
  encryptedCredentials: text("encrypted_credentials"),
  credentialHint: text("credential_hint"), // e.g. "sk-…AB12" — never the secret
  lastTestedAt: timestamp("last_tested_at", { withTimezone: true }),
  lastError: text("last_error"),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});
