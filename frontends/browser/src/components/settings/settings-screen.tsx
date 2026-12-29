"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { notFound, useParams, useSelectedLayoutSegment } from "next/navigation";
import {
  type ReactNode,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
} from "react";
import { EyeIcon } from "@/components/auth/icons";
import { Logo } from "@/components/brand/logo";
import { markSigningOut } from "@/components/providers";
import { AiMcpSection } from "@/components/settings/ai-mcp-section";
import { ImportModal } from "@/components/settings/import-modal";
import {
  HabitEditorSheet,
  RoutineEditorSheet,
} from "@/components/habits/editors";
import { Segmented, Sheet, Switch, useToast } from "@/components/hp";
import {
  type ActivityLook,
  activityAlarming,
  activityLook,
  activityPlace,
  activityWhen,
} from "@/lib/activity";
import { type ActivityItem, ApiError, api, type User } from "@/lib/api";
import { broadcastAuthEvent } from "@/lib/auth-sync";
import { formatCountdown, useRateLimitCooldown } from "@/lib/cooldown";
import {
  ACCENTS,
  type MotionChoice,
  motionReduced,
  selectTheme,
  setAccentChoice,
  setCelebrations,
  setMotionChoice,
  useAccentChoice,
  useActiveTheme,
  useCelebrations,
  useMotionChoice,
} from "@/lib/appearance";
import { useBrowserOnly } from "@/lib/browser";
import { timeAgo } from "@/lib/dates";
import { useToday } from "@/lib/use-today";
import { downloadExport, type ExportFormat } from "@/lib/export";
import { Icon, type IconName } from "@/lib/icons";
import {
  useActivity,
  useAllActivity,
  useCategories,
  useHabits,
  useMe,
  useSessions,
} from "@/lib/queries";
import {
  groupSummary,
  groupTitle,
  SETTINGS_GROUPS,
  type SettingsGroup,
  settingsGroup,
} from "@/lib/settings";
import {
  devicesHeading,
  devicesText,
  emailLooksWrong,
  emailValid,
  nameSaveable,
  passwordProblem,
  passwordReady,
  ringsList,
  sortedSessions,
  THEME_OPTIONS,
  themeLabel,
} from "@/lib/settings-view";
import { radioKeyHandler } from "@/lib/roving";
import { useBreakpoint } from "@/lib/use-breakpoint";
import { APP_VERSION } from "@/lib/version";

/**
 * Persistent shell for /settings and /settings/<group> in the Habits Pen design
 * (the handoff's components/settings/SettingsScreen.tsx, wired to the server):
 * - phone (< 1024px): /settings is "Settings." with the black profile card,
 *   the six group rows and the version line; a group opens as its own page
 *   that slides in, with a back arrow (the frame slides the bottom bar away).
 * - desktop: the six pill tabs (each its own address; /settings shows
 *   Account) over one white card of two-column rows.
 * - ultra-wide (>= 1800px): the group list on the left, the group in the
 *   middle, "At a glance" on the right.
 *
 * Rendered once by app/(app)/settings/layout.tsx so the header, pill tabs,
 * ultra-wide list and "At a glance" stay mounted across tab changes. ONE tree
 * for every size: every part is always rendered and app.css ("Settings") shows
 * the ones the size needs, so an open dialog survives the window crossing a
 * breakpoint (frontends/browser/AGENTS.md, "Mistakes").
 */
export function SettingsShell({ children }: { children: ReactNode }) {
  useBrowserOnly();
  const segment = useSelectedLayoutSegment();
  const group = segment === null ? null : settingsGroup(segment);
  const me = useMe();
  const bp = useBreakpoint();

  // Unknown /settings/<slug>: let the child page's notFound() render on its own.
  if (segment !== null && group === null) {
    return <>{children}</>;
  }

  const shown: SettingsGroup = group ?? "account";
  const name = me.data?.display_name ?? "";
  const email = me.data?.email ?? "";
  // Account, Appearance and Notifications show no value in the list (the
  // owner, 12 Dec 2026): their details live on their own pages.
  const liveValues: Record<SettingsGroup, string> = {
    account: "",
    appearance: "",
    notifications: "",
    privacy: "",
    data: "Up to date",
    ai: "",
    about: APP_VERSION,
  };
  const subtitle = email;
  // The list marks the open group only where one shows beside it (ultra-wide)
  // or on a group's own page; the phone's list page has none open.
  const listCurrent = group !== null || bp !== "phone" ? shown : null;

  return (
    <div
      className="hp-apage hp-settings"
      data-view={group === null ? "list" : "group"}
    >
      <h1
        className="hp-h1 hp-settings__title"
        style={{ fontSize: "var(--hp-title)" }}
      >
        Settings<span className="hp-dot">.</span>
      </h1>

      {/* Phone, the list page: the account summary card. */}
      {me.data ? (
        <Link
          href="/settings/account"
          className="hp-profile-card hp-press hp-settings__profile"
          aria-label={`Account: ${name ? `${name}, ` : ""}${email}`}
        >
          <span
            className="hp-avatar"
            style={{
              width: 52,
              height: 52,
              fontSize: 20,
              fontWeight: 700,
              background: "var(--accent-avatar)",
              color: "#ffffff",
            }}
          >
            {initial(name || email)}
          </span>
          <span
            style={{
              flex: 1,
              minWidth: 0,
              display: "flex",
              flexDirection: "column",
              gap: 2,
            }}
          >
            <span
              className="hp-display"
              style={{
                fontSize: 18,
                fontWeight: 600,
                letterSpacing: -0.2,
                overflow: "hidden",
                textOverflow: "ellipsis",
                whiteSpace: "nowrap",
              }}
            >
              {name || email}
            </span>
            {subtitle && (
              <span
                className="hp-muted"
                style={{
                  fontSize: 14,
                  fontWeight: 500,
                  overflow: "hidden",
                  textOverflow: "ellipsis",
                  whiteSpace: "nowrap",
                }}
              >
                {subtitle}
              </span>
            )}
          </span>
          <Icon name="right" size={18} width={2.2} color="var(--mute)" />
        </Link>
      ) : (
        <div
          className="hp-settings__profile"
          aria-hidden="true"
          style={{
            height: 88,
            borderRadius: 24,
            background: "var(--card)",
          }}
        />
      )}

      {/* Phone, the 8-row grouped card; ultra-wide, the side list beside the group. */}
      <SettingsGroupList
        listCurrent={listCurrent}
        email={email}
        liveValues={liveValues}
      />

      {/* Desktop: the pill tabs with a gliding active indicator. */}
      <SettingsTabs shown={shown} />

      {children}

      <Glance />

      <p
        className="hp-muted hp-settings__version"
        style={{
          margin: 0,
          textAlign: "center",
          fontSize: 14,
          fontWeight: 500,
        }}
      >
        Habits Pen for the web · version {APP_VERSION}
      </p>
    </div>
  );
}

/**
 * The active Settings group: its own page on a phone (slides in), the card on
 * a computer. Keyed by group so moving to another group replays the entrance.
 */
export function SettingsGroupPanel({ group }: { group: SettingsGroup }) {
  useBrowserOnly();
  return (
    <div className="hp-settings__group" key={group}>
      <div className="hp-settings__head">
        <Link
          href="/settings"
          aria-label="Back to Settings"
          className="hp-back hp-press"
        >
          <Icon name="left" size={18} width={2.2} />
          <span>Settings</span>
        </Link>
        <h1
          className="hp-display"
          style={{
            margin: 0,
            fontSize: 40,
            fontWeight: 600,
            letterSpacing: -0.8,
            lineHeight: 1.05,
          }}
        >
          {groupTitle(group)}
          <span className="hp-dot">.</span>
        </h1>
      </div>
      <h2
        className="hp-display hp-settings__h2"
        style={{
          margin: "0 4px",
          fontSize: 30,
          fontWeight: 600,
          letterSpacing: -0.8,
        }}
      >
        {groupTitle(group)}
        <span className="hp-dot">.</span>
      </h2>
      <div
        className="hp-box hp-setcard"
        role="region"
        aria-label={groupTitle(group)}
      >
        <GroupContent id={group} />
      </div>
    </div>
  );
}

/** /settings/<group>: the group the address names, or "Page not found". */
export function SettingsGroupPagePanel() {
  useBrowserOnly();
  const group = settingsGroup(useParams<{ group: string }>().group);
  if (!group) notFound();
  return <SettingsGroupPanel group={group} />;
}

