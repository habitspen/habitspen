"use client";

import { useEffect } from "react";
import { HpMessage } from "@/components/hp";

// Shown inside the app's frame when a screen fails unexpectedly.
export default function Error({
  error,
  retry,
}: {
  error: unknown;
  retry: () => void;
}) {
  useEffect(() => {
    console.error(error);
  }, [error]);

  return (
    <div className="hp-apage">
      <HpMessage
        icon="info"
        title="Something went wrong"
        text="This screen couldn't be shown. Your data is safe. Try again, and if it keeps happening, reload the page."
      >
        <button
          type="button"
          className="hp-abtn hp-abtn--fill hp-press"
          onClick={() => retry()}
        >
          Try again
        </button>
      </HpMessage>
    </div>
  );
}
