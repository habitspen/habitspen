// @vitest-environment happy-dom
import { act, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { OAuthAuthorize } from "@/components/auth/oauth-authorize";
import { api } from "@/lib/api";

(globalThis as Record<string, unknown>).IS_REACT_ACT_ENVIRONMENT = true;

vi.mock("next/link", () => ({
  default: ({
    href,
    children,
    ...rest
  }: {
    href: string;
    children: ReactNode;
    [k: string]: unknown;
  }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

let mockSearch = "";

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams(mockSearch),
}));

const cleanups: (() => void)[] = [];

function mount(node: ReactNode) {
  const container = document.createElement("div");
  document.body.appendChild(container);
  let root: Root;
  act(() => {
    root = createRoot(container);
    root.render(node);
  });
  cleanups.push(() => {
    act(() => {
      root.unmount();
    });
    container.remove();
  });
  return { container };
}

async function flush() {
  for (let i = 0; i < 6; i++) {
    await act(async () => {
      await new Promise((r) => setTimeout(r, 0));
    });
  }
}

const VALID_CHALLENGE = "a".repeat(43);

beforeEach(() => {
  vi.restoreAllMocks();
  mockSearch = `client_id=hp_client_1&redirect_uri=${encodeURIComponent("https://claude.ai/api/mcp/auth_callback")}&code_challenge=${VALID_CHALLENGE}&code_challenge_method=S256&response_type=code&state=xyz`;
});

afterEach(() => {
  while (cleanups.length > 0) cleanups.pop()?.();
  document.body.innerHTML = "";
});

describe("OAuthAuthorize", () => {
  it("refuses invalid or missing PKCE/redirect parameters", async () => {
    mockSearch = `client_id=hp_client_1&redirect_uri=https://claude.ai/cb&code_challenge=${VALID_CHALLENGE}&code_challenge_method=plain`;
    const onNavigate = vi.fn();
    const { container } = mount(<OAuthAuthorize onNavigate={onNavigate} />);
    await flush();

    expect(container.textContent).toContain("Connection refused");
    expect(container.textContent).toContain("S256");
    expect(onNavigate).not.toHaveBeenCalled();
  });

  it("handles Allow flow and redirects with authorization code", async () => {
    vi.spyOn(api, "me").mockResolvedValue({
      id: 1,
      email: "alex@example.com",
      display_name: "Alex",
    });
    vi.spyOn(api, "oauthClient").mockResolvedValue({
      client_id: "hp_client_1",
      client_name: "Claude",
      redirect_uri_valid: true,
    });
    const authSpy = vi.spyOn(api, "oauthAuthorize").mockResolvedValue({
      redirect_to:
        "https://claude.ai/api/mcp/auth_callback?code=hp_oc_123&state=xyz",
    });
    const onNavigate = vi.fn();

    const { container } = mount(<OAuthAuthorize onNavigate={onNavigate} />);
    await flush();

    expect(container.textContent).toContain("Connect Claude");
    expect(container.textContent).toContain("alex@example.com");
    expect(container.textContent).toContain("claude.ai");
    expect(container.textContent).toContain("Always on");
    expect(container.textContent).toContain(
      "Permanent deletion is never allowed.",
    );

    const allowBtn = Array.from(container.querySelectorAll("button")).find(
      (b) => b.textContent?.trim() === "Allow",
    );
    expect(allowBtn).toBeDefined();
    await act(async () => {
      allowBtn?.click();
    });
    await flush();

    expect(authSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        client_id: "hp_client_1",
        code_challenge_method: "S256",
        state: "xyz",
      }),
    );
    expect(onNavigate).toHaveBeenCalledWith(
      "https://claude.ai/api/mcp/auth_callback?code=hp_oc_123&state=xyz",
    );
  });

  it("handles Cancel flow and redirects with error=access_denied and state", async () => {
    vi.spyOn(api, "me").mockResolvedValue({
      id: 1,
      email: "alex@example.com",
      display_name: "Alex",
    });
    vi.spyOn(api, "oauthClient").mockResolvedValue({
      client_id: "hp_client_1",
      client_name: "Claude",
      redirect_uri_valid: true,
    });
    const onNavigate = vi.fn();

    const { container } = mount(<OAuthAuthorize onNavigate={onNavigate} />);
    await flush();

    const cancelBtn = Array.from(container.querySelectorAll("button")).find(
      (b) => b.textContent?.trim() === "Cancel",
    );
    await act(async () => {
      cancelBtn?.click();
    });

    expect(onNavigate).toHaveBeenCalledWith(
      "https://claude.ai/api/mcp/auth_callback?error=access_denied&state=xyz",
    );
  });
});
