import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  clearLinkToken,
  forgetLinkToken,
  subscribeLinkToken,
  takeLinkToken,
} from "./links";

function place(path: string, hash = "", search = "") {
  return { pathname: path, hash, search };
}

function history() {
  return { state: { kept: true }, replaceState: vi.fn() };
}

describe("takeLinkToken", () => {
  beforeEach(forgetLinkToken);

  it("takes the secret after # and clears it from the address bar", () => {
    const h = history();
    expect(takeLinkToken(place("/reset-password", "#abc_DEF-123"), h)).toBe(
      "abc_DEF-123",
    );
    expect(h.replaceState).toHaveBeenCalledWith(
      { kept: true },
      "",
      "/reset-password",
    );
  });

  it("keeps the query string when it clears the secret", () => {
    const h = history();
    takeLinkToken(place("/verify-email", "#tok", "?from=mail"), h);
    expect(h.replaceState).toHaveBeenCalledWith(
      expect.anything(),
      "",
      "/verify-email?from=mail",
    );
  });

  it("gives the same secret when asked again on the same page", () => {
    takeLinkToken(place("/verify-email", "#tok"), history());
    // The address bar no longer has it, as after the first call.
    expect(takeLinkToken(place("/verify-email"), history())).toBe("tok");
  });

  it("doesn't carry a secret over to another page", () => {
    takeLinkToken(place("/verify-email", "#tok"), history());
    expect(takeLinkToken(place("/delete-account"), history())).toBeNull();
  });

  it("is null without a secret", () => {
    const h = history();
    expect(takeLinkToken(place("/delete-account", "#"), h)).toBeNull();
    expect(h.replaceState).not.toHaveBeenCalled();
  });

  it("reads a secret that a mail program escaped", () => {
    expect(takeLinkToken(place("/x", "#a%2Db"), history())).toBe("a-b");
  });

  it("clears the kept token on Ask for a new link so /delete-account shows the request form", () => {
    const listener = vi.fn();
    const unsub = subscribeLinkToken(listener);
    expect(takeLinkToken(place("/delete-account", "#expired"), history())).toBe(
      "expired",
    );
    clearLinkToken();
    expect(listener).toHaveBeenCalledTimes(1);
    expect(takeLinkToken(place("/delete-account"), history())).toBeNull();
    unsub();
  });
});
