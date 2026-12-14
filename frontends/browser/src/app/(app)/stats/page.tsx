import type { Metadata, Viewport } from "next";
import { StatsScreen } from "@/components/stats/stats-screen";

export const metadata: Metadata = {
  title: "Stats",
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light dark",
};

export default function StatsPage() {
  return <StatsScreen />;
}
