import type { MetadataRoute } from "next";
import { SITE_ORIGIN } from "@/lib/nav";

export default function robots(): MetadataRoute.Robots {
  return {
    rules: [
      {
        userAgent: "*",
        allow: ["/", "/android", "/help", "/privacy", "/terms"],
        disallow: [
          "/api/",
          "/site",
          "/login",
          "/signup",
          "/forgot-password",
          "/verify-email",
          "/reset-password",
          "/confirm-email",
          "/delete-account",
          "/not-me",
          "/not-signed-up",
          "/today",
          "/habits",
          "/stats",
          "/settings",
        ],
      },
    ],
    sitemap: `${SITE_ORIGIN}/sitemap.xml`,
    host: SITE_ORIGIN,
  };
}
