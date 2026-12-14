import type { Metadata, Viewport } from "next";
import { HabitDetailScreen } from "@/components/habits/habit-detail-screen";

export const metadata: Metadata = {
  title: "Habit",
};

export const viewport: Viewport = {
  themeColor: "#ffffff",
  colorScheme: "light",
};

export default function HabitPage() {
  return <HabitDetailScreen />;
}
