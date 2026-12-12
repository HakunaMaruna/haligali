#!/usr/bin/env python3
"""HaliGali ejabberd admin dashboard API. Run on server; admin-only."""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import html as _html
import json
import math
import os
import shutil
import sqlite3
import subprocess
import threading
import time
import urllib.parse
import urllib.request
import urllib.error
import socket
from collections import deque
from concurrent.futures import ThreadPoolExecutor

DOMAIN = os.environ.get("EJABBERD_DOMAIN", "localhost")
MUC_SERVICE = os.environ.get("EJABBERD_MUC", "conference." + DOMAIN)
CONTAINER = os.environ.get("EJABBERD_CONTAINER", "haligali-ejabberd")
PORT = int(os.environ.get("PORT", "8787"))
HOST = os.environ.get("HOST", "127.0.0.1")

_history = deque(maxlen=120)
_prev_cpu = None
_lock = threading.Lock()
# --- Caches ---------------------------------------------------------------
# Every ejabberdctl call is a `docker exec` + Erlang node connect (expensive).
# The dashboard used to run hundreds of them per request, every 5s, with no
# caching or coalescing, which saturated the CPU on prod. Read commands are
# cached briefly; whole endpoint snapshots are cached and computed once.
_cache_lock = threading.RLock()
_cache = {}          # endpoint key -> (expires_at, value)
_ej_cache = {}       # tuple(args) -> (expires_at, (stdout, stderr, code))

_EJ_READ_TTL = {
    "connected_users": 5,
    "connected_users_info": 5,
    "connected_users_number": 5,
    "connected_users_vhost": 5,
    "user_sessions_info": 5,
    "registered_users": 30,
    "registered_vhosts": 60,
    "list_banned": 15,
    "get_mam_count": 30,
    "get_offline_count": 30,
    "muc_online_rooms": 10,
    "get_room_occupants_number": 10,
    "get_room_options": 60,
    "get_loglevel": 60,
    "modules_installed": 300,
    "modules_available": 300,
}

def _cache_get(store, key):
    with _cache_lock:
        hit = store.get(key)
        if hit and hit[0] > time.time():
            return hit[1]
    return None

def _cache_put(store, key, ttl, value):
    with _cache_lock:
        store[key] = (time.time() + ttl, value)

_inflight = {}  # endpoint key -> Event, while one thread computes it

def cached(key, ttl, fn):
    """Return a cached snapshot, computing it once if stale (coalesced)."""
    while True:
        hit = _cache_get(_cache, key)
        if hit is not None:
            return hit
        with _cache_lock:
            hit = _cache_get(_cache, key)
            if hit is not None:
                return hit
            ev = _inflight.get(key)
            if ev is None:
                ev = threading.Event()
                _inflight[key] = ev
                owner = True
            else:
                owner = False
        if not owner:
            ev.wait()
            continue
        try:
            value = fn()  # may raise; exceptions are never cached
        except BaseException:
            with _cache_lock:
                _inflight.pop(key, None)
            ev.set()
            raise
        _cache_put(_cache, key, ttl, value)
        with _cache_lock:
            _inflight.pop(key, None)
        ev.set()
        return value

def invalidate_caches():
    with _cache_lock:
        _cache.clear()
        _ej_cache.clear()

def parallel_map(fn, items, workers=8):
    if not items:
        return []
    if len(items) == 1 or workers <= 1:
        return [fn(x) for x in items]
    with ThreadPoolExecutor(max_workers=min(workers, len(items))) as ex:
        return list(ex.map(fn, items))


def run(cmd, timeout=8):
    try:
        p = subprocess.run(cmd, text=True, capture_output=True, timeout=timeout, check=False)
        return (p.stdout or "").strip(), (p.stderr or "").strip(), p.returncode
    except Exception as e:
        return "", str(e), 1

def _ej_run(args, timeout=8):
    return run(["docker", "exec", CONTAINER, "ejabberdctl"] + args, timeout=timeout)

def ej(args, timeout=8):
    key = tuple(str(a) for a in args)
    ttl = _EJ_READ_TTL.get(key[0] if key else "")
    if ttl:
        hit = _cache_get(_ej_cache, key)
        if hit is not None:
            out, err, code = hit
            return out if code == 0 else ""
    out, err, code = _ej_run(args, timeout=timeout)
    if ttl:
        _cache_put(_ej_cache, key, ttl, (out, err, code))
    return out if code == 0 else ""

def ej_result(args, timeout=8):
    key = tuple(str(a) for a in args)
    ttl = _EJ_READ_TTL.get(key[0] if key else "")
    if ttl:
        hit = _cache_get(_ej_cache, key)
        if hit is not None:
            return hit
    res = _ej_run(args, timeout=timeout)
    if ttl:
        _cache_put(_ej_cache, key, ttl, res)
    return res

def lines(s):
    return [x.strip() for x in (s or "").splitlines() if x.strip() and not x.startswith("Unhandled exception")]

def raw_lines(s):
    return [x for x in (s or "").splitlines() if x.strip() and not x.startswith("Unhandled exception")]

import re

BOTS_FILE = "/opt/botfather/bots.json"
ROLES_FILE = "/opt/botfather/roles.json"
REPORTS_FILE = "/opt/botfather/reports.json"
BOT_NAME_RE = re.compile(r"^[a-z][a-z0-9_]{1,25}_bot$")


def bots_load():
    try:
        with open(BOTS_FILE) as f:
            d = json.load(f)
            return d if isinstance(d, dict) else {}
    except Exception:
        return {}


def bots_save(bots):
    tmp = BOTS_FILE + ".tmp"
    with open(tmp, "w") as f:
        json.dump(bots, f, ensure_ascii=False, indent=1)
    os.chmod(tmp, 0o600)
    os.replace(tmp, BOTS_FILE)


def _load_json_file(path, default):
    try:
        with open(path) as f:
            d = json.load(f)
        return d if isinstance(d, type(default)) else default
    except Exception:
        return default


def _save_json_file(path, data):
    tmp = path + ".tmp-%d" % os.getpid()
    with open(tmp, "w") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)
        f.flush()
        os.fsync(f.fileno())
    os.chmod(tmp, 0o600)
    os.replace(tmp, path)


def roles_load():
    d = _load_json_file(ROLES_FILE, {})
    return d if isinstance(d, dict) else {}


def roles_save(roles):
    _save_json_file(ROLES_FILE, roles)


def is_moderator(roles, bare):
    entry = roles.get((bare or "").lower()) if isinstance(roles, dict) else None
    return bool(entry and entry.get("role") == "moderator")


