# Bots: BotFather + Bot API gateway (deployed on 201.8.90.241)

Sources live here in git; runtime copies live on the server:
- `botfather/botfather.py` → `/opt/botfather/botfather.py` (systemd `hg-botfather`)
- `botapi/botapi.py` → `/opt/botapi/botapi.py` (systemd `hg-bot-api`, binds 172.17.0.1:8789)
- `media_server.py` → `/opt/haligali/media_server.py` (docker `haligali-media`, port 8081)

Deploy: copy the file, `python3 -m py_compile`, restart the service.
Backups on the server use the suffix `.bak-YYYYMMDD`.

## BotFather (XMPP account `botfather@localhost`)
Speaks the app ECDH protocol (HGKEY1:/HGENC1:). Owner-gated
(`BOTFATHER_OWNERS` env, default `alice@localhost`):
- `/newbot <name>` — create bot XMPP account, token = its password
- `/mybots` — list your bots
- `/token <name>` — rotate token (old one stops working)
- `/setdescription <name> <text>` / `/setabouttext <name> <text>`
- `/setcommands <name>` — following lines are `/command description`
- `/revoke <name>` / `/deletebot <name>` — unregister bot, token dies

State files (never commit): `/opt/botfather/bots.json` (bot records incl.
tokens, chmod 600), `keys.json` (ECDH keys), `creds.txt` (botfather password).

## Bot API gateway (Telegram-style HTTP)
`https://xmpp.h2onetwork.pro/bot<TOKEN>/<method>` (Caddy → 172.17.0.1:8789).
Token auth by SHA-256 digest against bots.json. Methods:
getMe, getUpdates, setWebhook, deleteWebhook, getWebhookInfo,
getMyCommands, setMyCommands, deleteMyCommands,
sendMessage (inline keyboards via `reply_markup.inline_keyboard` → HGBTN1:),
sendPhoto, sendDocument (encrypted media upload), deleteMessage (HGDEL1:),
forwardMessage, answerCallbackQuery (callbacks arrive as `callback_query`
updates from client `HGCB1:` messages), sendChatAction (XEP-0085 chatstates).

SSRF guard: webhook/file URLs must resolve only to globally-routable
addresses (`_assert_public_url`), redirects re-validated.

Not implemented yet: editMessageText/Media (needs a client edit protocol),
sendVideo/Audio/Voice/Sticker/Location/Poll, getFile, group-chat bot actions.
