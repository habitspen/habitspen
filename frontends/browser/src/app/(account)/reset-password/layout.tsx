import type { Metadata } from "next";

// The page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "New password" };

export default function ResetPasswordLayout({
  children,
}: LayoutProps<"/reset-password">) {
  return children;
}