def public_roles_snapshot():
    roles = roles_load()
    out = []
    for jid in sorted(roles):
        entry = roles.get(jid) or {}
        if entry.get("role") == "moderator":
            out.append({"jid": jid, "role": "moderator"})
    return {"generatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "roles": out}


def reports_load():
    d = _load_json_file(REPORTS_FILE, [])
    return d if isinstance(d, list) else []


def reports_save(reports):
    _save_json_file(REPORTS_FILE, reports)


def bots_snapshot():
    bots = bots_load()
    out = []
    for name in sorted(bots):
        r = bots[name] or {}
        out.append({
            "name": name,
            "jid": name + "@" + DOMAIN,
            "owner": r.get("owner"),
            "created": r.get("created"),
            "webhook_url": r.get("webhook_url"),
            "has_secret": bool(r.get("webhook_secret")),
            "has_token": bool(r.get("token") or r.get("token_sha256")),
        })
    return {"bots": out}


BOTAPI_DB_FILE = "/opt/botapi/updates.db"
RATINGS_FILE = "/opt/botfather/ratings.json"


def _ratings_load():
    try:
        with open(RATINGS_FILE) as f:
            d = json.load(f)
        return d if isinstance(d, dict) else {}
    except Exception:
        return {}


def _bot_stats():
    """Per-bot counters from the BotAPI sqlite DB (read-only; {} on any failure)."""
    out = {}
    try:
        conn = sqlite3.connect("file:%s?mode=ro" % BOTAPI_DB_FILE, uri=True, timeout=3)
        try:
            queries = {
                "users": ("SELECT bot, COUNT(DISTINCT chat) FROM "
                          "(SELECT bot, chat FROM updates UNION ALL SELECT bot, chat FROM sent "
                          "UNION ALL SELECT bot, chat FROM callbacks) GROUP BY bot"),
                "messagesSent": "SELECT bot, COUNT(*) FROM sent GROUP BY bot",
                "updates": "SELECT bot, COUNT(*) FROM updates GROUP BY bot",
                "lastTs": ("SELECT bot, MAX(ts) FROM "
                           "(SELECT bot, ts FROM updates UNION ALL SELECT bot, ts FROM sent "
                           "UNION ALL SELECT bot, ts FROM callbacks) GROUP BY bot"),
            }
            for field, sql in queries.items():
                try:
                    for bot, value in conn.execute(sql).fetchall():
                        if not bot:
                            continue
                        key = str(bot).split("@")[0].lower()
                        entry = out.setdefault(key, {"users": 0, "messagesSent": 0, "updates": 0, "lastActiveAt": None})
                        if field == "lastTs":
                            try:
                                entry["lastActiveAt"] = time.strftime(
                                    "%Y-%m-%dT%H:%M:%SZ", time.gmtime(float(value)))
                            except Exception:
                                pass
                        else:
                            entry[field] = int(value or 0)
                except Exception:
                    continue
        finally:
            conn.close()
    except Exception:
        return {}
    return out


def _bot_score(users, messages, rating_avg, rating_count, completeness):
    reach = min(1.0, math.log1p(max(0, users)) / math.log1p(1000.0)) if users else 0.0
    activity = min(1.0, math.log1p(max(0, messages)) / math.log1p(10000.0)) if messages else 0.0
    rating_part = (float(rating_avg) / 5.0) if rating_count else 0.5
    return int(round(100 * (0.35 * reach + 0.25 * activity + 0.25 * rating_part + 0.15 * completeness)))


def public_bots_snapshot():
    """Sanitized bot catalog for the mobile app (no tokens or webhook URLs)."""
    bots = bots_load()
    ratings = _ratings_load()
    stats = _bot_stats()
    out = []

    def entry(name, rec, system=False, featured=False):
        rec = rec or {}
        bare = name + "@" + DOMAIN
        per_user = ratings.get(name) or {}
        scores = []
        if isinstance(per_user, dict):
            for v in per_user.values():
                try:
                    s = int(v)
                except Exception:
                    continue
                if 1 <= s <= 5:
                    scores.append(s)
        rating_count = len(scores)
        rating_avg = round(sum(scores) / float(rating_count), 2) if rating_count else None
        st = stats.get(name) or {"users": 0, "messagesSent": 0, "updates": 0, "lastActiveAt": None}
        commands = rec.get("commands") or []
        completeness = sum(1 for v in (rec.get("description"), rec.get("about_text"),
                                       rec.get("display_name"), commands if commands else None) if v) / 4.0
        return {
            "name": name,
            "jid": bare,
            "username": name,
            "displayName": rec.get("display_name") or name,
            "owner": rec.get("owner") or ("system" if system else None),
            "system": bool(system or rec.get("system")),
            "featured": bool(featured or rec.get("system")),
            "description": rec.get("description") or "",
            "about": rec.get("about_text") or "",
            "commands": commands if isinstance(commands, list) else [],
            "created": rec.get("created"),
            "stats": {
                "users": int(st.get("users") or 0),
                "messagesSent": int(st.get("messagesSent") or 0),
                "updates": int(st.get("updates") or 0),
                "lastActiveAt": st.get("lastActiveAt"),
            },
            "rating": {
                "avg": rating_avg,
                "count": rating_count,
                "score": _bot_score(int(st.get("users") or 0), int(st.get("messagesSent") or 0),
                                    rating_avg or 0, rating_count, completeness),
            },
        }

    out.append(entry("botfather", {
        "display_name": "BotFather",
        "description": "Создаёт ботов Hydra, выдаёт токены и помогает управлять ими.",
        "about_text": "Официальный BotFather мессенджера Hydra.",
        "commands": [
            {"command": "newbot", "description": "Создать бота"},
            {"command": "mybots", "description": "Мои боты"},
            {"command": "token", "description": "Перевыпустить токен бота"},
            {"command": "help", "description": "Справка"},
        ],
        "system": True,
    }, system=True, featured=True))

    for name in sorted(bots):
        if name == "botfather":
            continue
        r = bots.get(name) or {}
        out.append(entry(name, r, system=bool(r.get("system")), featured=bool(r.get("system"))))

    return {"generatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "bots": out}


def public_rooms_snapshot():
    """Sanitized public rooms for landing pages (private rooms are never listed)."""
    def load():
        out = []
        for r in rooms():
            if not r.get("public"):
                continue
            out.append({
                "jid": r.get("jid"), "name": r.get("name"), "title": r.get("title"),
                "description": r.get("description") or "", "occupants": r.get("occupants"),
                "membersOnly": bool(r.get("membersOnly")), "moderated": bool(r.get("moderated")),
            })
        return out
    return {"generatedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
            "rooms": cached("public-rooms", 30, load)}


def _landing_meta(kind, name):
    """(title, description, image_url) for a public landing/OpenGraph preview."""
    lname = (name or "").strip().lower()
    if kind in ("b", "u", "chat"):
        for bot in public_bots_snapshot().get("bots", []):
            if bot.get("name") == lname:
                image = "https://xmpp.h2onetwork.pro/api/public/bots/%s/avatar" % lname
                return (bot.get("displayName") or lname,
                        bot.get("description") or bot.get("about") or "Бот Hydra.", image)
    if kind in ("c", "join"):
        for room in public_rooms_snapshot().get("rooms", []):
            if room.get("name") == lname:
                return (room.get("title") or lname,
                        room.get("description") or "Канал Hydra.", "")
        return ("@" + lname, "Откройте канал в приложении Hydra.", "")
    if kind in ("u", "chat"):
        return ("@" + lname, "Пользователь Hydra.", "")
    return ("Hydra", "Откройте ссылку в приложении Hydra.", "")


def bot_avatar_bytes(name):
    """(mime, bytes) for a bot vCard PHOTO, or None. Used by public landing pages."""
    import base64 as _b64
    try:
        mime = (lines(ej(["get_vcard2", name, DOMAIN, "PHOTO", "TYPE"])) or [""])[-1].strip()
        b64 = "".join((lines(ej(["get_vcard2", name, DOMAIN, "PHOTO", "BINVAL"])) or [""])).strip()
        if mime not in ("image/png", "image/jpeg") or not b64:
            return None
        return mime, _b64.b64decode(b64)
    except Exception:
        return None


def int_or_none(value):
    try:
        return int(str(value).strip())
    except Exception:
        return None

def tab_field(parts, index, strip=True):
    if index >= len(parts): return ""
    value = parts[index] or ""
    return value.strip() if strip else value

def session_lines(raw):
    out = []
    for line in raw_lines(raw):
        parts = line.split("\t")
        while len(parts) < 10: parts.append("")
        full_jid = tab_field(parts, 0)
        bare = full_jid.partition("/")[0]
        user, at, parsed_host = bare.partition("@")
        host = parsed_host if at else DOMAIN
        resource = tab_field(parts, 8, strip=False) or full_jid.partition("/")[2]
        full_with_resource = full_jid if full_jid.partition("/")[2] else (full_jid + "/" + resource if resource else full_jid)
        status_text = tab_field(parts, 9, strip=False)
        out.append({
            "jid": bare,
            "fullJid": full_with_resource,
            "user": user,
            "host": host,
            "resource": resource,
            "connection": tab_field(parts, 1),
            "ip": tab_field(parts, 2),
            "port": int_or_none(tab_field(parts, 3)),
            "priority": int_or_none(tab_field(parts, 4)),
            "node": tab_field(parts, 5),
            "uptime": int_or_none(tab_field(parts, 6)),
            "show": tab_field(parts, 7),
            "status": status_text,
            "statustext": status_text,
        })
    return out

def connected_sessions():
    out, err, code = ej_result(["connected_users_info"])
    if code != 0:
        raise RuntimeError("ejabberdctl_connected_users_info_failed")
    return session_lines(out)

def valid_localpart(name):
    if not name or len(name) > 64: return False
    import re
    return bool(re.fullmatch(r"[a-zA-Z0-9._-]+", name))

def valid_host(value):
    if not isinstance(value, str): return False
    host = value.strip().lower()
    if not host or len(host) > 255 or host != value.lower(): return False
    if any(ch.isspace() or ord(ch) < 32 or ch in ("@", "/") for ch in host): return False
    if host == "localhost": return True
    try:
        import ipaddress
        ipaddress.ip_address(host); return True
    except Exception:
        pass
    if host.startswith("[") and host.endswith("]"):
        try:
            import ipaddress
            ipaddress.ip_address(host[1:-1]); return True
        except Exception:
            return False
    import re
    labels = host.split(".")
    return all(bool(re.fullmatch(r"[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?", label)) for label in labels)

def valid_resource(value):
    if not isinstance(value, str): return False
    if not value or len(value) > 1024 or value != value.strip(): return False
    if any(ord(ch) < 32 or ch in ("\x00", "\r", "\n") for ch in value): return False
    return True

def valid_reason(value):
    if not isinstance(value, str): return False
    if len(value) > 256 or any(ch in value for ch in ("\x00", "\r", "\n")): return False
    return True

def session_target(body):
    if not isinstance(body, dict): raise ValueError("bad_json")
    raw_jid = body.get("jid") or body.get("fullJid") or ""
    if not isinstance(raw_jid, str): raw_jid = ""
    raw_jid = raw_jid.strip()
    bare, _, jid_resource = raw_jid.partition("/")
    parsed_user, at, parsed_host = bare.partition("@")
    user_value = body.get("user") or body.get("localpart") or parsed_user
    if "host" in body:
        provided_host = body.get("host")
        if provided_host == "" or provided_host is None:
            if at and parsed_host: host_value = parsed_host
            else: raise ValueError("bad_host")
        else:
            host_value = provided_host
    else:
        host_value = parsed_host if at else DOMAIN
    if not isinstance(user_value, str) or not isinstance(host_value, str): raise ValueError("bad_user_host")
    user = user_value.strip().lower(); host = host_value.strip().lower()
    if not valid_localpart(user): raise ValueError("bad_user")
    if not valid_host(host): raise ValueError("bad_host")
    return user, host, jid_resource

def kick_user(user, host):
    out, err, code = ej_result(["kick_user", user, host])
    if code != 0: return None, False
    kicked_sessions = None
    import re
    match = re.search(r"Kicked sessions:\s*(\d+)", out or "")
    if match: kicked_sessions = int(match.group(1))
    return kicked_sessions, True

def kick_session(user, host, resource, reason):
    out, err, code = ej_result(["kick_session", user, host, resource, reason])
    return code == 0

def read_cpu():
    try:
        with open("/proc/stat") as f: first = f.readline().split()
        vals = [int(x) for x in first[1:]]
        idle = vals[3] + (vals[4] if len(vals) > 4 else 0)
        total = sum(vals)
        return total, idle
    except Exception:
        return 0, 0

def cpu_percent():
    global _prev_cpu
    total, idle = read_cpu()
    if total <= 0: return 0.0
    if _prev_cpu is None:
        _prev_cpu = (total, idle); return 0.0
    pt, pi = _prev_cpu; _prev_cpu = (total, idle)
    dt = total - pt; di = idle - pi
    if dt <= 0: return 0.0
    return round(max(0.0, min(100.0, (1.0 - di / dt) * 100.0)), 1)

def mem():
    info = {}
    try:
        with open("/proc/meminfo") as f:
            for line in f:
                k, rest = line.split(":", 1)
                info[k] = int(rest.strip().split()[0]) * 1024
    except Exception: pass
    total = info.get("MemTotal", 0); avail = info.get("MemAvailable", info.get("MemFree", 0))
    used = max(0, total - avail)
    return {"total": total, "used": used, "free": avail, "percent": round(used / total * 100, 1) if total else 0}

def disk():
    try: u = shutil.disk_usage("/")
    except Exception: return {"total":0,"used":0,"free":0,"percent":0}
    return {"total": u.total, "used": u.used, "free": u.free, "percent": round(u.used / u.total * 100, 1) if u.total else 0}

def uptime():
    try:
        with open("/proc/uptime") as f: sec = float(f.read().split()[0])
    except Exception: sec = 0
    return int(sec)

def loadavg():
    try: return list(os.getloadavg())
    except Exception: return [0,0,0]

def connected_users():
    users = lines(ej(["connected_users"]))
    return users

def registered_users():
    users = lines(ej(["registered_users", DOMAIN]))
    return [u if "@" in u else u + "@" + DOMAIN for u in users]


def user_rows():
    online = connected_users(); onlineBare = {x.split("/")[0].lower() for x in online};
    bannedOut = ej(["list_banned"]); banned = [x.strip().split("@")[0].lower() for x in lines(bannedOut)]
    # One call for every session instead of one ejabberdctl per user.
    sessions_by_bare = {}
    try:
        for s in connected_sessions():
            bare = (s.get("jid") or "").lower()
            if bare:
                sessions_by_bare[bare] = sessions_by_bare.get(bare, 0) + 1
    except Exception:
        sessions_by_bare = {}
    roles = roles_load()
    rows=[]
    for u in registered_users():
        bare = u.split("/")[0].lower(); user = bare.split("@")[0]; host = u.split("@",1)[1] if "@" in u else DOMAIN
        n_sessions = sessions_by_bare.get(bare, 0)
        moderator = is_moderator(roles, bare)
        rows.append({
            "jid": u.split("/")[0], "localpart": user, "host": host,
            "online": bare in onlineBare, "sessions": n_sessions,
            "resources": n_sessions, "banned": user.lower() in banned or u.lower() in banned,
            "moderator": moderator,
            "registered": True, "role": "admin" if u.split("@")[0].lower()=="admin" else ("moderator" if moderator else "user"),
        })
    return rows

def connected_count():
    s = ej(["connected_users_number"]); 
    try: return int(lines(s)[-1])
    except Exception: return len(connected_users())

def parse_opts(raw):
    opts={}
    for line in lines(raw):
        parts=line.split("\t")
        if len(parts)>=2: opts[parts[0].strip()] = parts[1].strip()
    return opts


def rooms():
    raw = ej(["muc_online_rooms", MUC_SERVICE])
    def one_room(r):
        jid = r.split("\t")[0].strip(); name=jid.split("@")[0]
        occupants = None
        # count only if server command succeeds
        cnt = ej(["get_room_occupants_number", name, MUC_SERVICE])
        try: occupants = int(lines(cnt)[-1])
        except Exception: occupants = None
        opts=parse_opts(ej(["get_room_options", name, MUC_SERVICE]))
        return {"jid": jid, "name": name, "title": opts.get("title") or name,
                "description": opts.get("description") or "", "occupants": occupants,
                "public": opts.get("public")=="true", "membersOnly": opts.get("members_only")=="true",
                "persistent": opts.get("persistent")=="true",
                "moderated": opts.get("moderated")=="true", "mam": opts.get("mam")=="true"}
    return parallel_map(one_room, lines(raw))

def safe_name(name):
    if not name or len(name)>64: return False
    import re
    return bool(re.fullmatch(r"[a-zA-Z0-9._-]+", name))

def _per_user_int(command):
    def one(u):
        user, host = u.split("@",1) if "@" in u else (u, DOMAIN)
        try: return int(lines(ej([command, user, host]))[-1])
        except Exception: return 0
    return sum(parallel_map(one, registered_users()))

def mam_count():
    return _per_user_int("get_mam_count")

def offline_count():
    return _per_user_int("get_offline_count")

def ejabberd_int(args):
    out = ej(args)
    try: return int(lines(out)[-1])
    except Exception: return 0

def message_rows():
    online = connected_users(); online_bare = {x.split("/")[0].lower() for x in online}
    def one(u):
        bare = u.split("/")[0]; user, host = bare.split("@",1) if "@" in bare else (bare,DOMAIN)
        mam = ejabberd_int(["get_mam_count", user, host]); offline = ejabberd_int(["get_offline_count", user, host])
        return {"jid": bare, "user": user, "host": host, "online": bare.lower() in online_bare,
                "mamCount": mam, "offline": offline, "total": mam + offline}
    rows = parallel_map(one, registered_users())
    rows.sort(key=lambda r: r["total"], reverse=True)
    return rows

def messages_snapshot():
    rows = message_rows(); mam_total = sum(r["mamCount"] for r in rows); offline_total = sum(r["offline"] for r in rows)
    room_list = rooms(); room_mam = [r for r in room_list if r.get("mam")]
    return {
        "mamCount": mam_total, "mamTotal": mam_total,
        "offline": offline_total, "offlineTotal": offline_total,
        "total": mam_total + offline_total, "messages": mam_total + offline_total,
        "users": len(rows), "accounts": rows, "userRows": rows,
        "mamRooms": len(room_mam), "mamRoomsList": room_mam,
        "contentsExposed": False,
    }

def registered_users_for_host(host):
    users = lines(ej(["registered_users", host]))
    return [x if "@" in x else x + "@" + host for x in users]

def vhost_rows():
    def one(vhost):
        registered = registered_users_for_host(vhost); connected = lines(ej(["connected_users_vhost", vhost]))
        online_bare = {x.split("/")[0].lower() for x in connected}
        return {"vhost": vhost, "host": vhost, "registered": len(registered), "registeredUsers": len(registered),
                "online": len(online_bare), "onlineSessions": len(connected), "connected": len(connected),
                "jid": vhost}
    return parallel_map(one, lines(ej(["registered_vhosts"])))

def modules_snapshot():
    installed = lines(ej(["modules_installed"])); available = lines(ej(["modules_available"]))
    return {"installed": installed, "available": available, "installedCount": len(installed), "availableCount": len(available)}

def logs_snapshot():
    level = (ej(["get_loglevel"]) or "").strip()
    return {"loglevel": level, "level": level, "contentsExposed": False}

def settings_snapshot():
    vhosts = lines(ej(["registered_vhosts"])); online = connected_users(); registered = registered_users(); modules = modules_snapshot()
    return {
        "domain": DOMAIN, "mucService": MUC_SERVICE, "muc": MUC_SERVICE,
        "loglevel": (ej(["get_loglevel"]) or "").strip(),
        "vhosts": vhosts, "vhostCount": len(vhosts),
        "registeredUsers": len(registered), "onlineSessions": len(online),
        "modulesInstalled": modules["installedCount"], "modulesAvailable": modules["availableCount"],
        "mamCount": mam_count(), "offline": offline_count(),
        "secretsExposed": False, "configExposed": False,
    }

def sensitive_config_key(key):
    k = str(key).lower()
    sensitive = ("password","passwd","secret","token","credential","cert","private_key","keyfile","certfile","hash","oauth","jwt","pki","sql","ldap")
    return any(part in k for part in sensitive)

def sanitize_config(value, key=""):
    if sensitive_config_key(key): return None
    if isinstance(value, dict):
        out={}
        for k,v in value.items():
            if sensitive_config_key(k): continue
            cleaned=sanitize_config(v,k)
            if cleaned is not None or v is None: out[k]=cleaned
        return out
    if isinstance(value, list): return [sanitize_config(x,key) for x in value]
    return value

def acl_snapshot():
    import os
    import tempfile
    tmp_host_fd, tmp_host = tempfile.mkstemp(prefix="hg-admin-acl-", suffix=".yml"); os.close(tmp_host_fd)
    try: os.unlink(tmp_host)
    except FileNotFoundError: pass
    tmp_container = "/tmp/hg-admin-acl-" + os.urandom(8).hex() + ".yml"
    try:
        out, err, code = ej_result(["dump_config", tmp_container])
        if code != 0: raise RuntimeError("ejabberdctl_dump_config_failed")
        out, err, code = run(["docker","cp",CONTAINER + ":" + tmp_container, tmp_host], timeout=8)
        if code != 0: raise RuntimeError("docker_cp_dump_config_failed")
        try:
            import yaml
            with open(tmp_host, encoding="utf-8") as f: config = yaml.safe_load(f.read()) or {}
        except ImportError:
            raise RuntimeError("yaml_not_available")
        return {
            "acl": sanitize_config(config.get("acl", []), "acl"),
            "access_rules": sanitize_config(config.get("access_rules", {}), "access_rules"),
            "api_permissions": sanitize_config(config.get("api_permissions", []), "api_permissions"),
            "contentsExposed": False, "editable": False,
        }
    finally:
        run(["docker","exec",CONTAINER,"rm","-f",tmp_container], timeout=5)
        try: os.unlink(tmp_host)
        except FileNotFoundError: pass

def _tcp_check(name, host, port, timeout=2.0):
    t = time.time()
    try:
        with socket.create_connection((host, port), timeout=timeout):
            pass
        return {"name": name, "target": "%s:%d" % (host, port), "ok": True,
                "ms": round((time.time() - t) * 1000), "detail": "tcp open"}
    except Exception as e:
        return {"name": name, "target": "%s:%d" % (host, port), "ok": False,
                "ms": round((time.time() - t) * 1000), "detail": str(e)[:120]}

def _http_check(name, url, timeout=5.0):
    t = time.time()
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "haligali-admin"})
        with urllib.request.urlopen(req, timeout=timeout) as r:
            r.read(512)
            return {"name": name, "target": url, "ok": r.status < 500,
                    "ms": round((time.time() - t) * 1000), "detail": str(r.status)}
    except urllib.error.HTTPError as e:
        # Any HTTP response (401/404 included) means the service is reachable.
        return {"name": name, "target": url, "ok": e.code < 500,
                "ms": round((time.time() - t) * 1000), "detail": str(e.code)}
    except Exception as e:
        return {"name": name, "target": url, "ok": False,
                "ms": round((time.time() - t) * 1000), "detail": str(e)[:120]}

