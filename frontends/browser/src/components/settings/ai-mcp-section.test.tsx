// @vitest-environment happy-dom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HpToaster } from "@/components/hp";
import { AiMcpSection } from "@/components/settings/ai-mcp-section";
import { api, type McpConnectionsResponse } from "@/lib/api";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

const cleanups: (() => void)[] = [];

function mount(node: ReactNode) {
  const container = document.createElement("div");
  document.body.appendChild(container);
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  let root: Root;
  act(() => {
    root = createRoot(container);
    root.render(
      <QueryClientProvider client={client}>
        <HpToaster />
        {node}
      </QueryClientProvider>,
    );
  });
  cleanups.push(() => {
    act(() => {
      root.unmount();
    });
    client.clear();
    container.remove();
  });
  return { container };
}

async function flush() {
  for (let i = 0; i < 4; i++) {
    await act(async () => {
      await new Promise((r) => setTimeout(r, 0));
    });
  }
}

const sampleResponse: McpConnectionsResponse = {
  server_url: "https://web.habitspen.com/mcp",
  max_connections: 20,
  connections: [
    {
      id: "conn-1",
      kind: "key",
      name: "Claude Desktop",
      client_id: null,
      token_prefix: "hp_pat_ab",
      permissions: {
        can_log_habits: true,
        can_write_habits: true,
        can_read_journal: false,
        can_write_journal: false,
        can_archive_habits: false,
      },
      created_at: new Date(2026, 11, 1, 10, 0).getTime(),
      last_used_at: null,
      last_ip: "",
      expires_at: null,
    },
  ],
};

beforeEach(() => {
  vi.restoreAllMocks();
});

afterEach(() => {
  while (cleanups.length > 0) cleanups.pop()?.();
});

describe("AiMcpSection", () => {
  it("renders server URL, copies it, and switches quick setup tabs", async () => {
    vi.spyOn(api, "mcpConnections").mockResolvedValue(sampleResponse);
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", {
      value: { writeText },
      configurable: true,
    });

    const { container } = mount(<AiMcpSection />);
    await flush();

    expect(container.textContent).toContain("https://web.habitspen.com/mcp");
    expect(container.textContent).toContain("Claude Desktop");
    expect(container.textContent).toContain("Always on");
    expect(container.textContent).toContain(
      "Permanent deletion is never allowed.",
    );

    const copyBtn = Array.from(container.querySelectorAll("button")).find((b) =>
      b.textContent?.includes("Copy URL"),
    );
    await act(async () => {
      copyBtn?.click();
    });
    expect(writeText).toHaveBeenCalledWith("https://web.habitspen.com/mcp");

    const cursorTab = Array.from(
      container.querySelectorAll('[role="tab"]'),
    ).find((t) => t.textContent?.trim() === "Cursor") as HTMLButtonElement;
    await act(async () => {
      cursorTab.click();
    });
    expect(container.textContent).toContain("Cursor Settings");
  });

  it("creates a personal access key and shows secret once", async () => {
    vi.spyOn(api, "mcpConnections").mockResolvedValue({
      ...sampleResponse,
      connections: [],
    });
    const createSpy = vi.spyOn(api, "createMcpKey").mockResolvedValue({
      connection: sampleResponse.connections[0],
      secret: "hp_pat_supersecret123",
    });

    const { container } = mount(<AiMcpSection />);
    await flush();

    const newBtn = Array.from(container.querySelectorAll("button")).find((b) =>
      b.textContent?.includes("New access key"),
    );
    await act(async () => {
      newBtn?.click();
    });

    const input = document.getElementById("mcp-key-name") as HTMLInputElement;
    await act(async () => {
      const setter = Object.getOwnPropertyDescriptor(
        HTMLInputElement.prototype,
        "value",
      )!.set!;
      setter.call(input, "My Key");
      input.dispatchEvent(new Event("input", { bubbles: true }));
    });

    const form = input.closest("form")!;
    await act(async () => {
      form.dispatchEvent(
        new Event("submit", { bubbles: true, cancelable: true }),
      );
    });
    await flush();

    expect(createSpy).toHaveBeenCalledWith({
      name: "My Key",
      permissions: {
        can_log_habits: true,
        can_write_habits: true,
        can_read_journal: false,
        can_write_journal: false,
        can_archive_habits: false,
      },
    });
    expect(document.body.textContent).toContain("hp_pat_supersecret123");
    expect(document.body.textContent).toContain(
      "won't be able to see it again",
    );
  });

  it("toggles permissions optimistically, rolls back on error, and revokes on confirm", async () => {
    vi.spyOn(api, "mcpConnections").mockResolvedValue(sampleResponse);
    const updateSpy = vi
      .spyOn(api, "updateMcpConnection")
      .mockRejectedValueOnce(new Error("Network failed"))
      .mockResolvedValueOnce({
        ...sampleResponse.connections[0],
        permissions: {
          ...sampleResponse.connections[0].permissions,
          can_write_journal: true,
        },
      });
    const revokeSpy = vi
      .spyOn(api, "revokeMcpConnection")
      .mockResolvedValue(undefined);

    const { container } = mount(<AiMcpSection />);
    await flush();

    const writeJournalSwitch = document.querySelector(
      '[aria-labelledby="mcp-conn-1-can_write_journal"]',
    ) as HTMLButtonElement;
    expect(writeJournalSwitch.getAttribute("aria-checked")).toBe("false");

    // Failed toggle rolls back
    await act(async () => {
      writeJournalSwitch.click();
    });
    await flush();
    expect(updateSpy).toHaveBeenCalledTimes(1);
    expect(writeJournalSwitch.getAttribute("aria-checked")).toBe("false");

    // Successful toggle
    await act(async () => {
      writeJournalSwitch.click();
    });
    await flush();
    expect(updateSpy).toHaveBeenCalledTimes(2);

    // Revoke flow
    const revokeBtn = container.querySelector(
      '[aria-label="Revoke Claude Desktop"]',
    ) as HTMLButtonElement;
    await act(async () => {
      revokeBtn.click();
    });
    const confirmBtn = Array.from(document.querySelectorAll("button")).find(
      (b) => b.textContent?.trim() === "Revoke access",
    );
    await act(async () => {
      confirmBtn?.click();
    });
    await flush();
    expect(revokeSpy).toHaveBeenCalledWith("conn-1");
  });
});
