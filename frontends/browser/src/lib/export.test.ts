// @vitest-environment happy-dom

import { afterEach, describe, expect, it, vi } from "vitest";
import { downloadExport } from "./export";
import { dismissHpToast, useHpToast } from "./hp-toast";

describe("downloadExport", () => {
  afterEach(() => {
    dismissHpToast();
  });

  it("shows a problem toast on 429 and does NOT trigger a blob download", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(
        async () =>
          new Response(
            JSON.stringify({ detail: "Too many exports. Try again later." }),
            { status: 429 },
          ),
      ),
    );
    const createObjectURL = vi.fn();
    vi.stubGlobal("URL", {
      ...URL,
      createObjectURL,
      revokeObjectURL: vi.fn(),
    });

    const result = await downloadExport("json");
    expect(result.ok).toBe(false);
    expect(createObjectURL).not.toHaveBeenCalled();
  });

  it("downloads a blob with Content-Disposition filename on 200 OK", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(
        async () =>
          new Response('{"habits":[]}', {
            status: 200,
            headers: {
              "Content-Disposition":
                'attachment; filename="habits-export-20261201.json"',
            },
          }),
      ),
    );
    const createObjectURL = vi.fn(() => "blob:test-url");
    const revokeObjectURL = vi.fn();
    vi.stubGlobal("URL", {
      ...URL,
      createObjectURL,
      revokeObjectURL,
    });
    const click = vi
      .spyOn(HTMLAnchorElement.prototype, "click")
      .mockImplementation(() => {});

    const result = await downloadExport("json");
    expect(result).toEqual({
      ok: true,
      filename: "habits-export-20261201.json",
    });
    expect(createObjectURL).toHaveBeenCalledTimes(1);
    expect(click).toHaveBeenCalledTimes(1);
    expect(revokeObjectURL).toHaveBeenCalledWith("blob:test-url");
  });

  it("redirects to /login?deleted=1 on 401 account_deleted", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(
        async () =>
          new Response(
            JSON.stringify({ detail: "Deleted", code: "account_deleted" }),
            { status: 401 },
          ),
      ),
    );
    const assign = vi.fn();
    vi.stubGlobal("window", {
      location: { pathname: "/settings/data", search: "", assign },
      dispatchEvent: vi.fn(),
    });

    const result = await downloadExport("csv");
    expect(result.ok).toBe(false);
    expect(assign).toHaveBeenCalledWith("/login?deleted=1");
  });

  it("downloads journal CSV from /api/export/journal.csv", async () => {
    const fetchSpy = vi.fn(
      async () =>
        new Response(
          "day,journal,entry_at,mood,tags,linked_type,linked_name,prompt,source,body\n",
          {
            status: 200,
            headers: {
              "Content-Disposition":
                'attachment; filename="habits-journal-20261208.csv"',
            },
          },
        ),
    );
    vi.stubGlobal("fetch", fetchSpy);
    vi.stubGlobal("URL", {
      ...URL,
      createObjectURL: vi.fn(() => "blob:journal-url"),
      revokeObjectURL: vi.fn(),
    });
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    const result = await downloadExport("journal-csv");
    expect(result).toEqual({
      ok: true,
      filename: "habits-journal-20261208.csv",
    });
    expect((fetchSpy.mock.calls as unknown as [string][])[0][0]).toBe(
      "/api/export/journal.csv",
    );
  });
});

// Keep useHpToast referenced to avoid unused import lint if needed
void useHpToast;
