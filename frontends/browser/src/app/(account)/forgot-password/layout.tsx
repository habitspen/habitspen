import type { Metadata } from "next";

// The page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "Forgot password" };

export default function ForgotPasswordLayout({
  children,
}: LayoutProps<"/forgot-password">) {
  return children;
}