interface PillBox {
  offset: number;
  size: number;
}

interface PillState {
  placed: boolean;
  target: PillBox | null;
}

/**
 * Position a gliding pill behind [el] along [axis].
 *
 * Only mutates the pill when the target box actually changes, so mount-only
 * ResizeObserver / font-ready callbacks never kill an in-flight CSS transition.
 */
function syncPill(
  nav: HTMLElement | null,
  pill: HTMLSpanElement | null,
  el: HTMLElement | undefined,
  axis: "x" | "y",
  state: PillState,
  animate: boolean,
) {
  if (!nav || !pill) return;
  if (!el) {
    state.placed = false;
    state.target = null;
    pill.style.opacity = "0";
    return;
  }
  const offset = axis === "x" ? el.offsetLeft : el.offsetTop;
  const size = axis === "x" ? el.offsetWidth : el.offsetHeight;
  if (size === 0) {
    // Hidden at this breakpoint (display: none): reset so the pill snaps into
    // place cleanly if the viewport later enters this breakpoint.
    state.placed = false;
    state.target = null;
    return;
  }
  const prev = state.target;
  if (state.placed && prev && prev.offset === offset && prev.size === size) {
    return;
  }
  const shouldAnimate = animate && state.placed && !motionReduced();
  state.placed = true;
  state.target = { offset, size };
  nav.dataset.pillReady = "true";

  const transform =
    axis === "x" ? `translateX(${offset}px)` : `translateY(${offset}px)`;
  const sizeProp = axis === "x" ? "width" : "height";

  if (!shouldAnimate) {
    pill.style.transition = "none";
    pill.style.opacity = "1";
    pill.style.transform = transform;
    pill.style[sizeProp] = `${size}px`;
    void pill.offsetWidth;
    pill.style.transition = "";
  } else {
    pill.style.opacity = "1";
    pill.style.transform = transform;
    pill.style[sizeProp] = `${size}px`;
  }
}

function isPlainNavClick(event: React.MouseEvent): boolean {
  return (
    event.button === 0 &&
    !event.metaKey &&
    !event.ctrlKey &&
    !event.shiftKey &&
    !event.altKey
  );
}

/** Desktop Settings header tabs with a smoothly gliding white pill. */
function SettingsTabs({ shown }: { shown: SettingsGroup }) {
  const [prevShown, setPrevShown] = useState(shown);
  const [pressed, setPressed] = useState<SettingsGroup | null>(null);
  if (prevShown !== shown) {
    setPrevShown(shown);
    if (pressed !== null) setPressed(null);
  }
  useEffect(() => {
    if (pressed === null) return;
    const t = window.setTimeout(() => setPressed(null), 1500);
    return () => window.clearTimeout(t);
  }, [pressed]);
  const active = pressed ?? shown;
  const activeRef = useRef<SettingsGroup>(active);
  const navRef = useRef<HTMLElement | null>(null);
  const pillRef = useRef<HTMLSpanElement | null>(null);
  const linksRef = useRef<Partial<Record<SettingsGroup, HTMLAnchorElement>>>(
    {},
  );
  const pillStateRef = useRef<PillState>({ placed: false, target: null });

  useLayoutEffect(() => {
    activeRef.current = active;
    syncPill(
      navRef.current,
      pillRef.current,
      linksRef.current[active],
      "x",
      pillStateRef.current,
      true,
    );

    const nav = navRef.current;
    const el = linksRef.current[active];
    if (
      nav &&
      el &&
      el.offsetWidth > 0 &&
      nav.scrollWidth > nav.clientWidth + 1
    ) {
      const pad = 5;
      const leftEdge = el.offsetLeft - pad;
      const rightEdge = el.offsetLeft + el.offsetWidth + pad;
      if (leftEdge < nav.scrollLeft) {
        nav.scrollTo({
          left: leftEdge,
          behavior: motionReduced() ? "auto" : "smooth",
        });
      } else if (rightEdge > nav.scrollLeft + nav.clientWidth) {
        nav.scrollTo({
          left: rightEdge - nav.clientWidth,
          behavior: motionReduced() ? "auto" : "smooth",
        });
      }
    }
  }, [active]);

  useLayoutEffect(() => {
    const nav = navRef.current;
    if (!nav) return;
    const state = pillStateRef.current;
    const remeasure = () =>
      syncPill(
        navRef.current,
        pillRef.current,
        linksRef.current[activeRef.current],
        "x",
        state,
        false,
      );
    const ro = new ResizeObserver(remeasure);
    ro.observe(nav);
    let cancelled = false;
    document.fonts?.ready.then(() => {
      if (!cancelled) remeasure();
    });
    return () => {
      cancelled = true;
      ro.disconnect();
      // Reset when Settings leaves the screen (or hides inside Activity) so
      // returning to Settings later snaps directly to the open tab.
      state.placed = false;
      state.target = null;
    };
  }, []);

  return (
    <nav
      ref={navRef}
      aria-label="Settings sections"
      className="hp-tabs hp-scroll hp-settings__tabs"
    >
      <span ref={pillRef} className="hp-tabs__pill" aria-hidden="true" />
      {SETTINGS_GROUPS.map((g) => {
        const on = g.slug === active;
        return (
          <Link
            key={g.slug}
            ref={(node) => {
              if (node) linksRef.current[g.slug] = node;
              else delete linksRef.current[g.slug];
            }}
            href={`/settings/${g.slug}`}
            aria-current={on ? "page" : undefined}
            className="hp-press"
            onClick={(event) => {
              if (isPlainNavClick(event)) {
                setPressed(g.slug === shown ? null : g.slug);
              }
            }}
          >
            {g.title}
          </Link>
        );
      })}
    </nav>
  );
}

/** Phone 8-row grouped card + ultra-wide side list with a gliding highlight pill. */
function SettingsGroupList({
  listCurrent,
  email,
  liveValues,
}: {
  listCurrent: SettingsGroup | null;
  email: string;
  liveValues: Record<SettingsGroup, string>;
}) {
  const [prevCurrent, setPrevCurrent] = useState(listCurrent);
  const [pressed, setPressed] = useState<SettingsGroup | null>(null);
  if (prevCurrent !== listCurrent) {
    setPrevCurrent(listCurrent);
    if (pressed !== null) setPressed(null);
  }
  useEffect(() => {
    if (pressed === null) return;
    const t = window.setTimeout(() => setPressed(null), 1500);
    return () => window.clearTimeout(t);
  }, [pressed]);
  const active = pressed ?? listCurrent;
  const activeRef = useRef<SettingsGroup | null>(active);
  const navRef = useRef<HTMLElement | null>(null);
  const pillRef = useRef<HTMLSpanElement | null>(null);
  const rowsRef = useRef<Partial<Record<SettingsGroup, HTMLAnchorElement>>>({});
  const pillStateRef = useRef<PillState>({ placed: false, target: null });

  useLayoutEffect(() => {
    activeRef.current = active;
    syncPill(
      navRef.current,
      pillRef.current,
      active ? rowsRef.current[active] : undefined,
      "y",
      pillStateRef.current,
      true,
    );
  }, [active]);

  useLayoutEffect(() => {
    const nav = navRef.current;
    if (!nav) return;
    const state = pillStateRef.current;
    const remeasure = () => {
      const current = activeRef.current;
      syncPill(
        navRef.current,
        pillRef.current,
        current ? rowsRef.current[current] : undefined,
        "y",
        state,
        false,
      );
    };
    const ro = new ResizeObserver(remeasure);
    ro.observe(nav);
    return () => {
      ro.disconnect();
      state.placed = false;
      state.target = null;
    };
  }, []);

  return (
    <nav
      ref={navRef}
      aria-label="Settings groups"
      className="hp-glist hp-settings__list"
    >
      <span ref={pillRef} className="hp-glist__pill" aria-hidden="true" />
      {SETTINGS_GROUPS.map((g) => {
        const val = liveValues[g.slug];
        return (
          <Link
            key={g.slug}
            data-group={g.slug}
            ref={(node) => {
              if (node) rowsRef.current[g.slug] = node;
              else delete rowsRef.current[g.slug];
            }}
            href={`/settings/${g.slug}`}
            aria-current={g.slug === active ? "page" : undefined}
            className="hp-glist__row hp-press"
            onClick={(event) => {
              if (isPlainNavClick(event)) {
                setPressed(g.slug === listCurrent ? null : g.slug);
              }
            }}
          >
            <span className="hp-glist__ico">
              <Icon
                name={g.icon}
                size={20}
                width={2.1}
                color="var(--hp-accent-text)"
              />
            </span>
            <span className="hp-glist__body">
              <span className="hp-glist__name">{g.title}</span>
              <span className="hp-muted hp-glist__summary">
                {groupSummary(g.slug, email, APP_VERSION)}
              </span>
            </span>
            {val && <span className="hp-muted hp-glist__val">{val}</span>}
            <span className="hp-glist__chev">
              <Icon name="right" size={18} width={2.2} color="var(--mute)" />
            </span>
          </Link>
        );
      })}
    </nav>
  );
}

