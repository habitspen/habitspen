import type { Metadata, Viewport } from "next";
import { HabitsScreen } from "@/components/habits/habits-screen";

export const metadata: Metadata = {
  title: "Tiles",
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light",
};

export default function HabitsPage() {
  return <HabitsScreen />;
}
