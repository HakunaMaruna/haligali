# Profile Backup (Android) — Short Design

## Intent
Allow a user to move/decrypt their account history on a new device by exporting an encrypted backup from Profile. This is needed because OMEMO uses device-local keys (`filesDir/omemo`, Signal file store); a new device cannot decrypt old messages/favorites without the key material and local data.

## Goals
- Add backup UI in own Profile screen (`ProfileActivity`): "Create backup", "Restore backup", and a "?" help button with short instructions.
- Export/import one encrypted backup file via Android SAF (user can pick Google Drive/local storage).
- Backup includes OMEMO store + Room DB (`haligali.db*`) + shared_prefs (favorites/folders) + profile dir so old messages and favorites/local state can be restored.

## Non-goals / Anti-goals
- No Google Drive API/OAuth integration (SAF covers "save to Drive" simply).
- No iCloud implementation (Android repo only).
- No automatic background backup in MVP.
- No simultaneous multi-device OMEMO clone; restore is a transfer.

## Constraints
- E2EE: backup must be encrypted on-device before leaving app. Server/cloud never receives plaintext keys.
- OMEMO store is file-based (`SignalFileBasedOmemoStore` in `filesDir/omemo`).
- DB is Room `haligali.db` v3.
- Small change; keep UI consistent with existing profile cards.

## Approach (chosen)
SAF-based encrypted file backup (`.hgbak`).
- Format: JSON manifest + base64/zip payload encrypted with AES-256-GCM; key derived from user passphrase via PBKDF2-Hmac-SHA256 (high iteration count) with random salt. (PBKDF2 chosen for Android API availability without new deps.)
- Create backup: collect files -> zip bytes -> encrypt -> write to user-selected document (`ACTION_CREATE_DOCUMENT`).
- Restore backup: read selected document (`ACTION_OPEN_DOCUMENT`) -> decrypt with passphrase -> verify manifest -> replace local DB files and omemo dir safely (stop/clear managers, restore files, then prompt restart).
- "?" shows a short AlertDialog instruction.

Alternatives considered:
- Raw key copy: rejected (unsafe/incomplete; OMEMO needs full store/sessions).
- Google Drive API: rejected for MVP (OAuth/setup complexity; SAF already solves Drive pick).
- Plaintext export: rejected (leaks keys/messages).

## Design
- UI: new card in `activity_profile.xml` visible only for own profile (`self`) with title, "?" icon/button, short status text, `Create backup` and `Restore` buttons.
- Help text: explains what is included, that file is password-protected, save to Google Drive/secure place, restore on new device before use, and do not use same OMEMO identity on two active devices.
- Code: new `BackupManager` utility (zip/encrypt/decrypt/restore), small `BackupUi` helpers in ProfileActivity; strings in `strings.xml`. No new dependencies.
- Restore safety: confirm overwrite, require passphrase, restore DB/omemo atomically-ish (write temp then replace), then restart app process/UI to reload DB/OMEMO.

## Builder notes / calls
- Passphrase required (min length 8) for export and restore.
- Media cache not included (can be re-downloaded); OMEMO store + DB are enough for key/history/favorites restore.
- After restore, app restarts to avoid stale Room/OMEMO singletons.