const initial = (text: string) => text.trim().charAt(0).toUpperCase() || "?";

/** One setting: name + one sentence + control. Phone: stacked; >= 1024px: two columns. */
function Row({
  name,
  desc,
  children,
}: {
  name: string;
  desc?: ReactNode;
  children: ReactNode;
}) {
  return (
    <section className="hp-set">
      <div className="hp-set__text">
        <h3 className="hp-set__name">{name}</h3>
        {desc && <p className="hp-set__desc">{desc}</p>}
      </div>
      <div className="hp-set__ctl">{children}</div>
    </section>
  );
}

function Note({ icon, children }: { icon: IconName; children: ReactNode }) {
  return (
    <div className="hp-anote">
      <Icon
        name={icon}
        size={20}
        color="var(--hp-muted)"
        style={{ flex: "0 0 20px", marginTop: 1 }}
      />
      <span>{children}</span>
    </div>
  );
}

function Field({
  id,
  label,
  hint,
  type,
  ...input
}: {
  id: string;
  label: string;
  hint?: string;
} & React.InputHTMLAttributes<HTMLInputElement>) {
  const [shown, setShown] = useState(false);
  const isPassword = type === "password";
  return (
    <div className="hp-fld">
      <label htmlFor={id}>{label}</label>
      {isPassword ? (
        <div style={{ position: "relative" }}>
          <input
            id={id}
            className="hp-input"
            type={shown ? "text" : "password"}
            style={{ paddingRight: 48 }}
            {...input}
          />
          <button
            type="button"
            aria-label={shown ? "Hide password" : "Show password"}
            aria-pressed={shown}
            onClick={() => setShown((v) => !v)}
            style={{
              position: "absolute",
              right: 4,
              top: "50%",
              transform: "translateY(-50%)",
              width: 44,
              height: 44,
              display: "grid",
              placeItems: "center",
              border: 0,
              background: "transparent",
              cursor: "pointer",
              borderRadius: 12,
              color: "var(--hp-muted)",
            }}
          >
            <EyeIcon off={!shown} />
          </button>
        </div>
      ) : (
        <input id={id} className="hp-input" type={type} {...input} />
      )}
      {hint && <p className="hp-ahint">{hint}</p>}
    </div>
  );
}

/** Grey blocks while something loads (no spinner: the owner's choice). */
function Placeholder({ height }: { height: number }) {
  return (
    <div
      aria-hidden="true"
      style={{
        alignSelf: "stretch",
        height,
        borderRadius: 24,
        background: "var(--hp-surface)",
      }}
    />
  );
}

/** A request that failed: the reason in red, and Try again. */
function Failed({ error, retry }: { error: unknown; retry: () => void }) {
  return (
    <div
      style={{
        display: "flex",
        alignItems: "center",
        gap: 12,
        flexWrap: "wrap",
      }}
    >
      <p className="hp-err" role="alert">
        {problemText(error)}
      </p>
      <button
        type="button"
        className="hp-abtn hp-abtn--out hp-press"
        style={{ height: 44 }}
        onClick={retry}
      >
        Try again
      </button>
    </div>
  );
}

function problemText(error: unknown): string {
  return error instanceof Error ? error.message : "Something went wrong.";
}

function GroupContent({ id }: { id: SettingsGroup }) {
  switch (id) {
    case "account":
      return <Account />;
    case "appearance":
      return <Appearance />;
    case "notifications":
      return <Notifications />;
    case "privacy":
      return <Privacy />;
    case "data":
      return <Data />;
    case "ai":
      return <AiMcpSection />;
    case "about":
      return <About />;
  }
}

/* ───────────── Account ───────────── */

function Account() {
  const me = useMe();
  const [sheet, setSheet] = useState<"" | "email" | "delete">("");
  return (
    <>
      <Row
        name="Profile"
        desc="Your display name and the email address linked to your Habits Pen account."
      >
        {me.data ? (
          // Only once the account is here: a form seeded from data that
          // arrives later stays empty, and Save would blank the name.
          <Profile user={me.data} onChangeEmail={() => setSheet("email")} />
        ) : me.error ? (
          <Failed error={me.error} retry={() => void me.refetch()} />
        ) : (
          <Placeholder height={164} />
        )}
      </Row>
      <Row
        name="Password"
        desc="Update your password at any time. Changing it signs out every other device and disconnects AI apps and access keys."
      >
        <PasswordForm />
      </Row>
      <Row name="Sign out" desc="End your active session in this browser.">
        <SignOut />
      </Row>
      <Row
        name="Delete account"
        desc="Permanently remove your account, habits, logs and notes from Habits Pen."
      >
        <div className="hp-scard">
          <p
            style={{
              margin: 0,
              fontSize: 15,
              fontWeight: 500,
              lineHeight: 1.45,
            }}
          >
            Deletes your account, your habits, every log and note, and your
            sign-in history. It can’t be undone. Export your data first if you
            want a copy.
          </p>
          <button
            type="button"
            className="hp-abtn hp-abtn--red hp-press"
            style={{ alignSelf: "flex-start" }}
            onClick={() => setSheet("delete")}
          >
            Delete account
          </button>
        </div>
      </Row>
      <ChangeEmail
        open={sheet === "email"}
        onClose={() => setSheet("")}
        current={me.data?.email ?? ""}
      />
      <DeleteAccount open={sheet === "delete"} onClose={() => setSheet("")} />
    </>
  );
}

function Profile({
  user,
  onChangeEmail,
}: {
  user: User;
  onChangeEmail: () => void;
}) {
  const client = useQueryClient();
  const toast = useToast();
  const [draft, setDraft] = useState(user.display_name);
  const [lastSaved, setLastSaved] = useState(user.display_name);
  if (user.display_name !== lastSaved) {
    setLastSaved(user.display_name);
    if (draft === lastSaved) {
      setDraft(user.display_name);
    }
  }
  const save = useMutation({
    mutationFn: (name: string) => api.updateProfile(name),
    onSuccess: (saved: User) => {
      client.setQueryData(["me"], saved);
      setLastSaved(saved.display_name);
      setDraft(saved.display_name);
      toast("Name saved");
    },
  });
  const ok = nameSaveable(draft, user.display_name) && !save.isPending;
  return (
    <div className="hp-scard">
      <div
        style={{
          display: "flex",
          alignItems: "center",
          gap: 12,
          flexWrap: "wrap",
        }}
      >
        <span
          className="hp-avatar"
          style={{
            width: 52,
            height: 52,
            fontSize: 20,
            fontWeight: 700,
            background: "var(--accent-avatar)",
            color: "#ffffff",
          }}
        >
          {initial(user.display_name || user.email)}
        </span>
        <span
          style={{
            flex: 1,
            minWidth: 160,
            display: "flex",
            flexDirection: "column",
            gap: 2,
          }}
        >
          {user.display_name && (
            <span
              className="hp-display"
              style={{ fontSize: 22, fontWeight: 600, letterSpacing: -0.3 }}
            >
              {user.display_name}
            </span>
          )}
          <span
            className={user.display_name ? "hp-muted" : "hp-display"}
            style={
              user.display_name
                ? { fontSize: 14, fontWeight: 500, overflowWrap: "anywhere" }
                : { fontSize: 19, fontWeight: 600, overflowWrap: "anywhere" }
            }
          >
            {user.email}
          </span>
        </span>
        <button
          type="button"
          className="hp-abtn hp-abtn--out hp-press"
          onClick={onChangeEmail}
        >
          <Icon name="mail" size={18} />
          Change email
        </button>
      </div>
      <form
        className="hp-fld"
        onSubmit={(event) => {
          event.preventDefault();
          if (ok) save.mutate(draft.trim());
        }}
      >
        <label htmlFor="settings-name">Name</label>
        <div style={{ display: "flex", gap: 8, maxWidth: 520 }}>
          <input
            id="settings-name"
            className="hp-input"
            type="text"
            maxLength={100}
            autoComplete="name"
            value={draft}
            onChange={(event) => {
              save.reset();
              setDraft(event.target.value);
            }}
          />
          <button
            type="submit"
            aria-disabled={!ok}
            className={`hp-abtn hp-abtn--fill hp-press${ok ? "" : " is-off"}`}
            style={{ height: 52, borderRadius: 16 }}
          >
            Save
          </button>
        </div>
        {save.error && (
          <p className="hp-err" role="alert">
            {problemText(save.error)}
          </p>
        )}
      </form>
    </div>
  );
}

