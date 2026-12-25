"""Mock del panel NetGrip para validar netgrip-mobile en el emulador.

Sirve lo justo para entrar, ver la shell y probar las escrituras de WiFi,
invitados, IoT y horarios. Las escrituras modifican estado en memoria, arman
la ventana de reversion (MOCK_CONFIRM_SECS) y el rollback restaura la foto.

Uso:
    python3 tools/mock-api.py                  # 18090, router-demo
    MOCK_CONFIRM_SECS=6 python3 tools/mock-api.py
    MOCK_DISPLAY_NAME="Salón" MOCK_MODEL="Xiaomi AX9000" python3 tools/mock-api.py
    MOCK_DISPLAY_NAME=- python3 tools/mock-api.py  # router sin nombre visible (404)
    adb reverse tcp:18090 tcp:18090
"""
import json
import os
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(os.environ.get("MOCK_PORT", "18090"))
HOSTNAME = os.environ.get("MOCK_HOSTNAME", "router-demo")
CONFIRM_SECS = int(os.environ.get("MOCK_CONFIRM_SECS", "120"))
MODEL = os.environ.get("MOCK_MODEL", "Mock One")
# Nombre visible (gnacho/netgrip#1496). "-" simula un router anterior: el
# board no lo trae y POST /api/system/display-name da 404.
DISPLAY_NAME = os.environ.get("MOCK_DISPLAY_NAME", "")

ESTADO = {
    "wifi": [
        {
            "section": "default_radio0",
            "radio": "radio0",
            "ifname": "phy0-ap0",
            "band": "2g",
            "ssid": "Casa",
            "encryption": "psk2",
            "has_key": True,
            "hidden": False,
            "mac": "",
            "bssid": "aa:bb:cc:00:00:01",
            "disabled": False,
            "clients": [{"mac": "aa:bb:cc:dd:ee:01", "signal": -58}],
        },
        {
            "section": "default_radio1",
            "radio": "radio1",
            "ifname": "phy1-ap0",
            "band": "5g",
            "ssid": "Casa",
            "encryption": "psk2",
            "has_key": True,
            "hidden": False,
            "mac": "",
            "bssid": "aa:bb:cc:00:00:02",
            "disabled": False,
            "clients": [{"mac": "aa:bb:cc:dd:ee:02", "signal": -61}],
        },
    ],
    "radios": [
        {"name": "radio0", "up": True, "band": "2g", "channel": "6",
         "htmode": "HE20", "txpower": 20, "interfaces": []},
        {"name": "radio1", "up": True, "band": "5g", "channel": "36",
         "htmode": "HE80", "txpower": 23, "interfaces": []},
    ],
    "confirm": None,
    "snapshot": None,
    # Historial de cambios arriesgados del panel (#1223 de netgrip), el mas
    # reciente primero, con una entrada ya deshecha para ver los dos estados.
    "changes": [
        {"id": "chg-3", "time": int(time.time()) - 600, "configs": ["wireless"],
         "reloads": ["wireless"]},
        {"id": "chg-2", "time": int(time.time()) - 5400, "configs": ["network", "firewall"],
         "reloads": ["network"]},
        {"id": "chg-1", "time": int(time.time()) - 86400, "configs": ["dhcp"],
         "reloads": ["dnsmasq"], "undone": True},
    ],
    "password_changed": False,
    "role": "owner",
    "email": {"enabled": False, "host": "smtp.example.com", "port": 587,
              "security": "starttls", "user": "", "from": "router@example.com",
              "to": "yo@example.com", "password": ""},
    "time": {"applicable": True, "zone": "Europe/Madrid", "posix_tz": "CET-1CEST,M3.5.0,M10.5.0/3",
             "ntp_server": "0.openwrt.pool.ntp.org", "ntp_enabled": True, "ntp_synced": True,
             "local_time": "2026-12-18T23:30:00+01:00", "utc": "2026-12-18T22:30:00Z",
             "zones": [{"id": "Europe/Madrid", "label": "Europe/Madrid"},
                       {"id": "Europe/Lisbon", "label": "Europe/Lisbon"},
                       {"id": "Europe/London", "label": "Europe/London"},
                       {"id": "America/New_York", "label": "America/New_York"}]},
    "mdns": {"installed": True, "enabled": True, "running": True, "domain": "local"},
    "ipv6": {"state": "enabled", "lan_ipv6": "fd42:1::1/60", "wan_ipv6": "2001:db8::2",
             "odhcpd_enabled": True, "odhcpd_running": True, "ra_mode": "server",
             "dhcpv6_mode": "server", "dnsmasq_running": True, "has_wan": True},
    "leds": [{"section": "led_power", "name": "power", "sysfs": "blue:power",
              "trigger": "default-on", "default_on": True, "brightness": 255, "on": True},
             {"section": "led_wan", "name": "wan", "sysfs": "green:wan", "trigger": "netdev",
              "dev": "wan", "default_on": False, "brightness": 255, "on": True}],
    "fleet": [{"id": "rt2", "name": "rt2", "address": "192.168.1.2", "reachable": True},
              {"id": "rt3", "name": "rt3", "address": "192.168.1.3", "reachable": False}],
    "sqm": {"installed": True, "web_ui_app": True, "has_wan": True, "active": True,
            "running": True, "interface": "eth1", "download": "90000", "upload": "30000",
            "profile": "", "qdisc": "cake", "script": ""},
    "bloat": [{"baseline_ms": 11.5, "loaded_ms": 43.0, "delta_ms": 31.5, "grade": "C",
               "timestamp": "2026-11-30T21:10:00Z", "samples_loaded": [38.0, 43.0]}],
    "snapshots": [{"id": "20261126-120000", "timestamp": 1790000000, "configs": 9},
                  {"id": "20261125-090000", "timestamp": 1789900000, "configs": 8}],
    "snapshot_seq": 1,
    # Politicas por dispositivo: cuota, velocidad y horario.
    "quotas": {},
    # Limites de velocidad: lista como /api/client-limits, en Mbit/s.
    "qos": [],
    "tc_installed": True,
    "parental": {},
    # Flota: routers gestionados por el panel y peers anunciados sin adoptar.
    "fleet": [
        {"id": "casa", "name": "Casa", "address": "192.168.1.1:8080", "reachable": True,
         "current_version": "0.82.0", "latest_version": "0.82.0", "update_available": False},
        {"id": "ofi", "name": "Oficina", "address": "192.168.10.2:8080"},
        {"id": "attic", "name": "Desvan", "address": "192.168.1.90:8080"},
    ],
    "discovered": [
        {"id": "salon", "name": "Salon", "version": "0.82.0", "address": "192.168.1.77",
         "port": 8080, "seen_at": ""},
    ],
    # Emparejamiento de la flota: el panel contesta 200 aunque un nodo falle, y
    # pone el motivo en ese nodo. Aqui "Desvan" falla siempre para poder ver en
    # la app el camino malo, que es el que se tiraba a la basura.
    "fleet_pair_errors": {"attic": "no fleet password stored for Desvan"},
    "discovery": True,
    # Almacenamiento: dos discos, uno montado por el panel y otro sin montar.
    "storage": {
        "applicable": True,
        "supported": True,
        "usb_present": True,
        "usb_storage_loaded": True,
        "devices": [
            {"name": "sda1", "path": "/dev/sda1", "fs_type": "ext4",
             "size_bytes": 128000000000, "used_bytes": 32000000000,
             "free_bytes": 96000000000, "mount_point": "/mnt/sda1", "managed": True},
            {"name": "sdb1", "path": "/dev/sdb1", "fs_type": "vfat",
             "size_bytes": 32000000000, "used_bytes": 4000000000,
             "free_bytes": 28000000000},
            # Montado a mano antes de que existiera el panel: se ve, no se toca.
            {"name": "sdc1", "path": "/dev/sdc1", "fs_type": "ntfs",
             "size_bytes": 64000000000, "used_bytes": 16000000000,
             "free_bytes": 48000000000, "mount_point": "/mnt/manual", "managed": False},
        ],
        "services": [
            {"name": "samba4", "running": True, "enabled": True,
             "installed": True, "available": True, "paths": ["/mnt/sda1"]},
        ],
    },
    # Reparto del overlay: el total vive en /api/system, aqui solo el desglose.
    "disk": [
        {"id": "adguard_querylog", "size_bytes": 41943040, "count": 1,
         "cleanable": True, "detail": "grows"},
        {"id": "netgrip_snapshots", "size_bytes": 2097152, "count": 7, "cleanable": True},
        # Sin respaldo previo: se lista con su cero y el boton apagado.
        {"id": "netgrip_preupdate", "size_bytes": 0, "count": 0, "cleanable": False},
    ],
    "thermal": {
        "zones": [
            {"name": "cpu-thermal", "temp_c": 58.2,
             "trips": [{"type": "passive", "temp_c": 85.0},
                       {"type": "critical", "temp_c": 110.0}]},
        ],
        "chips": [
            {"name": "mt7986-wifi", "path": "/sys/class/hwmon/hwmon0",
             "temps": [{"label": "Wi-Fi 5 GHz", "temp_c": 71.0, "crit_c": 120.0}]},
            {"name": "pwm-fan", "path": "/sys/class/hwmon/hwmon1",
             "temps": [],
             "fan": {"rpm": 2380, "pwm": 128, "pwm_max": 255, "enable": 2,
                     "enable_doc": "automatico (el kernel gobierna el ventilador)"}},
        ],
        "cooling": [{"name": "cpufreq-cpu0", "state": 0, "max_state": 4}],
    },
    "firmware_started": False,
    "schedule": {"config": {"enabled": False, "intervalHours": 168,
                            "windowStart": 3, "windowEnd": 5},
                 "state": {"lastCheck": 0, "lastResult": "", "lastApply": 0,
                           "lastVersion": ""}},
    "selfupdate_started": False,
    "guest": {"gateway": True, "active": True, "ssid": "Invitados",
              "subnet": "192.168.9.1", "isolate": True,
              "ifaces": ["phy0-ap1"], "clients": 1, "gl_conflict": False},
    "iot": {"active": False, "ssid": "Cosa", "band": "2g", "isolated": True,
            "ifaces": [], "clients": 0},
    "schedules": [
        {"section": "default_radio0", "ifname": "phy0-ap0", "ssid": "Casa",
         "disabled": False, "off_by_schedule": False, "schedule": None},
        {"section": "default_radio1", "ifname": "phy1-ap0", "ssid": "Casa",
         "disabled": False, "off_by_schedule": False, "schedule": None},
    ],
}

