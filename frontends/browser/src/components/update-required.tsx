"use client";

import { useEffect, useRef, useState } from "react";
import { HpMessage } from "@/components/hp";
import { makeOthersInert, trapTab } from "@/lib/modal";
import { OUTDATED_EVENT, UPDATE_REQUIRED } from "@/lib/version";

/**
 * Covers the app once the server says this page is out of date (426 from
 * any request, see lib/api.ts). The phone app shows the same words; on the
 * web, a reload is the update. It is a modal dialog: the rest of the page is
 * inert while it shows and Tab stays on it (Reload keeps the focus).
 */
export function UpdateRequired() {
  const [outdated, setOutdated] = useState(false);
  const cover = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const show = () => setOutdated(true);
    window.addEventListener(OUTDATED_EVENT, show);
    return () => window.removeEventListener(OUTDATED_EVENT, show);
  }, []);

  useEffect(() => {
    const dialog = cover.current;
    if (!outdated || !dialog) return;
    const restore = makeOthersInert(dialog);
    const onKey = (event: KeyboardEvent) => trapTab(event, dialog);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("keydown", onKey);
      restore();
    };
  }, [outdated]);

  if (!outdated) return null;
  return (
    <div
      ref={cover}
      role="alertdialog"
      aria-modal="true"
      aria-labelledby="update-required-title"
      className="hp-page hp-cover"
    >
      <div className="hp-cover__card">
        <HpMessage
          icon="refresh"
          level={2}
          titleId="update-required-title"
          title={UPDATE_REQUIRED.title}
          text={UPDATE_REQUIRED.message}
        >
          <button
            type="button"
            autoFocus
            className="hp-abtn hp-abtn--fill hp-press"
            onClick={() => window.location.reload()}
          >
            Reload
          </button>
        </HpMessage>
      </div>
    </div>
  );
}