function PasswordForm() {
  const client = useQueryClient();
  const toast = useToast();
  const [pw, setPw] = useState({ a: "", b: "", c: "" });
  const [touched, setTouched] = useState({ b: false, c: false });
  const [submitted, setSubmitted] = useState(false);
  const change = useMutation({
    mutationFn: () => api.changePassword(pw.a, pw.b),
    onSuccess: () => {
      setPw({ a: "", b: "", c: "" });
      setTouched({ b: false, c: false });
      setSubmitted(false);
      toast(
        "Password changed. Other devices were signed out, AI apps disconnected.",
      );
      return Promise.all([
        client.invalidateQueries({ queryKey: ["sessions"] }),
        client.invalidateQueries({ queryKey: ["activity"] }),
        client.invalidateQueries({ queryKey: ["mcp-connections"] }),
      ]);
    },
  });
  const cooldown = useRateLimitCooldown(change.error);
  const busy = change.isPending;
  const showValidation = submitted || touched.b || touched.c;
  const problem = showValidation ? passwordProblem(pw.b, pw.c) : null;
  const ok = passwordReady(pw.a, pw.b, pw.c) && !busy && !cooldown.active;
  const edit = (patch: Partial<typeof pw>) => {
    change.reset();
    setPw({ ...pw, ...patch });
  };
  const error =
    problem ??
    (cooldown.active
      ? cooldown.liveMessage
      : change.error
        ? problemText(change.error)
        : null);
  return (
    <form
      className="hp-scard"
      onSubmit={(event) => {
        event.preventDefault();
        setSubmitted(true);
        if (ok) change.mutate();
      }}
    >
      <Field
        id="settings-pw-current"
        label="Current password"
        type="password"
        autoComplete="current-password"
        value={pw.a}
        onChange={(event) => edit({ a: event.target.value })}
      />
      <Field
        id="settings-pw-new"
        label="New password"
        hint="At least 8 characters."
        type="password"
        autoComplete="new-password"
        value={pw.b}
        onChange={(event) => edit({ b: event.target.value })}
        onBlur={() => setTouched((t) => ({ ...t, b: true }))}
      />
      <Field
        id="settings-pw-repeat"
        label="Repeat new password"
        type="password"
        autoComplete="new-password"
        value={pw.c}
        onChange={(event) => edit({ c: event.target.value })}
        onBlur={() => setTouched((t) => ({ ...t, c: true }))}
      />
      {error && (
        <p className="hp-err" role="alert">
          {error}
        </p>
      )}
      <button
        type="submit"
        aria-disabled={!ok}
        className={`hp-abtn hp-abtn--fill hp-press${ok || busy ? "" : " is-off"}`}
        style={{ alignSelf: "flex-start" }}
      >
        {busy && <span className="hp-aspinner" aria-hidden="true" />}
        {busy
          ? "Changing…"
          : cooldown.active
            ? `Try again in ${formatCountdown(cooldown.seconds)}`
            : "Change password"}
      </button>
    </form>
  );
}

function SignOut() {
  const toast = useToast();
  const leave = () => {
    markSigningOut();
    broadcastAuthEvent({ kind: "logout" });
    // Full page load drops everything held in memory; avoid client.clear()
    // here so active observers don't refetch 401 and race to ?next=.
    // eslint-disable-next-line @next/next/no-location-assign-relative-destination
    window.location.assign("/login");
  };
  const signOut = useMutation({
    mutationFn: api.logout,
    onSuccess: leave,
    onError: (error) => {
      if (error instanceof ApiError && error.status === 401) {
        leave();
        return;
      }
      toast(problemText(error) || "Could not sign out right now. Try again.");
    },
  });
  const busy = signOut.isPending || signOut.isSuccess;
  return (
    <button
      type="button"
      aria-disabled={busy}
      className="hp-abtn hp-abtn--red hp-press"
      onClick={() => {
        if (!busy) signOut.mutate();
      }}
    >
      {busy ? "Signing out…" : "Sign out"}
    </button>
  );
}

function ChangeEmail({
  open,
  onClose,
  current,
}: {
  open: boolean;
  onClose: () => void;
  current: string;
}) {
  const client = useQueryClient();
  const [prevOpen, setPrevOpen] = useState(open);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [touched, setTouched] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const change = useMutation({
    mutationFn: () => api.changeEmail(email.trim(), password),
    onSuccess: () => client.invalidateQueries({ queryKey: ["activity"] }),
  });
  const cooldown = useRateLimitCooldown(change.error);
  if (open !== prevOpen) {
    setPrevOpen(open);
    if (open) {
      setEmail("");
      setPassword("");
      setTouched(false);
      setSubmitted(false);
      change.reset();
    }
  }
  const busy = change.isPending;
  const sent = change.isSuccess;
  const ok =
    emailValid(email) && password.length > 0 && !busy && !cooldown.active;
  const close = () => {
    if (busy) return;
    onClose();
  };
  const title = sent ? "Check your new inbox" : "Change email";
  const showEmailError =
    emailLooksWrong(email) ||
    ((touched || submitted) && email.trim().length > 0 && !emailValid(email)) ||
    (submitted && !emailValid(email));
  const problem = showEmailError
    ? "That doesn’t look like an email address."
    : cooldown.active
      ? cooldown.liveMessage
      : change.error
        ? problemText(change.error)
        : null;
  return (
    <Sheet open={open} onClose={close} label={title}>
      <DialogHead title={title} onClose={close} />
      {!sent ? (
        <form
          style={{ display: "contents" }}
          noValidate
          onSubmit={(event) => {
            event.preventDefault();
            setSubmitted(true);
            if (ok) change.mutate();
          }}
        >
          <p className="hp-set__desc" style={{ margin: "-6px 0 0" }}>
            We’ll send a link to the new address. Your account keeps its current
            address until you open it.
          </p>
          <Field
            id="settings-new-email"
            label="New email"
            type="email"
            autoComplete="email"
            value={email}
            onChange={(event) => {
              change.reset();
              setEmail(event.target.value);
            }}
            onBlur={() => setTouched(true)}
          />
          <Field
            id="settings-email-password"
            label="Password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(event) => {
              change.reset();
              setPassword(event.target.value);
            }}
          />
          {problem && (
            <p className="hp-err" role="alert">
              {problem}
            </p>
          )}
          <button
            type="submit"
            aria-disabled={!ok}
            className={`hp-abtn hp-abtn--fill hp-abtn--block hp-press${ok || busy ? "" : " is-off"}`}
          >
            {busy && <span className="hp-aspinner" aria-hidden="true" />}
            {busy
              ? "Sending…"
              : cooldown.active
                ? `Try again in ${formatCountdown(cooldown.seconds)}`
                : "Send the link"}
          </button>
          <button
            type="button"
            className="hp-abtn hp-abtn--ghost hp-abtn--block"
            onClick={close}
          >
            Cancel
          </button>
        </form>
      ) : (
        <>
          <div
            style={{
              display: "flex",
              flexDirection: "column",
              alignItems: "center",
              gap: 12,
              textAlign: "center",
              padding: "6px 0",
              animation: "hp-popIn 0.4s var(--hp-ease-out) both",
            }}
          >
            <span className="hp-avatar" style={{ width: 64, height: 64 }}>
              <Icon name="mail" size={28} color="var(--hp-accent)" />
            </span>
            <p
              className="hp-muted"
              style={{
                margin: 0,
                fontSize: 16,
                fontWeight: 500,
                lineHeight: 1.5,
                overflowWrap: "anywhere",
              }}
            >
              We sent a link to{" "}
              <b style={{ color: "var(--hp-ink)" }}>{email.trim()}</b>. Open it
              within 24 hours to switch. Until then you log in with {current}.
            </p>
          </div>
          <button
            type="button"
            className="hp-abtn hp-abtn--fill hp-abtn--block hp-press"
            onClick={close}
          >
            Done
          </button>
        </>
      )}
    </Sheet>
  );
}