def services_snapshot():
    services = [
        _tcp_check("XMPP C2S", "127.0.0.1", 5222),
        _tcp_check("XMPP S2S", "127.0.0.1", 5269),
        _tcp_check("HTTPS Caddy", "127.0.0.1", 443),
        _http_check("Admin API health", "http://172.17.0.1:8787/api/health"),
        _http_check("Bot API gateway", "http://172.17.0.1:8789/botinvalidtoken/getMe"),
        _http_check("Media APK", "http://127.0.0.1:8081/apk"),
        _tcp_check("Backup server SSH", "213.171.30.186", 22),
        _http_check("Backup Uptime Kuma", "http://213.171.30.186:3001/"),
    ]
    return {"services": services, "allUp": all(s["ok"] for s in services),
            "checkedAt": time.strftime("%Y-%m-%d %H:%M:%S UTC", time.gmtime())}

def snapshot():
    online = connected_users(); registered = registered_users(); muc = rooms()
    cpu = cpu_percent(); m = mem(); d = disk(); l = loadavg(); up = uptime()
    metrics = {
        "cpu": cpu, "memoryPercent": m["percent"], "diskPercent": d["percent"],
        "load1": round(l[0],2), "load5": round(l[1],2), "load15": round(l[2],2),
        "uptimeSeconds": up, "users": len(registered), "online": len(online),
        "muc": len(muc), "mamCount": mam_count(), "offline": offline_count(),
    }
    sample = {"time": int(time.time() * 1000), **metrics}
    with _lock: _history.append(sample)
    online_bare = {x.split("/")[0].lower() for x in online}
    return {
        "server": {"domain": DOMAIN, "muc": MUC_SERVICE, "online": len(online) > 0},
        "cards": {"users": len(registered), "online": len(online), "muc": len(muc), "messages": sample["mamCount"] + sample["offline"]},
        "system": {"cpu": {"percent": cpu, "load": l}, "memory": m, "disk": d, "uptimeSeconds": up},
        "xmpp": {"mamCount": sample["mamCount"], "offline": sample["offline"], "mucOccupants": sum(x.get("occupants") or 0 for x in muc)},
        "channels": muc,
        "users": [{"jid": u, "online": u.split("/")[0].lower() in online_bare} for u in registered],
        "onlineSessions": online,
    }