def display_name_state():
    name = ESTADO.get("display_name", DISPLAY_NAME)
    return {"display_name": name or HOSTNAME, "display_name_custom": bool(name)}


BASE = {
    "/api/board": {"model": MODEL, "hostname": HOSTNAME, "firmware": "mock"},
    "/api/system": {"uptime": 3600, "load": [0.12, 0.10, 0.08],
                    "memory": {"total": 262144, "free": 163840, "available": 175000,
                               "cached": 30000, "buffered": 4000},
                    "root": {"total": 16384, "free": 8192}},
    "/api/wan": {"proto": "dhcp", "ip": "192.0.2.10", "gateway": "192.0.2.1",
                 "dns": ["192.0.2.1"], "up": True, "rx_bytes": 120000000,
                 "tx_bytes": 34000000},
    "/api/mode": {"gateway": True, "has_wifi": True, "has_switch": True},
    "/api/clients": {"bands": ["2g", "5g"], "clients": [
        {"mac": "aa:bb:cc:dd:ee:01", "name": "portatil", "ip": "192.168.1.50",
         "type": "wifi", "band": "5g", "signal": -58, "blocked": False,
         "bands": ["2g", "5g"], "reserved": False, "blockable": True, "self": False},
    ]},
    "/api/ethports": {"ports": []},
    "/api/history": {"entries": []},
    "/api/access": {"https": False, "port": 8080},
    "/api/selfupdate": {"available": True, "current": "0.79.99-mock",
                        "latest": "0.80.1", "notes": "Correcciones del panel"},
    "/api/logs": {"entries": [
        {"ts": "Thu Nov 26 18:00:00 2026", "facility": "daemon", "level": "info",
         "tag": "netgrip[1]", "message": "listening on http://0.0.0.0:8080"},
    ], "total": 1},
    "/api/leds": {"applicable": False, "leds": []},
    "/api/fleet": {"nodes": []},
    "/api/telegram": {"chatId": "12345", "enabled": True, "botToken": "123456...WXYZ"},
    "/api/ntfy": {"server": "https://ntfy.sh", "topic": "casa", "tokenSet": True, "enabled": True},
    "/api/diagnostics/selftest": {
        "gateway": True, "wan": True, "dns": True, "ntp": False, "all_ok": False,
        "checks": [
            {"key": "gateway", "ok": True, "detail": "192.168.1.1 responde"},
            {"key": "wan", "ok": True, "detail": "salida a Internet correcta"},
            {"key": "dns", "ok": True, "detail": "resuelve example.org"},
            {"key": "ntp", "ok": False, "detail": "sin respuesta del servidor de hora"}],
        "tools": {"ping": True, "traceroute": False, "nslookup": True, "dig": False}},
    "/api/tailscale": {"installed": True, "running": False, "state": "NeedsLogin",
                        "auth_url": "https://login.tailscale.com/a/mock", "ips": []},
    "/api/wireguard": {"installed": True, "active": True, "running": True, "port": "51820",
                       "address": "10.6.0.1/24", "public_key": "PUB", "peers": [
                           {"section": "peer1", "name": "movil", "allowed_ips": ["10.6.0.2/32"]}],
                       "endpoint": "casa.duckdns.org", "managed_by": ""},
    "/api/openvpn": {"installed": False, "has_pki": False, "active": False, "running": False},
    "/api/ddns": {"installed": True, "wan_ip": "203.0.113.9", "entries": [
        {"section": "casa", "enabled": True, "running": True, "service_name": "duckdns",
         "domain": "casa.duckdns.org", "registered_ip": "203.0.113.9", "last_update": "hace 5 min"}]},
    "/api/remoteaccess": {"applicable": True, "ping_wan": True,
                          "remote_https": False, "remote_ssh": False},
    "/api/clients/meta": {"meta": {}},
    # Contabilidad del router (nlbwmon) y DPI (netifyd), tal como los sirve
    # internal/server: writeJSON de ProbeNlbwmon, NlbwmonTopDevices y
    # NetifydApps. Los bytes son contados, no tasas.
    "/api/nlbwmon": {"installed": True, "running": True, "generations": 2,
                     "commit_interval": 30, "prealloc_days": 7,
                     "protocol_database": True},
    "/api/nlbwmon/top": {
        "devices": [
            {"key": "aa:bb:cc:dd:ee:01", "ip": "192.168.1.50", "conns": 412,
             "down_bytes": 8_214_364_160, "up_bytes": 512_000_000},
            {"key": "aa:bb:cc:dd:ee:02", "ip": "192.168.1.60", "conns": 88,
             "down_bytes": 2_147_483_648, "up_bytes": 96_468_992},
            {"key": "aa:bb:cc:dd:ee:03", "conns": 12,
             "down_bytes": 64_000_000, "up_bytes": 8_000_000},
        ],
        "apps": [
            {"key": "HTTPS", "conns": 240, "down_bytes": 6_442_450_944, "up_bytes": 268_435_456},
            {"key": "QUIC", "conns": 180, "down_bytes": 3_435_973_836, "up_bytes": 220_000_000},
            {"key": "DNS", "conns": 96, "down_bytes": 12_582_912, "up_bytes": 6_291_456},
            {"key": "other", "conns": 40, "down_bytes": 914_358_272, "up_bytes": 121_634_816},
        ],
    },
    "/api/dpi": {
        "applicable": True, "total_bytes": 9_663_676_416, "total_flows": 892,
        "protocols": [
            {"name": "HTTPS", "bytes": 6_442_450_944, "flows": 402, "category": "web"},
            {"name": "QUIC", "bytes": 3_221_225_472, "flows": 490, "category": "web"},
        ],
    },
    "/api/dpi/apps": {"apps": [
        {"name": "YouTube", "category": "streaming", "bytes": 4_294_967_296,
         "local_bytes": 1_073_741_824, "other_bytes": 3_221_225_472,
         "packets": 3_210_000, "flows": 210},
        {"name": "Spotify", "category": "streaming", "bytes": 805_306_368,
         "local_bytes": 268_435_456, "other_bytes": 536_870_912,
         "packets": 610_000, "flows": 88},
        {"name": "GitHub", "category": "business", "bytes": 134_217_728,
         "local_bytes": 33_554_432, "other_bytes": 100_663_296,
         "packets": 120_000, "flows": 34},
        {"name": "Algo-que-netifyd-no-sabe", "category": "", "bytes": 33_554_432,
         "local_bytes": 0, "other_bytes": 33_554_432, "packets": 40_000, "flows": 6},
    ]},
}


