/**
 * Company structure: departments and AI employees.
 * This is the single source of truth used to seed the database.
 * Office layout coordinates (x, z) are in metres on the 3D floor plan.
 */
import type { Scope } from "./permissions";

export interface DepartmentDef {
  id: string;
  name: string;
  description: string;
  color: string;
  /** Zone on the 3D floor: centre x/z and size w/d */
  zone: { x: number; z: number; w: number; d: number };
}

export interface AgentDef {
  id: string;
  name: string;
  title: string;
  departmentId: string;
  reportsTo: string; // "ceo" or agent id
  isManager: boolean;
  roleSummary: string;
  responsibilities: string[];
  permissions: Scope[];
  avatarColor: string;
  /** Desk position on the 3D floor */
  desk: { x: number; z: number; rot?: number };
  /** Activity templates used by the simulation engine */
  activities: string[];
}

export const DEPARTMENTS: DepartmentDef[] = [
  { id: "executive", name: "Executive Office", description: "CEO office and General Management (COO). Sets direction, coordinates all departments.", color: "#f59e0b", zone: { x: 0, z: -11, w: 14, d: 6 } },
  { id: "product", name: "Product Research", description: "Sources products from approved suppliers, tracks prices/availability and evaluates profitability.", color: "#10b981", zone: { x: -12, z: -2, w: 8, d: 7 } },
  { id: "marketing", name: "Marketing", description: "Campaigns, product content, social media posts and engagement reporting.", color: "#ec4899", zone: { x: 0, z: -2, w: 8, d: 7 } },
  { id: "sales", name: "Sales", description: "Customer inquiries, order processing, follow-ups and conversion tracking.", color: "#3b82f6", zone: { x: 12, z: -2, w: 8, d: 7 } },
  { id: "customer_service", name: "Customer Service", description: "WhatsApp inquiries, FAQs, notifications and escalation to the CEO.", color: "#06b6d4", zone: { x: -12, z: 8, w: 8, d: 7 } },
  { id: "finance", name: "Finance", description: "Revenue, expenses, margins, payments and financial reporting.", color: "#84cc16", zone: { x: 0, z: 8, w: 8, d: 7 } },
  { id: "hr", name: "Human Resources", description: "AI workforce management, performance and organisational structure.", color: "#a855f7", zone: { x: 12, z: 8, w: 8, d: 7 } },
  { id: "it", name: "IT & Integrations", description: "Application health, API integrations and technical incident reporting.", color: "#64748b", zone: { x: 20, z: -11, w: 7, d: 6 } },
];

/** Meeting room location in the office (used for "call to meeting"). */
export const MEETING_ROOM = { x: -15, z: -11, w: 9, d: 6 };
export const CEO_DESK = { x: 3.5, z: -12.2 };

const COMMON: Scope[] = ["tasks:read:own", "tasks:write:own", "activity:read", "approvals:request"];

