"use client";

// Everything the log-in / sign-up flow knows and does, apart from how it
// looks: the mode and step, the server calls, and what each press does.
// AuthFlow (auth-flow.tsx) renders it; the decisions that can be unit tested
// are plain functions in lib/auth-flow.ts.

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import {
  useEffect,
  useMemo,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import { ApiError, api } from "@/lib/api";
import { motionReduced } from "@/lib/appearance";
import {
  type AuthMode,
  credentialProblem,
  type FlowView,
  flowAnnouncement,
  MODE_PAGES,
} from "@/lib/auth-flow";
import { broadcastAuthEvent, takePrefillEmail } from "@/lib/auth-sync";
import { useHydrated } from "@/lib/browser";
import {
  isPerIpCooldown,
  useDeadlineCountdown,
  useRateLimitCooldown,
} from "@/lib/cooldown";
import { safeRedirect } from "@/lib/redirect";
import { checkServer, recheckServer } from "@/lib/startup";
import { nextFrame } from "@/lib/utils";

/** Seconds before "Send it again" may be pressed again (matches server 1-minute cooldown). */
const RESEND_WAIT_SECONDS = 60;

/** How long the tick shows on the button before Today opens. */
const LOGGED_IN_PAUSE_MS = 520;

export function useAuthFlow(initialMode: AuthMode) {
  const router = useRouter();
  const client = useQueryClient();
  const hydrated = useHydrated();

  // ---------------------------------------------------------- the address bar
  const params = useSearchParams();
  /** Arrived from Settings after deleting the account (`/login?deleted`). */
  const justDeleted = params.has("deleted");
  /** Explicitly switching accounts (`/login?switch=1`). */
  const switchingAccount = params.has("switch");
  /** Where to go once logged in: a same-site path only (lib/redirect.ts). */
  const redirectTarget = safeRedirect(
    params.get("next") ?? params.get("redirect"),
    "/",
  );

  // ---------------------------------------------------------- state
  const [chosenMode, setMode] = useState<AuthMode>(initialMode);
  /** Mode switches so far: the toggle's pill stretches on each one. */
  const [switches, setSwitches] = useState(0);
  const [view, setView] = useState<FlowView>({ kind: "form" });
  const [capsLock, setCapsLock] = useState(false);
  const [emailError, setEmailError] = useState<string | null>(null);
  const [passwordError, setPasswordError] = useState<string | null>(null);
  /** The address typed last, put back in the box when coming back to the form. */
  const [savedEmail, setSavedEmail] = useState("");
  const [switchOutError, setSwitchOutError] = useState<string | null>(null);
  const resendWait = useCountdown();

  // The inputs are uncontrolled and read on submit, so anything typed or
  // filled in by a password manager before hydration is kept.
  const emailRef = useRef<HTMLInputElement>(null);
  const passwordRef = useRef<HTMLInputElement>(null);
  const nameRef = useRef<HTMLInputElement>(null);
  const navTimerRef = useRef<number | null>(null);

  /** Whether this server takes sign-ups and can send email. */
  const features = useQuery({
    queryKey: ["features"],
    queryFn: api.features,
    staleTime: 60_000,
  });
  /** Check if a browser session is already active on /signup or /login?switch=1. */
  const existingSession = useQuery({
    queryKey: ["me-optional"],
    queryFn: api.me,
    enabled: hydrated && (initialMode === "signup" || switchingAccount),
    retry: false,
    staleTime: 0,
    meta: { skipAuthRedirect: true },
  });
  const server = useServerCheck();
  const canSignUp = features.data?.signup !== false;
  /** /signup on a server that takes no sign-ups shows the log-in form. */
  const mode: AuthMode = canSignUp ? chosenMode : "login";

  // Pre-fill confirmed email passed via read-once sessionStorage (e.g. from /verify-email).
  useEffect(() => {
    const prefill = takePrefillEmail();
    if (!prefill) return;
    if (emailRef.current && !emailRef.current.value) {
      emailRef.current.value = prefill;
    }
  }, []);

  // Put the cursor in the email box once the page has painted, unless the
  // person is already typing somewhere (a quick typist
  // or a password manager would otherwise end up in the wrong box), and not
  // on touch screens, where it would pop the keyboard up.
  useEffect(
    () =>
      nextFrame(() => {
        if (view.kind !== "form") return;
        const active = document.activeElement;
        if (active && active !== document.body) return;
        if (window.matchMedia("(pointer: fine)").matches) {
          emailRef.current?.focus({ preventScroll: true });
        }
      }),
    [view.kind],
  );

  // A move to Today still waiting when the page goes away is dropped.
  useEffect(
    () => () => {
      if (navTimerRef.current !== null) {
        window.clearTimeout(navTimerRef.current);
      }
    },
    [],
  );

  /** Opens the page asked for, once the button's tick has shown. */
  const openApp = () => {
    const open = () =>
      router.replace(redirectTarget, { transitionTypes: ["tab"] });
    if (motionReduced()) {
      open();
      return;
    }
    navTimerRef.current = window.setTimeout(open, LOGGED_IN_PAUSE_MS);
  };

  // ---------------------------------------------------------- server calls
  const login = useMutation({
    mutationFn: ({ email, password }: { email: string; password: string }) =>
      api.login(email, password),
    onSuccess: (data, { email }) => {
      // Nothing cached from before may leak into the new session.
      client.clear();
      client.setQueryData(["me"], data.user);
      broadcastAuthEvent({ kind: "login", userId: data.user.id });
      setView({ kind: "ready", email });
      openApp();
    },
    onError: (error) => {
      // An unconfirmed address isn't a mistake in the form: it gets its own
      // note ("Send a new link").
      if (isUnverified(error)) return;
      passwordRef.current?.focus();
      passwordRef.current?.select();
    },
  });

  const signUp = useMutation({
    mutationFn: (account: { email: string; password: string; name: string }) =>
      api.signUp(account.email, account.password, account.name),
    onSuccess: (_, { email }) => {
      setSavedEmail(email);
      resendWait.start(RESEND_WAIT_SECONDS);
      setView({ kind: "verify-link", email });
    },
  });

  const resendVerify = useMutation({
    mutationFn: (email: string) => api.resendVerification(email),
    onSuccess: () => resendWait.start(RESEND_WAIT_SECONDS),
    onError: (error) => {
      if (
        error instanceof ApiError &&
        error.status === 429 &&
        error.retryAfter
      ) {
        resendWait.start(error.retryAfter);
      }
    },
  });

  const switchOut = useMutation({
    mutationFn: api.logout,
    onSuccess: () => {
      setSwitchOutError(null);
      client.clear();
      broadcastAuthEvent({ kind: "logout" });
      const target =
        initialMode === "signup"
          ? "/signup"
          : redirectTarget === "/"
            ? "/login"
            : `/login?next=${encodeURIComponent(redirectTarget)}`;
      window.location.replace(target);
    },
    onError: (error) => {
      if (error instanceof ApiError && error.status === 401) {
        client.clear();
        broadcastAuthEvent({ kind: "logout" });
        void client.invalidateQueries({ queryKey: ["me-optional"] });
        return;
      }
      setSwitchOutError(
        error instanceof Error
          ? error.message
          : "Could not sign out right now. Try again.",
      );
    },
  });

  const loginCooldown = useRateLimitCooldown(login.error);
  const signupCooldown = useRateLimitCooldown(signUp.error, {
    storageKey: "hp-signup-wait-until",
  });
  const activeCooldown = mode === "signup" ? signupCooldown : loginCooldown;

  // ---------------------------------------------------------- actions

  /** Sign up ↔ log in, in place: the address bar and tab title follow. */
  const switchMode = (next: AuthMode) => {
    if (next === mode) return;
    setMode(next);
    setSwitches((n) => n + 1);
    setEmailError(null);
    setPasswordError(null);
    login.reset();
    signUp.reset();
    resendVerify.reset();
    const page = MODE_PAGES[next];
    const target =
      redirectTarget === "/"
        ? page.path
        : `${page.path}?next=${encodeURIComponent(redirectTarget)}`;
    if (`${window.location.pathname}${window.location.search}` !== target) {
      window.history.replaceState(null, "", target);
    }
    document.title = page.title;
  };

  /** Typing again clears what was wrong before (except active per-IP cooldowns). */
  const clearErrors = () => {
    if (emailError) setEmailError(null);
    if (passwordError) setPasswordError(null);
    if (
      login.isError &&
      (!loginCooldown.active ||
        !loginCooldown.baseMessage ||
        !isPerIpCooldown(loginCooldown.baseMessage))
    ) {
      login.reset();
    }
    if (
      signUp.isError &&
      (!signupCooldown.active ||
        !signupCooldown.baseMessage ||
        !isPerIpCooldown(signupCooldown.baseMessage))
    ) {
      signUp.reset();
    }
  };

  const busy = login.isPending || signUp.isPending;

  const submit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    // One request at a time; nothing more once logged in or cooling down.
    if (busy || login.isSuccess || activeCooldown.active) return;
    const email = (emailRef.current?.value ?? "").trim();
    const password = passwordRef.current?.value ?? "";
    const name = (nameRef.current?.value ?? "").trim();

    const problem = credentialProblem(mode, email, password);
    if (problem) {
      const [show, box] =
        problem.field === "email"
          ? [setEmailError, emailRef]
          : [setPasswordError, passwordRef];
      show(problem.message);
      box.current?.focus();
      return;
    }

    setSavedEmail(email);
    setEmailError(null);
    setPasswordError(null);
    if (mode === "signup") signUp.mutate({ email, password, name });
    else login.mutate({ email, password });
  };

  const checkCapsLock = (event: React.KeyboardEvent) =>
    setCapsLock(event.getModifierState("CapsLock"));

  /** Back to the form from "Check your email". */
  const backToForm = () => {
    resendVerify.reset();
    setView({ kind: "form" });
  };

  // ---------------------------------------------------------- derived
  /** Right password, but the address isn't confirmed yet. */
  const unverified = mode === "login" && isUnverified(login.error);
  /** Sign-up with an email that already has a confirmed account. */
  const emailTaken = mode === "signup" && isEmailTaken(signUp.error);
  /** The server refused the log-in for a reason the form can fix. */
  const loginRefused = mode === "login" && login.isError && !unverified;

  return {
    mode,
    switches,
    view,
    announcement: flowAnnouncement({
      view,
      signingIn: login.isPending,
      signingUp: signUp.isPending,
    }),
    justDeleted,
    features: features.data,
    /** /signup was opened, but this server takes no sign-ups. */
    signupClosed: !canSignUp && chosenMode === "signup",
    canSignUp,
    server,
    // the form
    refs: { emailRef, passwordRef, nameRef },
    savedEmail,
    emailError,
    passwordError,
    capsLock,
    setCapsLock,
    checkCapsLock,
    clearErrors,
    submit,
    switchMode,
    login,
    signUp,
    unverified,
    emailTaken,
    loginRefused,
    busy,
    cooldownSeconds: activeCooldown.seconds,
    existingUser: existingSession.data ?? null,
    redirectTarget,
    switchOut,
    switchOutError,
    // "Check your email"
    resendVerify,
    resendWait: resendWait.seconds,
    backToForm,
  };
}