def now():
    return int(time.time())


def fleet_wifi_drift():
    """Compara el WiFi principal de los miembros de la flota.

    El panel real entra en cada router y compara SSID, cifrado y el hash de la
    clave. Aqui se finge el caso interesante: un nodo con un SSID distinto.
    """
    # Como el panel real: conjunto de SSID, sin repetir la red de cada radio.
    locales = sorted({net["ssid"] for net in ESTADO["wifi"] if not net["disabled"]})
    members = [{"id": "local", "name": HOSTNAME, "local": True, "reachable": True,
                "ssids": locales}]
    for node in ESTADO["fleet"]:
        alcanzable = node.get("reachable", True)
        members.append({
            "id": node["id"],
            "name": node.get("name", node["id"]),
            "local": False,
            "reachable": alcanzable,
            "error": "" if alcanzable else "dial tcp: i/o timeout",
            # El nodo de oficina anuncia otra red: ese es el caso que importa.
            "ssids": ["CasaVieja"] if node["id"] == "ofi" else locales,
        })
    sin_respuesta = sum(1 for m in members if not m["reachable"])
    ssids = {tuple(sorted(m["ssids"])) for m in members if m["reachable"]}
    distinto = len(ssids) > 1
    return {
        "equal": not distinto and sin_respuesta == 0,
        "ssid_mismatch": distinto,
        "key_mismatch": False,
        "keys_compared": sin_respuesta == 0,
        "unreachable": sin_respuesta,
        "members": members,
    }


