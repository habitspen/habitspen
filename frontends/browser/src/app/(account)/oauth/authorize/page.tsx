import type { Metadata, Viewport } from "next";
import { Suspense } from "react";
import { OAuthAuthorize } from "@/components/auth/oauth-authorize";

export const metadata: Metadata = {
  title: "Authorize AI app",
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light dark",
};

export default function OAuthAuthorizePage() {
  return (
    <Suspense
      fallback={
        <div className="hp-oauth" role="status" aria-label="Loading">
          <div
            style={{
              height: 44,
              width: "70%",
              borderRadius: 16,
              background: "var(--hp-surface)",
            }}
          />
          <div
            style={{
              height: 220,
              borderRadius: 24,
              background: "var(--hp-surface)",
            }}
          />
        </div>
      }
    >
      <OAuthAuthorize />
    </Suspense>
  );
}
