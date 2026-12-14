import type { Metadata } from "next";

// The page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "Secure your account" };

export default function NotMeLayout({ children }: LayoutProps<"/not-me">) {
  return children;
}
