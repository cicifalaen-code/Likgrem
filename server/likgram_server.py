#!/usr/bin/env python3
"""Server dekorasi Likgram: status dan warna yang terlihat sesama pengguna Likgram.

Hanya pustaka bawaan Python. Token bot dibaca dari env BOT_TOKEN.
"""
import hashlib, json, os, re, secrets, sqlite3, threading, time, urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

DB_PATH = os.environ.get("DB_PATH", "likgram.db")
FIELDS = ("status", "name_color", "name_emoji", "profile_color", "profile_emoji", "frame")
LOGIN_TTL = 600
MAX_PENDING = 500
MAX_EMOJI_PER_USER = 5000
KEY = re.compile(r"[0-9a-f]{64}")
VALUE = re.compile(r"(\d{1,5}:\d{1,3}:-?\d{1,19};){0,100}")
lock = threading.Lock()
# Stok tiap gift (urutan sama dengan NAMES di LikgramCollectibles.java).
SUPPLY = (100, 500, 500, 2000, 2000, 2000, 10000, 10000)
CLAIM_EVERY = 24 * 3600
db = sqlite3.connect(DB_PATH, check_same_thread=False)
db.executescript("""
CREATE TABLE IF NOT EXISTS tokens(hash TEXT PRIMARY KEY, user_id INTEGER UNIQUE);
CREATE TABLE IF NOT EXISTS deco(user_id INTEGER PRIMARY KEY, status INTEGER, name_color INTEGER,
  name_emoji INTEGER, profile_color INTEGER, profile_emoji INTEGER);
CREATE TABLE IF NOT EXISTS emoji(user_id INTEGER, key TEXT, value TEXT, PRIMARY KEY(user_id, key));
CREATE TABLE IF NOT EXISTS gifts(id INTEGER PRIMARY KEY AUTOINCREMENT, kind INTEGER, serial INTEGER,
  owner INTEGER, UNIQUE(kind, serial));
CREATE TABLE IF NOT EXISTS shown(user_id INTEGER PRIMARY KEY, gift_id INTEGER);
CREATE TABLE IF NOT EXISTS claims(user_id INTEGER PRIMARY KEY, at INTEGER);
""")
if "bg" not in [r[1] for r in db.execute("PRAGMA table_info(shown)")]:
    db.execute("ALTER TABLE shown ADD COLUMN bg INTEGER NOT NULL DEFAULT 1")
    db.commit()
if "frame" not in [r[1] for r in db.execute("PRAGMA table_info(deco)")]:
    db.execute("ALTER TABLE deco ADD COLUMN frame INTEGER")
    db.commit()
BOT = os.environ.get("BOT_TOKEN", "")
pending = {}  # code -> {"secret", "user_id", "expires"}


def digest(token):
    return hashlib.sha256(token.encode()).hexdigest()


def prune():
    now = time.time()
    for code in [c for c, p in pending.items() if p["expires"] < now]:
        del pending[code]


def start_login():
    with lock:
        prune()
        if len(pending) >= MAX_PENDING:
            return None
        code, secret = secrets.token_urlsafe(12), secrets.token_urlsafe(24)
        pending[code] = {"secret": secret, "user_id": None, "expires": time.time() + LOGIN_TTL}
    return {"code": code, "secret": secret}


def confirm_login(code, user_id):
    """Dipanggil bot. user_id datang dari Telegram, jadi tidak bisa dipalsukan pengguna."""
    with lock:
        prune()
        item = pending.get(code)
        if not item or item["user_id"] is not None:
            return False
        item["user_id"] = user_id
    return True


def finish_login(secret):
    with lock:
        prune()
        for code, item in pending.items():
            if secrets.compare_digest(item["secret"], secret):
                if item["user_id"] is None:
                    return {"pending": True}
                token = secrets.token_urlsafe(32)
                db.execute("INSERT OR REPLACE INTO tokens VALUES(?,?)", (digest(token), item["user_id"]))
                db.commit()
                user_id = item["user_id"]
                del pending[code]
                return {"token": token, "user_id": user_id}
    return None


def user_of(token):
    with lock:
        row = db.execute("SELECT user_id FROM tokens WHERE hash=?", (digest(token),)).fetchone()
    return row[0] if row else None


def save(user_id, data):
    values = []
    for name in FIELDS:
        v = data.get(name)
        if v is not None and (type(v) is not int or not -2**63 <= v < 2**63):
            raise ValueError(name)
        values.append(v)
    with lock:
        db.execute("INSERT OR REPLACE INTO deco VALUES(?,?,?,?,?,?,?)", (user_id, *values))
        db.commit()