# Interruptor de pruebas para la reconciliacion de la flota. Con
# MOCK_FLEET=moved el nodo "attic" aparece en otra direccion y "ofi" deja de
# estar en la flota, que es justo lo que la app tiene que resolver: mover el
# router que ya existe y avisar del que ya no esta, sin duplicar ninguno.
# Ojo: al sacar "ofi" de la flota, la deriva de WiFi se queda sin su caso de
# SSID distinto, asi que este interruptor no sirve para probar las dos cosas a
# la vez.
if os.getenv("MOCK_FLEET") == "moved":
    ESTADO["fleet"] = [nodo for nodo in ESTADO["fleet"] if nodo["id"] != "ofi"]
    for nodo in ESTADO["fleet"]:
        if nodo["id"] == "attic":
            nodo["address"] = "192.168.1.95:8080"


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def _send(self, code, payload=None, headers=None):
        body = b"" if payload is None else json.dumps(payload).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        for key, value in (headers or {}).items():
            self.send_header(key, value)
        self.end_headers()
        if body:
            self.wfile.write(body)

    def _json(self):
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0:
            return {}
        raw = self.rfile.read(length)
        try:
            return json.loads(raw.decode())
        except ValueError:
            return {}

    def _fleet_check(self, node):
        """Simula lo que hace el panel: entrar en el router y leer version."""
        if node["id"] == "attic":
            return {
                "id": node["id"], "name": node["name"], "address": node["address"],
                "reachable": False, "error": "connect: connection refused",
                "current_version": "", "latest_version": "", "update_available": False,
            }
        target = node.get("pending_version")
        if target:
            # Ya actualizado: el panel vuelve con la version nueva.
            return {
                "id": node["id"], "name": node["name"], "address": node["address"],
                "reachable": True, "current_version": target,
                "latest_version": target, "update_available": False,
            }
        if node["id"] == "ofi":
            return {
                "id": node["id"], "name": node["name"], "address": node["address"],
                "reachable": True, "current_version": "0.82.0",
                "latest_version": "0.83.0", "update_available": True,
            }
        return {
            "id": node["id"], "name": node["name"], "address": node["address"],
            "reachable": True, "current_version": "0.82.0",
            "latest_version": "0.82.0", "update_available": False,
        }

    def _client_limits_probe(self):
        """GET /api/client-limits: forma de internal/modules/client_limits.go."""
        tc = ESTADO["tc_installed"]
        return {
            "applicable": True,
            "tc_installed": tc,
            "offload_bypasses": False,
            "bridge": "br-lan",
            "limits": [dict(row, active=tc) for row in ESTADO["qos"]],
        }

    def _quotas_probe(self):
        """GET /api/quotas: intencion guardada + consumo de ejemplo."""
        usage = {}
        for mac, quota in ESTADO["quotas"].items():
            used = 2 * 1024 ** 3
            usage[mac] = {
                "used": min(used, quota["limit"]),
                "limit": quota["limit"],
                "remaining": max(quota["limit"] - used, 0),
                "period": "2026-11-26",
                "throttled": quota.get("action") == "throttle",
                "exceeded": used >= quota["limit"],
            }
        return {
            "applicable": True,
            "quotas": ESTADO["quotas"],
            "usage": usage,
            "ts": now() * 1000,
        }

    def _traffic_timeline(self):
        """Cubos de 5 minutos de las ultimas horas, como los agrega netifyd."""
        bucket = now() // 300 * 300
        names = ["YouTube", "Spotify", "GitHub"]
        buckets = []
        for index in range(12):
            start = bucket - (11 - index) * 300
            stamp = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(start))
            weights = [index % 5 + 1, (index * 3) % 4, index % 3]
            entries = {}
            for name, weight in zip(names, weights):
                size = weight * 12_000_000
                entries[name] = {
                    "local": size // 3,
                    "other": size - size // 3,
                    "total": size,
                }
            buckets.append({"time": stamp, "apps": entries})
        total = sum(entry["total"] for b in buckets for entry in b["apps"].values())
        return {
            "buckets": buckets,
            "top": BASE["/api/dpi/apps"]["apps"],
            "totals": {"local": total // 4, "other": total - total // 4, "total": total},
        }

    def do_GET(self):
        path = self.path.split("?", 1)[0]
        print(f"GET {path}", flush=True)
        if path == "/api/me":
            if ESTADO["password_changed"]:
                self._send(401, {"error": "unauthorized"})
            else:
                self._send(204)
            return
        if path == "/api/whoami":
            self._send(200, {"role": ESTADO["role"], "name": "mock-phone"})
            return
        if path == "/api/board" and DISPLAY_NAME != "-":
            self._send(200, {**BASE["/api/board"], **display_name_state()})
            return
        if path == "/api/email":
            email = dict(ESTADO.get("email", {}))
            email["has_password"] = bool(email.get("password"))
            email.pop("password", None)
            self._send(200, email)
            return
        if path == "/api/fleet/monitor":
            self._send(200, {"checked_at": 1796200000, "nodes": []})
            return
        if path == "/api/sqm":
            self._send(200, ESTADO["sqm"])
            return
        if path == "/api/sqm/history":
            self._send(200, {"entries": ESTADO["bloat"]})
            return
        if path == "/api/wifi":
            self._wipe_expired()
            self._send(200, {"interfaces": ESTADO["wifi"]})
            return
        if path == "/api/wireless":
            self._wipe_expired()
            self._send(200, ESTADO["radios"])
            return
        if path == "/api/wifischedule":
            self._send(200, {"schedules": ESTADO["schedules"]})
            return
        if path == "/api/guestwifi":
            self._send(200, ESTADO["guest"])
            return
        if path == "/api/iotwifi":
            self._send(200, ESTADO["iot"])
            return
        if path == "/api/config/snapshots":
            self._send(200, {"snapshots": ESTADO["snapshots"]})
            return
        if path == "/api/config/diff":
            self._send(200, {"diffs": [{"config": "network",
                "before": "config interface 'lan'\n\toption ipaddr '192.168.1.1'",
                "after": "config interface 'lan'\n\toption ipaddr '192.168.1.2'"}]})
            return
        if path == "/api/config/confirm":
            pending = ESTADO["confirm"]
            if pending and pending["expires"] > now():
                self._send(200, {"pending": True, "id": pending["id"], "expires": pending["expires"]})
            else:
                ESTADO["confirm"] = None
                self._send(200, {"pending": False})
            return
        if path == "/api/time":
            self._send(200, ESTADO["time"])
            return
        if path == "/api/kernel-cve":
            self._send(200, {
                "kernel": "6.12.112",
                "findings": [
                    {"id": "CVE-2026-139281", "kernel": "6.12.112", "branch": "6.12",
                     "fixed_in": "6.12.120",
                     "what": "Uso despues de liberar en el manejo de rutas IPv6",
                     "updatable": True},
                    {"id": "CVE-2026-140017", "kernel": "6.12.112", "branch": "6.12",
                     "fixed_in": "", "what": "Lectura fuera de rango en el driver de red",
                     "updatable": False},
                ],
            })
            return
        if path == "/api/changes":
            self._send(200, {"changes": ESTADO["changes"], "capped": False})
            return
        if path == "/api/release-support":
            self._send(200, {"series": "23.05", "version": "23.05.5", "newest": "25.12",
                             "state": "eol", "checked": "2026-12-18T10:00:00Z"})
            return
        if path == "/api/mdns":
            self._send(200, ESTADO["mdns"])
            return
        if path == "/api/ipv6":
            self._send(200, ESTADO["ipv6"])
            return
        if path == "/api/leds":
            self._send(200, {"applicable": True, "leds": ESTADO["leds"]})
            return
        if path == "/api/leds/edit":
            self._send(200, {"applicable": True, "leds": ESTADO["leds"],
                             "triggers": {"blue:power": ["none", "default-on", "heartbeat"],
                                          "green:wan": ["none", "netdev"]},
                             "devices": ["lan1", "wan"]})
            return
        if path in ("/api/telegram", "/api/ntfy", "/api/diagnostics/selftest"):
            self._send(200, BASE[path])
            return
        if path == "/api/tailscale" or path == "/api/wireguard" or path == "/api/openvpn" \
                or path == "/api/ddns" or path == "/api/remoteaccess":
            self._send(200, BASE[path])
            return
        if path == "/api/update":
            self._send(200, {
                "available": True, "same_version": False, "owut_present": True,
                "version_from": "24.10.0-rc1", "version_to": "24.10.1",
                "out_of_date_packages": 3,
                "warnings": ["3 packages are out-of-date"],
                "safe_to_proceed": True, "missing_packages": [],
                "safe_with_reinstall": False,
                "upgrade_started": ESTADO["firmware_started"],
            })
            return
        if path == "/api/selfupdate/schedule":
            self._send(200, ESTADO["schedule"])
            return
        if path == "/api/selfupdate/status":
            self._send(200, {"phase": "idle", "progress": 0})
            return
        if path == "/api/dpi/timeline":
            self._send(200, self._traffic_timeline())
            return
        if path == "/api/quotas":
            self._send(200, self._quotas_probe())
            return
        if path == "/api/client-limits":
            self._send(200, self._client_limits_probe())
            return
        if path == "/api/wizard/job":
            self._send(200, {"job": {"phase": "done", "total": 3, "done": 3}})
            return
        if path == "/api/parental":
            self._send(200, {"rules": ESTADO["parental"], "ts": now() * 1000})
            return
        if path == "/api/fleet":
            self._send(200, {"nodes": ESTADO["fleet"]})
            return
        if path == "/api/fleet/discovered":
            adopted = {node["id"] for node in ESTADO["fleet"]}
            peers = [peer for peer in ESTADO["discovered"] if peer["id"] not in adopted]
            self._send(200, {"peers": peers})
            return
        if path == "/api/fleet/discovery-config":
            self._send(200, {"enabled": ESTADO["discovery"]})
            return
        if path == "/api/storage":
            self._send(200, ESTADO["storage"])
            return
        if path == "/api/disk":
            self._send(200, {"consumers": ESTADO["disk"]})
            return
        if path == "/api/thermal":
            self._send(200, ESTADO["thermal"])
            return
        if path == "/api/fleet/wifi-drift":
            self._send(200, fleet_wifi_drift())
            return
        if path in BASE:
            self._send(200, BASE[path])
            return
        self._send(404, {"error": "not found"})

    def do_POST(self):
        path = self.path.split("?", 1)[0]
        body = self._json()
        print(f"POST {path} {body}", flush=True)
        if path == "/api/login":
            self._send(204, headers={"Set-Cookie": "netgrip_http_session=mock; Path=/"})
            return
        if path == "/api/system/display-name":
            if DISPLAY_NAME == "-":
                self._send(404, {"error": "not found"})
                return
            name = str(body.get("display_name", "")).strip()
            if len(name) > 48 or any(ord(c) < 32 or c in ";`" for c in name):
                self._send(400, {"error": "invalid display name"})
                return
            ESTADO["display_name"] = name
            self._send(200, display_name_state())
            return
        if path == "/api/sqm":
            sqm = ESTADO["sqm"]
            sqm["active"] = bool(body.get("enabled", sqm["active"]))
            sqm["running"] = sqm["active"]
            sqm["download"] = body.get("download", sqm["download"])
            sqm["upload"] = body.get("upload", sqm["upload"])
            sqm["profile"] = body.get("profile", sqm["profile"])
            self._send(200, {"status": "applied", "rolled_back": False, "state": sqm})
            return
        if path == "/api/fleet/reboot":
            nodes = [n for n in ESTADO.get("fleet", [])]
            self._send(200, {"results": [
                {"id": n["id"], "name": n["name"], "state": "applied" if n.get("reachable", True) else "unconfirmed"}
                for n in nodes
            ]})
            return
        if path == "/api/email":
            ESTADO["email"] = {**ESTADO.get("email", {}), **{k: v for k, v in body.items() if v not in ("", None)}}
            email = dict(ESTADO["email"])
            email["has_password"] = bool(email.get("password"))
            email.pop("password", None)
            self._send(200, email)
            return
        if path == "/api/email/test":
            self._send(200, {"ok": True})
            return
        if path == "/api/time":
            reloj = ESTADO["time"]
            if not body:
                self._send(400, {"error": "nothing to change"})
                return
            if "zone" in body:
                reloj["zone"] = body["zone"]
            if "ntp_server" in body:
                reloj["ntp_server"] = body["ntp_server"]
            self._send(200, {"status": "applied", "rolled_back": False, "state": reloj})
            return
        if path == "/api/mdns":
            mdns = ESTADO["mdns"]
            mdns["enabled"] = bool(body.get("enabled", mdns["enabled"]))
            mdns["running"] = mdns["enabled"]
            self._send(200, {"status": "applied", "rolled_back": False, "state": mdns})
            return
        if path == "/api/ipv6":
            red6 = ESTADO["ipv6"]
            red6["state"] = "enabled" if body.get("enabled") else "disabled"
            red6["odhcpd_running"] = red6["state"] == "enabled"
            self._send(200, {"status": "applied", "rolled_back": False, "state": red6})
            return
        if path == "/api/leds/edit":
            apagar = bool(body.get("off"))
            for led in ESTADO["leds"]:
                led["brightness"] = 0 if apagar else 255
                led["on"] = not apagar
            self._send(200, {"status": "applied", "rolled_back": False,
                             "state": {"applicable": True, "leds": ESTADO["leds"],
                                       "triggers": {}, "devices": []}})
            return
        if path == "/api/sqm/test":
            entry = {"baseline_ms": 12.0, "loaded_ms": 52.0, "delta_ms": 40.0, "grade": "C",
                     "timestamp": "2026-12-01T09:00:00Z", "samples_loaded": [45.0, 52.0]}
            ESTADO["bloat"].insert(0, entry)
            self._send(200, entry)
            return
        if path == "/api/wifi":
            self._wipe_expired()
            ESTADO["snapshot"] = json.loads(json.dumps(ESTADO["wifi"]))
            sections = body.get("sections") or [body.get("section")]
            for iface in ESTADO["wifi"]:
                if iface["section"] not in sections:
                    continue
                if "ssid" in body:
                    iface["ssid"] = body["ssid"]
                if "encryption" in body:
                    iface["encryption"] = body["encryption"]
                    iface["has_key"] = body["encryption"] != "none"
                if "key" in body:
                    iface["has_key"] = bool(body["key"])
                if "hidden" in body:
                    iface["hidden"] = bool(body["hidden"])
                if "disabled" in body:
                    iface["disabled"] = bool(body["disabled"])
            self._risky({"status": "applied", "rolled_back": False, "state": self._first(sections)})
            return
        if path == "/api/wifi/radio":
            self._wipe_expired()
            ESTADO["snapshot"] = json.loads(json.dumps(ESTADO["radios"]))
            for radio in ESTADO["radios"]:
                if radio["name"] != body.get("radio"):
                    continue
                if "channel" in body:
                    radio["channel"] = str(body["channel"])
                if "htmode" in body:
                    radio["htmode"] = body["htmode"]
                if "txpower" in body:
                    radio["txpower"] = int(body["txpower"])
            self._risky({"status": "applied", "rolled_back": False, "state": ESTADO["radios"][0]})
            return
        if path == "/api/update":
            ESTADO["firmware_started"] = True
            self._send(200, {"started": True, "reboot_pending": True})
            return
        if path == "/api/selfupdate/schedule":
            cfg = ESTADO["schedule"]["config"]
            for key in ("enabled", "intervalHours", "windowStart", "windowEnd"):
                if key in body:
                    cfg[key] = body[key]
            cfg["lastResult"] = "guardado"
            self._send(200, ESTADO["schedule"])
            return
        if path == "/api/selfupdate":
            ESTADO["selfupdate_started"] = True
            self._send(200, {"phase": "restarting", "progress": 100})
            return
        if path == "/api/telegram":
            base = dict(BASE["/api/telegram"])
            base["chatId"] = body.get("chatId", base["chatId"])
            base["enabled"] = bool(body.get("enabled", base["enabled"]))
            if body.get("botToken"):
                base["botToken"] = "123456...nuevo"
            BASE["/api/telegram"] = base
            self._send(200, {"ok": True, "botName": "bot-demo", "chatName": "Casa"})
            return
        if path == "/api/telegram/test":
            self._send(200, {"ok": True})
            return
        if path == "/api/ntfy":
            base = dict(BASE["/api/ntfy"])
            for key in ("server", "topic"):
                if body.get(key):
                    base[key] = body[key]
            base["enabled"] = bool(body.get("enabled", base["enabled"]))
            if body.get("token"):
                base["tokenSet"] = True
            BASE["/api/ntfy"] = base
            self._send(200, {"ok": True})
            return
        if path == "/api/ntfy/test":
            self._send(200, {"ok": True})
            return
        if path == "/api/diagnostics":
            test = body.get("test", "ping")
            if test == "ping":
                self._send(200, {
                    "host": body.get("host", ""), "count": 4, "sent": 4, "received": 4,
                    "loss_pct": 0, "min_ms": 10.1, "avg_ms": 11.2, "max_ms": 12.3,
                    "samples": [{"seq": i, "time_ms": 10.0 + i} for i in range(1, 5)]})
            elif test == "traceroute":
                self._send(200, {"host": body.get("host", ""), "hops": [
                    {"hop": 1, "host": "192.168.1.1", "rtts": [1.2], "parsed": True}]})
            elif test == "dns":
                self._send(200, {"query": body.get("query", ""), "parsed": True,
                                 "answers": [{"name": body.get("query", ""), "type": "A",
                                              "value": "93.184.216.34"}]})
            else:
                self._send(200, {"host": body.get("host", ""), "port": body.get("port", 0), "open": True})
            return
        if path == "/api/tailscale":
            base = dict(BASE["/api/tailscale"])
            base["running"] = bool(body.get("enabled"))
            base["state"] = "Running" if base["running"] else "Stopped"
            base["auth_url"] = "" if base["running"] else base["auth_url"]
            BASE["/api/tailscale"] = base
            self._send(200, {"status": "applied", "rolled_back": False, "state": base})
            return
        if path == "/api/remoteaccess":
            base = dict(BASE["/api/remoteaccess"])
            for key in ("ping_wan", "remote_https", "remote_ssh"):
                if key in body:
                    base[key] = bool(body[key])
            # Como el router (#973): pasa por la ventana de confirmacion y se
            # revierte si no se confirma a tiempo.
            ESTADO["snapshot"] = {"remoteaccess": BASE["/api/remoteaccess"]}
            BASE["/api/remoteaccess"] = base
            expires = now() + CONFIRM_SECS
            ESTADO["confirm"] = {"id": "remote", "expires": expires}
            self._send(200, {"status": "applied", "rolled_back": False, "state": base,
                             "confirm": {"id": "remote", "expires": expires}})
            return
        if path == "/api/ddns/force":
            self._send(200, {"status": "applied", "rolled_back": False,
                             "state": BASE["/api/ddns"]})
            return
        if path == "/api/reboot":
            self._send(200, {"started": True})
            return
        if path == "/api/password":
            current = body.get("current", "")
            new = body.get("next", "")
            if current != "demo":
                self._send(400, {"error": "current password is wrong"})
                return
            if len(new) < 8:
                self._send(400, {"error": "password must be at least 8 characters"})
                return
            ESTADO["password_changed"] = True
            self._send(204)
            return
        if path == "/api/wifischedule":
            for entry in ESTADO["schedules"]:
                if entry["section"] != body.get("section"):
                    continue
                entry["schedule"] = {
                    "section": body.get("section"),
                    "enabled": bool(body.get("enabled")),
                    "days": body.get("days") or [],
                    "start": body.get("start", "00:00"),
                    "end": body.get("end", "00:00"),
                    "paused": bool(body.get("paused")),
                }
                entry["off_by_schedule"] = False
            self._send(200, {"status": "applied", "rolled_back": False,
                             "state": {"schedules": ESTADO["schedules"]}})
            return
        if path == "/api/guestwifi":
            g = ESTADO["guest"]
            g["active"] = bool(body.get("enabled", g["active"]))
            g["ssid"] = body.get("ssid", g["ssid"])
            if body.get("subnet"):
                g["subnet"] = body["subnet"]
            g["isolate"] = bool(body.get("isolate", g["isolate"]))
            g["clients"] = 0 if not g["active"] else max(1, g["clients"])
            self._send(200, {"status": "applied", "rolled_back": False, "state": g})
            return
        if path == "/api/iotwifi":
            i = ESTADO["iot"]
            i["active"] = bool(body.get("enabled", i["active"]))
            i["ssid"] = body.get("ssid", i["ssid"])
            i["band"] = body.get("band", i["band"])
            self._send(200, {"status": "applied", "rolled_back": False, "state": i})
            return
        if path == "/api/config/snapshot":
            ESTADO["snapshot_seq"] += 1
            snap = {"id": f"20261126-13000{ESTADO['snapshot_seq']}",
                    "timestamp": int(time.time()), "configs": 9}
            ESTADO["snapshots"].insert(0, snap)
            self._send(200, snap)
            return
        if path == "/api/config/rollback":
            self._send(200, {"status": "applied"})
            return
        if path == "/api/config/snapshot" and self.command == "DELETE":
            self._send(204)
            return
        if path == "/api/changes/undo":
            entry = next((c for c in ESTADO["changes"] if c["id"] == body.get("id")), None)
            if entry is None:
                self._send(400, {"error": "change not found"})
                return
            if entry.get("undone"):
                self._send(400, {"error": "change already undone"})
                return
            entry["undone"] = True
            # Como el panel: el deshacer se aplica por la misma ventana de
            # confirmacion que cualquier otro cambio arriesgado.
            ESTADO["confirm"] = {"id": "undo-" + entry["id"], "expires": now() + CONFIRM_SECS}
            self._send(200, {
                "status": "applied",
                "configs": entry.get("reloads", []),
                "confirm": ESTADO["confirm"],
            })
            return
        if path == "/api/config/confirm":
            pending = ESTADO["confirm"]
            if not pending or pending["id"] != body.get("id"):
                self._send(404, {"error": "no pending confirm"})
                return
            ESTADO["confirm"] = None
            ESTADO["snapshot"] = None
            self._send(200, {"status": "kept"})
            return
        if path == "/api/config/confirm/rollback":
            pending = ESTADO["confirm"]
            if not pending or pending["id"] != body.get("id"):
                self._send(404, {"error": "no pending confirm"})
                return
            ESTADO["confirm"] = None
            if pending["id"].startswith("undo-"):
                # Revertir un deshacer deja la entrada como estaba: vuelve a
                # poder deshacerse.
                undone_id = pending["id"][len("undo-"):]
                for change in ESTADO["changes"]:
                    if change["id"] == undone_id:
                        change["undone"] = False
            snap = ESTADO["snapshot"]
            if isinstance(snap, list) and snap and "section" in snap[0]:
                ESTADO["wifi"] = snap
            elif isinstance(snap, list) and snap and "name" in snap[0]:
                ESTADO["radios"] = snap
            elif isinstance(snap, dict) and "remoteaccess" in snap:
                BASE["/api/remoteaccess"] = snap["remoteaccess"]
            ESTADO["snapshot"] = None
            self._send(200, {"status": "reverted"})
            return
        if path == "/api/quotas":
            mac = str(body.get("mac", "")).lower()
            if not mac or not body.get("period") or int(body.get("limit", 0)) <= 0:
                self._send(400, {"error": "quota needs mac, period and a positive limit"})
                return
            ESTADO["quotas"][mac] = {
                "mac": mac,
                "ip": body.get("ip", ""),
                "period": body["period"],
                "limit": int(body["limit"]),
                "action": body.get("action", "notify"),
                "throttle_kbps": int(body.get("throttle_kbps", 0)),
            }
            self._send(200, self._quotas_probe())
            return
        if path == "/api/client-limits":
            # El router sustituye el conjunto entero por la lista recibida.
            if not ESTADO["tc_installed"]:
                self._send(500, {"status": "failed", "rolled_back": False,
                                 "error": "tc is not installed: shaping support has to be installed first",
                                 "state": self._client_limits_probe()})
                return
            limits = []
            for row in body.get("limits") or []:
                down = int(row.get("down", 0))
                up = int(row.get("up", 0))
                if down <= 0 and up <= 0:
                    self._send(500, {"status": "failed", "rolled_back": False,
                                     "error": "a limit needs at least one direction",
                                     "state": self._client_limits_probe()})
                    return
                limits.append({"mac": str(row.get("mac", "")).lower(), "ip": row.get("ip", ""),
                               "down": down, "up": up, "name": row.get("name", "")})
            ESTADO["qos"] = limits
            self._send(200, {"status": "applied", "rolled_back": False,
                             "state": self._client_limits_probe()})
            return
        if path == "/api/client-limits/install":
            ESTADO["tc_installed"] = True
            self._send(200, {"job": {"phase": "updating", "total": 3, "done": 0}})
            return
        if path == "/api/parental":
            mac = str(body.get("mac", "")).lower()
            days = body.get("days") or []
            if not mac or not days:
                self._send(400, {"error": "mac and at least one day are required"})
                return
            ESTADO["parental"][mac] = {
                "mac": mac,
                "enabled": bool(body.get("enabled")),
                "days": sorted(int(day) for day in days),
                "start": body.get("start", "00:00"),
                "end": body.get("end", "00:00"),
                "paused": bool(body.get("paused")),
            }
            self._send(200, {"rules": ESTADO["parental"], "ts": now() * 1000})
            return
        if path == "/api/fleet/check":
            node_id = str(body.get("id", ""))
            for node in ESTADO["fleet"]:
                if node["id"] == node_id:
                    checked = self._fleet_check(node)
                    node.clear()
                    node.update(checked)
                    self._send(200, checked)
                    return
            self._send(400, {"error": "node not found"})
            return
        if path == "/api/fleet/check-all":
            checked = []
            for node in ESTADO["fleet"]:
                fresh = self._fleet_check(node)
                node.clear()
                node.update(fresh)
                checked.append(fresh)
            self._send(200, {"nodes": checked})
            return
        if path == "/api/fleet/update":
            node_id = str(body.get("id", ""))
            node = next((n for n in ESTADO["fleet"] if n["id"] == node_id), None)
            if node is None:
                self._send(400, {"error": "node not found"})
                return
            if node["id"] == "attic":
                self._send(500, {"error": "update: dial tcp: i/o timeout"})
                return
            node["pending_version"] = node.get("latest_version") or "0.83.0"
            self._send(200, {"status": "updating"})
            return
        if path == "/api/disk/clean":
            consumer_id = str(body.get("id", ""))
            target = next((c for c in ESTADO["disk"] if c["id"] == consumer_id), None)
            if target is None or not target["cleanable"]:
                self._send(400, {"error": "unknown consumer"})
                return
            # El router devuelve el reparto ya releido, no el que habia.
            target["size_bytes"] = 0
            if target["id"] != "adguard_querylog":
                target["count"] = 0
                target["cleanable"] = False
            self._send(200, {"consumers": ESTADO["disk"]})
        if path == "/api/fleet/pair":
            # Un token por nodo, con la contrasena que el gateway ya guarda.
            # El nodo que no se puede emparejar vuelve con "error" y sin
            # "link", en la misma respuesta 200 que los que si funcionaron.
            wanted = [str(i) for i in (body.get("ids") or [])]
            name = str(body.get("name") or "mobile")
            nodes = []
            for node in ESTADO["fleet"]:
                if wanted and node["id"] not in wanted:
                    continue
                failure = ESTADO["fleet_pair_errors"].get(node["id"], "")
                if failure:
                    nodes.append({"id": node["id"], "name": node["name"],
                                  "address": node["address"], "error": failure})
                    continue
                url = "http://" + node["address"]
                link = ("netgrip://pair?u=" + urllib.parse.quote(url, safe="")
                        + "&t=ngt_" + node["id"] + "&n=" + urllib.parse.quote(name, safe=""))
                nodes.append({"id": node["id"], "name": node["name"],
                              "address": node["address"], "url": url, "link": link})
            self._send(200, {"nodes": nodes})
            return
        if path == "/api/fleet/discovery-config":
            ESTADO["discovery"] = bool(body.get("enabled"))
            self._send(200, {"enabled": ESTADO["discovery"]})
            return
        if path == "/api/fleet/adopt":
            peer_id = str(body.get("id", ""))
            peer = next((p for p in ESTADO["discovered"] if p["id"] == peer_id), None)
            if peer is None:
                self._send(400, {"error": "peer not discovered"})
                return
            if not body.get("password"):
                self._send(400, {"error": "missing fields"})
                return
            if body["password"] == "mala":
                self._send(400, {"error": "unreachable: login failed"})
                return
            ESTADO["fleet"].append({
                "id": peer_id,
                "name": body.get("name") or peer["name"],
                "address": body.get("address") or peer["address"],
                "reachable": True,
                "current_version": peer.get("version", ""),
                "latest_version": peer.get("version", ""),
                "update_available": False,
            })
            self._send(200, {"status": "adopted"})
            return
        if path == "/api/storage/mount":
            device = str(body.get("device", ""))
            target = str(body.get("target", "")).rstrip("/")
            if not target.startswith("/mnt/"):
                self._send(400, {"error": 'invalid mount point "%s"' % target})
                return
            disk = next((d for d in ESTADO["storage"]["devices"] if d["path"] == device), None)
            if disk is None:
                self._send(400, {"error": 'invalid device "%s"' % device})
                return
            disk["mount_point"] = target
            disk["managed"] = True
            disk["read_only"] = bool(body.get("read_only"))
            self._send(200, ESTADO["storage"])
            return
        if path == "/api/storage/unmount":
            target = str(body.get("target", ""))
            disk = next(
                (d for d in ESTADO["storage"]["devices"] if d.get("mount_point") == target),
                None,
            )
            if disk is None or not disk.get("managed"):
                self._send(400, {"error": "%s was not mounted from this panel" % target})
                return
            disk.pop("mount_point", None)
            disk.pop("managed", None)
            disk.pop("read_only", None)
            self._send(200, ESTADO["storage"])
            return
        self._send(404, {"error": "not found"})

    def do_DELETE(self):
        path = self.path.split("?", 1)[0]
        query = self.path.split("?", 1)[1] if "?" in self.path else ""
        print(f"DELETE {path} {query}", flush=True)
        if path == "/api/config/snapshot":
            sid = ""
            for part in query.split("&"):
                if part.startswith("id="):
                    sid = part[3:]
            ESTADO["snapshots"] = [x for x in ESTADO["snapshots"] if x["id"] != sid]
            self._send(204)
            return
        if path in ("/api/quotas", "/api/parental"):
            mac = ""
            for part in query.split("&"):
                if part.startswith("mac="):
                    mac = urllib.parse.unquote(part[4:]).lower()
            table = {"/api/quotas": "quotas", "/api/parental": "parental"}[path]
            ESTADO[table].pop(mac, None)
            if path == "/api/quotas":
                self._send(200, self._quotas_probe())
            else:
                self._send(200, {"rules": ESTADO["parental"], "ts": now() * 1000})
            return
        self._send(404, {"error": "not found"})

    def do_PUT(self):
        path = self.path.split("?", 1)[0]
        body = self._json()
        print(f"PUT {path} {body}", flush=True)
        if path == "/api/selfupdate/schedule":
            cfg = ESTADO["schedule"]["config"]
            for key in ("enabled", "intervalHours", "windowStart", "windowEnd"):
                if key in body:
                    cfg[key] = body[key]
            self._send(200, ESTADO["schedule"])
            return
        self._send(404, {"error": "not found"})

    def _first(self, sections):
        for iface in ESTADO["wifi"]:
            if iface["section"] in sections:
                return iface
        return ESTADO["wifi"][0]

    def _wipe_expired(self):
        pending = ESTADO["confirm"]
        if pending and pending["expires"] <= now():
            snap = ESTADO["snapshot"]
            if isinstance(snap, list) and snap and "section" in snap[0]:
                ESTADO["wifi"] = snap
            elif isinstance(snap, list) and snap and "name" in snap[0]:
                ESTADO["radios"] = snap
            ESTADO["confirm"] = None
            ESTADO["snapshot"] = None

    def _risky(self, payload):
        expires = now() + CONFIRM_SECS
        ESTADO["confirm"] = {"id": "mock", "expires": expires}
        payload["confirm"] = {"id": "mock", "expires": expires}
        self._send(200, payload)


if __name__ == "__main__":
    print(f"mock netgrip en http://0.0.0.0:{PORT} ({HOSTNAME})", flush=True)
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
