# Branches: What They Are and How to Clear Them Away

For the owner. All commands run in PowerShell, in the project's folder.

## Three kinds in `git branch -a`

| It looks like | What it is |
|---|---|
| `main`, `fix/something` | A branch **on this laptop**. The `*` marks the one you are on |
| `remotes/origin/fix/something` | This laptop's **note of a branch on GitHub**. It stays until you fetch with `--prune`, even if the branch is gone there |
| `remotes/origin/HEAD -> origin/main` | Only says that `main` is GitHub's main branch. Leave it |

A branch is only a name for a commit. Once its work is in `main`, deleting the name loses nothing.

## The usual way: a branch never goes to GitHub

An agent's block ends with `git branch -d <branch>`: the work is then in `main`, and the branch is gone. Now push **from `main`**:

```powershell
git push origin main
```

`git push` while still on the other branch makes git ask for an *upstream*. Don't set one: run the agent's block first. Setting one copies the branch to GitHub, where it stays and starts a pipeline of its own (which never deploys).

The one exception: work that moves to the other laptop half-way ([two-laptops.md](../plans/kotlin-android-rebuild/two-laptops.md)).

## Clearing one away

1. Is all of it in `main`? This lists what isn't; **no output means it is safe**:
   ```powershell
   git log --oneline origin/main..origin/<branch>
   ```
2. Delete it on GitHub:
   ```powershell
   git push origin --delete <branch>
   ```
3. On the other laptop, drop the notes of branches that are gone:
   ```powershell
   git fetch --prune
   ```

Git can do step 3 by itself from now on (once on each laptop): `git config --global fetch.prune true`.

On this laptop `git branch -d <branch>` refuses to delete work that isn't merged. `-D` deletes it anyway: don't use it without asking.

## Branches called `dependabot/...`

They belong to GitHub's helper for updates; each is a pull request. Don't merge them by hand and don't delete the branch: close the pull request on GitHub (its page also offers *Delete branch*), or run `gh pr close <number> --delete-branch`.
