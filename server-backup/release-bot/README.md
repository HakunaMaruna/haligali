# Hydra release announcer bot (backup server)

Simple one-shot bot: every 5 minutes it checks the update manifests and, when
a new `versionCode` appears, posts one article into the news channel.

## What it posts

An article (`HGART1`) with:

- small cover image hosted on the backup server
  (`/updates/assets/hydra-update-cover.jpg`);
- title «Hydra 1.0-N уже доступна»;
- short notes from the manifest;
- one download line for the single public app (GitHub numbered release and, when the backup
  mirror already has that version, backup-hosted APKs;
- link to the GitHub release page.

## Deployment on the backup server

```bash
mkdir -p ~/hydra-release-bot
python3 -m venv ~/hydra-release-bot/venv
~/hydra-release-bot/venv/bin/pip install 'slixmpp==1.8.5'

# bot.env (mode 600) on the backup host:
#   BOT_TOKEN=<hydra_updates_bot token>
#   HYDRA_NEWS_CHANNEL=hydranews@conference.localhost

mkdir -p /srv/updates/assets
cp hydra-update-cover.jpg /srv/updates/assets/

# seed current version so the bot does not announce an already-published build:
venv/bin/python announce_updates.py --seed-current

# cron (every 5 minutes), through an SSH tunnel to ejabberd loopback:
*/5 * * * * /home/user1/hydra-release-bot/venv/bin/python /home/user1/hydra-release-bot/announce_updates.py --ssh-tunnel root@201.8.90.241 >> /home/user1/hydra-release-bot/bot.log 2>&1
```

The bot account must have the `admin` affiliation in the news MUC room:

```bash
ejabberdctl set_room_affiliation hydranews conference.localhost hydra_updates_bot localhost admin
```

## Useful checks

```bash
# print the would-be post for the current manifest, without XMPP/state writes:
announce_updates.py --dry-run

# connect + join the channel, post nothing:
announce_updates.py --check-xmpp --ssh-tunnel root@201.8.90.241
```

## Bot catalog mirror

`server-backup/bot-catalog/sync-catalog.py` mirrors the sanitized public
catalog from the main server-admin API to
`https://backup.h2onetwork.pro/bots/catalog.json` every 15 minutes.