function DeleteAccount({
  open,
  onClose,
}: {
  open: boolean;
  onClose: () => void;
}) {
  const [prevOpen, setPrevOpen] = useState(open);
  const [password, setPassword] = useState("");
  const remove = useMutation({
    mutationFn: () => api.deleteAccount(password),
    onSuccess: () => {
      // A full page load (nothing kept in memory); the log-in page says the
      // account was deleted. Avoid client.clear() here so active observers
      // don't refetch 401 and race with window.location.assign.
      markSigningOut();
      broadcastAuthEvent({ kind: "logout" });
      // eslint-disable-next-line @next/next/no-location-assign-relative-destination
      window.location.assign("/login?deleted");
    },
  });
  const cooldown = useRateLimitCooldown(remove.error);
  if (open !== prevOpen) {
    setPrevOpen(open);
    if (open) {
      setPassword("");
      remove.reset();
    }
  }
  const busy = remove.isPending || remove.isSuccess;
  const ok = password.length > 0 && !busy && !cooldown.active;
  const close = () => {
    if (busy) return;
    onClose();
  };
  return (
    <Sheet open={open} onClose={close} label="Delete your account?">
      <DialogHead title="Delete your account?" onClose={close} />
      <form
        style={{ display: "contents" }}
        onSubmit={(event) => {
          event.preventDefault();
          if (ok) remove.mutate();
        }}
      >
        <p className="hp-set__desc" style={{ margin: "-6px 0 0" }}>
          Your account, habits, logs and notes are removed now. Copies in the
          server’s encrypted backups disappear within 32 days.
        </p>
        <Field
          id="settings-delete-password"
          label="Enter your password to confirm"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => {
            remove.reset();
            setPassword(event.target.value);
          }}
        />
        {remove.error && (
          <p className="hp-err" role="alert">
            {cooldown.active ? cooldown.liveMessage : problemText(remove.error)}
          </p>
        )}
        <button
          type="submit"
          aria-disabled={!ok}
          className={`hp-abtn hp-abtn--redfill hp-abtn--block hp-press${ok || busy ? "" : " is-off"}`}
        >
          {busy && <span className="hp-aspinner" aria-hidden="true" />}
          {busy
            ? "Deleting…"
            : cooldown.active
              ? `Try again in ${formatCountdown(cooldown.seconds)}`
              : "Delete my account"}
        </button>
        <button
          type="button"
          className="hp-abtn hp-abtn--ghost hp-abtn--block"
          onClick={close}
        >
          Keep my account
        </button>
      </form>
    </Sheet>
  );
}

function DialogHead({
  title,
  onClose,
}: {
  title: string;
  onClose: () => void;
}) {
  return (
    <div
      style={{
        display: "flex",
        alignItems: "center",
        justifyContent: "space-between",
        gap: 12,
      }}
    >
      <h2
        className="hp-display"
        style={{
          margin: 0,
          fontSize: 26,
          fontWeight: 600,
          letterSpacing: -0.6,
        }}
      >
        {title}
      </h2>
      <button
        type="button"
        aria-label="Close"
        onClick={onClose}
        className="hp-round"
        data-skip
        style={{
          width: 44,
          height: 44,
          borderRadius: 22,
          background: "var(--hp-surface)",
        }}
      >
        <Icon name="close" size={18} width={2.4} />
      </button>
    </div>
  );
}

/* ───────────── Appearance ───────────── */

const MOTION_OPTIONS: readonly { value: MotionChoice; label: string }[] = [
  { value: "device", label: "Match device" },
  { value: "reduce", label: "Reduce" },
];

function Appearance() {
  const activeTheme = useActiveTheme();
  const accent = useAccentChoice();
  const celebrate = useCelebrations();
  const motion = useMotionChoice();

  return (
    <>
      <Row name="Theme" desc="Choose how Habits Pen looks in this browser.">
        <div
          role="radiogroup"
          aria-label="Theme"
          className="hp-thm"
          onKeyDown={radioKeyHandler()}
        >
          {THEME_OPTIONS.map((t) => {
            const on = activeTheme === t.id;
            return (
              <button
                key={t.id}
                type="button"
                role="radio"
                aria-checked={on}
                tabIndex={on ? 0 : -1}
                data-theme-option={t.id}
                className="hp-thm__btn hp-press"
                onClick={() => selectTheme(t.id)}
              >
                <span
                  className="hp-thm__pv"
                  data-preview={t.id}
                  aria-hidden="true"
                >
                  <span className="hp-thm__pv-cards">
                    <span className="hp-thm__pv-card is-accent" />
                    <span className="hp-thm__pv-card" />
                  </span>
                  <span className="hp-thm__pv-bar">
                    <span className="hp-thm__pv-pill" />
                    <span className="hp-thm__pv-dot" />
                    <span className="hp-thm__pv-dot" />
                  </span>
                </span>
                <span className="hp-thm__title">
                  <span>{t.name}</span>
                </span>
                <span className="hp-thm__desc">{t.desc}</span>
              </button>
            );
          })}
        </div>
      </Row>
      <Row name="Accent colour">
        <div className="hp-scard hp-accent-box">
          <div
            role="radiogroup"
            aria-label="Accent colour"
            className="hp-accents"
            onKeyDown={radioKeyHandler()}
          >
            {ACCENTS.map((a) => {
              const on = accent === a.id;
              return (
                <button
                  key={a.id}
                  type="button"
                  role="radio"
                  aria-checked={on}
                  aria-label={`${a.name} accent colour`}
                  tabIndex={on ? 0 : -1}
                  data-accent={a.id}
                  className="hp-accent hp-press"
                  onClick={() => setAccentChoice(a.id)}
                >
                  <span className="hp-accent__ring" aria-hidden="true">
                    <span className="hp-accent__dot">
                      {on && <Icon name="check" size={18} width={2.4} />}
                    </span>
                  </span>
                  <span className="hp-accent__name">{a.name}</span>
                </button>
              );
            })}
          </div>
        </div>
      </Row>
      <Row name="Motion and feel" desc="Celebrations, animations and haptics.">
        <div className="hp-scard hp-motion-box">
          <div className="hp-motion-row">
            <div className="hp-motion-row__text">
              <span id="settings-celebrate" className="hp-motion-row__title">
                Celebrate perfect days
              </span>
              <span className="hp-muted hp-motion-row__sub">
                Rings and flame at 100%
              </span>
            </div>
            <Switch
              on={celebrate}
              onChange={setCelebrations}
              labelledBy="settings-celebrate"
            />
          </div>
          <div className="hp-motion-row hp-motion-row--wrap">
            <div className="hp-motion-row__text">
              <span className="hp-motion-row__title">Motion</span>
              <span className="hp-muted hp-motion-row__sub">
                Fades only when reduced
              </span>
            </div>
            <div className="hp-motion-seg">
              <Segmented
                label="Motion"
                variant="slide"
                height={40}
                value={motion}
                onChange={setMotionChoice}
                options={MOTION_OPTIONS.map((m) => ({
                  value: m.value,
                  label: m.label,
                }))}
              />
            </div>
          </div>
          <div className="hp-motion-row">
            <div className="hp-motion-row__text">
              <span className="hp-motion-row__title">Vibrate on ticks</span>
              <span className="hp-muted hp-motion-row__sub">
                Android — set in the Android app
              </span>
            </div>
            <Icon
              name="phone"
              size={18}
              width={2.1}
              color="var(--mute)"
              style={{ flex: "0 0 auto", marginRight: 6 }}
            />
          </div>
        </div>
        <p className="hp-ahint" style={{ margin: "8px 4px 0" }}>
          Remembered in this browser.
        </p>
      </Row>
    </>
  );
}

/* ───────────── Notifications ───────────── */

