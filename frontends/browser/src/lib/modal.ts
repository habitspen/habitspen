// What every modal dialog needs: the rest of the page made inert (out of reach
// of the keyboard and screen readers), Tab kept inside, and a list of what
// can take focus. Shared by Sheet and Confirm (components/hp) and the "update
// required" cover (components/update-required.tsx).

/** Everything inside [root] that Tab can reach right now. */
export function getFocusable(root: HTMLElement): HTMLElement[] {
  const selector = [
    "button:not([disabled])",
    "a[href]",
    'input:not([disabled]):not([type="hidden"])',
    "select:not([disabled])",
    "textarea:not([disabled])",
    '[tabindex]:not([tabindex="-1"]):not([disabled])',
  ].join(",");
  return Array.from(root.querySelectorAll<HTMLElement>(selector)).filter(
    (el) => {
      if (el.hidden || el.getAttribute("aria-hidden") === "true") return false;
      if (el.closest('[inert], [aria-hidden="true"]')) return false;
      const style = getComputedStyle(el);
      return style.display !== "none" && style.visibility !== "hidden";
    },
  );
}

/**
 * Marks everything but [keep] inert: its siblings, and the siblings of each
 * of its ancestors up to <body> (for a dialog portalled straight to <body>,
 * that is every other child of <body>). Returns the function that undoes
 * exactly that; whatever was already inert stays as it was.
 */
export function makeOthersInert(keep: HTMLElement | null): () => void {
  const madeInert: HTMLElement[] = [];
  const mark = (el: Element) => {
    if (el instanceof HTMLElement && !el.inert) {
      el.inert = true;
      el.setAttribute("inert", "");
      madeInert.push(el);
    }
  };
  if (!keep) {
    for (const child of Array.from(document.body.children)) mark(child);
  }
  for (
    let node: HTMLElement | null = keep;
    node && node !== document.body && node.parentElement;
    node = node.parentElement
  ) {
    for (const sibling of Array.from(node.parentElement.children)) {
      if (sibling !== node) mark(sibling);
    }
  }
  return () => {
    for (const el of madeInert) {
      el.inert = false;
      el.removeAttribute("inert");
    }
  };
}

/** Keeps Tab and Shift+Tab inside [root] (call from a keydown handler). */
export function trapTab(event: KeyboardEvent, root: HTMLElement): void {
  if (event.key !== "Tab") return;
  const focusables = getFocusable(root);
  if (focusables.length === 0) {
    event.preventDefault();
    root.focus();
    return;
  }
  const first = focusables[0];
  const last = focusables[focusables.length - 1];
  const active = document.activeElement as HTMLElement | null;
  if (event.shiftKey) {
    if (active === first || !root.contains(active)) {
      event.preventDefault();
      last.focus();
    }
  } else if (active === last || !root.contains(active)) {
    event.preventDefault();
    first.focus();
  }
}
