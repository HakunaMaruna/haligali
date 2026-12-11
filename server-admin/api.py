#!/usr/bin/env python3
"""HaliGali ejabberd admin dashboard API. Run on server; admin-only."""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import shutil
import subprocess
import threading
import time
import urllib.parse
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
    """Return a cached snapshot, computing it once if stale (coalesced).

    Single-flight: the first caller computes (without holding _cache_lock,
    so parallel ejabberdctl workers can use the room-level cache), other
    concurrent callers wait for its result instead of launching their own
    hundreds of ejabberdctl calls.
    """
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
    items = list(items)
    if len(items) <= 1:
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
    ttl = _EJ_READ_TTL.get(args[0], 0) if args else 0
    key = tuple(args)
    if ttl:
        hit = _cache_get(_ej_cache, key)
        if hit is not None:
            return hit
    result = run(["docker", "exec", CONTAINER, "ejabberdctl"] + args, timeout=timeout)
    if ttl and result[2] == 0:  # never cache failures
        _cache_put(_ej_cache, key, ttl, result)
    return result

def ej(args, timeout=8):
    out, err, code = _ej_run(args, timeout=timeout)
    return out if code == 0 else ""

def ej_result(args, timeout=8):
    return _ej_run(args, timeout=timeout)

def lines(s):
    return [x.strip() for x in (s or "").splitlines() if x.strip() and not x.startswith("Unhandled exception")]

def raw_lines(s):
    return [x for x in (s or "").splitlines() if x.strip() and not x.startswith("Unhandled exception")]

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
    rows=[]
    for u in registered_users():
        bare = u.split("/")[0].lower(); user = bare.split("@")[0]; host = u.split("@",1)[1] if "@" in u else DOMAIN
        n_sessions = sessions_by_bare.get(bare, 0)
        rows.append({
            "jid": u.split("/")[0], "localpart": user, "host": host,
            "online": bare in onlineBare, "sessions": n_sessions,
            "resources": n_sessions, "banned": user.lower() in banned or u.lower() in banned,
            "registered": True, "role": "admin" if u.split("@")[0].lower()=="admin" else "user",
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

class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args): pass
    def send_json(self, obj, status=200):
        body = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(status); self.send_header("Content-Type","application/json; charset=utf-8")
        self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path.rstrip("/") or "/"
        try:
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
            elif path == "/api/health": self.send_json({"ok": True})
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
        invalidate_caches()
        body = self.read_json();
        try:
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
                ej(["create_room", name, MUC_SERVICE, DOMAIN])
                for k,v in [("title",title[:255]),("description",desc[:2000]),("public","true" if body.get("public",True) else "false"),("members_only","true" if body.get("membersOnly") else "false"),("persistent","true" if body.get("persistent",True) else "false"),("moderated","true" if body.get("moderated",True) else "false"),("mam","true" if body.get("mam",True) else "false")]:
                    ej(["change_room_option", name, MUC_SERVICE, k, v])
                owner=(body.get("owner") or "").strip().lower()
                if owner:
                    user, host = (owner.split("@",1)+[DOMAIN])[:2] if "@" in owner else (owner,DOMAIN)
                    ej(["set_room_affiliation", name, MUC_SERVICE, user, host, "owner"])
                self.audit("room.create", name); return self.send_json({"ok":True,"jid":name+"@"+MUC_SERVICE})
            if path == "/api/users":
                user = (body.get("user") or body.get("localpart") or "").strip().lower(); password = body.get("password") or ""
                if not valid_localpart(user): return self.send_json({"error":"bad_localpart"},400)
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
            return self.send_json({"error":"not_found","path":path},404)
        except Exception as e: return self.send_json({"error":str(e)},500)

    def do_DELETE(self):
        invalidate_caches()
        parsed=urllib.parse.urlparse(self.path); parts=[x for x in parsed.path.split("/") if x]
        try:
            if len(parts)==3 and parts[:2]==["api","rooms"]:
                room=(parts[2] or "").strip().lower(); 
                if not safe_name(room): return self.send_json({"error":"bad_room_name"},400)
                ej(["destroy_room",room,MUC_SERVICE]); self.audit("room.destroy",room); return self.send_json({"ok":True})
            if len(parts)==3 and parts[:2]==["api","users"]:
                user=(parts[2] or "").strip().lower(); 
                if not valid_localpart(user): return self.send_json({"error":"bad_localpart"},400)
                ej(["unregister", user, DOMAIN]); self.audit("user.delete", user); return self.send_json({"ok": True})
            return self.send_json({"error":"not_found"},404)
        except Exception as e: return self.send_json({"error":str(e)},500)

if __name__ == "__main__":
    ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
