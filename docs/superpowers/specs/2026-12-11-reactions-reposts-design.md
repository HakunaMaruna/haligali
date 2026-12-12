# Emoji reactions + like/repost counters (variant A: synced)

Date: 2026-12-11. Owner request: Telegram-style emoji reaction panel on
long-press (top emojis row, expandable to full grid), like counter and
repost counter everywhere a message can be liked (chat, channel, wall).

## Current state (findings)

- Like is a local boolean `Msg.liked` + `ChatStore.toggleLike`; it is not
  synced, and not even persisted (no Room column), so it resets on restart.
- No repost counter anywhere; forwarding only writes `forwardedFrom` label.
- Emoji input picker exists (`emoji_picker` layout, hardcoded array in
  ChatKitChatActivity) — reusable pattern and emoji source.
- Reliable control transport exists: plain-text control stanzas
  (`HGDEL1:`, `HGCLEAR1:`) via `sendControlReliableAsync`, MAM-archived,
  handled in 1-1 `handleIncoming` and in the MUC listener. This is the
  transport for reactions/reposts.

## Approach A (chosen by owner 2026-12-11): synced reactions

Wire (plain control bodies, same security posture as delete/clear):

- `HGREACT1:<msgId>:<emoji>` — sender's NEW reaction state; emoji empty
  means cleared. Receiver stores per-sender state, so MAM replay is
  idempotent. Sender key = bare JID (1-1) or full occupant JID (MUC).
- `HGREPOST1:<origMsgId>` — sent to the original message's chat when the
  original is forwarded; dedupe key = senderKey + target bare JID stored
  in a per-message set, count = set size (replay-safe).

Old builds receiving these prefixes will show them as text until updated;
both devices move to this build together.

## Storage

Room v4 -> v5 (`MIGRATION_4_5`): `reactionUsers TEXT`, `repostUsers TEXT`,
`myReaction TEXT` on messages. Encodings: reactionUsers =
`key␁emoji;key␁emoji` (U+0001 separator), repostUsers = `;`-joined dedupe
keys. Counts derived at bind time. `liked` kept in sync with
`myReaction == "❤️"` (also fixes like persistence across restarts).

## UI

- Long-press menu (`msg_context_menu`) gains a reaction bar at top:
  popular emojis (🔥👍👎❤️🥰👏😁😮😢) + expand button toggling a full
  emoji grid page inside the same popup (`PopupWindow.update()`).
  Shared helper `ReactionPanel` used by chat and wall activities.
- Double-tap still toggles ❤️ (now synced).
- Chips row under every message (bubble + article card): `emoji ×N`,
  own reaction highlighted; tap own chip again clears it, tap another
  chip switches. Repost count appended to the meta line (`↗ N`).
- Forward hooks (chat + wall single-message forward) record the repost
  locally and emit `HGREPOST1:` to the source chat. Favorites copy is
  not a repost.

## Non-goals

- Selection-mode multi-forward repost counting (later).
- XEP-0444; server-side changes; reaction attribution UI beyond counts.

## Build order

Msg/ChatStore/Room -> XmppManager transport -> layouts/drawables ->
ReactionPanel -> MessageAdapter chips -> activities wiring -> build.
