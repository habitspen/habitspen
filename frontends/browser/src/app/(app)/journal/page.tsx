import type { Metadata, Viewport } from "next";
import { JournalScreen } from "@/components/journal/journal-screen";

export const metadata: Metadata = {
  title: "Journal",
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light",
};

export default function JournalPage() {
  return <JournalScreen />;
}
