/**
 * Data-access scopes for AI employees and roles for human users.
 * Every agent tool declares the scope it needs; the orchestrator refuses
 * a tool call when the agent's profile does not hold that scope.
 */

export const SCOPES = {
  "company:read": "Company-wide status across all departments",
  "tasks:read:own": "Read tasks assigned to self",
  "tasks:read:department": "Read tasks of own department",
  "tasks:read:all": "Read all tasks",
  "tasks:write:own": "Create/update tasks for self",
  "tasks:write:department": "Create/assign tasks inside own department",
  "tasks:write:all": "Create/assign tasks in any department",
  "orders:read": "Read orders and customers",
  "products:read": "Read product catalog",
  "finance:read": "Read revenue, costs, expenses and profit",
  "marketing:read": "Read marketing campaigns and engagement",
  "hr:read": "Read employee performance and attendance",
  "it:read": "Read system health, integrations status and error logs",
  "activity:read": "Read the company activity feed",
  "approvals:request": "Submit decisions to the CEO for approval",
} as const;

export type Scope = keyof typeof SCOPES;

export function hasScope(granted: readonly string[], needed: Scope): boolean {
  return granted.includes(needed);
}

/** Highest task-read level the agent holds. */
export function taskReadLevel(granted: readonly string[]): "all" | "department" | "own" | "none" {
  if (granted.includes("tasks:read:all")) return "all";
  if (granted.includes("tasks:read:department")) return "department";
  if (granted.includes("tasks:read:own")) return "own";
  return "none";
}

export function taskWriteLevel(granted: readonly string[]): "all" | "department" | "own" | "none" {
  if (granted.includes("tasks:write:all")) return "all";
  if (granted.includes("tasks:write:department")) return "department";
  if (granted.includes("tasks:write:own")) return "own";
  return "none";
}

/* ── Human roles (RBAC) ─────────────────────────────────────────────── */

export type UserRole = "ceo" | "viewer";

const ROLE_PERMISSIONS: Record<UserRole, readonly string[]> = {
  ceo: ["*"],
  viewer: ["dashboard:view", "office:view", "org:view", "tasks:view", "activity:view"],
};

export type UserPermission =
  | "dashboard:view"
  | "office:view"
  | "org:view"
  | "tasks:view"
  | "tasks:manage"
  | "chat:use"
  | "approvals:decide"
  | "integrations:manage"
  | "activity:view"
  | "audit:view"
  | "simulation:control";

export function roleCan(role: string, permission: UserPermission): boolean {
  const perms = ROLE_PERMISSIONS[role as UserRole];
  if (!perms) return false;
  return perms.includes("*") || perms.includes(permission);
}
