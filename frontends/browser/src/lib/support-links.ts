export interface SupportLink {
  id: "substack" | "patreon" | "github" | "bmac";
  label: string;
  description: string;
  href: string;
}

const DEFAULT_LINKS: Record<SupportLink["id"], string> = {
  substack: "https://habitspen.substack.com",
  patreon: "https://www.patreon.com/habitspen",
  github: "https://github.com/sponsors/habitspen",
  bmac: "https://buymeacoffee.com/habitspen",
};

export function getSupportLinks(): SupportLink[] {
  const env = process.env;
  const raw: SupportLink[] = [
    {
      id: "substack",
      label: "Substack",
      description:
        "Read release notes, habit design essays, and roadmap updates.",
      href: env.NEXT_PUBLIC_SUPPORT_SUBSTACK || DEFAULT_LINKS.substack,
    },
    {
      id: "patreon",
      label: "Patreon",
      description: "Back ongoing development with a monthly membership.",
      href: env.NEXT_PUBLIC_SUPPORT_PATREON || DEFAULT_LINKS.patreon,
    },
    {
      id: "github",
      label: "GitHub Sponsors",
      description: "Sponsor the open-source codebase directly on GitHub.",
      href: env.NEXT_PUBLIC_SUPPORT_GITHUB_SPONSORS || DEFAULT_LINKS.github,
    },
    {
      id: "bmac",
      label: "Buy Me a Coffee",
      description: "Leave a one-time tip if Habits Pen helped your routine.",
      href: env.NEXT_PUBLIC_SUPPORT_BMAC || DEFAULT_LINKS.bmac,
    },
  ];
  return raw.filter((item) => item.href.trim().length > 0);
}
