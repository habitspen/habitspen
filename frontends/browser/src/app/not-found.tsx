import type { Metadata, Viewport } from "next";
import { HpMessage } from "@/components/hp";
import { NotFoundCta } from "@/components/not-found-cta";

export const metadata: Metadata = {
  title: "Page not found",
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light",
};

export default function NotFound() {
  return (
    <main className="hp-page hp-msg-page">
      <HpMessage
        icon="globe"
        title="Page not found"
        text="There is nothing at this address."
      >
        <NotFoundCta />
      </HpMessage>
    </main>
  );
}