def load(ids):
    if not ids:
        return {}
    marks = ",".join("?" * len(ids))
    with lock:
        rows = db.execute("SELECT * FROM deco WHERE user_id IN (%s)" % marks, ids).fetchall()
    # Angka 64-bit dikirim apa adanya; klien Java membacanya sebagai long.
    result = {str(r[0]): dict(zip(FIELDS, r[1:])) for r in rows}
    with lock:
        for (i,) in db.execute("SELECT user_id FROM tokens WHERE user_id IN (%s)" % marks, ids).fetchall():
            entry = result.setdefault(str(i), {})
            entry["member"] = True
            gift = db.execute("SELECT g.kind, g.serial, s.bg FROM shown s JOIN gifts g ON g.id=s.gift_id "
                              "AND g.owner=s.user_id WHERE s.user_id=?", (i,)).fetchone()
            entry["gift"] = {"kind": gift[0], "serial": gift[1], "bg": gift[2]} if gift else None
    return result


class Refused(Exception):
    pass


def number(data, name):
    value = data.get(name)
    if type(value) is not int or not 0 <= value < 2**63:
        raise ValueError(name)
    return value


def list_gifts(user_id):
    with lock:
        mine = db.execute("SELECT id, kind, serial FROM gifts WHERE owner=? ORDER BY kind, serial", (user_id,)).fetchall()
        minted = dict(db.execute("SELECT kind, COUNT(*) FROM gifts GROUP BY kind").fetchall())
        shown = db.execute("SELECT gift_id, bg FROM shown WHERE user_id=?", (user_id,)).fetchone()
        claim = db.execute("SELECT at FROM claims WHERE user_id=?", (user_id,)).fetchone()
    return {"mine": [{"id": r[0], "kind": r[1], "serial": r[2]} for r in mine],
            "left": [total - minted.get(kind, 0) for kind, total in enumerate(SUPPLY)],
            "shown": shown[0] if shown else 0,
            "bg": shown[1] if shown else 1,
            "wait": max(0, int(claim[0] + CLAIM_EVERY - time.time())) if claim else 0}


def claim_gift(user_id, data):
    kind = number(data, "kind")
    if kind >= len(SUPPLY):
        raise ValueError("kind")
    with lock:
        now = int(time.time())
        row = db.execute("SELECT at FROM claims WHERE user_id=?", (user_id,)).fetchone()
        if row and now - row[0] < CLAIM_EVERY:
            raise Refused("Baru bisa ambil lagi besok")
        # Gift tidak pernah dihapus, jadi jumlah yang ada = nomor seri terakhir.
        serial = db.execute("SELECT COUNT(*) FROM gifts WHERE kind=?", (kind,)).fetchone()[0] + 1
        if serial > SUPPLY[kind]:
            raise Refused("Stok sudah habis")
        db.execute("INSERT INTO gifts(kind, serial, owner) VALUES(?,?,?)", (kind, serial, user_id))
        db.execute("INSERT OR REPLACE INTO claims VALUES(?,?)", (user_id, now))
        db.commit()


def send_gift(user_id, data):
    gift, to = number(data, "id"), number(data, "to")
    with lock:
        if to == user_id or not db.execute("SELECT 1 FROM tokens WHERE user_id=?", (to,)).fetchone():
            raise Refused("Penerima belum terhubung ke Likgram")
        # Syarat owner di UPDATE mencegah gift orang lain atau kiriman ganda.
        if db.execute("UPDATE gifts SET owner=? WHERE id=? AND owner=?", (to, gift, user_id)).rowcount != 1:
            raise Refused("Gift ini bukan milikmu")
        db.execute("DELETE FROM shown WHERE gift_id=?", (gift,))
        db.commit()


def show_gift(user_id, data):
    gift = number(data, "id")
    bg = 0 if data.get("bg") == 0 else 1
    with lock:
        if gift == 0:
            db.execute("DELETE FROM shown WHERE user_id=?", (user_id,))
        elif db.execute("SELECT 1 FROM gifts WHERE id=? AND owner=?", (gift, user_id)).fetchone():
            db.execute("INSERT OR REPLACE INTO shown(user_id, gift_id, bg) VALUES(?,?,?)", (user_id, gift, bg))
        else:
            raise Refused("Gift ini bukan milikmu")
        db.commit()


GIFT_ACTIONS = {"/gifts/claim": claim_gift, "/gifts/send": send_gift, "/gifts/show": show_gift}


def is_admin(chat_id, user_id):
    """Bertanya ke Telegram lewat bot. Bot harus sudah jadi admin di channel."""
    try:
        member = bot_call(BOT, "getChatMember", chat_id=int("-100%d" % chat_id), user_id=user_id)
    except Exception:
        return False
    return member.get("status") in ("creator", "administrator")


def save_emoji(user_id, data):
    key, value = data.get("key"), data.get("value")
    if not (isinstance(key, str) and isinstance(value, str) and KEY.fullmatch(key) and VALUE.fullmatch(value)):
        raise ValueError("emoji")
    chat = data.get("chat")
    if chat is not None:
        if type(chat) is not int or not 0 < chat < 10**12:
            raise ValueError("chat")
        if not is_admin(chat, user_id):
            raise PermissionError
        user_id = -chat  # emoji postingan channel disimpan atas nama channel
    with lock:
        if value:
            db.execute("INSERT OR REPLACE INTO emoji VALUES(?,?,?)", (user_id, key, value))
            db.execute("DELETE FROM emoji WHERE user_id=? AND rowid NOT IN (SELECT rowid FROM emoji WHERE user_id=? "
                       "ORDER BY rowid DESC LIMIT ?)", (user_id, user_id, MAX_EMOJI_PER_USER))
        else:
            db.execute("DELETE FROM emoji WHERE user_id=? AND key=?", (user_id, key))
        db.commit()


