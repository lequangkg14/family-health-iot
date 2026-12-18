// TỰ SINH từ esp32/portal/index.html — đừng sửa tay.
// Tạo lại: node scripts/build-portal.mjs
#pragma once
const char PORTAL_HTML[] PROGMEM = R"FHPORTAL(<!doctype html>
<html lang="vi">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Cài đặt thiết bị</title>
<style>
*{box-sizing:border-box}body{margin:0;font:15px/1.5 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;background:#f3f7fd;color:#1b2a4a}
main{max-width:460px;margin:0 auto;padding:20px 16px 40px}
h1{font-size:20px;margin:6px 0 2px}h2{font-size:14px;margin:0 0 10px}
.muted{color:#6c7b92;font-size:13px;margin:0 0 16px}
section,details{background:#fff;border:1px solid #e1e9f6;border-radius:12px;padding:14px;margin-bottom:12px}
summary{cursor:pointer;font-size:14px;font-weight:600}
label{display:block;font-size:13px;color:#41536f;margin-top:10px}
input,textarea,select{display:block;width:100%;margin-top:5px;padding:11px;border:1px solid #d7e1f0;border-radius:8px;font:inherit;background:#fcfdff;color:inherit}
textarea{resize:vertical;font-family:ui-monospace,Consolas,monospace;font-size:12px}
.check{display:flex;align-items:center;gap:8px}.check input{width:auto;margin:0}
button{font:inherit;border:0;border-radius:9px;padding:12px 14px;cursor:pointer}
button:disabled{opacity:.55;cursor:default}
.primary{width:100%;background:#3b7ff1;color:#fff;font-weight:600;margin-top:4px}
.ghost{background:#eef3fb;color:#2c4a7c;margin-bottom:6px}
.msg{margin:8px 0 0;font-size:13px;min-height:18px}.ok{color:#1f9d63}.err{color:#d23f45}
.status{margin:14px 0 0;padding:12px;border-radius:9px;background:#eef3fb;font-size:14px;display:none}
.status.show{display:block}.status.ok{background:#f2fbf6;color:#1f9d63}.status.err{background:#fff5f5;color:#d23f45}
</style>
</head>
<body>
<main>
<h1>Cài đặt thiết bị Sức khỏe Gia đình</h1>
<p class="muted" id="devname">Đang tải…</p>

<section>
<h2>1. Mã cấu hình từ app</h2>
<label for="code">Dán mã bắt đầu bằng FH1.</label>
<textarea id="code" rows="3" autocomplete="off" spellcheck="false"></textarea>
<p class="msg" id="codeMsg"></p>
</section>

<section>
<h2>2. WiFi nhà bạn (chỉ 2.4 GHz)</h2>
<button type="button" class="ghost" id="scan">Quét WiFi xung quanh</button>
<select id="ssidList" aria-label="Danh sách WiFi" hidden></select>
<label for="ssid">Tên WiFi</label>
<input id="ssid" maxlength="32" autocomplete="off" autocapitalize="off">
<label for="pass">Mật khẩu WiFi (để trống nếu không có)</label>
<input id="pass" type="password" autocomplete="off">
<label class="check"><input type="checkbox" id="show"> Hiện mật khẩu</label>
</section>

<details id="manual">
<summary>Nhập tay (nếu không có mã)</summary>
<label for="id">Mã thiết bị</label><input id="id" autocomplete="off" autocapitalize="off">
<label for="key">Khóa API</label><input id="key" autocomplete="off" autocapitalize="off">
<label for="url">Địa chỉ máy chủ</label><input id="url" placeholder="https://.../api/ingest" autocomplete="off" autocapitalize="off">
</details>

<button type="button" class="primary" id="save">Lưu &amp; kết nối</button>
<p class="status" id="status" role="status" aria-live="polite"></p>
</main>
<script>
(function () {
  var $ = function (id) { return document.getElementById(id); };
  var POLL_MS = window.__POLL_MS || 2000;
  var MAX_POLLS = window.__MAX_POLLS || 40;
  var busy = false;

  function bytes(s) { return new TextEncoder().encode(s).length; }

  function decodeCode(text) {
    try {
      var t = text.replace(/\s+/g, "");
      if (t.indexOf("FH1.") !== 0) return null;
      var o = JSON.parse(atob(t.slice(4)));
      if (typeof o.id !== "string" || typeof o.key !== "string" || typeof o.url !== "string") return null;
      return o;
    } catch (e) { return null; }
  }

  function validate() {
    var ssid = $("ssid").value, pass = $("pass").value;
    var id = $("id").value.trim(), key = $("key").value.trim(), url = $("url").value.trim();
    if (!ssid.trim()) return "Hãy nhập hoặc chọn tên WiFi.";
    if (bytes(ssid) > 32) return "Tên WiFi dài tối đa 32 byte.";
    if (pass && (pass.length < 8 || bytes(pass) > 63)) return "Mật khẩu WiFi phải từ 8 đến 63 ký tự.";
    if (!/^[a-z0-9][a-z0-9-]{2,63}$/.test(id)) return "Mã thiết bị không hợp lệ. Hãy dán lại mã cấu hình.";
    if (!/^fhk_[0-9a-f]{20,}$/.test(key)) return "Khóa API không hợp lệ. Hãy dán lại mã cấu hình.";
    if (!/^https:\/\//.test(url)) return "Địa chỉ máy chủ phải bắt đầu bằng https://";
    return null;
  }

  function setStatus(text, kind) {
    var el = $("status");
    el.textContent = text;
    el.className = "status show" + (kind ? " " + kind : "");
  }
  function setBusy(v) {
    busy = v;
    ["save", "scan", "code", "ssid", "pass", "ssidList"].forEach(function (id) { $(id).disabled = v; });
  }

  $("code").addEventListener("input", function () {
    var text = $("code").value;
    var msg = $("codeMsg");
    if (!text.trim()) { msg.textContent = ""; msg.className = "msg"; return; }
    var o = decodeCode(text);
    if (!o) { msg.textContent = "Mã không đúng. Hãy sao chép lại từ app."; msg.className = "msg err"; return; }
    $("id").value = o.id; $("key").value = o.key; $("url").value = o.url;
    msg.textContent = "✓ Đã nhận mã cho thiết bị " + o.id; msg.className = "msg ok";
  });

  $("show").addEventListener("change", function () { $("pass").type = $("show").checked ? "text" : "password"; });

  $("ssidList").addEventListener("change", function () { if ($("ssidList").value) $("ssid").value = $("ssidList").value; });

  $("scan").addEventListener("click", function () {
    $("scan").textContent = "Đang quét…"; $("scan").disabled = true;
    fetch("/scan").then(function (r) { return r.json(); }).then(function (list) {
      var sel = $("ssidList");
      sel.innerHTML = "";
      var first = document.createElement("option");
      first.value = ""; first.textContent = list.length ? "Chọn WiFi (" + list.length + " mạng)…" : "Không thấy mạng WiFi nào";
      sel.appendChild(first);
      list.forEach(function (n) {
        var o = document.createElement("option");
        o.value = n.ssid; o.textContent = n.ssid + "  (" + n.rssi + " dBm)";
        sel.appendChild(o);
      });
      sel.hidden = false;
    }).catch(function () {
      setStatus("Không quét được WiFi. Hãy nhập tên WiFi bằng tay.", "err");
    }).then(function () { $("scan").textContent = "Quét WiFi xung quanh"; $("scan").disabled = false; });
  });

  var MESSAGES = {
    connecting: ["Thiết bị đang vào WiFi…", ""],
    wifi_ok: ["Đã vào WiFi, đang kiểm tra với máy chủ…", ""],
    ok: ["Hoàn tất! Thiết bị sẽ khởi động lại. Hãy nối điện thoại lại WiFi/4G và xem thiết bị trong app.", "ok"],
    err_wifi: ["Thiết bị không vào được WiFi. Kiểm tra tên/mật khẩu và chắc chắn là WiFi 2.4 GHz, rồi thử lại.", "err"],
    err_key: ["Máy chủ từ chối khóa API. Hãy tạo lại khóa trong app và dán mã mới.", "err"],
    err_server: ["Thiết bị vào được WiFi nhưng không gọi được máy chủ. Thử lại sau.", "err"]
  };

  function poll() {
    var polls = 0, failures = 0, sawActive = false;
    function tick() {
      polls++;
      fetch("/status").then(function (r) { return r.json(); }).then(function (s) {
        failures = 0;
        var m = MESSAGES[s.state];
        if (s.state !== "idle") sawActive = true;
        if (m) setStatus(m[0], m[1]);
        if (s.state === "ok" || /^err_/.test(s.state)) { setBusy(false); return; }
        next();
      }).catch(function () {
        failures++;
        if (sawActive && failures >= 2) {
          setStatus("Mất kết nối với thiết bị. Thường là do thiết bị đã vào WiFi nhà. Hãy nối điện thoại lại WiFi/4G rồi xem thiết bị trong app.", "ok");
          setBusy(false); return;
        }
        next();
      });
    }
    function next() {
      if (polls >= MAX_POLLS) { setStatus("Chờ quá lâu. Hãy kiểm tra thiết bị trong app hoặc thử lại.", "err"); setBusy(false); return; }
      setTimeout(tick, POLL_MS);
    }
    tick();
  }

  $("save").addEventListener("click", function () {
    if (busy) return;
    var problem = validate();
    if (problem) { setStatus(problem, "err"); return; }
    setBusy(true);
    setStatus("Đang gửi cấu hình…", "");
    var body = new URLSearchParams({
      ssid: $("ssid").value, pass: $("pass").value,
      id: $("id").value.trim(), key: $("key").value.trim(), url: $("url").value.trim()
    });
    fetch("/save", { method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" }, body: body })
      .then(function (r) { return r.json().then(function (j) { return { ok: r.ok, j: j }; }); })
      .then(function (res) {
        if (!res.ok) { setStatus(res.j.error || "Thiết bị từ chối cấu hình.", "err"); setBusy(false); return; }
        setStatus("Đã gửi. " + MESSAGES.connecting[0], "");
        poll();
      })
      .catch(function () { setStatus("Không gửi được tới thiết bị. Kiểm tra điện thoại còn nối WiFi của thiết bị.", "err"); setBusy(false); });
  });

  fetch("/info").then(function (r) { return r.json(); }).then(function (i) {
    $("devname").textContent = "Thiết bị: " + i.name + (i.configured ? " (đã cấu hình, đang đổi WiFi)" : "");
  }).catch(function () { $("devname").textContent = "Thiết bị Sức khỏe Gia đình"; });
})();
</script>
</body>
</html>
)FHPORTAL";
