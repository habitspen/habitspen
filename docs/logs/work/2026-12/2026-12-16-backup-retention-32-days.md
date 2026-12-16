# Backup retention wording: up to 32 days

## 1. Branch, date and status
16 December 2026. Wording only, prepared on `docs/backup-retention-32-days` from `main` at `807d079`.

## 2. Owner decisions
The owner chose to tell users that encrypted backups are kept **up to 32 days** (previously "up to 30 days" / "within 30 days"). The owner will also set the Backblaze bucket's Default Retention back to **30 days** (it showed 31), to match [backups-and-restore.md](../../../operations/backups-and-restore.md).

## 3. What the app does now
Every place that tells users how long backups keep their data now says 32 days: the public privacy page, the account deletion page, the web and Android Settings (delete account, export), and the deletion-request and account-deleted emails. Backups really live about 32 days: the bucket locks each file 30 days, hides it at day 31 and deletes it at day 32. A hidden file still exists, so "30 days" was about two days short. The lock length does not change this; only the lifecycle rule does, and shortening it would put the 30-day point-in-time restore window at risk.

## 4. What was checked
Web lint, unit tests and build; backend tests and migration check; Android analyze and tests. No test asserted the old wording.

## 5. Owner actions
- Backblaze → the backup bucket → Object Lock → Default Retention: **Governance, 30 days**. This applies to new files only. Existing files keep their 31-day lock and are deleted at day 32 as before.
- The Android text changes reach users with the next app build.

## 6. Scope
Backup settings, scripts and the lifecycle rule are unchanged. [privacy-and-retention.md](../../../product/privacy-and-retention.md) already said "~32 days max".

## 7. Follow-up
If the bucket's lifecycle rule ever changes, update the same wording in every file listed below.

## 8. Files changed
- `frontends/browser/src/app/(info)/privacy/page.tsx`
- `frontends/browser/src/app/(account)/delete-account/page.tsx`
- `frontends/browser/src/components/settings/settings-screen.tsx`
- `frontends/mobile/lib/ui/settings_sheets.dart`
- `backend/app/emails.py`
- `docs/product/play-store-listing.md`
- `docs/logs/work/2026-12/2026-12-16-backup-retention-32-days.md`
