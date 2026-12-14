"use client";

import { useState } from "react";
import { Sheet, Switch, useToast } from "@/components/hp";
import { activityWhen } from "@/lib/activity";
import type { McpConnection, McpPermissions } from "@/lib/api";
import { timeAgo } from "@/lib/dates";
import { Icon } from "@/lib/icons";
import {
  DEFAULT_MCP_PERMISSIONS,
  DEFAULT_MCP_SERVER_URL,
  MCP_CLIENT_GUIDES,
  type McpClientGuideId,
  MCP_PERMISSION_META,
} from "@/lib/mcp-setup";
import {
  useCreateMcpKey,
  useMcpConnections,
  useRevokeMcpConnection,
  useUpdateMcpConnection,
} from "@/lib/queries";

function copyText(text: string): Promise<boolean> {
  if (typeof navigator !== "undefined" && navigator.clipboard?.writeText) {
    return navigator.clipboard.writeText(text).then(
      () => true,
      () => false,
    );
  }
  return Promise.resolve(false);
}

export function AiMcpSection() {
  const toast = useToast();
  const list = useMcpConnections();
  const createKey = useCreateMcpKey();
  const updateConn = useUpdateMcpConnection();
  const revokeConn = useRevokeMcpConnection();

  const [guide, setGuide] = useState<McpClientGuideId>("claude");
  const [createOpen, setCreateOpen] = useState(false);
  const [keyName, setKeyName] = useState("");
  const [keyPerms, setKeyPerms] = useState<McpPermissions>({
    ...DEFAULT_MCP_PERMISSIONS,
  });
  const [createdSecret, setCreatedSecret] = useState<string | null>(null);
  const [createdName, setCreatedName] = useState("");
  const [confirmRevoke, setConfirmRevoke] = useState<McpConnection | null>(
    null,
  );
  const [expandedId, setExpandedId] = useState<string | null>(null);

  const serverUrl = list.data?.server_url || DEFAULT_MCP_SERVER_URL;
  const maxConnections = list.data?.max_connections ?? 20;
  const connections = list.data?.connections ?? [];
  const activeGuide =
    MCP_CLIENT_GUIDES.find((g) => g.id === guide) ?? MCP_CLIENT_GUIDES[0];

  const openCreateSheet = () => {
    createKey.reset();
    setKeyName("");
    setKeyPerms({ ...DEFAULT_MCP_PERMISSIONS });
    setCreatedSecret(null);
    setCreatedName("");
    setCreateOpen(true);
  };

  const closeCreateSheet = () => {
    if (createKey.isPending) return;
    setCreateOpen(false);
    setCreatedSecret(null);
    setKeyName("");
  };

  const submitCreateKey = (event: React.FormEvent) => {
    event.preventDefault();
    const trimmed = keyName.trim();
    if (!trimmed || createKey.isPending) return;
    createKey.mutate(
      { name: trimmed, permissions: keyPerms },
      {
        onSuccess: (res) => {
          setCreatedSecret(res.secret);
          setCreatedName(res.connection.name);
        },
      },
    );
  };

  const togglePerm = (
    conn: McpConnection,
    key: keyof McpPermissions,
    value: boolean,
  ) => {
    updateConn.mutate(
      { id: conn.id, changes: { [key]: value } },
      {
        onSuccess: () => {
          toast("Permissions updated");
        },
      },
    );
  };

  return (
    <>
      <section className="hp-set">
        <div className="hp-set__text">
          <h3 className="hp-set__name">Server URL</h3>
          <p className="hp-set__desc">
            Connect any compatible AI assistant to your Habits Pen account over
            hosted Streamable HTTP.
          </p>
        </div>
        <div className="hp-set__ctl">
          <div className="hp-scard hp-mcp__url-card">
            <code className="hp-mcp__url" data-testid="mcp-server-url">
              {serverUrl}
            </code>
            <button
              type="button"
              className="hp-abtn hp-abtn--out hp-press"
              style={{ height: 44 }}
              onClick={() => {
                void copyText(serverUrl).then((ok) => {
                  toast(ok ? "Server URL copied" : "Copy failed");
                });
              }}
            >
              <Icon name="copy" size={18} />
              Copy URL
            </button>
          </div>
        </div>
      </section>

      <section className="hp-set">
        <div className="hp-set__text">
          <h3 className="hp-set__name">Quick setup</h3>
          <p className="hp-set__desc">
            Sign in with one-click OAuth where supported, or paste a Personal
            Access Key.
          </p>
        </div>
        <div className="hp-set__ctl">
          <div className="hp-scard">
            <div
              className="hp-mcp__guide-tabs"
              role="tablist"
              aria-label="MCP client setup"
            >
              {MCP_CLIENT_GUIDES.map((item) => {
                const selected = item.id === guide;
                return (
                  <button
                    key={item.id}
                    type="button"
                    role="tab"
                    aria-selected={selected}
                    className={`hp-mcp__guide-tab hp-press${selected ? " is-on" : ""}`}
                    onClick={() => setGuide(item.id)}
                  >
                    {item.label}
                  </button>
                );
              })}
            </div>
            <div
              role="tabpanel"
              aria-label={activeGuide.label}
              className="hp-mcp__guide-body"
            >
              <p className="hp-mcp__guide-summary">{activeGuide.summary}</p>
              <ol className="hp-mcp__guide-steps">
                {activeGuide.steps.map((step) => (
                  <li key={step}>{step}</li>
                ))}
              </ol>
            </div>
          </div>
        </div>
      </section>

      <section className="hp-set">
        <div className="hp-set__text">
          <h3 className="hp-set__name">Connected apps &amp; keys</h3>
          <p className="hp-set__desc">
            Manage OAuth apps and personal access keys. Permission changes take
            effect on the next tool call. Permanent deletion is never allowed.
          </p>
        </div>
        <div className="hp-set__ctl" style={{ gap: 12 }}>
          <div className="hp-mcp__toolbar">
            <span
              className="hp-muted"
              style={{ fontSize: 14, fontWeight: 600 }}
            >
              {connections.length} of {maxConnections} active
            </span>
            <button
              type="button"
              className="hp-abtn hp-abtn--fill hp-press"
              style={{ height: 44 }}
              disabled={connections.length >= maxConnections}
              onClick={openCreateSheet}
            >
              <Icon name="plus" size={18} />
              New access key
            </button>
          </div>

          {!list.data ? (
            list.error ? (
              <div className="hp-scard">
                <p className="hp-err" role="alert" style={{ margin: 0 }}>
                  {list.error instanceof Error
                    ? list.error.message
                    : "Could not load AI connections."}
                </p>
                <button
                  type="button"
                  className="hp-abtn hp-abtn--out hp-press"
                  style={{ alignSelf: "flex-start", height: 44 }}
                  onClick={() => void list.refetch()}
                >
                  Try again
                </button>
              </div>
            ) : (
              <div
                aria-hidden="true"
                style={{
                  alignSelf: "stretch",
                  height: 160,
                  borderRadius: 24,
                  background: "var(--hp-surface)",
                }}
              />
            )
          ) : connections.length === 0 ? (
            <div className="hp-anote">
              <Icon
                name="ai"
                size={20}
                color="var(--hp-muted)"
                style={{ flex: "0 0 20px", marginTop: 1 }}
              />
              <span>
                No AI apps or access keys connected yet. Connect with OAuth from
                your AI app or create a Personal Access Key.
              </span>
            </div>
          ) : (
            <ul aria-label="Connected apps and keys" className="hp-mcp__list">
              {connections.map((conn) => {
                const expanded =
                  expandedId === conn.id || connections.length <= 3;
                return (
                  <li key={conn.id} className="hp-scard hp-mcp__conn">
                    <div className="hp-mcp__conn-head">
                      <div className="hp-mcp__conn-meta">
                        <div className="hp-mcp__conn-title-row">
                          <span className="hp-mcp__conn-name">{conn.name}</span>
                          <span className="hp-mcp__badge">
                            {conn.kind === "oauth" ? "OAuth app" : "Access key"}
                          </span>
                        </div>
                        <span className="hp-muted hp-mcp__conn-sub">
                          <code className="hp-mcp__prefix">
                            {conn.token_prefix}…
                          </code>
                          {" · Created "}
                          {activityWhen(conn.created_at)}
                          {" · "}
                          {conn.last_used_at
                            ? `Last used ${timeAgo(conn.last_used_at)}`
                            : "Never used"}
                        </span>
                      </div>
                      <div className="hp-mcp__conn-actions">
                        {connections.length > 3 && (
                          <button
                            type="button"
                            className="hp-abtn hp-abtn--out hp-press"
                            style={{ height: 44, padding: "0 14px" }}
                            aria-expanded={expanded}
                            onClick={() =>
                              setExpandedId(expanded ? null : conn.id)
                            }
                          >
                            {expanded ? "Hide permissions" : "Permissions"}
                          </button>
                        )}
                        <button
                          type="button"
                          className="hp-abtn hp-abtn--red hp-press"
                          style={{ height: 44, padding: "0 14px" }}
                          aria-label={`Revoke ${conn.name}`}
                          onClick={() => setConfirmRevoke(conn)}
                        >
                          Revoke
                        </button>
                      </div>
                    </div>

                    {expanded && (
                      <div
                        className="hp-mcp__perms"
                        aria-label={`Permissions for ${conn.name}`}
                      >
                        <div className="hp-mcp__perm-row">
                          <div className="hp-mcp__perm-text">
                            <span className="hp-mcp__perm-label">
                              Read habits, routines &amp; stats
                            </span>
                          </div>
                          <span className="hp-mcp__always">Always on</span>
                        </div>

                        {MCP_PERMISSION_META.map((perm) => {
                          const switchId = `mcp-${conn.id}-${perm.key}`;
                          return (
                            <div key={perm.key} className="hp-mcp__perm-row">
                              <div className="hp-mcp__perm-text">
                                <span
                                  id={switchId}
                                  className="hp-mcp__perm-label"
                                >
                                  {perm.label}
                                </span>
                                {perm.caption && (
                                  <span className="hp-muted hp-mcp__perm-cap">
                                    {perm.caption}
                                  </span>
                                )}
                              </div>
                              <Switch
                                on={conn.permissions[perm.key]}
                                labelledBy={switchId}
                                onChange={(val) => {
                                  togglePerm(conn, perm.key, val);
                                }}
                              />
                            </div>
                          );
                        })}

                        <p className="hp-muted hp-mcp__guard">
                          Permanent deletion is never allowed.
                        </p>
                      </div>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      </section>

      <Sheet
        open={createOpen}
        onClose={closeCreateSheet}
        label={createdSecret ? "Access key created" : "New access key"}
        tall
      >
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
            {createdSecret ? "Save your access key" : "New access key"}
          </h2>
          <button
            type="button"
            aria-label="Close"
            className="hp-round hp-press"
            style={{
              width: 44,
              height: 44,
              borderRadius: 22,
              background: "var(--hp-surface)",
            }}
            onClick={closeCreateSheet}
          >
            <Icon name="close" size={20} width={2.4} />
          </button>
        </div>

        {createdSecret ? (
          <div className="hp-mcp__secret-box">
            <p className="hp-set__desc" style={{ margin: 0 }}>
              Key created for <b>{createdName}</b>. Save this key now — you
              won&apos;t be able to see it again.
            </p>
            <code
              className="hp-mcp__secret-code"
              data-testid="mcp-created-secret"
            >
              {createdSecret}
            </code>
            <button
              type="button"
              className="hp-abtn hp-abtn--out hp-abtn--block hp-press"
              onClick={() => {
                void copyText(createdSecret).then((ok) => {
                  toast(ok ? "Access key copied" : "Copy failed");
                });
              }}
            >
              <Icon name="copy" size={18} />
              Copy key
            </button>
            <button
              type="button"
              className="hp-abtn hp-abtn--fill hp-abtn--block hp-press"
              onClick={closeCreateSheet}
            >
              Done
            </button>
          </div>
        ) : (
          <form onSubmit={submitCreateKey} className="hp-mcp__form">
            <div className="hp-fld">
              <label htmlFor="mcp-key-name">Key name</label>
              <input
                id="mcp-key-name"
                className="hp-input"
                type="text"
                maxLength={60}
                placeholder="e.g. Claude Desktop"
                value={keyName}
                onChange={(e) => setKeyName(e.target.value)}
                required
              />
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
                const switchId = `mcp-new-${perm.key}`;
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
                      on={keyPerms[perm.key]}
                      labelledBy={switchId}
                      onChange={(val) =>
                        setKeyPerms((prev) => ({ ...prev, [perm.key]: val }))
                      }
                    />
                  </div>
                );
              })}
              <p className="hp-muted hp-mcp__guard">
                Permanent deletion is never allowed.
              </p>
            </div>

            {createKey.error && (
              <p className="hp-err" role="alert" style={{ margin: 0 }}>
                {createKey.error instanceof Error
                  ? createKey.error.message
                  : "Could not create key."}
              </p>
            )}

            <button
              type="submit"
              disabled={!keyName.trim() || createKey.isPending}
              className="hp-abtn hp-abtn--fill hp-abtn--block hp-press"
            >
              {createKey.isPending ? "Creating…" : "Create key"}
            </button>
            <button
              type="button"
              disabled={createKey.isPending}
              className="hp-abtn hp-abtn--ghost hp-abtn--block"
              onClick={closeCreateSheet}
            >
              Cancel
            </button>
          </form>
        )}
      </Sheet>

      <Sheet
        open={confirmRevoke !== null}
        onClose={() => {
          if (!revokeConn.isPending) setConfirmRevoke(null);
        }}
        label={
          confirmRevoke ? `Revoke ${confirmRevoke.name}?` : "Revoke access?"
        }
      >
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
            {confirmRevoke ? `Revoke ${confirmRevoke.name}?` : "Revoke access?"}
          </h2>
          <button
            type="button"
            aria-label="Close"
            className="hp-round hp-press"
            style={{
              width: 44,
              height: 44,
              borderRadius: 22,
              background: "var(--hp-surface)",
            }}
            onClick={() => {
              if (!revokeConn.isPending) setConfirmRevoke(null);
            }}
          >
            <Icon name="close" size={20} width={2.4} />
          </button>
        </div>
        <p className="hp-set__desc" style={{ margin: "-6px 0 0" }}>
          This app or key will lose access to your Habits Pen account
          immediately.
        </p>
        {revokeConn.error && (
          <p className="hp-err" role="alert" style={{ margin: 0 }}>
            {revokeConn.error instanceof Error
              ? revokeConn.error.message
              : "Could not revoke access."}
          </p>
        )}
        <button
          type="button"
          disabled={revokeConn.isPending}
          className="hp-abtn hp-abtn--redfill hp-abtn--block hp-press"
          onClick={() => {
            if (!confirmRevoke || revokeConn.isPending) return;
            const target = confirmRevoke;
            revokeConn.mutate(target.id, {
              onSuccess: () => {
                setConfirmRevoke(null);
                toast(`${target.name} revoked`);
              },
            });
          }}
        >
          {revokeConn.isPending ? "Revoking…" : "Revoke access"}
        </button>
        <button
          type="button"
          disabled={revokeConn.isPending}
          className="hp-abtn hp-abtn--ghost hp-abtn--block"
          onClick={() => setConfirmRevoke(null)}
        >
          Cancel
        </button>
      </Sheet>
    </>
  );
}
