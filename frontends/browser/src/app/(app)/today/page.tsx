import type { Metadata, Viewport } from "next";
import { TodayScreen } from "@/components/today/today-screen";

export const metadata: Metadata = {
  title: "Today",
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light",
};

export default function TodayAliasPage() {
  return <TodayScreen />;
}
