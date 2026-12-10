# Profile Backup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add encrypted backup/restore in the user's own profile so OMEMO keys and local chat/favorites data can be moved to a new device.

**Architecture:** A pure-Java `BackupFormat` handles passphrase KDF + AES-GCM encryption/decryption of a ZIP payload (unit-tested). `BackupManager` (Android) collects/restores `filesDir/omemo` and Room DB files (`haligali.db*`) and exposes create/restore helpers used by `ProfileActivity` via SAF document pickers. Profile shows a self-only backup card with "?" help.

**Tech Stack:** Java (Android), Room, existing app utilities, JUnit 4 (`app/src/test`), Gradle.

**Spec:** `docs/superpowers/specs/2026-12-10-profile-backup-design.md`

## Global Constraints

- E2EE: backup file is encrypted on-device before export; never upload plaintext keys/messages.
- Backup must include OMEMO store dir `filesDir/omemo` and Room DB files `databases/haligali.db`, `haligali.db-wal`, `haligali.db-shm` when present.
- Backup is transfer-oriented (one active OMEMO identity/device at a time); restore overwrites local data and restarts app.
- No new Gradle dependencies and no Google Drive/iCloud SDK; use Android SAF (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`).
- File format magic `HGBACKUP1`, version `1`, PBKDF2WithHmacSHA256 (120000 iterations, salt 16 bytes), AES-256-GCM (IV 12 bytes).
- UI text Russian, consistent with existing profile/settings style.

## Review Focus

- Wrong passphrase on restore: must fail with a clear error and leave existing local data untouched.
- Missing `wal/shm` or missing omemo/profile/prefs: backup/restore must still succeed (include only existing files).
- Restore while DB/OMEMO singletons are live: must close/reset safely and force process restart to avoid stale state.
- User cancels SAF picker or passphrase dialog: no crash, no partial overwrite.
- Large file I/O on main thread: create/restore work runs off UI thread and shows progress/error via Toast/dialog.

---

### Task 1: Encrypted backup format (pure Java, TDD)

**Files:**
- Create: `app/src/main/java/com/haligali/messenger/util/BackupFormat.java`
- Test: `app/src/test/java/com/haligali/messenger/util/BackupFormatTest.java`

**Interfaces:**
- Produces: `BackupFormat.encrypt(byte[] plainZip, char[] password)` -> `byte[] container`
- Produces: `BackupFormat.decrypt(byte[] container, char[] password)` -> `byte[] plainZip`
- Produces: `BackupFormat.InvalidBackupException extends Exception` (bad format / wrong password / corrupt)

- [ ] **Step 1: Write the failing test**

```java
package com.haligali.messenger.util;

import org.junit.Test;
import static org.junit.Assert.*;

public class BackupFormatTest {
    @Test
    public void roundTrip() throws Exception {
        byte[] plain = "hello-backup".getBytes("UTF-8");
        byte[] enc = BackupFormat.encrypt(plain, "pass12345".toCharArray());
        byte[] dec = BackupFormat.decrypt(enc, "pass12345".toCharArray());
        assertArrayEquals(plain, dec);
        assertFalse(new String(enc, "ISO-8859-1").contains("hello-backup"));
    }

    @Test(expected = BackupFormat.InvalidBackupException.class)
    public void wrongPasswordFails() throws Exception {
        byte[] enc = BackupFormat.encrypt("secret".getBytes("UTF-8"), "pass12345".toCharArray());
        BackupFormat.decrypt(enc, "wrongpass".toCharArray());
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd /tmp/opencode/hg-hydra && ./gradlew :app:testDebugUnitTest --tests com.haligali.messenger.util.BackupFormatTest 2>&1 | tail -40`
Expected: FAIL (class/method missing).

- [ ] **Step 3: Implement minimal `BackupFormat`**

```java
package com.haligali.messenger.util;

import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.util.Arrays;

public final class BackupFormat {
    public static final String MAGIC = "HGBACKUP1";
    public static final int VERSION = 1;
    static final int SALT_LEN = 16;
    static final int IV_LEN = 12;
    static final int ITERATIONS = 120000;
    static final int KEY_BITS = 256;

    public static final class InvalidBackupException extends Exception {
        public InvalidBackupException(String m) { super(m); }
        public InvalidBackupException(String m, Throwable c) { super(m, c); }
    }

    public static byte[] encrypt(byte[] plainZip, char[] password) throws Exception { /* PBKDF2 + AES/GCM, return MAGIC+ver+salt+iv+cipher */ }
    public static byte[] decrypt(byte[] container, char[] password) throws Exception { /* validate header, derive key, decrypt; throw InvalidBackupException on bad format/wrong pass */ }
}
```

Implement body: header = MAGIC(8)+VERSION(1)+salt(16)+iv(12). Key = PBKDF2WithHmacSHA256(password,salt,ITERATIONS,KEY_BITS). Cipher AES/GCM/NoPadding with 128-bit tag. On any auth/format failure throw `InvalidBackupException`.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd /tmp/opencode/hg-hydra && ./gradlew :app:testDebugUnitTest --tests com.haligali.messenger.util.BackupFormatTest 2>&1 | tail -40`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
cd /tmp/opencode/hg-hydra && git add app/src/main/java/com/haligali/messenger/util/BackupFormat.java app/src/test/java/com/haligali/messenger/util/BackupFormatTest.java && git commit -m "feat: add encrypted backup container format"
```

### Task 2: BackupManager file collection/restore (Android)

**Files:**
- Create: `app/src/main/java/com/haligali/messenger/util/BackupManager.java`
- Modify: `app/src/main/java/com/haligali/messenger/db/AppDatabase.java` (add `closeInstance()` to safely release singleton before restore)

**Interfaces:**
- Consumes: `BackupFormat.encrypt/decrypt`
- Produces: `BackupManager.createBackup(Context ctx, char[] password)` -> `byte[] container`
- Produces: `BackupManager.restoreBackup(Context ctx, byte[] container, char[] password)` -> `void` (restores files; throws on invalid/corrupt)
- Produces: `BackupManager.restartApp(Activity a)` -> `void`
- Produces: `AppDatabase.closeInstance()` closes and nulls singleton.

- [ ] **Step 1: Add DB close hook**

In `AppDatabase.java` add:

```java
public static synchronized void closeInstance() {
    if (INSTANCE != null) {
        try { INSTANCE.close(); } catch (Throwable ignored) {}
        INSTANCE = null;
    }
}
```

- [ ] **Step 2: Implement `BackupManager`**

```java
public final class BackupManager {
    public static byte[] createBackup(Context ctx, char[] password) throws Exception { /* zip omemo dir + databases/haligali.db* + manifest.json, return BackupFormat.encrypt */ }
    public static void restoreBackup(Context ctx, byte[] container, char[] password) throws Exception { /* decrypt, unzip to temp, validate manifest, close DB, replace omemo/db files, cleanup temp */ }
    public static void restartApp(Activity a) { /* launch launcher activity new task + clear task, finishAffinity, killProcess */ }
}
```

Implementation notes:
- Zip entries: `manifest.json`, `omemo/<relative>`, `profile/<relative>`, `prefs/<name>.xml`, `db/haligali.db`, `db/haligali.db-wal`, `db/haligali.db-shm`.
- Skip missing optional files. If no omemo dir, still backup DB/prefs and set manifest flags.
- Restore writes to temp dir under `ctx.getCacheDir()/backup_restore`; only after full decrypt+unzip+validate copy over targets; then delete temp.
- Before DB replace: `AppDatabase.closeInstance()`.
- OMEMO/profile replace: delete target dirs contents then copy restored files.
- Prefs restore: copy xml files into `ctx.getDataDir()/shared_prefs/` (overwrite existing with same names).
- Never partially overwrite on decrypt failure (decrypt happens before any replace).

- [ ] **Step 3: Compile check**

Run: `cd /tmp/opencode/hg-hydra && ./gradlew :app:compileAliceDebugJavaWithJavac 2>&1 | tail -40`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Commit**

```bash
cd /tmp/opencode/hg-hydra && git add app/src/main/java/com/haligali/messenger/util/BackupManager.java app/src/main/java/com/haligali/messenger/db/AppDatabase.java && git commit -m "feat: add backup manager for omemo store and local db"
```

### Task 3: Profile UI + help dialog + wiring

**Files:**
- Modify: `app/src/main/res/layout/activity_profile.xml`
- Modify: `app/src/main/java/com/haligali/messenger/ui/ProfileActivity.java`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `BackupManager.createBackup/restoreBackup/restartApp`
- Produces: self-only backup card UI, "?" help dialog, create/restore SAF flows.

- [ ] **Step 1: Add strings**

Add to `strings.xml`:

```xml
<string name="backup_title">Резервная копия</string>
<string name="backup_help">?</string>
<string name="backup_create">Создать копию</string>
<string name="backup_restore">Восстановить</string>
<string name="backup_hint">Зашифрованная копия ключей OMEMO и локальных чатов/избранного. Нужна для переноса на новое устройство.</string>
<string name="backup_help_title">Как работает резервная копия</string>
<string name="backup_help_text">• Копия сохраняется в зашифрованный файл (.hgbak). Пароль знаете только вы.\n• Внутри: ключи OMEMO и локальная база чатов/избранного.\n• Сохранить можно в Google Drive/файлы через системное окно.\n• Для переноса: на новом устройстве войдите в аккаунт, нажмите «Восстановить» и выберите файл.\n• Это перенос, а не клон: не используйте одну копию на двух активных устройствах одновременно.</string>
<string name="backup_password_title">Пароль резервной копии</string>
<string name="backup_password_hint">Пароль (мин. 8 символов)</string>
<string name="backup_password_confirm">Повторите пароль</string>
<string name="backup_password_wrong">Неверный пароль или повреждённая копия</string>
<string name="backup_password_short">Пароль должен быть не короче 8 символов</string>
<string name="backup_password_mismatch">Пароли не совпадают</string>
<string name="backup_creating">Создаём резервную копию…</string>
<string name="backup_restoring">Восстанавливаем копию…</string>
<string name="backup_created">Резервная копия сохранена</string>
<string name="backup_restored">Копия восстановлена. Приложение перезапустится.</string>
<string name="backup_restore_confirm_title">Восстановить копию?</string>
<string name="backup_restore_confirm">Текущие локальные чаты и ключи OMEMO на этом устройстве будут заменены данными из копии. Продолжить?</string>
<string name="backup_cancel">Отмена</string>
<string name="backup_error">Ошибка резервного копирования</string>
```

- [ ] **Step 2: Add backup card to `activity_profile.xml`**

Insert a new `LinearLayout` card (same style as `fingerprintCard`) with id `backupCard`, `visibility="gone"` by default. Inside:
- header row: icon (`@drawable/ic_lock` or existing), title `@string/backup_title`, right side `TextView` id `backupHelp` with text `@string/backup_help` (small round/tap target).
- hint `TextView` `@string/backup_hint`.
- two buttons/`TextView` buttons: `backupCreate` (`@string/backup_create`) and `backupRestore` (`@string/backup_restore`).

Use existing drawables/styles (`bg_card`, `bg_input`, `bg_button`, `TextAppearance`/sizes already used).

- [ ] **Step 3: Wire `ProfileActivity`**

In `ProfileActivity.java`:
- Add fields: `ActivityResultLauncher<String> createBackupLauncher`, `ActivityResultLauncher<String[]> openBackupLauncher`, `volatile char[] pendingBackupPassword`.
- Register launchers in `onCreate` before use:
  - create: `CreateDocument("application/octet-stream")` callback -> if uri != null run background `BackupManager.createBackup` then write bytes to `getContentResolver().openOutputStream(uri)`, toast success/failure.
  - open: `OpenDocument()` callback -> if uri != null ask passphrase, then confirm overwrite dialog, then background restore from `openInputStream(uri)`, toast+`BackupManager.restartApp(this)`.
- In `onCreate` when `self` is true:
  - show `backupCard`.
  - `backupHelp` click -> `new AlertDialog.Builder(this).setTitle(R.string.backup_help_title).setMessage(R.string.backup_help_text).setPositiveButton(android.R.string.ok,null).show();`
  - `backupCreate` click -> prompt passphrase+confirm (min 8, match) -> launch create with suggested name `haligali-backup-<timestamp>.hgbak`.
  - `backupRestore` click -> launch open with `new String[]{"application/octet-stream","*/*"}`.
- Background work via `new Thread(...).start()` + `runOnUiThread(...)` (matches project style).
- Add helper methods: `promptPasswordForCreate()`, `promptPasswordForRestore(Uri)`, `showError(Throwable)`, `readAll(InputStream)`.

Keep changes minimal; no new deps.

- [ ] **Step 4: Build/compile check**

Run: `cd /tmp/opencode/hg-hydra && ./gradlew :app:compileAliceDebugJavaWithJavac 2>&1 | tail -40`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
cd /tmp/opencode/hg-hydra && git add app/src/main/res/layout/activity_profile.xml app/src/main/java/com/haligali/messenger/ui/ProfileActivity.java app/src/main/res/values/strings.xml && git commit -m "feat: add encrypted profile backup with help dialog"
```

### Task 4: Manual sanity + final notes

**Files:**
- Modify: none (unless compile fixes needed)

- [ ] **Step 1: Run unit tests**

Run: `cd /tmp/opencode/hg-hydra && ./gradlew :app:testDebugUnitTest --tests com.haligali.messenger.util.BackupFormatTest 2>&1 | tail -40`
Expected: PASS.

- [ ] **Step 2: Run compile**

Run: `cd /tmp/opencode/hg-hydra && ./gradlew :app:compileAliceDebugJavaWithJavac 2>&1 | tail -40`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Smoke checklist (report to user)**

- Own profile shows "Резервная копия" card and "?" opens instruction dialog.
- "Создать копию" asks password, opens system save dialog, writes `.hgbak`.
- "Восстановить" opens file picker, asks password, confirms overwrite, restores and restarts app.
- Wrong password shows error and does not replace data.

- [ ] **Step 4: Commit any final fix (if needed)**

```bash
cd /tmp/opencode/hg-hydra && git status --short
```