def load_emoji(items):
    result = {}
    with lock:
        for item in items[:50]:
            author, _, key = item.partition(":")
            if not (author.lstrip("-").isdigit() and len(author) < 19 and KEY.fullmatch(key)):
                raise ValueError("item")
            row = db.execute("SELECT value FROM emoji WHERE user_id=? AND key=?", (int(author), key)).fetchone()
            if row:
                result[item] = row[0]
    return result


def members():
    with lock:
        return [r[0] for r in db.execute("SELECT user_id FROM tokens UNION SELECT user_id FROM emoji WHERE user_id < 0")]


class Handler(BaseHTTPRequestHandler):
    timeout = 20

    def log_message(self, *args):
        pass

    def reply(self, code, body):
        data = json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def user(self):
        header = self.headers.get("Authorization", "")
        return user_of(header[7:]) if header.startswith("Bearer ") else None

    def body(self):
        size = int(self.headers.get("Content-Length") or 0)
        if not 0 <= size <= 8192:
            raise ValueError("size")
        data = json.loads(self.rfile.read(size) or b"{}")
        if not isinstance(data, dict):
            raise ValueError("body")
        return data

    def do_GET(self):
        url = urlparse(self.path)
        if url.path == "/health":
            return self.reply(200, {"ok": True})
        if url.path not in ("/users", "/emoji", "/members", "/gifts"):
            return self.reply(404, {})
        if self.user() is None:
            return self.reply(401, {})
        if url.path == "/gifts":
            return self.reply(200, list_gifts(self.user()))
        if url.path == "/members":
            return self.reply(200, {"ids": members()})
        if url.path == "/emoji":
            try:
                return self.reply(200, load_emoji(parse_qs(url.query).get("items", [""])[0].split(",")))
            except ValueError:
                return self.reply(400, {})
        try:
            ids = [int(x) for x in parse_qs(url.query).get("ids", [""])[0].split(",") if x][:100]
            if any(not 0 < i < 2**63 for i in ids):
                raise ValueError("id")
        except ValueError:
            return self.reply(400, {})
        self.reply(200, load(ids))

    def do_POST(self):
        try:
            if self.path in GIFT_ACTIONS:
                user_id = self.user()
                if user_id is None:
                    return self.reply(401, {})
                try:
                    GIFT_ACTIONS[self.path](user_id, self.body())
                except Refused as e:
                    return self.reply(409, {"error": str(e)})
                return self.reply(200, list_gifts(user_id))
            if self.path == "/auth/start":
                result = start_login()
                return self.reply(200, result) if result else self.reply(429, {})
            if self.path == "/auth/poll":
                result = finish_login(str(self.body().get("secret", "")))
                return self.reply(200, result) if result else self.reply(404, {})
        except ValueError:
            return self.reply(400, {})
        self.reply(404, {})

    def do_PUT(self):
        if self.path not in ("/me", "/emoji"):
            return self.reply(404, {})
        user_id = self.user()
        if user_id is None:
            return self.reply(401, {})
        try:
            (save if self.path == "/me" else save_emoji)(user_id, self.body())
        except ValueError:
            return self.reply(400, {})
        except PermissionError:
            return self.reply(403, {})
        self.reply(200, {"ok": True})


def bot_call(token, method, **params):
    request = urllib.request.Request("https://api.telegram.org/bot%s/%s" % (token, method),
                                     json.dumps(params).encode(), {"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.load(response)["result"]


def bot_loop(token):
    offset = 0
    while True:
        try:
            for update in bot_call(token, "getUpdates", offset=offset, timeout=50):
                offset = update["update_id"] + 1
                msg = update.get("message") or {}
                parts = (msg.get("text") or "").split()
                if msg.get("chat", {}).get("type") != "private" or len(parts) != 2 or parts[0] != "/start":
                    continue
                ok = confirm_login(parts[1], msg["from"]["id"])
                bot_call(token, "sendMessage", chat_id=msg["chat"]["id"],
                         text="Akun terhubung. Balik ke Likgram." if ok else "Kode tidak berlaku, coba lagi dari Likgram.")
        except Exception as e:  # jaringan putus: tunggu lalu ulangi, tanpa mencetak token
            print("bot error:", type(e).__name__, flush=True)
            time.sleep(5)


if __name__ == "__main__":
    bot_token = os.environ["BOT_TOKEN"]
    threading.Thread(target=bot_loop, args=(bot_token,), daemon=True).start()
    ThreadingHTTPServer(("127.0.0.1", int(os.environ.get("PORT", "8790"))), Handler).serve_forever()
