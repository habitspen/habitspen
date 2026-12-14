import type { Metadata } from "next";

// The page itself runs in the browser, so its tab title is set here.
export const metadata: Metadata = { title: "Sign up" };

export default function SignUpLayout({ children }: LayoutProps<"/signup">) {
  return children;
}
