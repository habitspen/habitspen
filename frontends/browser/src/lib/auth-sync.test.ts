// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  broadcastAuthEvent,
  setPrefillEmail,
  subscribeAuthEvents,
  takePrefillEmail,
} from "./auth-sync";

describe("auth-sync prefill email", () => {
  beforeEach(() => {
    window.sessionStorage.clear();
  });

  it("stores and consumes the prefill email once", () => {
    setPrefillEmail("  test2@habitspen.com ");
    expect(takePrefillEmail()).toBe("test2@habitspen.com");
    expect(takePrefillEmail()).toBe("");
  });
});

describe("auth-sync cross-tab events", () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  it("delivers logout and login events via storage fallback without duplicates", () => {
    const received: unknown[] = [];
    const unsub = subscribeAuthEvents((ev) => received.push(ev));

    const payload = JSON.stringify({ kind: "login", userId: 42, at: 123456 });
    window.dispatchEvent(
      new StorageEvent("storage", { key: "hp-auth-sync", newValue: payload }),
    );
    window.dispatchEvent(
      new StorageEvent("storage", { key: "hp-auth-sync", newValue: payload }),
    );

    expect(received).toEqual([{ kind: "login", userId: 42, at: 123456 }]);
    unsub();
  });

  it("writes to localStorage when broadcasting", () => {
    const spy = vi.spyOn(Storage.prototype, "setItem");
    broadcastAuthEvent({ kind: "logout" });
    expect(spy).toHaveBeenCalledWith(
      "hp-auth-sync",
      expect.stringContaining('"kind":"logout"'),
    );
    spy.mockRestore();
  });
});
