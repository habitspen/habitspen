import type { McpPermissions } from "./api";

export const DEFAULT_MCP_SERVER_URL = "https://web.habitspen.com/mcp";

export const DEFAULT_MCP_PERMISSIONS: McpPermissions = {
  can_log_habits: true,
  can_write_habits: true,
  can_read_journal: false,
  can_write_journal: false,
  can_archive_habits: false,
};

export interface McpPermissionMeta {
  key: keyof McpPermissions;
  label: string;
  caption?: string;
}

export const MCP_PERMISSION_META: readonly McpPermissionMeta[] = [
  { key: "can_log_habits", label: "Check / log habits" },
  {
    key: "can_write_habits",
    label: "Create / edit habits & routines",
    caption: "Up to 32 habits and 8 routines per batch",
  },
  {
    key: "can_read_journal",
    label: "Read journal entries",
    caption: "Off by default",
  },
  {
    key: "can_write_journal",
    label: "Write journal entries",
    caption: "Add new entries only · up to 3 per batch",
  },
  {
    key: "can_archive_habits",
    label: "Archive habits",
    caption: "Off by default",
  },
];

export type McpClientGuideId =
  "claude" | "chatgpt" | "cursor" | "antigravity" | "other";

export interface McpClientGuide {
  id: McpClientGuideId;
  label: string;
  summary: string;
  steps: readonly string[];
}

export const MCP_CLIENT_GUIDES: readonly McpClientGuide[] = [
  {
    id: "claude",
    label: "Claude",
    summary: "One-click OAuth sign-in in Claude Desktop or claude.ai.",
    steps: [
      "Open Claude Settings › Connectors (or Integrations) and choose Add custom connector.",
      "Paste the Server URL above (https://web.habitspen.com/mcp).",
      "Click Connect and choose Log in with Habits Pen to approve permissions.",
    ],
  },
  {
    id: "chatgpt",
    label: "ChatGPT",
    summary: "Connect via ChatGPT MCP / Developer mode with OAuth.",
    steps: [
      "Open ChatGPT Settings › Connectors and add a new MCP server.",
      "Enter https://web.habitspen.com/mcp as the server URL.",
      "Sign in with your Habits Pen account when prompted, or pass a Personal Access Key as a Bearer token.",
    ],
  },
  {
    id: "cursor",
    label: "Cursor",
    summary:
      "Add Habits Pen to Cursor MCP settings using OAuth or an Access key.",
    steps: [
      "Open Cursor Settings › Tools & MCP and add a new remote HTTP server.",
      "Set the server URL to https://web.habitspen.com/mcp.",
      "Complete Log in with Habits Pen OAuth, or set Authorization: Bearer <your key>.",
    ],
  },
  {
    id: "antigravity",
    label: "Antigravity",
    summary: "Connect Antigravity to your Habits Pen remote MCP server.",
    steps: [
      "Open Antigravity MCP configuration and add a Streamable HTTP server named habitspen.",
      "Point it to https://web.habitspen.com/mcp.",
      "Approve access with Log in with Habits Pen OAuth, or paste a Personal Access Key header.",
    ],
  },
  {
    id: "other",
    label: "Other MCP apps",
    summary: "Works with any Streamable HTTP MCP client.",
    steps: [
      "Use https://web.habitspen.com/mcp as the Streamable HTTP endpoint.",
      "If your app supports OAuth 2.1 + PKCE, sign in directly with Habits Pen.",
      "Otherwise create a Personal Access Key below and send it as Authorization: Bearer hp_pat_...",
    ],
  },
];
