"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { Switch } from "@/components/hp";
import {
  api,
  ApiError,
  type McpPermissions,
  type OAuthClientLookup,
  type User,
} from "@/lib/api";
import { broadcastAuthEvent } from "@/lib/auth-sync";
import { useBrowserOnly } from "@/lib/browser";
import { DEFAULT_MCP_PERMISSIONS, MCP_PERMISSION_META } from "@/lib/mcp-setup";
import { safeRedirect } from "@/lib/redirect";

interface ParsedAuthorizeParams {
  valid: boolean;
  reason?: string;
  clientId: string;
  redirectUri: string;
  redirectHost: string;
  codeChallenge: string;
  state: string | null;
}

function parseAuthorizeParams(
  params: Pick<URLSearchParams, "get">,
): ParsedAuthorizeParams {
  const clientId = (params.get("client_id") ?? "").trim();
  const redirectUri = (params.get("redirect_uri") ?? "").trim();
  const codeChallenge = (params.get("code_challenge") ?? "").trim();
  const method = (params.get("code_challenge_method") ?? "").trim();
  const responseType = (params.get("response_type") ?? "code").trim();
  const state = params.get("state");

  if (!clientId || !redirectUri || !codeChallenge) {
    return {
      valid: false,
      reason: "Missing required OAuth authorization parameters.",
      clientId,
      redirectUri,
      redirectHost: "",
      codeChallenge,
      state,
    };
  }
  if (responseType !== "code") {
    return {
      valid: false,
      reason: "Unsupported response_type. Expected code.",
      clientId,
      redirectUri,
      redirectHost: "",
      codeChallenge,
      state,
    };
  }
  if (method !== "S256") {
    return {
      valid: false,
      reason: "PKCE code_challenge_method must be S256.",
      clientId,
      redirectUri,
      redirectHost: "",
      codeChallenge,
      state,
    };
  }
  if (codeChallenge.length < 43 || codeChallenge.length > 128) {
    return {
      valid: false,
      reason: "Invalid PKCE code_challenge.",
      clientId,
      redirectUri,
      redirectHost: "",
      codeChallenge,
      state,
    };
  }
  let parsedUrl: URL;
  try {
    parsedUrl = new URL(redirectUri);
  } catch {
    return {
      valid: false,
      reason: "Invalid redirect_uri.",
      clientId,
      redirectUri,
      redirectHost: "",
      codeChallenge,
      state,
    };
  }
  if (parsedUrl.protocol !== "http:" && parsedUrl.protocol !== "https:") {
    return {
      valid: false,
      reason: "Invalid redirect_uri scheme.",
      clientId,
      redirectUri,
      redirectHost: "",
      codeChallenge,
      state,
    };
  }

  return {
    valid: true,
    clientId,
    redirectUri,
    redirectHost: parsedUrl.host,
    codeChallenge,
    state,
  };
}

export function buildCancelRedirect(
  redirectUri: string,
  state: string | null,
): string {
  const url = new URL(redirectUri);
  url.searchParams.set("error", "access_denied");
  if (state !== null) url.searchParams.set("state", state);
  return url.toString();
}

const defaultNavigate = (url: string) => {
  window.location.assign(url);
};

