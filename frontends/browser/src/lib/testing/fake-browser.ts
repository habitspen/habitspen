import { vi } from "vitest";

// A stand-in for the few parts of a browser the app's start-up code touches
// (<html>'s attributes, <meta name="theme-color">, localStorage, the address,
// media queries, window events), so that code can be tested in plain Node.

export interface FakeBrowserOptions {
  /** The page's address, e.g. "/login". */
  path?: string;
  /** The page's hostname, e.g. "habitspen.com" or "web.habitspen.com". */
  hostname?: string;
  /** What localStorage holds to begin with. */
  storage?: Record<string, string>;
  /** The device asks for less motion. */
  reducedMotion?: boolean;
  /** Reading localStorage throws, as it does when a browser blocks it. */
  storageBlocked?: boolean;
  /** Initial content of <meta name="theme-color">, if already in <head>. */
  metaThemeColor?: string;
}

export function fakeBrowser(options: FakeBrowserOptions = {}) {
  const attributes = new Map<string, string>();
  const style = new Map<string, string>();
  const storage = new Map(Object.entries(options.storage ?? {}));
  /** The type of every event sent to window, in order. */
  const events: string[] = [];
  const listeners = new Map<string, Set<(event: Event) => void>>();

  const metas = new Map<string, Map<string, string>>();
  const makeMetaNode = (attrs: Map<string, string>) => ({
    setAttribute: (name: string, value: string) => {
      attrs.set(name, value);
      if (name === "name") metas.set(value, attrs);
    },
    getAttribute: (name: string) => attrs.get(name) ?? null,
  });

  if (options.metaThemeColor !== undefined) {
    const attrs = new Map<string, string>([
      ["name", "theme-color"],
      ["content", options.metaThemeColor],
    ]);
    metas.set("theme-color", attrs);
  }

  const documentElement = {
    getAttribute: (name: string) => attributes.get(name) ?? null,
    setAttribute: (name: string, value: string) => {
      attributes.set(name, value);
    },
    removeAttribute: (name: string) => {
      attributes.delete(name);
    },
    hasAttribute: (name: string) => attributes.has(name),
    style: {
      setProperty: (name: string, value: string) => {
        style.set(name, value);
      },
    },
  };

  const head = {
    appendChild: (node: ReturnType<typeof makeMetaNode>) => {
      const name = node.getAttribute("name");
      if (name && !metas.has(name)) {
        const attrs = new Map<string, string>([["name", name]]);
        const content = node.getAttribute("content");
        if (content !== null) attrs.set("content", content);
        metas.set(name, attrs);
      }
      return node;
    },
  };

  const localStorage = {
    getItem: (key: string) => storage.get(key) ?? null,
    setItem: (key: string, value: string) => {
      storage.set(key, String(value));
    },
    removeItem: (key: string) => {
      storage.delete(key);
    },
  };

  const matchMedia = (query: string) => ({
    matches: query.includes("prefers-reduced-motion")
      ? !!options.reducedMotion
      : false,
    addEventListener: () => {},
    removeEventListener: () => {},
  });

  const loc = {
    pathname: options.path ?? "/",
    hostname: options.hostname ?? "web.habitspen.com",
    host: options.hostname ?? "web.habitspen.com",
  };

  const windowObj = {
    location: loc,
    get localStorage() {
      if (options.storageBlocked) throw new Error("Access is denied.");
      return localStorage;
    },
    matchMedia,
    setTimeout: (callback: () => void, ms?: number) => setTimeout(callback, ms),
    clearTimeout: (timer: ReturnType<typeof setTimeout>) => clearTimeout(timer),
    addEventListener: (type: string, listener: (event: Event) => void) => {
      if (!listeners.has(type)) listeners.set(type, new Set());
      listeners.get(type)!.add(listener);
    },
    removeEventListener: (type: string, listener: (event: Event) => void) => {
      listeners.get(type)?.delete(listener);
    },
    dispatchEvent: (event: Event) => {
      events.push(event.type);
      listeners.get(event.type)?.forEach((listener) => listener(event));
      return true;
    },
  };

  const documentObj = {
    documentElement,
    head,
    querySelector: (selector: string) => {
      const m = /^meta\[name="([^"]+)"\]$/.exec(selector);
      if (m) {
        const attrs = metas.get(m[1]);
        return attrs ? makeMetaNode(attrs) : null;
      }
      return null;
    },
    createElement: (tag: string) => {
      if (tag === "meta") return makeMetaNode(new Map());
      return makeMetaNode(new Map());
    },
  };

  vi.stubGlobal("document", documentObj);
  vi.stubGlobal("window", windowObj);
  vi.stubGlobal("location", loc);
  vi.stubGlobal("matchMedia", matchMedia);
  return {
    attributes,
    style,
    storage,
    events,
    get themeColor() {
      return metas.get("theme-color")?.get("content") ?? null;
    },
    setPath(path: string, hostname?: string) {
      loc.pathname = path;
      if (hostname !== undefined) {
        loc.hostname = hostname;
        loc.host = hostname;
      }
    },
  };
}
