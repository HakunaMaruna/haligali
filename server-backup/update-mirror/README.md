# Hydra Android update mirror

## Recommended architecture

**GitHub is canonical; the backup server is a mirror. The app checks both and
uses the highest valid build.**

```text
GitHub Actions build
  ├─ releases/download/build-<N>/app-alice-<N>.apk
  ├─ releases/download/build-<N>/app-bob-<N>.apk
  └─ releases/download/apk-latest/latest.json
          │
          │  cron on backup server every 15 minutes
          ▼
backup.h2onetwork.pro/updates/
  ├─ latest.json                    (APK URLs rewritten to this host)
  ├─ app-alice-<N>.apk
  └─ app-bob-<N>.apk
```

The Android app (`util/UpdateManager.java`) fetches both manifests, keeps only
entries for its own package (`...alice` or `...bob`), selects the maximum
`versionCode`, then verifies:

1. HTTPS URL and expected size;
2. SHA-256 from the manifest;
3. APK package name and `versionCode` via `PackageManager`;
4. signing certificate equality with the installed app.

If the backup mirror is temporarily behind GitHub, GitHub still wins. If
GitHub is unreachable, the mirror still wins. For the same version the mirror
is tried first and GitHub is the download fallback.

## User-visible behavior

Settings → **Обновления** contains:

- **Проверить обновления** — manual check;
- **Автопроверка обновлений** — WorkManager periodic check every 12 hours;
- **Скачивать обновления автоматически** — background APK download;
- **Только по Wi-Fi** — automatic downloads wait for an unmetered network.

Android does not allow an ordinary sideloaded app to install silently, even
with `REQUEST_INSTALL_PACKAGES`. Background mode therefore downloads and
verifies the APK, then posts an **«Установить»** notification. Installing
still opens the standard Android confirmation.

## Deploy on the backup server

DNS already resolves `backup.h2onetwork.pro` to the backup host.

```bash
sudo apt-get update
sudo apt-get install -y caddy

sudo install -d -o caddy -g caddy /srv/updates
sudo cp /etc/caddy/Caddyfile /etc/caddy/Caddyfile.bak.$(date +%Y%m%d%H%M%S)
sudo install -m 644 Caddyfile /etc/caddy/Caddyfile

mkdir -p ~/update-mirror
install -m 755 sync-updates.py ~/update-mirror/sync-updates.py

# Run once, then every 15 minutes from cron:
python3 ~/update-mirror/sync-updates.py

(crontab -l 2>/dev/null; echo '*/15 * * * * /usr/bin/python3 /home/user1/update-mirror/sync-updates.py >> /home/user1/update-mirror/sync.log 2>&1') | crontab -

sudo caddy validate --config /etc/caddy/Caddyfile
sudo systemctl enable --now caddy
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
```

If Caddy is installed from the official Caddy APT repository, its systemd
unit runs the service as the `caddy` user. `/srv/updates` must be readable by
that user; the sync job runs as `user1`, so make the directory writable by
`user1` and readable by `caddy` (for example group `caddy` with `2775`).

## Verify

```bash
curl -fsS https://backup.h2onetwork.pro/updates/latest.json

python3 - <<'PY'
import hashlib, json, urllib.request
from pathlib import Path
m = json.load(urllib.request.urlopen(
    "https://backup.h2onetwork.pro/updates/latest.json"))
for flavor, entry in m["flavors"].items():
    data = urllib.request.urlopen(entry["apkUrl"]).read()
    assert len(data) == entry["sizeBytes"]
    assert hashlib.sha256(data).hexdigest() == entry["sha256"]
    print(flavor, "ok")
PY
```

## Rollback

The mirror is expendable: stop its cron entry and Caddy, and clients fall
back to GitHub. To disable updates in already-installed clients, turn off
**Автопроверка обновлений** in Settings. A bad build that has already been
installed should be superseded by a higher `versionCode` build.