def history():
    with _lock: return list(_history)

# ---------------- Admin auth (single admin, no registration) ----------------
import secrets
import hashlib

ADMIN_USERNAME = os.environ.get("ADMIN_USERNAME", "admin").strip() or "admin"
ADMIN_PASSWORD = os.environ.get("ADMIN_PASSWORD", "")
SESSION_TTL = int(os.environ.get("ADMIN_SESSION_TTL", str(60 * 60 * 12)))
COOKIE_NAME = "hg_admin_session"
REQUIRE_SECURE_COOKIE = os.environ.get("ADMIN_COOKIE_SECURE", "0") == "1"
SERVE_STATIC = os.environ.get("SERVE_STATIC", "0") == "1"
STATIC_ROOT = os.path.dirname(os.path.abspath(__file__))
LOGIN_RATE_LIMIT = int(os.environ.get("ADMIN_LOGIN_RATE_LIMIT", "8"))
LOGIN_RATE_WINDOW = int(os.environ.get("ADMIN_LOGIN_RATE_WINDOW", "300"))

_sessions = {}
_login_attempts = {}
_auth_lock = threading.Lock()


def _pw_match(candidate, actual):
    if not actual:
        return False
    try:
        return secrets.compare_digest(str(candidate or ""), str(actual or ""))
    except Exception:
        return False


