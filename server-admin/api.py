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

DOMAIN = os.environ.get("EJABBERD_DOMAIN", "localhost")
MUC_SERVICE = os.environ.get("EJABBERD_MUC", "conference." + DOMAIN)
CONTAINER = os.environ.get("EJABBERD_CONTAINER", "haligali-ejabberd")
PORT = int(os.environ.get("PORT", "8787"))
HOST = os.environ.get("HOST", "127.0.0.1")

_history = deque(maxlen=120)
_prev_cpu = None
_lock = threading.Lock()

def run(cmd, timeout=8):
    try:
        p = subprocess.run(cmd, text=True, capture_output=True, timeout=timeout, check=False)
        return (p.stdout or "").strip(), (p.stderr or "").strip(), p.returncode
    except Exception as e:
        return "", str(e), 1

def ej(args, timeout=8):
    out, err, code = run(["docker", "exec", CONTAINER, "ejabberdctl"] + args, timeout=timeout)
    return out if code == 0 else ""

def ej_result(args, timeout=8):
    return run(["docker", "exec", CONTAINER, "ejabberdctl"] + args, timeout=timeout)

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
    rows=[]
    for u in registered_users():
        bare = u.split("/")[0].lower(); user = bare.split("@")[0]; host = u.split("@",1)[1] if "@" in u else DOMAIN
        sessionOut = ej(["user_sessions_info", user, host]); sessionLines=lines(sessionOut)
        rows.append({
            "jid": u.split("/")[0], "localpart": user, "host": host,
            "online": bare in onlineBare, "sessions": len(sessionLines),
            "resources": len(sessionLines), "banned": user.lower() in banned or u.lower() in banned,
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
    out = []
    for r in lines(raw):
        jid = r.split("\t")[0].strip(); name=jid.split("@")[0]
        occupants = None; title=name; description=""; public=False; membersOnly=False; persistent=False; moderated=False; mam=False
        # count only if server command succeeds
        cnt = ej(["get_room_occupants_number", name, MUC_SERVICE])
        try: occupants = int(lines(cnt)[-1])
        except Exception: occupants = None
        opts=parse_opts(ej(["get_room_options", name, MUC_SERVICE]))
        title=opts.get("title") or name; description=opts.get("description") or ""
        public=opts.get("public")=="true"; membersOnly=opts.get("members_only")=="true"; persistent=opts.get("persistent")=="true"
        moderated=opts.get("moderated")=="true"; mam=opts.get("mam")=="true"
        out.append({"jid": jid, "name": name, "title": title, "description": description, "occupants": occupants,
                    "public": public, "membersOnly": membersOnly, "persistent": persistent, "moderated": moderated, "mam": mam})
    return out

def safe_name(name):
    if not name or len(name)>64: return False
    import re
    return bool(re.fullmatch(r"[a-zA-Z0-9._-]+", name))

def mam_count():
    total = 0
    for u in registered_users():
        user, host = u.split("@",1) if "@" in u else (u, DOMAIN)
        s = ej(["get_mam_count", user, host])
        try: total += int(lines(s)[-1])
        except Exception: pass
    return total

def offline_count():
    total = 0
    for u in registered_users():
        user, host = u.split("@",1) if "@" in u else (u, DOMAIN)
        s = ej(["get_offline_count", user, host])
        try: total += int(lines(s)[-1])
        except Exception: pass
    return total

def ejabberd_int(args):
    out = ej(args)
    try: return int(lines(out)[-1])
    except Exception: return 0

def message_rows():
    online = connected_users(); online_bare = {x.split("/")[0].lower() for x in online}; rows=[]
    for u in registered_users():
        bare = u.split("/")[0]; user, host = bare.split("@",1) if "@" in bare else (bare,DOMAIN)
        mam = ejabberd_int(["get_mam_count", user, host]); offline = ejabberd_int(["get_offline_count", user, host])
        rows.append({"jid": bare, "user": user, "host": host, "online": bare.lower() in online_bare,
                     "mamCount": mam, "offline": offline, "total": mam + offline})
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
    hosts = lines(ej(["registered_vhosts"])); rows=[]
    for vhost in hosts:
        registered = registered_users_for_host(vhost); connected = lines(ej(["connected_users_vhost", vhost]))
        online_bare = {x.split("/")[0].lower() for x in connected}
        rows.append({"vhost": vhost, "host": vhost, "registered": len(registered), "registeredUsers": len(registered),
                     "online": len(online_bare), "onlineSessions": len(connected), "connected": len(connected),
                     "jid": vhost})
    return rows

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
    return {
        "server": {"domain": DOMAIN, "muc": MUC_SERVICE, "online": len(online) > 0},
        "cards": {"users": len(registered), "online": len(online), "muc": len(muc), "messages": sample["mamCount"] + sample["offline"]},
        "system": {"cpu": {"percent": cpu, "load": l}, "memory": m, "disk": d, "uptimeSeconds": up},
        "xmpp": {"mamCount": sample["mamCount"], "offline": sample["offline"], "mucOccupants": sum(x.get("occupants") or 0 for x in muc)},
        "channels": muc,
        "users": [{"jid": u, "online": u.split("/")[0] in [x.split("/")[0] for x in online]} for u in registered],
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
        self.send_header("Cache-Control","no-store"); self.send_header("Content-Length",str(len(body))); self.end_headers(); self.wfile.write(body)
    def _auth_session(self):
        token = _cookie_token(self.headers.get("Cookie"), COOKIE_NAME)
        return token, _session(token)

    def _reject_unauthorized(self):
        self.send_json({"error": "unauthorized"}, 401)

    def _check_auth(self, method, path):
        """Return True if request is allowed. Handles /api/login, /api/session, /api/health publicly."""
        if not path.startswith("/api/"):
            return True
        public = {"/api/health", "/api/login", "/api/session"}
        if path in public and method == "GET":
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
            if path == "/api/dashboard": self.send_json(snapshot())
            elif path == "/api/dashboard/history": self.send_json(history())
            elif path == "/api/users": self.send_json(user_rows())
            elif path == "/api/rooms": self.send_json(rooms())
            elif path == "/api/sessions": self.send_json(connected_sessions())
            elif path == "/api/messages": self.send_json(messages_snapshot())
            elif path == "/api/mam": self.send_json(messages_snapshot())
            elif path == "/api/offline": self.send_json(messages_snapshot())
            elif path == "/api/vhosts": self.send_json(vhost_rows())
            elif path == "/api/modules": self.send_json(modules_snapshot())
            elif path == "/api/logs": self.send_json(logs_snapshot())
            elif path == "/api/settings": self.send_json(settings_snapshot())
            elif path == "/api/acl": self.send_json(acl_snapshot())
            elif path == "/api/health": self.send_json({"ok": True})
            elif path.startswith("/api/"): self.send_json({"error":"not_found","path":path},404)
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
        parsed=urllib.parse.urlparse(self.path); parts=[x for x in parsed.path.split("/") if x]
        path = parsed.path.rstrip("/")
        try:
            if not self._check_auth("DELETE", path if path.startswith("/api/") else "/api/" + "/".join(parts)):
                return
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
