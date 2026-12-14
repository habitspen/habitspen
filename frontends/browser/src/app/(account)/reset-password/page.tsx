"use client";

// A password reset by emailed link: links sent before 24 November 2026, when
// "Forgot password?" moved to a 6-digit code. It asks with a button first, so
// a mail program that opens links can't make the change.

import { useMutation } from "@tanstack/react-query";
import {
  NewPasswordForm,
  PasswordChanged,
} from "@/components/auth/new-password-form";
import {
  LinkChecking,
  LinkFailed,
  LinkGone,
  linkGone,
  useLink,
} from "@/components/link-page";
import { api } from "@/lib/api";

const AGAIN = { href: "/forgot-password", label: "Get a code instead" };

export default function ResetPasswordPage() {
  const link = useLink("reset");
  const reset = useMutation({
    mutationFn: (password: string) =>
      api.resetPassword(link.step === "ready" ? link.token : "", password),
  });

  if (link.step === "reading") return <LinkChecking title="New password" />;
  if (link.step === "gone" || linkGone(reset.error)) {
    return (
      <LinkGone
        message={link.step === "gone" ? link.message : reset.error?.message}
        again={AGAIN}
      />
    );
  }
  if (link.step === "failed") {
    return (
      <LinkFailed title="New password" error={link.error} retry={link.retry} />
    );
  }
  if (reset.isSuccess) return <PasswordChanged />;

  return (
    <NewPasswordForm
      email={link.link.email}
      busy={reset.isPending}
      error={reset.error}
      onSubmit={(password) => reset.mutate(password)}
      onEdit={() => {
        if (reset.isError) reset.reset();
      }}
    />
  );
}