function Notifications() {
  const today = useToday();
  const habits = useHabits();
  const categories = useCategories();
  const [editingHabitId, setEditingHabitId] = useState<string | null>(null);
  const [editingRoutineId, setEditingRoutineId] = useState<string | null>(null);
  const rings =
    habits.data && categories.data
      ? ringsList(habits.data, categories.data)
      : [];
  const loadError = habits.error ?? categories.error;
  const editingHabit =
    editingHabitId && habits.data
      ? (habits.data.find((h) => h.id === editingHabitId) ?? null)
      : null;
  const editingRoutine =
    editingRoutineId && categories.data
      ? (categories.data.find((c) => c.id === editingRoutineId) ?? null)
      : null;
  return (
    <>
      <Row
        name="Reminders"
        desc="Routines and habit reminders ring on your Android phone on the days they’re set for."
      >
        <Note icon="phone">
          Reminders ring on the phone. Set the times on the Tiles screen, here
          or in the app.
        </Note>
      </Row>
      <Row
        name="What rings"
        desc="Every routine and habit reminder, with its days."
      >
        {loadError ? (
          <Failed
            error={loadError}
            retry={() => {
              void habits.refetch();
              void categories.refetch();
            }}
          />
        ) : !habits.data || !categories.data ? (
          <Placeholder height={132} />
        ) : rings.length === 0 ? (
          <Note icon="bell">
            Nothing rings yet. Give a routine a start time and habits, or turn
            on a habit’s own reminder on the Tiles screen.
          </Note>
        ) : (
          <ul
            aria-label="What rings"
            className="hp-scard"
            style={{ padding: 6, gap: 2, margin: 0, listStyle: "none" }}
          >
            {rings.map((r) => (
              <li key={r.id}>
                <button
                  type="button"
                  className="hp-ring-row hp-press"
                  aria-label={`Edit ${r.name}, ${r.clock} ${r.ampm}, ${r.sub}`}
                  onClick={() => {
                    if (r.kind === "routine") setEditingRoutineId(r.targetId);
                    else setEditingHabitId(r.targetId);
                  }}
                >
                  <span
                    className="hp-display"
                    style={{
                      flex: "0 0 auto",
                      minWidth: 64,
                      fontSize: 18,
                      fontWeight: 600,
                      letterSpacing: -0.4,
                      whiteSpace: "nowrap",
                    }}
                  >
                    {r.clock}
                    <span
                      className="hp-muted"
                      style={{ fontSize: 14, marginLeft: 2 }}
                    >
                      {r.ampm}
                    </span>
                  </span>
                  <span
                    aria-hidden="true"
                    className="hp-tinted"
                    style={
                      {
                        flex: "0 0 10px",
                        width: 10,
                        height: 10,
                        borderRadius: 5,
                        "--hcl": r.color,
                        "--hcd": r.colorDark,
                        background: "var(--c)",
                      } as React.CSSProperties
                    }
                  />
                  <span
                    style={{
                      flex: 1,
                      minWidth: 0,
                      display: "flex",
                      flexDirection: "column",
                      gap: 1,
                    }}
                  >
                    <span style={{ fontSize: 15, fontWeight: 700 }}>
                      {r.name}
                    </span>
                    <span
                      className="hp-muted"
                      style={{ fontSize: 14, fontWeight: 500 }}
                    >
                      {r.sub}
                    </span>
                  </span>
                  <Icon
                    name="right"
                    size={16}
                    width={2.2}
                    color="var(--mute)"
                  />
                </button>
              </li>
            ))}
          </ul>
        )}
        <Link
          href="/habits"
          className="hp-abtn hp-abtn--out hp-press"
          style={{ marginTop: 12 }}
        >
          Change times on Tiles
        </Link>
      </Row>
      <HabitEditorSheet
        open={editingHabit !== null}
        habit={editingHabit}
        categories={categories.data ?? []}
        today={today}
        onClose={() => setEditingHabitId(null)}
        showHistoryLink={true}
      />
      <RoutineEditorSheet
        open={editingRoutine !== null}
        category={editingRoutine}
        habits={habits.data ?? []}
        onClose={() => setEditingRoutineId(null)}
      />
    </>
  );
}

/* ───────────── Privacy & security ───────────── */

const ACTIVITY_ICON: Record<ActivityLook, IconName> = {
  "sign-in": "signin",
  failed: "shieldAlert",
  password: "key",
  email: "mail",
  "sign-out": "signout",
  export: "download",
  delete: "trash",
  "mcp-connect": "ai",
  "mcp-key": "key",
  "mcp-perms": "settings",
  "mcp-revoke": "shieldAlert",
  other: "history",
};

/** How many Recent activity shows; the rest are in "Show all activity". */
const ACTIVITY_SHOWN = 5;

function ActivityRow({ item, bg }: { item: ActivityItem; bg: string }) {
  const red = activityAlarming(item.kind);
  const place = activityPlace(item);
  return (
    <li className="hp-event">
      <span
        className="hp-ico40"
        style={{ background: red ? "var(--corb)" : bg }}
        aria-hidden="true"
      >
        <Icon
          name={ACTIVITY_ICON[activityLook(item.kind)]}
          size={19}
          width={2.1}
          color={red ? "var(--del)" : "var(--ink)"}
        />
      </span>
      <span
        style={{
          flex: 1,
          minWidth: 0,
          display: "flex",
          flexDirection: "column",
          gap: 3,
          paddingTop: 1,
        }}
      >
        <span
          className="hp-clamp2"
          style={{ fontSize: 15, fontWeight: 600, lineHeight: 1.35 }}
        >
          {item.title}
          {item.current && (
            <span style={{ color: "var(--hp-accent-text)" }}>
              {" "}
              · this device
            </span>
          )}
        </span>
        <span className="hp-muted" style={{ fontSize: 14, fontWeight: 500 }}>
          <time dateTime={new Date(item.at).toISOString()}>
            {activityWhen(item.at)}
          </time>
          {place && ` · ${place}`}
        </span>
      </span>
    </li>
  );
}

const LIST_STYLE = { margin: 0, listStyle: "none" } as const;

function Privacy() {
  const sessions = useSessions();
  const devicesTitle = sessions.data
    ? devicesHeading(sessions.data.length)
    : "Signed-in devices";
  const devicesDesc =
    "Review every browser and phone connected to your account and revoke access. A device stays signed in until signed out or unused for 14 days. Up to 8 stay signed in.";
  return (
    <>
      <Row
        name="Fingerprint lock"
        desc="Protect the app with your phone’s biometrics every time it opens."
      >
        <Note icon="phone">
          Fingerprint lock is set in the Android app: Settings › Privacy &amp;
          security.
        </Note>
      </Row>
      <Row
        name="New sign-in emails"
        desc="Get an email when a device that never signed in before signs in to your account."
      >
        <SignInEmails />
      </Row>
      <Row name={devicesTitle} desc={devicesDesc}>
        <Devices />
      </Row>
      <Row
        name="Recent activity"
        desc="Account security events from the last 90 days, newest first. Something you don’t recognise? Change your password, then sign out your other devices."
      >
        <Activity />
      </Row>
    </>
  );
}

function SignInEmails() {
  const me = useMe();
  const client = useQueryClient();
  const toast = useToast();
  const change = useMutation({
    mutationFn: api.setSignInEmails,
    onSuccess: (user: User) => {
      client.setQueryData(["me"], user);
      toast(
        user.sign_in_emails
          ? "We’ll email you about new sign-ins"
          : "New sign-in emails off",
      );
    },
  });
  // Shown as asked while the server saves it.
  const on = change.isPending
    ? change.variables
    : (me.data?.sign_in_emails ?? false);
  // Not drawn until the account is here, so it never shows "off" first.
  if (!me.data)
    return me.error ? (
      <Failed error={me.error} retry={() => void me.refetch()} />
    ) : (
      <Placeholder height={132} />
    );
  return (
    <div className="hp-scard" style={{ gap: 8 }}>
      <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
        <span
          id="settings-sign-in-emails"
          style={{ flex: 1, fontSize: 16, fontWeight: 700 }}
        >
          Email me about new sign-ins
        </span>
        <Switch
          on={on}
          labelledBy="settings-sign-in-emails"
          onChange={(value) => {
            if (!change.isPending) change.mutate(value);
          }}
        />
      </div>
      <p
        className="hp-muted"
        style={{ margin: 0, fontSize: 14, fontWeight: 500, lineHeight: 1.45 }}
      >
        The email has a “This wasn’t me” link. New sign-ins show in Recent
        activity either way, and a changed password or email is always emailed.
      </p>
      {change.error && (
        <p className="hp-err" role="alert">
          {problemText(change.error)}
        </p>
      )}
    </div>
  );
}

