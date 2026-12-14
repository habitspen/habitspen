import { notFound } from "next/navigation";
import { Suspense } from "react";
import { DevUiPreview } from "./preview-client";

export default function DevUiPage() {
  if (process.env.NODE_ENV === "production") {
    notFound();
  }
  return (
    <Suspense fallback={null}>
      <DevUiPreview />
    </Suspense>
  );
}
