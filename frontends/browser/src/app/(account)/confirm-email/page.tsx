"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import {
  AuthBottom,
  AuthMessage,
  AuthStep,
  Email,
  MainButton,
  MainLink,
  SecondaryLink,
} from "@/components/auth/controls";
import {
  LinkChecking,
  LinkFailed,
  LinkGone,
  linkGone,
  useLink,
} from "@/components/link-page";
import { api } from "@/lib/api";

// Opened from the email sent to a new address (Settings, "Change email"). It
// asks before changing anything, so a mail program that opens links to
// check them can't make the change.
export default function ConfirmEmailPage() {
  const link = useLink("email_change");
  const client = useQueryClient();
  const confirm = useMutation({
    mutationFn: () =>
      api.confirmEmailChange(link.step === "ready" ? link.token : ""),
    // A signed-in browser shows the new address from now on.
    onSuccess: () => client.invalidateQueries({ queryKey: ["me"] }),
  });

  if (link.step === "reading") return <LinkChecking title="New email" />;
  if (link.step === "gone" || linkGone(confirm.error)) {
    return (
      <LinkGone
        message={link.step === "gone" ? link.message : confirm.error?.message}
        again={{ href: "/settings", label: "Change it again in Settings" }}
      />
    );
  }
  if (link.step === "failed") {
    return (
      <LinkFailed title="New email" error={link.error} retry={link.retry} />
    );
  }

  if (confirm.isSuccess) {
    return (
      <AuthStep
        title="Email changed."
        subtitle={
          <>
            Your account now uses <Email>{confirm.data.email}</Email>. Log in
            with it from now on. Devices that are logged in stay logged in.
          </>
        }
      >
        <AuthBottom>
          <MainLink href="/" plain>
            Open Habits Pen
          </MainLink>
        </AuthBottom>
      </AuthStep>
    );
  }

  return (
    <AuthStep
      title="Confirm your new email."
      subtitle={
        <>
          The Habits Pen account <Email>{link.link.email}</Email> will use{" "}
          <Email>{link.link.new_email ?? ""}</Email> from now on.
        </>
      }
    >
      <AuthMessage error={confirm.error} />
      <AuthBottom>
        <MainButton
          type="button"
          busy={confirm.isPending}
          onClick={() => confirm.mutate()}
        >
          Confirm new email
        </MainButton>
        <SecondaryLink href="/" plain>
          Not now
        </SecondaryLink>
      </AuthBottom>
    </AuthStep>
  );
}
