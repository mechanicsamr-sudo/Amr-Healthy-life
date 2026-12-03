import type { MetadataRoute } from "next";

/** Web app manifest: lets the CEO "Add to Home screen" on Android / iPhone and open the app full-screen. */
export default function manifest(): MetadataRoute.Manifest {
  return {
    name: "AI Company HQ",
    short_name: "AI Company",
    description: "Founder & CEO command center for an AI-operated e-commerce company.",
    start_url: "/",
    scope: "/",
    display: "standalone",
    orientation: "any",
    background_color: "#070b14",
    theme_color: "#070b14",
    icons: [
      { src: "/icon-192.png", sizes: "192x192", type: "image/png", purpose: "any" },
      { src: "/icon-512.png", sizes: "512x512", type: "image/png", purpose: "any" },
      { src: "/icon-maskable-512.png", sizes: "512x512", type: "image/png", purpose: "maskable" },
    ],
  };
}
