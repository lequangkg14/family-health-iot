# -*- coding: utf-8 -*-
"""
Máy chủ đồng bộ đa điện thoại cho ứng dụng Sức khỏe Gia đình (Python + SQLite).

Cách hoạt động:
  - Dữ liệu lưu bền vững vào tệp CSDL SQLite `family_health.db` nằm cùng thư mục này.
    Khi tắt Server hoặc tắt máy tính, toàn bộ dữ liệu KHÔNG bị mất; bật lại là đồng bộ tiếp.
  - Chạy trên cổng 8000 (ThreadingHTTPServer - xử lý đồng thời nhiều điện thoại).
  - Giao diện Web Dashboard tại http://<IP_MAY_TINH>:8000/ để xem IP LAN, bảng SQLite và log trực quan.
  - Các API JSON cho App Android:
      * GET  /api/state      : Lấy toàn bộ trạng thái mới nhất từ SQLite (version, tables).
      * POST /api/sync       : Upsert / đồng bộ thay đổi từ điện thoại vào SQLite.
      * POST /api/iot/ingest : Nhận gói số đo trực tiếp từ trạm ESP32 cố định (tùy chọn).
"""

import json
import os
import socket
import sqlite3
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
DB_PATH = os.path.join(BASE_DIR, "family_health.db")
PORT = 8000

db_lock = threading.Lock()


def get_lan_ips() -> list[str]:
    """Liệt kê các địa chỉ IP LAN (192.168.x.x / 10.x.x.x) để người dùng nhập vào điện thoại thật."""
    ips = []
    try:
        hostname = socket.gethostname()
        for info in socket.getaddrinfo(hostname, None, socket.AF_INET):
            ip = info[4][0]
            if not ip.startswith("127.") and ip not in ips:
                ips.append(ip)
    except Exception:
        pass
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        if ip not in ips and not ip.startswith("127."):
            ips.insert(0, ip)
    except Exception:
        pass
    return ips


