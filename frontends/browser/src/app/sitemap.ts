import type { MetadataRoute } from "next";
import { SITE_ORIGIN } from "@/lib/nav";

export default function sitemap(): MetadataRoute.Sitemap {
  const siteUpdated = new Date("2026-11-28T00:00:00Z");
  return [
    {
      url: `${SITE_ORIGIN}/`,
      lastModified: siteUpdated,
      changeFrequency: "weekly",
      priority: 1,
    },
    {
      url: `${SITE_ORIGIN}/android`,
      lastModified: siteUpdated,
      changeFrequency: "monthly",
      priority: 0.8,
    },
    {
      url: `${SITE_ORIGIN}/help`,
      lastModified: siteUpdated,
      changeFrequency: "monthly",
      priority: 0.7,
    },
    {
      url: `${SITE_ORIGIN}/privacy`,
      lastModified: new Date("2026-11-24T00:00:00Z"),
      changeFrequency: "yearly",
      priority: 0.4,
    },
    {
      url: `${SITE_ORIGIN}/terms`,
      lastModified: new Date("2026-11-25T00:00:00Z"),
      changeFrequency: "yearly",
      priority: 0.4,
    },
  ];
}