function Devices() {
  const client = useQueryClient();
  const toast = useToast();
  const sessions = useSessions();
  const [confirmOthers, setConfirmOthers] = useState(false);
  const refresh = () =>
    Promise.all([
      client.invalidateQueries({ queryKey: ["sessions"] }),
      client.invalidateQueries({ queryKey: ["activity"] }),
    ]);
  const revoke = useMutation({
    mutationFn: (session: { id: string; name: string }) =>
      api.revokeSession(session.id),
    onSuccess: (_, session) => {
      toast(`${session.name} signed out`);
      return refresh();
    },
  });
  const revokeOthers = useMutation({
    mutationFn: (count: number) => api.revokeOtherSessions().then(() => count),
    onSuccess: (count) => {
      setConfirmOthers(false);
      toast(`${count} ${count === 1 ? "device" : "devices"} signed out`);
      return refresh();
    },
  });
  if (!sessions.data)
    return sessions.error ? (
      <Failed error={sessions.error} retry={() => void sessions.refetch()} />
    ) : (
      <Placeholder height={140} />
    );
  const list = sortedSessions(sessions.data);
  const others = list.filter((session) => !session.current).length;
  const error = revoke.error ?? revokeOthers.error;
  return (
    <>
      <ul
        aria-label="Signed-in devices"
        className="hp-scard"
        style={{ padding: 6, gap: 2, ...LIST_STYLE }}
      >
        {list.map((session) => {
          const busy = revoke.isPending && revoke.variables?.id === session.id;
          return (
            <li
              key={session.id}
              style={{
                minHeight: 64,
                padding: "8px 6px 8px 10px",
                display: "flex",
                alignItems: "center",
                gap: 12,
              }}
            >
              <span
                className="hp-ico40"
                aria-hidden="true"
                style={{
                  background: session.current ? "var(--rev)" : "var(--raise)",
                  boxShadow: session.current ? "none" : "var(--hair)",
                }}
              >
                <Icon
                  name={session.platform === "android" ? "phone" : "laptop"}
                  size={20}
                  width={2.1}
                  color={session.current ? "var(--acc)" : "var(--ink)"}
                />
              </span>
              <span
                style={{
                  flex: 1,
                  minWidth: 0,
                  display: "flex",
                  flexDirection: "column",
                  gap: 1,
                }}
              >
                <span style={{ fontSize: 15, fontWeight: 700 }}>
                  {session.device_name}
                  {session.current && (
                    <span
                      style={{
                        fontWeight: 600,
                        color: "var(--hp-accent-text)",
                      }}
                    >
                      {" "}
                      · this device
                    </span>
                  )}
                </span>
                <span
                  className="hp-muted"
                  style={{ fontSize: 14, fontWeight: 500 }}
                >
                  {session.current
                    ? "Active now"
                    : session.ip
                      ? `Active ${timeAgo(session.last_used_at)} · ${session.ip}`
                      : `Active ${timeAgo(session.last_used_at)}`}
                </span>
              </span>
              {!session.current && (
                <button
                  type="button"
                  aria-label={`Sign out ${session.device_name}`}
                  aria-disabled={busy}
                  className="hp-abtn hp-abtn--ghost hp-press"
                  style={{ height: 44, padding: "0 12px", fontSize: 15 }}
                  onClick={() => {
                    if (!revoke.isPending)
                      revoke.mutate({
                        id: session.id,
                        name: session.device_name,
                      });
                  }}
                >
                  {busy ? "Signing out…" : "Sign out"}
                </button>
              )}
            </li>
          );
        })}
      </ul>
      {error && (
        <p className="hp-err" role="alert" style={{ marginTop: 10 }}>
          {problemText(error)}
        </p>
      )}
      {others > 0 && (
        <>
          <button
            type="button"
            aria-disabled={revokeOthers.isPending}
            className="hp-abtn hp-abtn--out hp-press"
            style={{ marginTop: 12 }}
            onClick={() => {
              if (!revokeOthers.isPending) setConfirmOthers(true);
            }}
          >
            {revokeOthers.isPending
              ? "Signing out…"
              : "Sign out all other devices"}
          </button>
          <Sheet
            open={confirmOthers}
            onClose={() => {
              if (!revokeOthers.isPending) setConfirmOthers(false);
            }}
            label="Sign out all other devices?"
          >
            <DialogHead
              title="Sign out all other devices?"
              onClose={() => {
                if (!revokeOthers.isPending) setConfirmOthers(false);
              }}
            />
            <p className="hp-set__desc" style={{ margin: "-6px 0 0" }}>
              Signs out {others} other {others === 1 ? "device" : "devices"}.
              They will need to log in again.
            </p>
            <button
              type="button"
              disabled={revokeOthers.isPending}
              className="hp-abtn hp-abtn--redfill hp-abtn--block hp-press"
              onClick={() => {
                if (!revokeOthers.isPending) revokeOthers.mutate(others);
              }}
            >
              {revokeOthers.isPending && (
                <span className="hp-aspinner" aria-hidden="true" />
              )}
              {revokeOthers.isPending
                ? "Signing out…"
                : "Sign out all other devices"}
            </button>
            <button
              type="button"
              disabled={revokeOthers.isPending}
              className="hp-abtn hp-abtn--ghost hp-abtn--block"
              onClick={() => setConfirmOthers(false)}
            >
              Cancel
            </button>
          </Sheet>
        </>
      )}
    </>
  );
}

function Activity() {
  const activity = useActivity();
  const [all, setAll] = useState(false);
  if (!activity.data)
    return activity.error ? (
      <Failed error={activity.error} retry={() => void activity.refetch()} />
    ) : (
      <Placeholder height={180} />
    );
  const items = activity.data.items;
  return (
    <>
      {items.length === 0 ? (
        <Note icon="history">Nothing yet.</Note>
      ) : (
        <ul
          aria-label="Recent activity"
          className="hp-scard"
          style={{ padding: 6, gap: 2, ...LIST_STYLE }}
        >
          {items.slice(0, ACTIVITY_SHOWN).map((item) => (
            <ActivityRow key={item.id} item={item} bg="var(--raise)" />
          ))}
        </ul>
      )}
      {(items.length > ACTIVITY_SHOWN || activity.data.more) && (
        <button
          type="button"
          className="hp-abtn hp-abtn--out hp-press"
          style={{ marginTop: 12 }}
          onClick={() => setAll(true)}
        >
          Show all activity
        </button>
      )}
      <AllActivity open={all} onClose={() => setAll(false)} />
    </>
  );
}

function AllActivity({
  open,
  onClose,
}: {
  open: boolean;
  onClose: () => void;
}) {
  const all = useAllActivity(open);
  const items = all.data?.pages.flatMap((page) => page.items) ?? [];
  return (
    <Sheet open={open} onClose={onClose} label="Recent activity" tall>
      <DialogHead title="Recent activity" onClose={onClose} />
      {all.error && !all.data ? (
        <Failed error={all.error} retry={() => void all.refetch()} />
      ) : !all.data ? (
        <Placeholder height={260} />
      ) : (
        <ul
          aria-label="All activity"
          style={{
            display: "flex",
            flexDirection: "column",
            gap: 2,
            padding: 0,
            margin: "-4px -8px 0",
            listStyle: "none",
          }}
        >
          {items.map((item) => (
            <ActivityRow key={item.id} item={item} bg="var(--hp-surface)" />
          ))}
        </ul>
      )}
      {all.error && all.data && (
        <p className="hp-err" role="alert">
          {problemText(all.error)}
        </p>
      )}
      {all.hasNextPage && (
        <button
          type="button"
          aria-disabled={all.isFetchingNextPage}
          className="hp-abtn hp-abtn--ghost hp-abtn--block"
          style={{ color: "var(--hp-muted)" }}
          onClick={() => {
            if (!all.isFetchingNextPage) void all.fetchNextPage();
          }}
        >
          {all.isFetchingNextPage ? "Loading…" : "Show older"}
        </button>
      )}
      <button
        type="button"
        className="hp-abtn hp-abtn--fill hp-abtn--block hp-press"
        onClick={onClose}
      >
        Done
      </button>
    </Sheet>
  );
}

/* ───────────── Data & sync ───────────── */

