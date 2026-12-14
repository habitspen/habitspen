import type { Metadata } from "next";

// The log-in page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "Log in" };

export default function LoginLayout({ children }: LayoutProps<"/login">) {
  return children;
}