/** Everything AuthFlow's pieces need, as useAuthFlow returns it. */
export type AuthFlowState = ReturnType<typeof useAuthFlow>;

function isUnverified(error: unknown): boolean {
  return error instanceof ApiError && error.code === "email_unverified";
}

function isEmailTaken(error: unknown): boolean {
  return error instanceof ApiError && error.code === "email_taken";
}

// ---------------------------------------------------------------- small hooks

const never = () => () => {};

/**
 * The address bar's query (`?next=…`, `?deleted`). Read from `window` rather
 * than Next's useSearchParams, which would make the prerendered page wait.
 * It is "" while prerendered.
 */
function useSearchParams(): URLSearchParams {
  const search = useSyncExternalStore(
    never,
    () => window.location.search,
    () => "",
  );
  return useMemo(() => new URLSearchParams(search), [search]);
}

/**
 * Whether the server answers, asked once as the page opens, and again with
 * `recheck`.
 */
function useServerCheck() {
  const [ok, setOk] = useState(true);
  const [rechecking, setRechecking] = useState(false);
  useEffect(() => {
    let live = true;
    checkServer().then((answer) => {
      if (live) setOk(answer);
    });
    return () => {
      live = false;
    };
  }, []);
  const recheck = () => {
    setRechecking(true);
    recheckServer().then((answer) => {
      setOk(answer);
      setRechecking(false);
    });
  };
  return { ok, rechecking, recheck };
}

/** Seconds counting down to 0, once a second, from each `start`. */
export function useCountdown() {
  return useDeadlineCountdown();
}
