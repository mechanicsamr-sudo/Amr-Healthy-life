import type { Metadata, Viewport } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: { default: "AI Company HQ", template: "%s · AI Company HQ" },
  description: "Founder & CEO command center for an AI-operated e-commerce company.",
  robots: { index: false, follow: false },
  applicationName: "AI Company HQ",
  appleWebApp: { capable: true, title: "AI Company", statusBarStyle: "black-translucent" },
  icons: { icon: "/icon-192.png", apple: "/apple-touch-icon.png" },
};

export const viewport: Viewport = { themeColor: "#070b14", width: "device-width", initialScale: 1 };

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body className="min-h-screen font-sans">{children}</body>
    </html>
  );
}
