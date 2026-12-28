import type { NextConfig } from "next";

// Where the FastAPI backend listens. The browser only ever talks to this
// Next.js server, which forwards /api/* there, so cookies stay same-origin.
const API_URL = process.env.API_URL ?? "http://127.0.0.1:8000";

const nextConfig: NextConfig = {
  // A self-contained server build, used by the Docker image.
  output: "standalone",
  // No "X-Powered-By: Next.js" header: it only tells visitors what runs the
  // site. The security headers come from nginx alone (deploy/nginx-habits.conf),
  // so nothing here may set them too, or they would be sent twice.
  poweredByHeader: false,
  // The development badge sits bottom-right: its usual corner, bottom-left,
  // is where the sidebar's fold button is.
  devIndicators: { position: "bottom-right" },
  cacheComponents: true,
  partialPrefetching: true,
  experimental: {
    // The largest import (backend/app/config.py, max_import_bytes) must pass
    // when this server forwards /api itself: in development and in the browser
    // tests. On the live server nginx sends /api straight to the API.
    proxyClientMaxBodySize: "16mb",
    // In development Next.js checks every page for "instant navigation",
    // i.e. whether its content can be prepared on the server ahead of a
    // click. This app's pages are deliberately browser-only (they depend on
    // the visitor's clock and signed-in data), so that check has nothing
    // useful to say here; limit it to pages that ask for it.
    instantInsights: { validationLevel: "manual-warning" },
  },
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async rewrites() {
    return [
      { source: "/api/:path*", destination: `${API_URL}/api/:path*` },
      { source: "/mcp", destination: `${API_URL}/mcp` },
      {
        source: "/.well-known/:path*",
        destination: `${API_URL}/.well-known/:path*`,
      },
    ];
  },
};

export default nextConfig;