def _user_match(candidate):
    try:
        return secrets.compare_digest(str(candidate or "").strip(), ADMIN_USERNAME)
    except Exception:
        return False


def _cookie_token(header_value, name=COOKIE_NAME):
    if not header_value:
        return None
    for part in header_value.split(";"):
        k, _, v = part.strip().partition("=")
        if k == name:
            return urllib.parse.unquote(v.strip())
    return None


def _session(token):
    if not token:
        return None
    with _auth_lock:
        s = _sessions.get(token)
        if not s:
            return None
        if s.get("expires", 0) < time.time():
            _sessions.pop(token, None)
            return None
        return dict(s)


def _new_session(user):
    token = secrets.token_urlsafe(32)
    csrf = secrets.token_urlsafe(32)
    with _auth_lock:
        _sessions[token] = {
            "user": user,
            "csrf": csrf,
            "expires": time.time() + SESSION_TTL,
        }
    return token, csrf


def _drop_session(token):
    if not token:
        return
    with _auth_lock:
        _sessions.pop(token, None)


def _rate_limited(ip):
    now = time.time()
    key = ip or "unknown"
    with _auth_lock:
        attempts = [t for t in _login_attempts.get(key, []) if now - t < LOGIN_RATE_WINDOW]
        _login_attempts[key] = attempts
        if len(attempts) >= LOGIN_RATE_LIMIT:
            return True
    return False


def _record_attempt(ip):
    key = ip or "unknown"
    with _auth_lock:
        _login_attempts.setdefault(key, []).append(time.time())