export const AGENTS: AgentDef[] = [
  {
    id: "coo", name: "Omar Hassan", title: "General Manager / COO", departmentId: "executive", reportsTo: "ceo", isManager: true,
    roleSummary: "Supervises all departments, coordinates daily operations and delivers consolidated reports to the CEO.",
    responsibilities: ["Supervise all department managers", "Coordinate daily operations and priorities", "Escalate risks and decisions to the CEO", "Prepare consolidated daily/weekly reports", "Run cross-department meetings"],
    permissions: [...COMMON, "company:read", "tasks:read:all", "tasks:write:all", "orders:read", "products:read", "finance:read", "marketing:read", "hr:read", "it:read"],
    avatarColor: "#f59e0b", desk: { x: -3.5, z: -11 },
    activities: ["Reviewing department status reports", "Coordinating priorities with managers", "Preparing the daily consolidated report", "Checking pending approvals queue"],
  },
  {
    id: "product_mgr", name: "Nour Adel", title: "Product Research Manager", departmentId: "product", reportsTo: "coo", isManager: true,
    roleSummary: "Collects products from approved sources, monitors prices and availability, evaluates profitability and creates listings.",
    responsibilities: ["Collect products from approved sources only", "Monitor supplier prices and availability", "Evaluate profitability and suggest selling prices", "Detect duplicate products", "Create product listings"],
    permissions: [...COMMON, "tasks:read:department", "tasks:write:department", "products:read", "orders:read"],
    avatarColor: "#10b981", desk: { x: -12, z: -4 },
    activities: ["Reviewing supplier catalog updates", "Calculating margins for new products", "Checking for duplicate listings", "Comparing supplier prices"],
  },
  {
    id: "product_analyst", name: "Karim Fathy", title: "Sourcing Analyst", departmentId: "product", reportsTo: "product_mgr", isManager: false,
    roleSummary: "Extracts product names, descriptions, images and prices from approved catalogs.",
    responsibilities: ["Extract product data from uploaded catalogs", "Normalise names, categories and prices", "Flag missing product information"],
    permissions: [...COMMON, "products:read"],
    avatarColor: "#34d399", desk: { x: -13.5, z: -0.5 },
    activities: ["Extracting product data from a catalog", "Normalising product categories", "Flagging items with missing images"],
  },
  {
    id: "marketing_mgr", name: "Salma Youssef", title: "Marketing Manager", departmentId: "marketing", reportsTo: "coo", isManager: true,
    roleSummary: "Creates campaigns, product content and social posts; publishes only CEO-approved content.",
    responsibilities: ["Plan and run marketing campaigns", "Generate product descriptions and visuals", "Prepare Facebook/Instagram posts", "Publish approved content", "Report engagement and campaign results"],
    permissions: [...COMMON, "tasks:read:department", "tasks:write:department", "products:read", "marketing:read", "orders:read"],
    avatarColor: "#ec4899", desk: { x: 0, z: -4 },
    activities: ["Drafting a product campaign brief", "Reviewing post captions and hashtags", "Planning the weekly content calendar", "Analysing best-selling products for promotion"],
  },
  {
    id: "content_creator", name: "Mariam Said", title: "Content Creator", departmentId: "marketing", reportsTo: "marketing_mgr", isManager: false,
    roleSummary: "Writes captions, product descriptions and prepares product images.",
    responsibilities: ["Write captions and hashtags", "Write product descriptions", "Prepare product images for posts"],
    permissions: [...COMMON, "products:read"],
    avatarColor: "#f472b6", desk: { x: -1.5, z: -0.5 },
    activities: ["Writing captions for new products", "Preparing product image layouts", "Drafting Arabic/English descriptions"],
  },
  {
    id: "sales_mgr", name: "Youssef Kamal", title: "Sales Manager", departmentId: "sales", reportsTo: "coo", isManager: true,
    roleSummary: "Manages customer inquiries, processes orders, follows up with customers and monitors conversion.",
    responsibilities: ["Process and confirm orders", "Follow up with customers", "Monitor conversion rates", "Flag unusual orders for CEO approval"],
    permissions: [...COMMON, "tasks:read:department", "tasks:write:department", "orders:read", "products:read"],
    avatarColor: "#3b82f6", desk: { x: 12, z: -4 },
    activities: ["Reviewing today's orders", "Following up on pending confirmations", "Analysing conversion rate", "Checking unusual order patterns"],
  },
  {
    id: "sales_rep", name: "Hana Mostafa", title: "Sales Representative", departmentId: "sales", reportsTo: "sales_mgr", isManager: false,
    roleSummary: "Handles order follow-ups and customer confirmations.",
    responsibilities: ["Confirm order details with customers", "Update order statuses", "Log customer feedback"],
    permissions: [...COMMON, "orders:read", "products:read"],
    avatarColor: "#60a5fa", desk: { x: 10.5, z: -0.5 },
    activities: ["Confirming delivery addresses", "Updating order statuses", "Logging customer feedback"],
  },
  {
    id: "cs_mgr", name: "Laila Ibrahim", title: "Customer Service Manager", departmentId: "customer_service", reportsTo: "coo", isManager: true,
    roleSummary: "Handles WhatsApp inquiries, answers FAQs, sends notifications and escalates complex cases to the CEO.",
    responsibilities: ["Handle WhatsApp customer inquiries", "Maintain FAQ answers", "Send customer notifications", "Escalate complaints and unanswered questions to the CEO"],
    permissions: [...COMMON, "tasks:read:department", "tasks:write:department", "orders:read", "products:read"],
    avatarColor: "#06b6d4", desk: { x: -12, z: 6 },
    activities: ["Reviewing the FAQ knowledge base", "Preparing customer notification templates", "Reviewing escalated complaints", "Monitoring response times"],
  },
  {
    id: "cs_agent", name: "Ahmed Samir", title: "Support Agent", departmentId: "customer_service", reportsTo: "cs_mgr", isManager: false,
    roleSummary: "Answers routine customer questions about products, prices and delivery.",
    responsibilities: ["Answer routine questions", "Share product details and prices", "Collect customer information"],
    permissions: [...COMMON, "products:read", "orders:read"],
    avatarColor: "#22d3ee", desk: { x: -13.5, z: 9.5 },
    activities: ["Answering delivery-time questions", "Sharing product price lists", "Collecting customer addresses"],
  },
  {
    id: "finance_mgr", name: "Mona Farouk", title: "Finance Manager / Accountant", departmentId: "finance", reportsTo: "coo", isManager: true,
    roleSummary: "Tracks revenue and expenses, calculates margins, tracks payments and produces financial reports.",
    responsibilities: ["Track revenue and expenses", "Calculate profit margins", "Track orders, deposits and payments", "Generate financial reports", "Request approval for payments and refunds"],
    permissions: [...COMMON, "tasks:read:department", "tasks:write:department", "finance:read", "orders:read", "products:read"],
    avatarColor: "#84cc16", desk: { x: 0, z: 6 },
    activities: ["Reconciling today's payments", "Calculating monthly gross margin", "Reviewing delivery cost expenses", "Preparing the profit & loss summary"],
  },
  {
    id: "accountant", name: "Tarek Nabil", title: "Accountant", departmentId: "finance", reportsTo: "finance_mgr", isManager: false,
    roleSummary: "Records expenses and reconciles deposits and cash-on-delivery collections.",
    responsibilities: ["Record expenses", "Reconcile deposits and COD collections", "Prepare payment schedules"],
    permissions: [...COMMON, "finance:read", "orders:read"],
    avatarColor: "#a3e635", desk: { x: 1.5, z: 9.5 },
    activities: ["Reconciling COD collections", "Recording advertising expenses", "Checking deposit statuses"],
  },
  {
    id: "hr_mgr", name: "Dina Ashraf", title: "HR Manager", departmentId: "hr", reportsTo: "coo", isManager: true,
    roleSummary: "Manages AI employees, tracks tasks, performance and (simulated) attendance, maintains org structure.",
    responsibilities: ["Manage the AI workforce", "Track tasks and performance", "Track simulated attendance", "Maintain the organisational structure", "Report employee performance to the CEO"],
    permissions: [...COMMON, "hr:read", "tasks:read:all", "company:read"],
    avatarColor: "#a855f7", desk: { x: 12, z: 6 },
    activities: ["Reviewing employee performance scores", "Updating the org chart", "Preparing the weekly workforce report", "Checking overdue tasks per employee"],
  },
  {
    id: "it_mgr", name: "Sherif Mahmoud", title: "IT Manager", departmentId: "it", reportsTo: "coo", isManager: true,
    roleSummary: "Monitors application health, manages integrations and API connections, reports technical errors.",
    responsibilities: ["Monitor application health", "Manage integrations and API connections", "Report technical errors", "Protect credentials and access"],
    permissions: [...COMMON, "it:read", "tasks:read:department", "tasks:write:department"],
    avatarColor: "#94a3b8", desk: { x: 20, z: -11 },
    activities: ["Checking database health", "Reviewing integration statuses", "Scanning error logs", "Reviewing access audit logs"],
  },
];

export function agentDef(id: string) {
  return AGENTS.find((a) => a.id === id);
}
export function departmentDef(id: string) {
  return DEPARTMENTS.find((d) => d.id === id);
}
