# Threat Review of a Pipeline

For step 7 of [the skill](../SKILL.md). A pipeline holds keys to the server and the packages, so it is a target of its own.

## What counts as a finding

Trace the whole way and read the code, not just search results:

1. **Way in:** who can start it, and how (a pull request from a fork, an issue, a branch name, a package, a stolen account)?
2. **What they send:** the actual text or code.
3. **How it runs:** the line that executes it.
4. **What they get:** a secret, a write token, the server, a published image.

All four: report it with the repair. One uncertain: list it under *needs checking*, and say which. Otherwise leave it out. Say also what already protects against it.

## What to look for

| Look at | Dangerous | Safe |
|---|---|---|
| **Triggers** | `pull_request_target` or `workflow_run` that checks out or runs a stranger's code | `pull_request`: a fork's code gets no secrets and a read-only token |
| **Text from outside** | `${{ github.event.pull_request.title }}`, `github.head_ref`, comments or commit messages inside `run:` | Passed through `env:` and used as `"$NAME"` |
| **Comment commands** | A comment starts a job without checking who wrote it | Only named people or roles |
| **Permissions** | No `permissions:`, or write access for the whole workflow | `contents: read` at the top, more only for the job that needs it |
| **Secrets** | Given to a whole job or to steps that run downloaded code; printed; passed as an argument | Given to the one step that needs them; an environment that only `main` may use |
| **Checkout** | The token stays on disk while other code runs | `persist-credentials: false` |
| **Actions and images** | A tag or branch (`@v4`, `@main`, `:latest`) | A full commit SHA or digest, with the version beside it |
| **Downloads** | `curl … \| bash`; a file used without a checksum | A pinned version and a checked SHA-256 |
| **Packages** | Installing without the lockfile; install scripts of unknown packages; a brand-new release | Frozen lockfile, checksums, a waiting time for new releases |
| **Caches and artifacts** | A job with secrets runs something a pull request could have stored | Caches of downloads that are checked again; no artifacts from pull requests in deploy jobs |
| **Deploy** | Any branch can deploy; host key not checked; a shell on the server | Only `main` after every check; known host; a key that allows one command |
| **Own computers** | Self-hosted runners for a public repository | GitHub's throwaway computers |
| **AI agents in jobs** | An agent with secrets reads issues or pull requests | No secrets, no write access, or no such job |

Also ask: **can a check be passed by without anyone noticing?** A job missing from `needs`, `continue-on-error`, `|| true`, a pipe without `pipefail`, an `if:` that is never true, a scanner that finds nothing because it scanned nothing.

## Tools

They help you look; they don't replace tracing the way in.

| Tool | Finds |
|---|---|
| `actionlint` | Mistakes in workflows, some unsafe expressions |
| `zizmor` | Security holes in workflows |
| `gitleaks` | Secrets in files and history |
| `trivy` | Known vulnerabilities in packages and images |
| `shellcheck` | Mistakes in shell scripts |

Pin each one by digest or SHA. To prove a secret scanner, plant a made-up value in the right format, never a real key, and never commit it.

## If a secret has leaked

Tell the user first, and don't repeat the value. It must be **replaced where it was issued**; removing it from the files or the history isn't enough. Then find out how it got there and close that way.

## Sources

Written for this skill, with ideas from [getsentry/skills `gha-security-review`](https://github.com/getsentry/skills) (Apache-2.0: complete attack paths, no invented findings). The method in `SKILL.md` also takes ideas from [mthines/agent-skills `ci-auto-fix`](https://github.com/mthines/agent-skills) (MIT), [kentoshimizu/sw-agent-skills `github-fix-ci`](https://github.com/kentoshimizu/sw-agent-skills) and [llama-farm/llamafarm `fix-ci`](https://github.com/llama-farm/llamafarm) (Apache-2.0). No text was copied.