def _record_audit(action, target):
    print(json.dumps({"time": int(time.time()*1000), "action": action, "target": target}, ensure_ascii=False), flush=True)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args): pass
    def send_json(self, obj, status=200):
        body = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(status); self.send_header("Content-Type","application/json; charset=utf-8")
        self.send_header("Cache-Control","no-store")
        if getattr(self, "path", "").startswith("/api/public/"):
            self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers(); self.wfile.write(body)
    def _auth_session(self):
        token = _cookie_token(self.headers.get("Cookie"), COOKIE_NAME)
        return token, _session(token)

    def _reject_unauthorized(self):
        self.send_json({"error": "unauthorized"}, 401)

    def _check_auth(self, method, path):
        """Return True if request is allowed. Handles /api/login, /api/session, /api/health publicly."""
        if not path.startswith("/api/"):
            return True
        public = {"/api/health", "/api/login", "/api/session", "/api/public/bots"}
        if path in public and method == "GET":
            return True
        if method == "GET" and path.startswith("/api/public/"):
            return True
        if path == "/api/login" and method == "POST":
            return True
        _token, sess = self._auth_session()
        if not sess:
            self._reject_unauthorized()
            return False
        if method in ("POST", "DELETE", "PUT", "PATCH"):
            csrf_header = (self.headers.get("X-CSRF-Token") or "").strip()
            expected = sess.get("csrf") or ""
            try:
                ok = secrets.compare_digest(csrf_header, expected)
            except Exception:
                ok = False
            if not ok:
                self.send_json({"error": "csrf_failed"}, 403)
                return False
            # Origin check when provided
            origin = self.headers.get("Origin")
            host = self.headers.get("Host")
            if origin and host:
                try:
                    o = urllib.parse.urlparse(origin)
                    if o.netloc and o.netloc != host:
                        self.send_json({"error": "bad_origin"}, 403)
                        return False
                except Exception:
                    pass
        return True

    def _set_session_cookie(self, token, max_age):
        parts = [f"{COOKIE_NAME}={urllib.parse.quote(token)}", "Path=/", "HttpOnly", "SameSite=Strict", f"Max-Age={int(max_age)}"]
        if REQUIRE_SECURE_COOKIE:
            parts.append("Secure")
        return "; ".join(parts)

    def send_bot_avatar(self, path):
        parts = [p for p in path.split("/") if p]
        name = parts[3].strip().lower() if len(parts) >= 5 else ""
        known = set(bots_load().keys()) | {"botfather", "hydra_updates_bot"}
        if not re.fullmatch(r"[a-z0-9_]+", name or "") or name not in known:
            return self.send_json({"error": "not_found"}, 404)
        got = bot_avatar_bytes(name)
        if not got:
            return self.send_json({"error": "not_found"}, 404)
        mime, data = got
        self.send_response(200)
        self.send_header("Content-Type", mime)
        self.send_header("Cache-Control", "public, max-age=86400")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def serve_landing(self, path):
        """Landing page with per-entity OpenGraph tags (link previews unfurl
        channel/group/bot name, description and bot photo like website links)."""
        m = re.fullmatch(r"/(c|join|chat|u|b)/([a-z0-9._-]+)", path or "")
        kind = m.group(1) if m else ""
        name = m.group(2) if m else ""
        title, desc, image = _landing_meta(kind, name)
        template = None
        for cand in (os.path.join(STATIC_ROOT, "landing", "link.html"),
                     os.path.join(STATIC_ROOT, "link.html"),
                     "/opt/haligali-server-admin/landing/link.html"):
            try:
                with open(cand, encoding="utf-8") as f:
                    template = f.read()
                break
            except OSError:
                continue
        if template is None:
            template = ("<!doctype html><html lang=\"ru\"><head><meta charset=\"utf-8\">"
                        "<title>Hydra</title></head><body><h1>Hydra</h1>"
                        "<p>Откройте ссылку в приложении Hydra.</p></body></html>")
        metas = [
            '<meta property="og:type" content="website">',
            '<meta property="og:site_name" content="Hydra">',
            '<meta property="og:title" content="%s">' % _html.escape(title, quote=True),
            '<meta property="og:description" content="%s">' % _html.escape(desc, quote=True),
            '<meta name="description" content="%s">' % _html.escape(desc, quote=True),
            '<meta name="twitter:card" content="summary">',
            '<meta name="twitter:title" content="%s">' % _html.escape(title, quote=True),
            '<meta name="twitter:description" content="%s">' % _html.escape(desc, quote=True),
        ]
        if image:
            metas.append('<meta property="og:image" content="%s">' % _html.escape(image, quote=True))
            metas.append('<meta name="twitter:image" content="%s">' % _html.escape(image, quote=True))
        head = "<title>%s — Hydra</title>\n%s" % (_html.escape(title), "\n".join(metas))
        if "<title>Hydra — открыть ссылку</title>" in template:
            out = template.replace("<title>Hydra — открыть ссылку</title>", head, 1)
        elif "</head>" in template:
            out = template.replace("</head>", head + "\n</head>", 1)
        else:
            out = head + template
        body = out.encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Cache-Control", "public, max-age=60")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def serve_static(self, path):
        if not SERVE_STATIC:
            return self.send_json({"error": "not_found", "path": path}, 404)
        rel = urllib.parse.unquote(path).lstrip("/")
        if not rel or rel.endswith("/"):
            rel += "index.html"
        base = os.path.realpath(STATIC_ROOT)
        target = os.path.realpath(os.path.join(base, rel))
        if target != base and not target.startswith(base + os.sep):
            return self.send_json({"error": "forbidden"}, 403)
        if os.path.isdir(target):
            target = os.path.join(target, "index.html")
        if not os.path.isfile(target):
            return self.send_json({"error": "not_found", "path": path}, 404)
        ctype = "text/html; charset=utf-8"
        if target.endswith(".css"): ctype = "text/css; charset=utf-8"
        elif target.endswith(".js"): ctype = "application/javascript; charset=utf-8"
        elif target.endswith(".json"): ctype = "application/json; charset=utf-8"
        elif target.endswith(".png"): ctype = "image/png"
        elif target.endswith(".jpg") or target.endswith(".jpeg"): ctype = "image/jpeg"
        elif target.endswith(".svg"): ctype = "image/svg+xml"
        with open(target, "rb") as f: body = f.read()
        self.send_response(200); self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body))); self.send_header("Cache-Control", "no-store"); self.end_headers(); self.wfile.write(body)

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path.rstrip("/") or "/"
        try:
            if not self._check_auth("GET", path):
                return
            if path == "/api/session":
                _token, sess = self._auth_session()
                if not sess:
                    return self.send_json({"authenticated": False})
                return self.send_json({"authenticated": True, "user": sess.get("user"), "csrfToken": sess.get("csrf")})
            if path == "/api/dashboard": self.send_json(cached("snapshot", 10, snapshot))
            elif path == "/api/dashboard/history": self.send_json(history())
            elif path == "/api/users": self.send_json(cached("users", 10, user_rows))
            elif path == "/api/rooms": self.send_json(cached("rooms", 10, rooms))
            elif path == "/api/sessions": self.send_json(cached("sessions", 5, connected_sessions))
            elif path == "/api/messages": self.send_json(cached("messages", 15, messages_snapshot))
            elif path == "/api/mam": self.send_json(cached("messages", 15, messages_snapshot))
            elif path == "/api/offline": self.send_json(cached("messages", 15, messages_snapshot))
            elif path == "/api/vhosts": self.send_json(cached("vhosts", 30, vhost_rows))
            elif path == "/api/modules": self.send_json(cached("modules", 300, modules_snapshot))
            elif path == "/api/logs": self.send_json(cached("logs", 60, logs_snapshot))
            elif path == "/api/settings": self.send_json(cached("settings", 30, settings_snapshot))
            elif path == "/api/acl": self.send_json(cached("acl", 120, acl_snapshot))
            elif path == "/api/bots": self.send_json(bots_snapshot())
            elif path == "/api/roles": self.send_json({"roles": roles_load()})
            elif path == "/api/reports":
                reps = list(reversed(reports_load()))
                self.send_json({"reports": reps, "counts": {"new": sum(1 for r in reps if r.get("status") == "new")}})
            elif path == "/api/public/bots": self.send_json(public_bots_snapshot())
            elif path == "/api/public/roles": self.send_json(public_roles_snapshot())
            elif path == "/api/public/rooms": self.send_json(public_rooms_snapshot())
            elif path.startswith("/api/public/bots/") and path.endswith("/avatar"):
                self.send_bot_avatar(path)
            elif path == "/api/services": self.send_json(cached("services", 10, services_snapshot))
            elif path == "/api/health": self.send_json({"ok": True})
            elif path.startswith("/api/"): self.send_json({"error":"not_found","path":path},404)
            elif re.fullmatch(r"/(c|join|chat|u|b)/[a-z0-9._-]+", path) or path == "/share":
                self.serve_landing(path)
            elif SERVE_STATIC: self.serve_static(path)
            else: self.send_json({"error":"not_found","path":path},404)
        except Exception as e: self.send_json({"error": str(e)},500)

    def read_json(self):
        try:
            n = int(self.headers.get("Content-Length", "0")); raw = self.rfile.read(n); return json.loads(raw.decode("utf-8") or "{}")
        except Exception: return {}

    def audit(self, action, target):
        print(json.dumps({"time": int(time.time()*1000), "action": action, "target": target}, ensure_ascii=False), flush=True)

    def do_POST(self):
        parsed = urllib.parse.urlparse(self.path); path = parsed.path.rstrip("/")
        body = self.read_json(); 
        try:
            if path == "/api/login":
                ip = self.client_address[0] if self.client_address else ""
                if _rate_limited(ip):
                    return self.send_json({"error": "rate_limited"}, 429)
                username = (body.get("username") or body.get("user") or "").strip()
                password = body.get("password") or ""
                _record_attempt(ip)
                if not ADMIN_PASSWORD:
                    return self.send_json({"error": "admin_password_not_set"}, 503)
                if _user_match(username) and _pw_match(password, ADMIN_PASSWORD):
                    token, csrf = _new_session(username)
                    body = json.dumps({"ok": True, "user": username, "csrfToken": csrf}, ensure_ascii=False).encode()
                    self.send_response(200); self.send_header("Content-Type","application/json; charset=utf-8")
                    self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(body)))
                    self.send_header("Set-Cookie", self._set_session_cookie(token, SESSION_TTL)); self.end_headers(); self.wfile.write(body)
                    self.audit("admin.login", username); return
                self.audit("admin.login_failed", username[:32])
                return self.send_json({"error": "invalid_credentials"}, 401)
            if path == "/api/logout":
                token, _sess = self._auth_session(); _drop_session(token); 
                body = json.dumps({"ok": True}).encode()
                self.send_response(200); self.send_header("Content-Type","application/json; charset=utf-8")
                self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(body)))
                self.send_header("Set-Cookie", self._set_session_cookie("", 0)); self.end_headers(); self.wfile.write(body); return
            if not self._check_auth("POST", path):
                return
            invalidate_caches()
            if path == "/api/logs/rotate":
                out, err, code = ej_result(["rotate_log"])
                if code != 0: return self.send_json({"error":"rotate_log_failed"},502)
                self.audit("logs.rotate", ""); return self.send_json({"ok":True})
            if path == "/api/logs/reopen":
                out, err, code = ej_result(["reopen_log"])
                if code != 0: return self.send_json({"error":"reopen_log_failed"},502)
                self.audit("logs.reopen", ""); return self.send_json({"ok":True})
            if path == "/api/sessions/kick_user":
                try:
                    user, host, _ = session_target(body)
                except ValueError as e:
                    return self.send_json({"error": str(e)}, 400)
                kicked_sessions, ok = kick_user(user, host)
                if not ok: return self.send_json({"error":"kick_user_failed"}, 502)
                target = user + "@" + host
                self.audit("session.kick_user", target)
                return self.send_json({"ok": True, "kickedSessions": kicked_sessions})
            if path == "/api/sessions/kick_session":
                try:
                    user, host, jid_resource = session_target(body)
                    if "resource" in body:
                        resource = body.get("resource")
                    else:
                        resource = jid_resource
                    if not valid_resource(resource): raise ValueError("bad_resource")
                    reason = body.get("reason", "admin panel")
                    if reason is None: reason = "admin panel"
                    if not valid_reason(reason): raise ValueError("bad_reason")
                except ValueError as e:
                    return self.send_json({"error": str(e)}, 400)
                if not kick_session(user, host, resource, reason):
                    return self.send_json({"error":"kick_session_failed"}, 502)
                target = user + "@" + host + "/" + resource
                self.audit("session.kick_session", target)
                return self.send_json({"ok": True})
            if path == "/api/rooms":
                name=(body.get("name") or "").strip().lower(); title=(body.get("title") or name).strip(); desc=(body.get("description") or "").strip()
                if not safe_name(name): return self.send_json({"error":"bad_room_name"},400)
                if not re.fullmatch(r"[a-z][a-z0-9_]{2,29}", name): return self.send_json({"error":"bad_room_name"},400)
                ej(["create_room", name, MUC_SERVICE, DOMAIN])
                for k,v in [("title",title[:255]),("description",desc[:2000]),("public","true" if body.get("public",True) else "false"),("members_only","true" if body.get("membersOnly") else "false"),("persistent","true" if body.get("persistent",True) else "false"),("moderated","true" if body.get("moderated",True) else "false"),("mam","true" if body.get("mam",True) else "false")]:
                    ej(["change_room_option", name, MUC_SERVICE, k, v])
                owner=(body.get("owner") or "").strip().lower()
                if owner:
                    user, host = (owner.split("@",1)+[DOMAIN])[:2] if "@" in owner else (owner,DOMAIN)
                    ej(["set_room_affiliation", name, MUC_SERVICE, user, host, "owner"])
                self.audit("room.create", name); return self.send_json({"ok":True,"jid":name+"@"+MUC_SERVICE})
            if path == "/api/bots":
                name = (body.get("name") or "").strip().lower()
                owner = (body.get("owner") or "alice@localhost").strip().lower()
                if not BOT_NAME_RE.match(name):
                    return self.send_json({"error": "bad_bot_name"}, 400)
                bots = bots_load()
                if name in bots:
                    return self.send_json({"error": "bot_exists"}, 409)
                if name in lines(ej(["registered_users", DOMAIN], timeout=15)):
                    return self.send_json({"error": "user_exists"}, 409)
                token = secrets.token_urlsafe(32)
                ej(["register", name, DOMAIN, token], timeout=15)
                if name not in lines(ej(["registered_users", DOMAIN], timeout=15)):
                    return self.send_json({"error": "register_failed"}, 502)
                bots[name] = {"owner": owner, "created": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "token": token, "token_sha256": hashlib.sha256(token.encode()).hexdigest(), "webhook_url": None, "webhook_secret": None}
                bots_save(bots)
                self.audit("bot.create", name)
                return self.send_json({"ok": True, "name": name, "jid": name + "@" + DOMAIN, "token": token})

            if path == "/api/users":
                user = (body.get("user") or body.get("localpart") or "").strip().lower(); password = body.get("password") or ""
                if not valid_localpart(user): return self.send_json({"error":"bad_localpart"},400)
                if user.endswith("_bot"): return self.send_json({"error":"bot_suffix_reserved"},400)
                if not password or len(password) > 256: return self.send_json({"error":"bad_password"},400)
                ej(["register", user, DOMAIN, password]); self.audit("user.create", user); return self.send_json({"ok": True, "user": user})
            parts = [x for x in path.split("/") if x]
            if len(parts)==4 and parts[:2]==["api","rooms"]:
                room=(parts[2] or "").strip().lower(); 
                if not safe_name(room): return self.send_json({"error":"bad_room_name"},400)
                if parts[3]=="destroy": ej(["destroy_room",room,MUC_SERVICE]); self.audit("room.destroy",room); return self.send_json({"ok":True})
            if len(parts)==4 and parts[:2]==["api","rooms"] and parts[3]=="affiliation":
                room=(parts[2] or "").strip().lower(); jid=(body.get("jid") or "").strip().lower(); aff=(body.get("affiliation") or "").strip().lower()
                if aff=="subscriber": aff="member"
                if aff not in ("owner","admin","member","none","outcast"): return self.send_json({"error":"bad_affiliation"},400)
                user, host=(jid.split("@",1)+[DOMAIN])[:2] if "@" in jid else (jid,DOMAIN)
                if not valid_localpart(user): return self.send_json({"error":"bad_user"},400)
                ej(["set_room_affiliation",room,MUC_SERVICE,user,host,aff]); self.audit("room.affiliation",room+":"+jid+":"+aff); return self.send_json({"ok":True})
            if len(parts)==4 and parts[:2]==["api","users"] and parts[3]=="moderator":
                user=(parts[2] or "").strip().lower()
                if not valid_localpart(user): return self.send_json({"error":"bad_localpart"},400)
                bare = user + "@" + DOMAIN
                roles = roles_load()
                if body.get("on"):
                    roles[bare] = {"role": "moderator", "grantedBy": "admin-panel",
                                   "ts": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
                else:
                    roles.pop(bare, None)
                roles_save(roles)
                self.audit("user.moderator", bare + ":" + ("on" if body.get("on") else "off"))
                return self.send_json({"ok": True, "moderator": bool(body.get("on"))})
            if len(parts)==4 and parts[:2]==["api","reports"] and parts[3]=="action":
                rid = (parts[2] or "").strip()
                action = str(body.get("action") or "").strip()
                reports = reports_load()
                report = next((r for r in reports if str(r.get("id")) == rid), None)
                if not report: return self.send_json({"error":"report_not_found"},404)
                target = str(report.get("targetJid") or "")
                user, host = (target.split("@",1)+[DOMAIN])[:2] if "@" in target else (target, DOMAIN)
                room_jid = str(report.get("roomJid") or "")
                room = room_jid.split("@")[0] if "@" in room_jid else ""
                if action in ("ban_room", "unban_room") and not valid_localpart(room):
                    return self.send_json({"error":"bad_room"},400)
                if action in ("ban_room", "ban_global", "unban_room", "unban_global") and not valid_localpart(user):
                    return self.send_json({"error":"bad_user"},400)
                if action == "ban_room":
                    ej(["set_room_affiliation", room, MUC_SERVICE, user, host, "outcast"])
                elif action == "unban_room":
                    ej(["set_room_affiliation", room, MUC_SERVICE, user, host, "none"])
                elif action == "ban_global":
                    ej(["ban_account", user, DOMAIN, "report " + rid])
                elif action == "unban_global":
                    ej(["unban_account", user, DOMAIN])
                elif action not in ("dismiss", "resolve"):
                    return self.send_json({"error":"bad_action"},400)
                report["action"] = action
                report["status"] = "dismissed" if action == "dismiss" else ("resolved" if action == "resolve" else "actioned")
                reports_save(reports)
                self.audit("report.action", rid + ":" + action)
                return self.send_json({"ok": True, "report": report})
            if len(parts)==4 and parts[:2]==["api","users"] and parts[3] in ("ban","unban"):
                user=(parts[2] or "").strip().lower(); 
                if not valid_localpart(user): return self.send_json({"error":"bad_localpart"},400)
                if parts[3]=="ban": ej(["ban_account", user, DOMAIN, body.get("reason","admin panel")]); self.audit("user.ban", user)
                else: ej(["unban_account", user, DOMAIN]); self.audit("user.unban", user)
                return self.send_json({"ok": True})
            if len(parts)==4 and parts[:2]==["api","users"] and parts[3]=="password":
                user=(parts[2] or "").strip().lower(); password=body.get("password") or ""
                if not valid_localpart(user): return self.send_json({"error":"bad_localpart"},400)
                if not password or len(password)>256: return self.send_json({"error":"bad_password"},400)
                ej(["change_password", user, DOMAIN, password]); self.audit("user.password", user); return self.send_json({"ok": True})
            if len(parts) == 4 and parts[:2] == ["api", "bots"] and parts[3] == "token":
                name = (parts[2] or "").strip().lower()
                bots = bots_load()
                if name not in bots:
                    return self.send_json({"error": "bot_not_found"}, 404)
                token = secrets.token_urlsafe(32)
                ej(["change_password", name, DOMAIN, token], timeout=15)
                bots[name]["token"] = token
                bots[name]["token_sha256"] = hashlib.sha256(token.encode()).hexdigest()
                bots_save(bots)
                self.audit("bot.token", name)
                return self.send_json({"ok": True, "token": token})
            if len(parts) == 4 and parts[:2] == ["api", "bots"] and parts[3] == "webhook":
                name = (parts[2] or "").strip().lower()
                bots = bots_load()
                if name not in bots:
                    return self.send_json({"error": "bot_not_found"}, 404)
                bots[name]["webhook_url"] = (body.get("url") or "").strip() or None
                bots[name]["webhook_secret"] = (body.get("secret") or "").strip() or None
                bots_save(bots)
                self.audit("bot.webhook", name)
                return self.send_json({"ok": True})
            return self.send_json({"error":"not_found","path":path},404)
        except Exception as e: return self.send_json({"error":str(e)},500)

    def do_DELETE(self):
        parsed=urllib.parse.urlparse(self.path); parts=[x for x in parsed.path.split("/") if x]
        path = parsed.path.rstrip("/")
        try:
            if not self._check_auth("DELETE", path if path.startswith("/api/") else "/api/" + "/".join(parts)):
                return
            invalidate_caches()
            if len(parts)==3 and parts[:2]==["api","rooms"]:
                room=(parts[2] or "").strip().lower(); 
                if not safe_name(room): return self.send_json({"error":"bad_room_name"},400)
                ej(["destroy_room",room,MUC_SERVICE]); self.audit("room.destroy",room); return self.send_json({"ok":True})
            if len(parts)==3 and parts[:2]==["api","users"]:
                user=(parts[2] or "").strip().lower(); 
                if not valid_localpart(user): return self.send_json({"error":"bad_localpart"},400)
                ej(["unregister", user, DOMAIN]); self.audit("user.delete", user); return self.send_json({"ok": True})
            if len(parts) == 3 and parts[:2] == ["api", "bots"]:
                name = (parts[2] or "").strip().lower()
                bots = bots_load()
                ej(["unregister", name, DOMAIN])
                bots.pop(name, None)
                bots_save(bots)
                self.audit("bot.delete", name)
                return self.send_json({"ok": True})
            if len(parts) == 4 and parts[:2] == ["api", "bots"] and parts[3] == "webhook":
                name = (parts[2] or "").strip().lower()
                bots = bots_load()
                if name in bots:
                    bots[name]["webhook_url"] = None
                    bots[name]["webhook_secret"] = None
                    bots_save(bots)
                self.audit("bot.webhook_clear", name)
                return self.send_json({"ok": True})
            return self.send_json({"error":"not_found"},404)
        except Exception as e: return self.send_json({"error":str(e)},500)

if __name__ == "__main__":
    ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