function Data() {
  const client = useQueryClient();
  const [downloading, setDownloading] = useState<ExportFormat | null>(null);
  const [importOpen, setImportOpen] = useState(false);
  const startDownload = async (format: ExportFormat) => {
    if (downloading !== null) return;
    setDownloading(format);
    try {
      const result = await downloadExport(format);
      if (result.ok) {
        void client.invalidateQueries({ queryKey: ["activity"] });
      }
    } finally {
      setDownloading(null);
    }
  };
  return (
    <>
      <Row
        name="Sync"
        desc="How your changes stay up to date between this browser and the Android app."
      >
        <Note icon="cloudCheck">
          <b style={{ color: "var(--hp-ink)" }}>Saved as you go.</b> This
          browser saves every change straight to the server. The phone app keeps
          its own copy, so it works offline, and syncs it.
        </Note>
      </Row>
      <Row
        name="Export your data"
        desc="Download a complete copy of your habits, logs, notes and account history."
      >
        <div className="hp-scard">
          <p
            style={{
              margin: 0,
              fontSize: 15,
              fontWeight: 500,
              lineHeight: 1.5,
            }}
          >
            The JSON file has everything: habits, routines, journals, every log
            and note, and your account history. The CSV files give your daily
            log or your journal entries (with journal and title columns), ready
            for a spreadsheet. Separately, the server keeps encrypted off-site
            backups for up to 32 days.
          </p>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
            <button
              type="button"
              disabled={downloading !== null}
              className="hp-abtn hp-abtn--out hp-press"
              onClick={() => void startDownload("json")}
            >
              <Icon name="download" size={18} />
              {downloading === "json" ? "Downloading…" : "Everything (JSON)"}
            </button>
            <button
              type="button"
              disabled={downloading !== null}
              className="hp-abtn hp-abtn--out hp-press"
              onClick={() => void startDownload("csv")}
            >
              <Icon name="download" size={18} />
              {downloading === "csv"
                ? "Downloading…"
                : "Log for spreadsheets (CSV)"}
            </button>
            <button
              type="button"
              disabled={downloading !== null}
              className="hp-abtn hp-abtn--out hp-press"
              onClick={() => void startDownload("journal-csv")}
            >
              <Icon name="download" size={18} />
              {downloading === "journal-csv"
                ? "Downloading…"
                : "Export journal (CSV)"}
            </button>
          </div>
        </div>
      </Row>
      <Row
        name="Import data"
        desc="Restore a Habits Pen backup or bring in habits from CSV or Loop Habit Tracker."
      >
        <div className="hp-scard">
          <p
            style={{
              margin: 0,
              fontSize: 15,
              fontWeight: 500,
              lineHeight: 1.5,
            }}
          >
            Merge imported habits and entries into your account or replace your
            data from a Habits Pen JSON backup, CSV file, or Loop Habit Tracker
            export.
          </p>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
            <button
              type="button"
              className="hp-abtn hp-abtn--out hp-press"
              onClick={() => setImportOpen(true)}
            >
              <Icon name="upload" size={18} />
              Import data
            </button>
          </div>
        </div>
      </Row>
      <ImportModal open={importOpen} onClose={() => setImportOpen(false)} />
    </>
  );
}

/* ───────────── About ───────────── */

const WEB_LICENCES = [
  ["Next.js", "MIT License"],
  ["React & React DOM", "MIT License"],
  ["TanStack Query", "MIT License"],
  ["Tailwind CSS", "MIT License"],
  ["Outfit & Urbanist fonts", "SIL Open Font License 1.1"],
] as const;

function About() {
  const [licencesOpen, setLicencesOpen] = useState(false);
  return (
    <>
      <Row
        name="Privacy policy"
        desc="What Habits Pen keeps about you, for how long, and how to reach us."
      >
        <Link href="/privacy" className="hp-abtn hp-abtn--out hp-press">
          Read the privacy policy
        </Link>
      </Row>
      <Row
        name="Terms of use"
        desc="Your account, your data, fair use, and how the service runs."
      >
        <Link href="/terms" className="hp-abtn hp-abtn--out hp-press">
          Read the terms of use
        </Link>
      </Row>
      <Row
        name="Help & support"
        desc="Answers to common questions, or email us if something looks wrong."
      >
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
          <Link href="/help" className="hp-abtn hp-abtn--out hp-press">
            Help
          </Link>
          <a
            href="mailto:support@habitspen.com"
            className="hp-abtn hp-abtn--out hp-press"
          >
            support@habitspen.com
          </a>
        </div>
      </Row>
      <Row
        name="Licences"
        desc="Open-source software used to build Habits Pen."
      >
        <button
          type="button"
          className="hp-abtn hp-abtn--out hp-press"
          onClick={() => setLicencesOpen(true)}
        >
          View open-source licences
        </button>
      </Row>
      <Row
        name="Version"
        desc={`Habits Pen for the web, version ${APP_VERSION}`}
      >
        <div style={{ display: "flex", alignItems: "center", gap: 14 }}>
          <Logo size={56} title={null} />
          <span
            className="hp-display"
            style={{ fontSize: 22, fontWeight: 600 }}
          >
            Habits{" "}
            <span style={{ fontWeight: 300, color: "var(--acct)" }}>Pen</span>
          </span>
        </div>
      </Row>
      <Sheet
        open={licencesOpen}
        onClose={() => setLicencesOpen(false)}
        label="Open-source licences"
      >
        <DialogHead
          title="Open-source licences"
          onClose={() => setLicencesOpen(false)}
        />
        <p className="hp-set__desc" style={{ margin: "-6px 0 0" }}>
          Habits Pen for the web is built with open-source packages and fonts.
        </p>
        <ul
          className="hp-scard"
          style={{ padding: "8px 16px", gap: 10, ...LIST_STYLE }}
        >
          {WEB_LICENCES.map(([name, licence]) => (
            <li
              key={name}
              style={{
                display: "flex",
                justifyContent: "space-between",
                gap: 12,
                fontSize: 15,
              }}
            >
              <span style={{ fontWeight: 700 }}>{name}</span>
              <span className="hp-muted" style={{ fontWeight: 500 }}>
                {licence}
              </span>
            </li>
          ))}
        </ul>
        <button
          type="button"
          className="hp-abtn hp-abtn--fill hp-abtn--block hp-press"
          onClick={() => setLicencesOpen(false)}
        >
          Done
        </button>
      </Sheet>
    </>
  );
}

/* ───────────── At a glance (ultra-wide) ───────────── */

function Glance() {
  const me = useMe();
  const sessions = useSessions();
  const activity = useActivity();
  const celebrate = useCelebrations();
  const activeTheme = useActiveTheme();
  const name = me.data?.display_name ?? "";
  const email = me.data?.email ?? "";
  const latest = activity.data?.items[0];
  const item = (label: string, value: string, href: string) => (
    <Link href={href} className="hp-glance hp-press">
      <span className="hp-muted" style={{ fontSize: 14, fontWeight: 700 }}>
        {label}
      </span>
      <span style={{ fontSize: 16, fontWeight: 700 }}>{value}</span>
    </Link>
  );
  return (
    <aside
      aria-label="At a glance"
      className="hp-box hp-settings__glance"
      style={{ position: "sticky", top: 28, gap: 10 }}
    >
      <h2
        className="hp-display"
        style={{
          margin: "0 0 6px",
          fontSize: 22,
          fontWeight: 600,
          letterSpacing: -0.4,
        }}
      >
        At a glance
      </h2>
      <div
        style={{
          display: "flex",
          alignItems: "center",
          gap: 12,
          padding: "4px 0 10px",
        }}
      >
        <span
          className="hp-avatar"
          style={{
            width: 52,
            height: 52,
            fontSize: 20,
            fontWeight: 700,
            background: "var(--accent-avatar)",
            color: "#ffffff",
          }}
        >
          {initial(name || email)}
        </span>
        <span
          style={{
            display: "flex",
            flexDirection: "column",
            gap: 2,
            minWidth: 0,
          }}
        >
          {name && (
            <span
              className="hp-display"
              style={{ fontSize: 19, fontWeight: 600 }}
            >
              {name}
            </span>
          )}
          <span
            className="hp-muted"
            style={{ fontSize: 14, fontWeight: 500, overflowWrap: "anywhere" }}
          >
            {email}
          </span>
        </span>
      </div>
      {item("Theme", themeLabel(activeTheme), "/settings/appearance")}
      {item("Sync", "Saved as you go", "/settings/data")}
      {item(
        "Devices",
        sessions.data ? devicesText(sessions.data.length) : "…",
        "/settings/privacy",
      )}
      {item(
        "New sign-in emails",
        me.data ? (me.data.sign_in_emails ? "On" : "Off") : "…",
        "/settings/privacy",
      )}
      {item(
        "Last security event",
        latest
          ? `${latest.title} · ${activityWhen(latest.at)}`
          : activity.data
            ? "Nothing yet"
            : "…",
        "/settings/privacy",
      )}
      {item("Celebrations", celebrate ? "On" : "Off", "/settings/appearance")}
    </aside>
  );
}
