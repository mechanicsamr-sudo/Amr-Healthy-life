import type { NextConfig } from "next";

import path from "node:path";

const nextConfig: NextConfig = {
  turbopack: { root: path.join(__dirname) },
  // Do not write AGENTS.md into the project on `next dev`.
  agentRules: false,
  // PGlite ships WASM + data files; keep it (and pg) out of the server bundle.
  serverExternalPackages: ["@electric-sql/pglite", "pg"],
  poweredByHeader: false,
  // SQL migrations are read from ./drizzle at runtime: ship them with every server function (Vercel).
  outputFileTracingIncludes: { "/**/*": ["./drizzle/**/*"] },
  // Allow opening the dev server from a phone/tablet on the same Wi-Fi
  // (http://<computer-LAN-IP>:3100). Private LAN ranges only; add others via DEV_ORIGINS.
  allowedDevOrigins: [
    "192.168.*.*",
    "10.*.*.*",
    "172.*.*.*",
    ...(process.env.DEV_ORIGINS ? process.env.DEV_ORIGINS.split(",").map((s) => s.trim()) : []),
  ],
  async headers() {
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-Frame-Options", value: "DENY" },
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=()" },
        ],
      },
    ];
  },
};

export default nextConfig;