export function OAuthAuthorize({
  onNavigate = defaultNavigate,
}: {
  onNavigate?: (url: string) => void;
}) {
  useBrowserOnly();
  const searchParams = useSearchParams();
  const parsed = useMemo(
    () => parseAuthorizeParams(searchParams),
    [searchParams],
  );
  const navigateRef = useRef(onNavigate);
  useEffect(() => {
    navigateRef.current = onNavigate;
  }, [onNavigate]);

  const [user, setUser] = useState<User | null>(null);
  const [client, setClient] = useState<OAuthClientLookup | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [permissions, setPermissions] = useState<McpPermissions>({
    ...DEFAULT_MCP_PERMISSIONS,
  });

  useEffect(() => {
    if (!parsed.valid) return;
    let cancelled = false;
    Promise.all([
      api.me(),
      api.oauthClient(parsed.clientId, parsed.redirectUri),
    ]).then(
      ([me, lookup]) => {
        if (cancelled) return;
        if (!lookup.redirect_uri_valid) {
          setLoadError("The redirect address does not match this AI app.");
          return;
        }
        setLoadError(null);
        setUser(me);
        setClient(lookup);
      },
      (err: unknown) => {
        if (cancelled) return;
        if (err instanceof ApiError && err.status === 401) {
          const qs = searchParams.toString();
          const current = qs ? `/oauth/authorize?${qs}` : "/oauth/authorize";
          const next = safeRedirect(current, "/");
          navigateRef.current(`/login?next=${encodeURIComponent(next)}`);
          return;
        }
        setLoadError(
          err instanceof Error
            ? err.message
            : "Could not verify the requesting AI app.",
        );
      },
    );
    return () => {
      cancelled = true;
    };
  }, [parsed, searchParams]);

  if (!parsed.valid || loadError) {
    return (
      <div className="hp-oauth">
        <div className="hp-oauth__head">
          <h1 className="hp-oauth__title">
            Connection refused<span className="hp-dot">.</span>
          </h1>
          <p className="hp-oauth__sub" role="alert">
            {loadError ?? parsed.reason}
          </p>
        </div>
        <Link
          href="/"
          className="hp-abtn hp-abtn--out hp-abtn--block hp-press"
          style={{ textDecoration: "none" }}
        >
          Back to Habits Pen
        </Link>
      </div>
    );
  }

  if (!user || !client) {
    return (
      <div className="hp-oauth" role="status" aria-label="Loading">
        <div
          style={{
            height: 44,
            width: "70%",
            borderRadius: 16,
            background: "var(--hp-surface)",
          }}
        />
        <div
          style={{
            height: 220,
            borderRadius: 24,
            background: "var(--hp-surface)",
          }}
        />
      </div>
    );
  }

  const handleAllow = async () => {
    if (submitting) return;
    setSubmitting(true);
    setSubmitError(null);
    try {
      const res = await api.oauthAuthorize({
        client_id: parsed.clientId,
        redirect_uri: parsed.redirectUri,
        code_challenge: parsed.codeChallenge,
        code_challenge_method: "S256",
        state: parsed.state,
        connection_name: client.client_name,
        permissions,
      });
      onNavigate(res.redirect_to);
    } catch (err: unknown) {
      setSubmitError(
        err instanceof Error ? err.message : "Could not authorize app.",
      );
      setSubmitting(false);
    }
  };

  const handleCancel = () => {
    if (submitting) return;
    onNavigate(buildCancelRedirect(parsed.redirectUri, parsed.state));
  };

  const handleSwitchAccount = async () => {
    if (submitting) return;
    setSubmitting(true);
    setSubmitError(null);
    try {
      await api.logout();
    } catch (err: unknown) {
      if (!(err instanceof ApiError && err.status === 401)) {
        setSubmitError(
          err instanceof Error
            ? err.message
            : "Could not sign out right now. Try again.",
        );
        setSubmitting(false);
        return;
      }
    }
    broadcastAuthEvent({ kind: "logout" });
    const qs = searchParams.toString();
    const current = qs ? `/oauth/authorize?${qs}` : "/oauth/authorize";
    const next = safeRedirect(current, "/");
    onNavigate(`/login?next=${encodeURIComponent(next)}`);
  };

  return (
    <div className="hp-oauth">
      <div className="hp-oauth__head">
        <h1 className="hp-oauth__title">
          Connect {client.client_name}
          <span className="hp-dot">.</span>
        </h1>
        <p className="hp-oauth__sub">
          Choose what this AI app may access in your Habits Pen account.
        </p>
      </div>

      <div className="hp-oauth__meta">
        <span>
          Signed in as <strong>{user.email}</strong>{" "}
          <button
            type="button"
            className="hp-inline-action"
            disabled={submitting}
            onClick={() => void handleSwitchAccount()}
          >
            Switch account
          </button>
        </span>
        <span>
          Redirects back to <strong>{parsed.redirectHost}</strong>
        </span>
      </div>

      <div className="hp-scard hp-mcp__perms">
        <div className="hp-mcp__perm-row">
          <div className="hp-mcp__perm-text">
            <span className="hp-mcp__perm-label">
              Read habits, routines &amp; stats
            </span>
          </div>
          <span className="hp-mcp__always">Always on</span>
        </div>

        {MCP_PERMISSION_META.map((perm) => {
          const switchId = `oauth-${perm.key}`;
          return (
            <div key={perm.key} className="hp-mcp__perm-row">
              <div className="hp-mcp__perm-text">
                <span id={switchId} className="hp-mcp__perm-label">
                  {perm.label}
                </span>
                {perm.caption && (
                  <span className="hp-muted hp-mcp__perm-cap">
                    {perm.caption}
                  </span>
                )}
              </div>
              <Switch
                on={permissions[perm.key]}
                labelledBy={switchId}
                onChange={(val) =>
                  setPermissions((prev) => ({ ...prev, [perm.key]: val }))
                }
              />
            </div>
          );
        })}

        <p className="hp-muted hp-mcp__guard">
          Permanent deletion is never allowed.
        </p>
      </div>

      {submitError && (
        <p className="hp-err" role="alert" style={{ margin: 0 }}>
          {submitError}
        </p>
      )}

      <div className="hp-oauth__actions">
        <button
          type="button"
          disabled={submitting}
          className="hp-abtn hp-abtn--fill hp-abtn--block hp-press"
          onClick={() => void handleAllow()}
        >
          {submitting ? "Connecting…" : "Allow"}
        </button>
        <button
          type="button"
          disabled={submitting}
          className="hp-abtn hp-abtn--ghost hp-abtn--block"
          onClick={handleCancel}
        >
          Cancel
        </button>
      </div>
    </div>
  );
}