class HealthDatabase:
    """Lớp quản lý kết nối và giao dịch an toàn với tệp CSDL SQLite `family_health.db`."""

    def __init__(self, db_path: str):
        self.db_path = db_path
        self.conn = sqlite3.connect(db_path, check_same_thread=False)
        self.conn.row_factory = sqlite3.Row
        self._init_schema()

    def _init_schema(self):
        with db_lock:
            cur = self.conn.cursor()
            cur.execute("PRAGMA journal_mode=WAL;")
            cur.executescript(
                """
                CREATE TABLE IF NOT EXISTS meta (
                    k TEXT PRIMARY KEY,
                    v TEXT NOT NULL
                );

                CREATE TABLE IF NOT EXISTS families (
                    code TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    admin_account_id TEXT,
                    created_at INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS members (
                    id INTEGER PRIMARY KEY,
                    family_code TEXT NOT NULL,
                    name TEXT NOT NULL,
                    birth TEXT NOT NULL,
                    gender TEXT NOT NULL,
                    height REAL NOT NULL,
                    weight REAL NOT NULL,
                    avatar INTEGER NOT NULL DEFAULT 0
                );

                CREATE TABLE IF NOT EXISTS accounts (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    email TEXT NOT NULL UNIQUE,
                    password TEXT NOT NULL,
                    role TEXT NOT NULL,
                    member_id INTEGER NOT NULL,
                    family_code TEXT NOT NULL,
                    active INTEGER NOT NULL DEFAULT 1,
                    viewable_member_ids TEXT NOT NULL DEFAULT '[]'
                );

                CREATE TABLE IF NOT EXISTS family_requests (
                    id INTEGER PRIMARY KEY,
                    family_code TEXT NOT NULL,
                    admin_id TEXT NOT NULL,
                    admin_name TEXT NOT NULL,
                    user_id TEXT NOT NULL,
                    user_name TEXT NOT NULL,
                    user_email TEXT NOT NULL,
                    direction TEXT NOT NULL,
                    status TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS measurements (
                    id INTEGER PRIMARY KEY,
                    member_id INTEGER NOT NULL,
                    weight REAL NOT NULL,
                    systolic INTEGER NOT NULL,
                    diastolic INTEGER NOT NULL,
                    pulse INTEGER NOT NULL,
                    source TEXT NOT NULL,
                    timestamp INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS devices (
                    id TEXT PRIMARY KEY,
                    family_code TEXT NOT NULL,
                    name TEXT NOT NULL,
                    model TEXT NOT NULL,
                    api_key TEXT NOT NULL,
                    assigned_member_ids TEXT NOT NULL DEFAULT '[]',
                    last_seen INTEGER,
                    latest_json TEXT
                );
                """
            )
            cur.execute("INSERT OR IGNORE INTO meta (k, v) VALUES ('version', '0');")
            self.conn.commit()

    def _get_version(self, cur: sqlite3.Cursor) -> int:
        row = cur.execute("SELECT v FROM meta WHERE k = 'version'").fetchone()
        return int(row["v"]) if row else 0

    def _bump_version(self, cur: sqlite3.Cursor) -> int:
        next_ver = self._get_version(cur) + 1
        cur.execute("INSERT OR REPLACE INTO meta (k, v) VALUES ('version', ?)", (str(next_ver),))
        return next_ver

    def export_state(self) -> dict:
        """Đọc toàn bộ 6 bảng từ SQLite đóng gói thành JSON gửi cho App Android."""
        with db_lock:
            cur = self.conn.cursor()
            version = self._get_version(cur)

            members = [
                {
                    "id": int(r["id"]),
                    "familyCode": r["family_code"],
                    "name": r["name"],
                    "birth": r["birth"],
                    "gender": r["gender"],
                    "height": float(r["height"]),
                    "weight": float(r["weight"]),
                    "avatar": int(r["avatar"]),
                }
                for r in cur.execute("SELECT * FROM members ORDER BY id ASC")
            ]

            accounts = [
                {
                    "id": r["id"],
                    "name": r["name"],
                    "email": r["email"],
                    "password": r["password"],
                    "role": r["role"],
                    "memberId": int(r["member_id"]),
                    "familyCode": r["family_code"],
                    "active": bool(r["active"]),
                    "viewableMemberIds": json.loads(r["viewable_member_ids"] or "[]"),
                }
                for r in cur.execute("SELECT * FROM accounts ORDER BY id ASC")
            ]

            measurements = [
                {
                    "id": int(r["id"]),
                    "memberId": int(r["member_id"]),
                    "weight": float(r["weight"]),
                    "systolic": int(r["systolic"]),
                    "diastolic": int(r["diastolic"]),
                    "pulse": int(r["pulse"]),
                    "source": r["source"],
                    "timestamp": int(r["timestamp"]),
                }
                for r in cur.execute("SELECT * FROM measurements ORDER BY timestamp DESC")
            ]

            devices = []
            for r in cur.execute("SELECT * FROM devices ORDER BY id ASC"):
                devices.append(
                    {
                        "id": r["id"],
                        "familyCode": r["family_code"],
                        "name": r["name"],
                        "model": r["model"],
                        "apiKey": r["api_key"],
                        "assignedMemberIds": json.loads(r["assigned_member_ids"] or "[]"),
                        "lastSeen": int(r["last_seen"]) if r["last_seen"] is not None else None,
                        "latest": json.loads(r["latest_json"]) if r["latest_json"] else None,
                    }
                )

            requests_list = [
                {
                    "id": int(r["id"]),
                    "familyCode": r["family_code"],
                    "adminId": r["admin_id"],
                    "adminName": r["admin_name"],
                    "userId": r["user_id"],
                    "userName": r["user_name"],
                    "userEmail": r["user_email"],
                    "direction": r["direction"],
                    "status": r["status"],
                    "createdAt": int(r["created_at"]),
                }
                for r in cur.execute("SELECT * FROM family_requests ORDER BY created_at DESC")
            ]

            return {
                "ok": True,
                "version": version,
                "members": members,
                "accounts": accounts,
                "measurements": measurements,
                "devices": devices,
                "requests": requests_list,
            }

    def sync_payload(self, data: dict) -> dict:
        """
        Đồng bộ an toàn nhiều điện thoại vào SQLite:
        - Nếu `replaceAll == True`: thay thế toàn bộ (khi Reset dữ liệu mẫu).
        - Nếu `seedIfEmpty == True` và `version > 0`: bỏ qua ghi đè, chỉ trả về state hiện có trên Server.
        - Mặc định: Upsert từng bản ghi gửi lên + xóa theo các danh sách `deleted*Ids` (không làm mất dữ liệu máy khác).
        """
        with db_lock:
            cur = self.conn.cursor()
            cur_ver = self._get_version(cur)
            if data.get("expectedAccountVersion", cur_ver) != cur_ver:
                raise ValueError("Dữ liệu đã thay đổi. Hãy thử lại.")

            if data.get("seedIfEmpty") and cur_ver > 0:
                pass
            else:
                cur.execute("BEGIN IMMEDIATE;")
                try:
                    if data.get("replaceAll"):
                        cur.execute("DELETE FROM measurements;")
                        cur.execute("DELETE FROM devices;")
                        cur.execute("DELETE FROM family_requests;")
                        cur.execute("DELETE FROM accounts;")
                        cur.execute("DELETE FROM members;")
                        cur.execute("DELETE FROM families;")

                    for m in data.get("members", []):
                        cur.execute(
                            """
                            INSERT OR REPLACE INTO members (id, family_code, name, birth, gender, height, weight, avatar)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                            (
                                int(m["id"]),
                                m.get("familyCode", "FAM-2026"),
                                m["name"],
                                m["birth"],
                                m["gender"],
                                float(m["height"]),
                                float(m["weight"]),
                                int(m.get("avatar", 0)),
                            ),
                        )

                    for a in data.get("accounts", []):
                        fam_code = a.get("familyCode", "FAM-2026")
                        if a.get("role", "user").lower() == "admin":
                            cur.execute(
                                """
                                INSERT OR REPLACE INTO families (code, name, admin_account_id, created_at)
                                VALUES (?, ?, ?, ?)
                                """,
                                (fam_code, f"Gia đình {a['name']}", a["id"], int(time.time() * 1000)),
                            )
                        cur.execute(
                            """
                            INSERT INTO accounts
                            (id, name, email, password, role, member_id, family_code, active, viewable_member_ids)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                            ON CONFLICT(id) DO UPDATE SET
                                name = excluded.name, email = excluded.email, password = excluded.password,
                                role = excluded.role, member_id = excluded.member_id,
                                family_code = excluded.family_code, active = excluded.active,
                                viewable_member_ids = excluded.viewable_member_ids
                            """,
                            (
                                str(a["id"]),
                                a["name"],
                                a["email"].strip().lower(),
                                a["password"],
                                a.get("role", "user"),
                                int(a["memberId"]),
                                fam_code,
                                1 if a.get("active", True) else 0,
                                json.dumps(a.get("viewableMemberIds", [])),
                            ),
                        )

                    for r in data.get("measurements", []):
                        cur.execute(
                            """
                            INSERT OR REPLACE INTO measurements
                            (id, member_id, weight, systolic, diastolic, pulse, source, timestamp)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                            (
                                int(r["id"]),
                                int(r["memberId"]),
                                float(r["weight"]),
                                int(r["systolic"]),
                                int(r["diastolic"]),
                                int(r["pulse"]),
                                r.get("source", "Nhập tay"),
                                int(r["timestamp"]),
                            ),
                        )

                    for d in data.get("devices", []):
                        latest_json = json.dumps(d["latest"]) if d.get("latest") else None
                        cur.execute(
                            """
                            INSERT OR REPLACE INTO devices
                            (id, family_code, name, model, api_key, assigned_member_ids, last_seen, latest_json)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                            (
                                str(d["id"]),
                                d.get("familyCode", "FAM-2026"),
                                d["name"],
                                d["model"],
                                d.get("apiKey", ""),
                                json.dumps(d.get("assignedMemberIds", [])),
                                int(d["lastSeen"]) if d.get("lastSeen") is not None else None,
                                latest_json,
                            ),
                        )

                    for req in data.get("requests", []):
                        cur.execute(
                            """
                            INSERT OR REPLACE INTO family_requests
                            (id, family_code, admin_id, admin_name, user_id, user_name, user_email, direction, status, created_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """,
                            (
                                int(req["id"]),
                                req["familyCode"],
                                str(req["adminId"]),
                                req["adminName"],
                                str(req["userId"]),
                                req["userName"],
                                req["userEmail"],
                                req["direction"],
                                req["status"],
                                int(req.get("createdAt", int(time.time() * 1000))),
                            ),
                        )

                    # Xử lý các yêu cầu xóa tường minh
                    for mid in data.get("deletedMemberIds", []):
                        mid_int = int(mid)
                        cur.execute("DELETE FROM measurements WHERE member_id = ?", (mid_int,))
                        cur.execute("DELETE FROM accounts WHERE member_id = ?", (mid_int,))
                        cur.execute("DELETE FROM members WHERE id = ?", (mid_int,))

                    for rid in data.get("deletedMeasurementIds", []):
                        cur.execute("DELETE FROM measurements WHERE id = ?", (int(rid),))

                    for did in data.get("deletedDeviceIds", []):
                        cur.execute("DELETE FROM devices WHERE id = ?", (str(did),))

                    self._bump_version(cur)
                    self.conn.commit()
                except Exception:
                    self.conn.rollback()
                    raise

        return self.export_state()

    def ingest_iot_direct(self, dev_id: str, api_key: str, body: dict) -> tuple[int, dict]:
        """API mở rộng: cho phép mạch ESP32 cố định gửi thẳng số đo lên Server SQLite."""
        with db_lock:
            cur = self.conn.cursor()
            dev = cur.execute("SELECT * FROM devices WHERE id = ?", (dev_id,)).fetchone()
            if not dev:
                return 404, {"error": "device_not_found"}
            if dev["api_key"] != api_key:
                return 401, {"error": "invalid_api_key"}

            now_ms = int(time.time() * 1000)
            assigned = json.loads(dev["assigned_member_ids"] or "[]")
            weight = body.get("weight")
            height = body.get("height")
            pulse = body.get("pulse")
            sys_bp = int(body.get("systolic", 120))
            dia_bp = int(body.get("diastolic", 80))

            latest = {
                "weight": float(weight) if weight is not None else None,
                "height": float(height) if height is not None else None,
                "pulse": int(pulse) if pulse is not None else None,
                "systolic": sys_bp,
                "diastolic": dia_bp,
                "at": now_ms,
            }
            cur.execute(
                "UPDATE devices SET last_seen = ?, latest_json = ? WHERE id = ?",
                (now_ms, json.dumps(latest), dev_id),
            )
            if assigned and weight is not None and pulse is not None:
                target_mid = int(assigned[0])
                cur.execute(
                    """
                    INSERT INTO measurements (id, member_id, weight, systolic, diastolic, pulse, source, timestamp)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (now_ms, target_mid, float(weight), sys_bp, dia_bp, int(pulse), "Tự động (IoT)", now_ms),
                )
                cur.execute("UPDATE members SET weight = ? WHERE id = ?", (float(weight), target_mid))
                if height is not None and 50 <= float(height) <= 250:
                    cur.execute("UPDATE members SET height = ? WHERE id = ?", (float(height), target_mid))

            self._bump_version(cur)
            self.conn.commit()
            return 200, {"ok": True, "at": now_ms}


DB = HealthDatabase(DB_PATH)


class SyncHandler(BaseHTTPRequestHandler):
    """Xử lý HTTP Request từ nhiều điện thoại Android và trình duyệt quản trị SQLite."""

    def log_message(self, format: str, *args):
        ts = time.strftime("%H:%M:%S")
        print(f"[{ts}] {self.client_address[0]} -> {format % args}")

    def _send_json(self, code: int, obj: dict):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(body)

    def _send_html(self, html: str):
        body = html.encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, x-device-id, x-api-key")
        self.end_headers()

    def do_GET(self):
        path = urlparse(self.path).path
        if path == "/api/state":
            self._send_json(200, DB.export_state())
            return

        if path == "/":
            state = DB.export_state()
            ips = get_lan_ips()
            ip_badges = "".join(
                f"<li><code>{ip}:{PORT}</code> (nhập vào App Android trên điện thoại)</li>" for ip in ips
            ) or "<li><code>127.0.0.1:8000</code></li>"
            acc_rows = "".join(
                f"<tr><td>{a['name']}</td><td>{a['email']}</td><td><b>{a['role'].upper()}</b></td>"
                f"<td><code>{a['familyCode']}</code></td><td>{len(a['viewableMemberIds'])} người</td></tr>"
                for a in state["accounts"]
            )
            html = f"""<!doctype html>
<html lang="vi"><head><meta charset="utf-8"><meta http-equiv="refresh" content="5">
<title>Family Health SQLite Server</title>
<style>
body{{font-family:system-ui,Segoe UI,sans-serif;max-width:860px;margin:24px auto;padding:0 16px;background:#f4f7fc;color:#1b2a4a}}
.card{{background:#fff;border:1px solid #dbe4f3;border-radius:12px;padding:18px;margin-bottom:16px}}
table{{width:100%;border-collapse:collapse;font-size:14px}}
th,td{{border-bottom:1px solid #e6edf7;padding:8px;text-align:left}}
th{{background:#f1f5fb}}
code{{background:#eef3fc;padding:2px 6px;border-radius:5px;color:#1b56c6}}
</style></head><body>
<div class="card">
<h2>Server Đồng Bộ Đa Điện Thoại — Sức Khỏe Gia Đình (Python + SQLite)</h2>
<p>Tệp CSDL SQLite: <code>{DB_PATH}</code> · Phiên bản đồng bộ (version): <b>{state['version']}</b></p>
<p><b>Địa chỉ kết nối nhập trên App Android:</b></p>
<ul>{ip_badges}<li><code>10.0.2.2:{PORT}</code> (nếu chạy trên Máy ảo Android Studio)</li></ul>
</div>
<div class="card">
<h3>Thống kê dữ liệu trong SQLite</h3>
<p>Thành viên: <b>{len(state['members'])}</b> · Tài khoản: <b>{len(state['accounts'])}</b> ·
Lượt đo: <b>{len(state['measurements'])}</b> · Thiết bị IoT: <b>{len(state['devices'])}</b> ·
Lời mời/Yêu cầu gia đình: <b>{len(state['requests'])}</b></p>
</div>
<div class="card">
<h3>Danh sách tài khoản trên Server</h3>
<table><tr><th>Tên</th><th>Email</th><th>Vai trò</th><th>Mã gia đình</th><th>Quyền xem thêm</th></tr>
{acc_rows}
</table>
</div>
</body></html>"""
            self._send_html(html)
            return

        self._send_json(404, {"error": "not_found"})

    def do_POST(self):
        path = urlparse(self.path).path
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length > 0 else b"{}"
        try:
            body = json.loads(raw.decode("utf-8"))
        except Exception:
            self._send_json(400, {"error": "invalid_json"})
            return

        if path == "/api/sync":
            try:
                updated = DB.sync_payload(body)
                self._send_json(200, updated)
            except sqlite3.IntegrityError as e:
                self._send_json(409, {"error": f"Xung đột dữ liệu SQLite: {e}"})
            except Exception as e:
                self._send_json(500, {"error": str(e)})
            return

        if path == "/api/iot/ingest":
            dev_id = self.headers.get("x-device-id", "").strip()
            api_key = self.headers.get("x-api-key", "").strip()
            code, res = DB.ingest_iot_direct(dev_id, api_key, body)
            self._send_json(code, res)
            return

        self._send_json(404, {"error": "not_found"})


def main():
    ips = get_lan_ips()
    print("=" * 66)
    print("  SERVER DONG BO DA DIEN THOAI - SUC KHOE GIA DINH (SQLITE)")
    print("=" * 66)
    print(f"  CSDL SQLite : {DB_PATH}")
    print(f"  Trang Web   : http://127.0.0.1:{PORT}/")
    for ip in ips:
        print(f"  IP nhap App : {ip}:{PORT}  (cho dien thoai that cung Wi-Fi)")
    print(f"  May ao AVD  : 10.0.2.2:{PORT}")
    print("  (Du lieu luu vinh vien trong family_health.db, tat may khong mat)")
    print("=" * 66)
    server = ThreadingHTTPServer(("0.0.0.0", PORT), SyncHandler)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nDa tat Server an toan.")
        server.server_close()


if __name__ == "__main__":
    main()
