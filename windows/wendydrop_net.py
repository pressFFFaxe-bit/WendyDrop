from __future__ import annotations

import asyncio
import ctypes
import ctypes.wintypes as wintypes
import ipaddress
import json
import os
import platform
import secrets
import socket
import threading
import time
import uuid
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Callable, Optional
from urllib.parse import quote, unquote

import aiohttp
from aiohttp import web


HTTP_PORT = 8765
UDP_PORT = 45678
CHUNK_SIZE = 256 * 1024  # 256 KB streaming chunks
NEARBY_TTL_SEC = 6.0

VIRTUAL_KEYWORDS = (
    "tun",
    "tap",
    "radmin",
    "tailscale",
    "wireguard",
    "openvpn",
    "wintun",
    "zerotier",
    "hamachi",
    "nordlynx",
    "proton",
    "clash",
    "sing-box",
    "mihomo",
    "vethernet",
    "hyper-v",
    "wsl",
    "docker",
    "vmware",
    "virtualbox",
    "vbox",
    "bluetooth",
    "wi-fi direct",
    "loopback",
    "teredo",
    "isatap",
    "6to4",
    "npcap",
    "vpn",
    "proxy",
    "incy",
)


@dataclass(frozen=True)
class NetworkInterfaceInfo:
    ip: str
    prefix_length: int
    broadcast: str
    friendly_name: str
    description: str
    if_type: int


def _is_blocked_ip(ip_obj: ipaddress.IPv4Address) -> bool:
    if ip_obj.is_loopback or ip_obj.is_link_local or ip_obj.is_multicast or ip_obj.is_unspecified:
        return True
    if ip_obj in ipaddress.IPv4Network("198.18.0.0/15"):
        return True
    if ip_obj in ipaddress.IPv4Network("100.64.0.0/10"):
        return True
    if ip_obj in ipaddress.IPv4Network("26.0.0.0/8"):
        return True
    return False


def _is_virtual_adapter(name: str, desc: str) -> bool:
    combined = f"{name} {desc}".lower()
    return any(kw in combined for kw in VIRTUAL_KEYWORDS)


def _query_windows_adapters() -> list[NetworkInterfaceInfo]:
    """Enumerate active IPv4 adapters on Windows via iphlpapi.GetAdaptersAddresses."""
    AF_INET = 2
    GAA_FLAG_INCLUDE_PREFIX = 0x0010
    ERROR_BUFFER_OVERFLOW = 111
    NO_ERROR = 0
    IF_OPER_STATUS_UP = 1

    class SOCKADDR(ctypes.Structure):
        _fields_ = [("sa_family", ctypes.c_ushort), ("sa_data", ctypes.c_byte * 14)]

    class SOCKET_ADDRESS(ctypes.Structure):
        _fields_ = [("lpSockaddr", ctypes.POINTER(SOCKADDR)), ("iSockaddrLength", ctypes.c_int)]

    class IP_ADAPTER_UNICAST_ADDRESS(ctypes.Structure):
        pass

    IP_ADAPTER_UNICAST_ADDRESS._fields_ = [
        ("Length", wintypes.ULONG),
        ("Flags", wintypes.DWORD),
        ("Next", ctypes.POINTER(IP_ADAPTER_UNICAST_ADDRESS)),
        ("Address", SOCKET_ADDRESS),
        ("PrefixOrigin", ctypes.c_int),
        ("SuffixOrigin", ctypes.c_int),
        ("DadState", ctypes.c_int),
        ("ValidLifetime", wintypes.ULONG),
        ("PreferredLifetime", wintypes.ULONG),
        ("LeaseLifetime", wintypes.ULONG),
        ("OnLinkPrefixLength", ctypes.c_uint8),
    ]

    class IP_ADAPTER_ADDRESSES(ctypes.Structure):
        pass

    IP_ADAPTER_ADDRESSES._fields_ = [
        ("Length", wintypes.ULONG),
        ("IfIndex", wintypes.DWORD),
        ("Next", ctypes.POINTER(IP_ADAPTER_ADDRESSES)),
        ("AdapterName", ctypes.c_char_p),
        ("FirstUnicastAddress", ctypes.POINTER(IP_ADAPTER_UNICAST_ADDRESS)),
        ("FirstAnycastAddress", ctypes.c_void_p),
        ("FirstMulticastAddress", ctypes.c_void_p),
        ("FirstDnsServerAddress", ctypes.c_void_p),
        ("DnsSuffix", ctypes.c_wchar_p),
        ("Description", ctypes.c_wchar_p),
        ("FriendlyName", ctypes.c_wchar_p),
        ("PhysicalAddress", ctypes.c_ubyte * 8),
        ("PhysicalAddressLength", wintypes.DWORD),
        ("Flags", wintypes.DWORD),
        ("Mtu", wintypes.DWORD),
        ("IfType", wintypes.DWORD),
        ("OperStatus", wintypes.c_int),
    ]

    iphlpapi = ctypes.WinDLL("iphlpapi")
    GetAdaptersAddresses = iphlpapi.GetAdaptersAddresses
    GetAdaptersAddresses.argtypes = [
        wintypes.ULONG,
        wintypes.ULONG,
        ctypes.c_void_p,
        ctypes.c_void_p,
        ctypes.POINTER(wintypes.ULONG),
    ]
    GetAdaptersAddresses.restype = wintypes.ULONG

    buf_len = wintypes.ULONG(15000)
    buf = ctypes.create_string_buffer(buf_len.value)
    ret = GetAdaptersAddresses(AF_INET, GAA_FLAG_INCLUDE_PREFIX, None, buf, ctypes.byref(buf_len))
    if ret == ERROR_BUFFER_OVERFLOW:
        buf = ctypes.create_string_buffer(buf_len.value)
        ret = GetAdaptersAddresses(AF_INET, GAA_FLAG_INCLUDE_PREFIX, None, buf, ctypes.byref(buf_len))
    if ret != NO_ERROR:
        return []

    results: list[NetworkInterfaceInfo] = []
    addr_ptr = ctypes.cast(buf, ctypes.POINTER(IP_ADAPTER_ADDRESSES))
    while addr_ptr:
        adapter = addr_ptr.contents
        if adapter.OperStatus == IF_OPER_STATUS_UP:
            friendly = adapter.FriendlyName or ""
            desc = adapter.Description or ""
            if_type = int(adapter.IfType)
            uc_ptr = adapter.FirstUnicastAddress
            while uc_ptr:
                uc = uc_ptr.contents
                sa = uc.Address.lpSockaddr
                if sa and sa.contents.sa_family == AF_INET:
                    raw_bytes = bytes((ctypes.c_ubyte * 4).from_address(ctypes.addressof(sa.contents) + 4))
                    ip_str = socket.inet_ntoa(raw_bytes)
                    prefix = int(uc.OnLinkPrefixLength)
                    if not (1 <= prefix <= 32):
                        prefix = 24
                    try:
                        iface = ipaddress.IPv4Interface(f"{ip_str}/{prefix}")
                        bcast = str(iface.network.broadcast_address)
                    except ValueError:
                        bcast = "255.255.255.255"
                    results.append(
                        NetworkInterfaceInfo(
                            ip=ip_str,
                            prefix_length=prefix,
                            broadcast=bcast,
                            friendly_name=friendly,
                            description=desc,
                            if_type=if_type,
                        )
                    )
                uc_ptr = uc.Next
        addr_ptr = adapter.Next
    return results


def detect_local_network() -> tuple[str, str]:
    """Return (local_ipv4, subnet_broadcast) preferring active physical Wi-Fi / LAN."""
    try:
        adapters = _query_windows_adapters()
    except Exception:
        adapters = []

    candidates: list[tuple[int, NetworkInterfaceInfo]] = []
    for info in adapters:
        try:
            ip_obj = ipaddress.IPv4Address(info.ip)
        except ValueError:
            continue
        if _is_blocked_ip(ip_obj):
            continue
        if _is_virtual_adapter(info.friendly_name, info.description):
            continue

        score = 0
        if info.if_type == 71:
            score += 50
        elif info.if_type == 6:
            score += 45

        if ip_obj in ipaddress.IPv4Network("192.168.0.0/16"):
            score += 30
        elif ip_obj in ipaddress.IPv4Network("10.0.0.0/8"):
            score += 20
        elif ip_obj in ipaddress.IPv4Network("172.16.0.0/12"):
            score += 10

        candidates.append((score, info))

    if candidates:
        candidates.sort(key=lambda item: item[0], reverse=True)
        best = candidates[0][1]
        return best.ip, best.broadcast

    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("192.168.0.1", 80))
            ip_str = s.getsockname()[0]
            ip_obj = ipaddress.IPv4Address(ip_str)
            if not _is_blocked_ip(ip_obj):
                iface = ipaddress.IPv4Interface(f"{ip_str}/24")
                return ip_str, str(iface.network.broadcast_address)
    except Exception:
        pass

    return "127.0.0.1", "255.255.255.255"


def generate_pin() -> str:
    """Generate a random 5-digit PIN code."""
    return str(secrets.randbelow(90000) + 10000)


def friendly_pc_name() -> str:
    name = (platform.node() or socket.gethostname() or "").strip()
    return name or "Windows PC"


def sanitize_filename(name: str) -> str:
    base = os.path.basename(name or "file").strip()
    invalid = '<>:"/\\|?*\x00'
    cleaned = "".join("_" if ch in invalid else ch for ch in base).strip(". ")
    return cleaned or f"file_{int(time.time())}"


def unique_target_path(directory: Path, filename: str) -> Path:
    directory.mkdir(parents=True, exist_ok=True)
    safe_name = sanitize_filename(filename)
    candidate = directory / safe_name
    if not candidate.exists():
        return candidate
    stem = candidate.stem
    suffix = candidate.suffix
    counter = 1
    while True:
        alt = directory / f"{stem} ({counter}){suffix}"
        if not alt.exists():
            return alt
        counter += 1


class _UdpDiscoveryProtocol(asyncio.DatagramProtocol):
    def __init__(self, server: "WendyDropServer"):
        self.server = server
        self.transport: Optional[asyncio.DatagramTransport] = None

    def connection_made(self, transport: asyncio.BaseTransport) -> None:
        self.transport = transport  # type: ignore[assignment]
        sock = transport.get_extra_info("socket")
        if sock is not None:
            try:
                sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
            except OSError:
                pass
            if hasattr(socket, "SIO_UDP_CONNRESET"):
                try:
                    sock.ioctl(socket.SIO_UDP_CONNRESET, False)
                except OSError:
                    pass

    def datagram_received(self, data: bytes, addr: tuple[str, int]) -> None:
        try:
            text = data.decode("utf-8", errors="ignore").strip()
        except Exception:
            return
        if "WENDYDROP_DISCOVER" in text.upper() and self.transport is not None:
            if addr[1] == UDP_PORT and addr[0] in (self.server.local_ip, "127.0.0.1"):
                return
            payload = self.server.beacon_bytes()
            try:
                self.transport.sendto(payload, addr)
            except OSError:
                pass
            return

        if text.startswith("{"):
            self.server.handle_nearby_beacon_json(text, fallback_ip=addr[0])

    def error_received(self, exc: Exception) -> None:
        pass


class WendyDropServer:
    """Asyncio HTTP + WebSocket + UDP Discovery backend running in a background thread."""

    def __init__(
        self,
        downloads_dir: Optional[Path] = None,
        on_event: Optional[Callable[[str, Any], None]] = None,
    ):
        self.downloads_dir = downloads_dir or (Path.home() / "Downloads" / "WendyDrop")
        self.downloads_dir.mkdir(parents=True, exist_ok=True)
        self.on_event = on_event or (lambda _ev, _data: None)

        self.pin: str = generate_pin()
        self.local_ip, self.broadcast_ip = detect_local_network()
        self.pc_name = friendly_pc_name()

        self._loop: Optional[asyncio.AbstractEventLoop] = None
        self._thread: Optional[threading.Thread] = None
        self._stop_event = threading.Event()

        self._runner: Optional[web.AppRunner] = None
        self._udp_transport: Optional[asyncio.DatagramTransport] = None
        self._beacon_task: Optional[asyncio.Task[None]] = None

        self._ws_clients: dict[web.WebSocketResponse, dict[str, Any]] = {}
        self._served_files: dict[str, Path] = {}
        self._served_lock = threading.Lock()
        self._primary_device_name: str = "Главный телефон"

        # Nearby rooms keyed by IP (auto-pruned after 6 seconds)
        self._nearby_devices: dict[str, dict[str, Any]] = {}
        self._nearby_lock = threading.Lock()

        # Optional client-mode WebSocket connection when PC joins an Android Hub
        self._client_ws: Optional[aiohttp.ClientWebSocketResponse] = None
        self._client_task: Optional[asyncio.Task[None]] = None
        self._client_target: Optional[tuple[str, int, str]] = None
        self._client_online_count: int = 2

    def _emit(self, event_type: str, payload: Any = None) -> None:
        try:
            self.on_event(event_type, payload)
        except Exception:
            pass

    def beacon_dict(self) -> dict[str, Any]:
        return {
            "app": "WendyDrop",
            "role": "pc_client",
            "deviceName": self.pc_name,
            "deviceType": "windows",
            "name": self.pc_name,
            "pin": self.pin,
            "ip": self.local_ip,
            "port": HTTP_PORT,
        }

    def beacon_bytes(self) -> bytes:
        return json.dumps(self.beacon_dict(), ensure_ascii=False).encode("utf-8")

    def qr_payload(self) -> str:
        return f"WENDYDROP_PC:{self.local_ip}:{HTTP_PORT}:{self.pin}"

    def regenerate_pin(self) -> str:
        self.pin = generate_pin()
        self.refresh_network()
        return self.pin

    def refresh_network(self) -> tuple[str, str]:
        self.local_ip, self.broadcast_ip = detect_local_network()
        return self.local_ip, self.broadcast_ip

    def nearby_devices_snapshot(self) -> list[dict[str, Any]]:
        with self._nearby_lock:
            items = [
                {
                    "ip": d["ip"],
                    "port": d["port"],
                    "pin": d["pin"],
                    "deviceName": d["deviceName"],
                    "deviceType": d["deviceType"],
                }
                for d in self._nearby_devices.values()
            ]
        items.sort(key=lambda item: item["deviceName"].lower())
        return items

    def handle_nearby_beacon_json(self, raw_json: str, fallback_ip: str = "") -> None:
        try:
            obj = json.loads(raw_json)
        except json.JSONDecodeError:
            return
        if not isinstance(obj, dict):
            return
        if str(obj.get("app", "")).lower() != "wendydrop":
            return

        ip = str(obj.get("ip") or fallback_ip or "").strip()
        if not ip or ip == self.local_ip or ip == "127.0.0.1":
            return

        pin = str(obj.get("pin") or "").strip()
        if len(pin) != 5 or not pin.isdigit():
            return

        raw_type = str(obj.get("deviceType") or "").strip().lower()
        role = str(obj.get("role") or "").strip().lower()
        if raw_type in ("android", "windows"):
            device_type = raw_type
        elif role == "pc_client":
            device_type = "windows"
        else:
            device_type = "android"

        default_port = HTTP_PORT if device_type == "windows" else 8080
        try:
            port = int(obj.get("port") or default_port)
        except (TypeError, ValueError):
            port = default_port
        if not (1 <= port <= 65535):
            return

        fallback_name = "Windows PC" if device_type == "windows" else "Android"
        device_name = str(obj.get("deviceName") or obj.get("name") or "").strip() or fallback_name

        now = time.monotonic()
        changed = False
        with self._nearby_lock:
            prev = self._nearby_devices.get(ip)
            entry = {
                "ip": ip,
                "port": port,
                "pin": pin,
                "deviceName": device_name,
                "deviceType": device_type,
                "last_seen": now,
            }
            if prev is None or (
                prev["pin"] != pin
                or prev["port"] != port
                or prev["deviceName"] != device_name
                or prev["deviceType"] != device_type
            ):
                changed = True
            self._nearby_devices[ip] = entry

        if changed:
            self._emit("nearby_devices_updated", self.nearby_devices_snapshot())

    def _prune_expired_nearby(self) -> None:
        now = time.monotonic()
        removed = False
        with self._nearby_lock:
            expired = [ip for ip, d in self._nearby_devices.items() if now - d["last_seen"] > NEARBY_TTL_SEC]
            for ip in expired:
                self._nearby_devices.pop(ip, None)
                removed = True
        if removed:
            self._emit("nearby_devices_updated", self.nearby_devices_snapshot())

    def find_nearby_by_pin(self, pin: str) -> Optional[dict[str, Any]]:
        clean = (pin or "").strip()
        if len(clean) != 5 or not clean.isdigit():
            return None
        self._prune_expired_nearby()
        with self._nearby_lock:
            for d in self._nearby_devices.values():
                if d.get("pin") == clean:
                    return {
                        "ip": d["ip"],
                        "port": d["port"],
                        "pin": d["pin"],
                        "deviceName": d["deviceName"],
                        "deviceType": d["deviceType"],
                    }
        return None

    def start(self) -> None:
        if self._thread and self._thread.is_alive():
            return
        self._stop_event.clear()
        self._thread = threading.Thread(target=self._run_thread, name="WendyDropNet", daemon=True)
        self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        loop = self._loop
        if loop and loop.is_running():
            loop.call_soon_threadsafe(lambda: asyncio.create_task(self._shutdown_async()))
        if self._thread and self._thread.is_alive():
            self._thread.join(timeout=3.0)

    def _run_thread(self) -> None:
        loop = asyncio.SelectorEventLoop() if os.name == "nt" else asyncio.new_event_loop()
        asyncio.set_event_loop(loop)
        self._loop = loop
        try:
            loop.run_until_complete(self._startup_async())
            loop.run_forever()
        finally:
            try:
                pending = asyncio.all_tasks(loop)
                for task in pending:
                    task.cancel()
                if pending:
                    loop.run_until_complete(asyncio.gather(*pending, return_exceptions=True))
                loop.run_until_complete(loop.shutdown_asyncgens())
            except Exception:
                pass
            loop.close()

    async def _startup_async(self) -> None:
        app = web.Application(client_max_size=0)
        app.router.add_get("/ws", self._handle_ws)
        app.router.add_post("/upload", self._handle_upload)
        app.router.add_get("/files/{filename}", self._handle_download)
        app.router.add_get("/health", self._handle_health)

        self._runner = web.AppRunner(app, access_log=None)
        await self._runner.setup()
        site = web.TCPSite(self._runner, host="0.0.0.0", port=HTTP_PORT, reuse_address=True)
        await site.start()

        loop = asyncio.get_running_loop()
        try:
            transport, _ = await loop.create_datagram_endpoint(
                lambda: _UdpDiscoveryProtocol(self),
                local_addr=("0.0.0.0", UDP_PORT),
                allow_broadcast=True,
                reuse_port=False,
            )
            self._udp_transport = transport  # type: ignore[assignment]
        except OSError as exc:
            self._emit("server_warning", f"UDP порт {UDP_PORT} занят или недоступен: {exc}")

        self._beacon_task = asyncio.create_task(self._udp_beacon_loop())
        self._emit("server_ready", {"ip": self.local_ip, "port": HTTP_PORT, "pin": self.pin})

    async def _shutdown_async(self) -> None:
        if self._beacon_task:
            self._beacon_task.cancel()
        if self._client_task:
            self._client_task.cancel()
        if self._client_ws is not None:
            try:
                await self._client_ws.close()
            except Exception:
                pass
            self._client_ws = None
        for ws in list(self._ws_clients.keys()):
            try:
                await ws.close()
            except Exception:
                pass
        self._ws_clients.clear()
        if self._udp_transport:
            try:
                self._udp_transport.close()
            except Exception:
                pass
        if self._runner:
            try:
                await self._runner.cleanup()
            except Exception:
                pass
        loop = asyncio.get_running_loop()
        loop.stop()

    async def _udp_beacon_loop(self) -> None:
        tick = 0
        probe_bytes = b"WENDYDROP_DISCOVER"
        while not self._stop_event.is_set():
            if tick % 10 == 0:
                self.refresh_network()
            tick += 1

            payload = self.beacon_bytes()
            targets = {self.broadcast_ip, "255.255.255.255"}

            if self._udp_transport is not None:
                for target in targets:
                    try:
                        self._udp_transport.sendto(payload, (target, UDP_PORT))
                        self._udp_transport.sendto(probe_bytes, (target, UDP_PORT))
                    except OSError:
                        pass

            if self.local_ip and self.local_ip != "127.0.0.1":
                try:
                    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
                        s.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
                        if hasattr(socket, "SIO_UDP_CONNRESET"):
                            try:
                                s.ioctl(socket.SIO_UDP_CONNRESET, False)
                            except OSError:
                                pass
                        s.bind((self.local_ip, 0))
                        for target in targets:
                            try:
                                s.sendto(payload, (target, UDP_PORT))
                                s.sendto(probe_bytes, (target, UDP_PORT))
                            except OSError:
                                pass
                except OSError:
                    pass

            self._prune_expired_nearby()
            await asyncio.sleep(1.0)

    async def _handle_health(self, _request: web.Request) -> web.Response:
        return web.json_response({"status": "ok", "app": "WendyDrop", "ip": self.local_ip, "port": HTTP_PORT})

    def _participants_snapshot(self) -> list[dict[str, Any]]:
        items = [{"name": self.pc_name, "role": "pc_client", "is_self": True}]
        if self._client_ws is not None and self._client_target is not None:
            ip, _port, name = self._client_target
            items.append({"name": name, "role": "host", "ip": ip, "is_self": False})
            extra = max(0, self._client_online_count - 2)
            for idx in range(extra):
                items.append({"name": f"Участник #{idx + 1}", "role": "peer", "is_self": False})
            return items
        for info in self._ws_clients.values():
            items.append(
                {
                    "name": info.get("name", "Android"),
                    "role": info.get("role", "phone"),
                    "ip": info.get("ip", ""),
                    "is_self": False,
                }
            )
        return items

    def _emit_connection_state(self) -> None:
        is_client_connected = self._client_ws is not None and not self._client_ws.closed
        connected = len(self._ws_clients) > 0 or is_client_connected
        participants = self._participants_snapshot()
        primary = self._primary_device_name
        if is_client_connected and self._client_target is not None:
            primary = self._client_target[2]
        else:
            for info in self._ws_clients.values():
                if info.get("name"):
                    primary = info["name"]
                    break
        self._emit(
            "connection_changed",
            {
                "connected": connected,
                "online_count": len(participants),
                "device_name": primary,
                "participants": participants,
            },
        )

    async def _connect_ws_async(self, ip: str, port: int, pin: str, device_name: str) -> None:
        await self._close_all_ws()
        ws_url = f"ws://{ip}:{port}/ws?pin={quote(pin)}&name={quote(self.pc_name)}"
        timeout = aiohttp.ClientTimeout(total=None, connect=8)
        current = asyncio.current_task()
        try:
            async with aiohttp.ClientSession(timeout=timeout) as session:
                async with session.ws_connect(ws_url, heartbeat=20.0, max_msg_size=64 * 1024 * 1024) as ws:
                    self._client_ws = ws
                    self._client_target = (ip, port, device_name)
                    self._client_online_count = 2
                    self._emit_connection_state()

                    async for msg in ws:
                        if msg.type == aiohttp.WSMsgType.TEXT:
                            self._process_client_ws_text(ip, port, device_name, msg.data)
                        elif msg.type in (aiohttp.WSMsgType.ERROR, aiohttp.WSMsgType.CLOSED):
                            break
        except asyncio.CancelledError:
            pass
        except Exception as exc:
            self._emit("client_connect_error", f"Не удалось подключиться к {device_name}: {exc}")
        finally:
            if self._client_task is current:
                self._client_task = None
            self._client_ws = None
            self._client_target = None
            self._client_online_count = 1
            self._emit_connection_state()

    def connect_to_nearby_device(self, ip: str, port: int, pin: str, device_name: str) -> None:
        """Connect as WebSocket client to a discovered Android Hub or Windows room."""
        loop = self._loop
        if not loop or not loop.is_running():
            return

        def _spawn() -> None:
            if self._client_task is not None:
                self._client_task.cancel()
            self._client_task = asyncio.create_task(self._connect_ws_async(ip, port, pin, device_name))

        loop.call_soon_threadsafe(_spawn)

    def connect_by_pin(self, pin: str) -> None:
        """Find an active UDP beacon on port 45678 matching the 5-digit PIN and connect."""
        clean = "".join(ch for ch in (pin or "") if ch.isdigit())[:5]
        if len(clean) != 5:
            self._emit("client_connect_error", "Введите 5-значный PIN-код")
            return
        loop = self._loop
        if not loop or not loop.is_running():
            self._emit("client_connect_error", "Комната с таким PIN не найдена в Wi-Fi")
            return

        async def _find_and_connect() -> None:
            target = self.find_nearby_by_pin(clean)
            if target is None and self._udp_transport is not None:
                for dst in {self.broadcast_ip, "255.255.255.255"}:
                    try:
                        self._udp_transport.sendto(b"WENDYDROP_DISCOVER", (dst, UDP_PORT))
                    except OSError:
                        pass
                for _ in range(7):
                    await asyncio.sleep(0.1)
                    target = self.find_nearby_by_pin(clean)
                    if target is not None:
                        break
            if target is None:
                self._emit("client_connect_error", "Комната с таким PIN не найдена в Wi-Fi")
                return
            await self._connect_ws_async(
                ip=str(target["ip"]),
                port=int(target.get("port") or HTTP_PORT),
                pin=clean,
                device_name=str(target.get("deviceName") or "Устройство"),
            )

        def _spawn() -> None:
            if self._client_task is not None:
                self._client_task.cancel()
            self._client_task = asyncio.create_task(_find_and_connect())

        loop.call_soon_threadsafe(_spawn)

    def _process_client_ws_text(self, ip: str, port: int, device_name: str, raw: str) -> None:
        try:
            data = json.loads(raw)
        except json.JSONDecodeError:
            return
        if not isinstance(data, dict):
            return

        msg_type = str(data.get("type", "")).lower()
        if msg_type == "online_count":
            try:
                self._client_online_count = max(1, int(data.get("count", 2)))
            except (TypeError, ValueError):
                self._client_online_count = 2
            self._emit_connection_state()
            return

        if msg_type == "history_sync":
            messages = data.get("messages")
            if isinstance(messages, list):
                enriched = [self._enrich_hub_file_url(m, ip, port) for m in messages if isinstance(m, dict)]
                self._emit("history_sync", enriched)
            return

        if msg_type in ("text", "message", "chat"):
            self._emit("ws_message", data)
            return

        if msg_type == "file":
            self._emit("ws_message", self._enrich_hub_file_url(data, ip, port))

    def _enrich_hub_file_url(self, msg: dict[str, Any], ip: str, port: int) -> dict[str, Any]:
        mtype = str(msg.get("type", "")).lower()
        fname = msg.get("filename") or msg.get("fileName")
        if (mtype == "file" or fname) and not (msg.get("url") or msg.get("fileUrl") or msg.get("downloadUrl")):
            copy_msg = dict(msg)
            copy_msg["url"] = f"http://{ip}:{port}/files/{quote(str(fname))}"
            return copy_msg
        return msg

    async def _handle_ws(self, request: web.Request) -> web.WebSocketResponse:
        q_pin = (request.query.get("pin") or "").strip()
        if q_pin and q_pin != self.pin:
            return web.Response(status=403, text="Invalid PIN")

        ws = web.WebSocketResponse(heartbeat=20.0, max_msg_size=64 * 1024 * 1024)
        await ws.prepare(request)

        peer_ip = request.remote or ""
        q_name = request.query.get("name") or request.query.get("device") or request.query.get("deviceName") or ""
        client_info = {
            "id": str(uuid.uuid4()),
            "name": q_name.strip() or "Главный телефон",
            "role": request.query.get("role", "host"),
            "ip": peer_ip,
        }
        self._ws_clients[ws] = client_info
        if q_name.strip():
            self._primary_device_name = q_name.strip()
        self._emit_connection_state()

        try:
            async for msg in ws:
                if msg.type == web.WSMsgType.TEXT:
                    self._process_ws_text(ws, msg.data)
                elif msg.type == web.WSMsgType.ERROR:
                    break
        finally:
            self._ws_clients.pop(ws, None)
            self._emit_connection_state()

        return ws

    def _process_ws_text(self, ws: web.WebSocketResponse, raw: str) -> None:
        try:
            data = json.loads(raw)
        except json.JSONDecodeError:
            return
        if not isinstance(data, dict):
            return

        msg_type = str(data.get("type", "")).lower()

        sender_name = data.get("deviceName") or data.get("device") or data.get("name") or data.get("sender")
        if msg_type in ("hello", "handshake", "join", "device_info", "init"):
            if isinstance(sender_name, str) and sender_name.strip():
                self._ws_clients[ws]["name"] = sender_name.strip()
                self._primary_device_name = sender_name.strip()
            if isinstance(data.get("participants"), list):
                self._emit(
                    "participants_updated",
                    {"device_name": self._primary_device_name, "participants": data["participants"]},
                )
            else:
                self._emit_connection_state()
            return

        if msg_type == "participants" or msg_type == "peers":
            plist = data.get("participants") or data.get("peers") or data.get("users") or []
            if isinstance(data.get("hostName"), str) and data["hostName"].strip():
                self._primary_device_name = data["hostName"].strip()
            self._emit(
                "participants_updated",
                {"device_name": self._primary_device_name, "participants": plist},
            )
            return

        if msg_type == "history_sync":
            host_name = data.get("deviceName") or data.get("hostName") or data.get("sender")
            if isinstance(host_name, str) and host_name.strip():
                self._ws_clients[ws]["name"] = host_name.strip()
                self._primary_device_name = host_name.strip()
                self._emit_connection_state()
            if isinstance(data.get("participants"), list):
                self._emit(
                    "participants_updated",
                    {"device_name": self._primary_device_name, "participants": data["participants"]},
                )
            messages = data.get("messages")
            if isinstance(messages, list):
                self._emit("history_sync", messages)
            return

        if msg_type in ("text", "message", "chat"):
            if isinstance(data.get("sender"), str) and data["sender"].strip() and self._ws_clients[ws]["name"] == "Главный телефон":
                self._ws_clients[ws]["name"] = data["sender"].strip()
                self._primary_device_name = data["sender"].strip()
                self._emit_connection_state()
            self._emit("ws_message", data)
            return

        if msg_type == "file":
            self._emit("ws_message", data)
            return

    def send_text_message(self, text: str, msg_id: Optional[str] = None) -> dict[str, Any]:
        payload = {
            "type": "text",
            "id": msg_id or str(uuid.uuid4()),
            "sender": self.pc_name,
            "text": text,
            "timestamp": int(time.time() * 1000),
        }
        self._schedule_broadcast(payload)
        return payload

    def register_outgoing_file(self, file_path: Path, msg_id: Optional[str] = None) -> dict[str, Any]:
        """Index an outgoing PC file (or stream upload to connected Android Hub if in client mode)."""
        card_id = msg_id or str(uuid.uuid4())
        with self._served_lock:
            served_name = sanitize_filename(file_path.name)
            existing = self._served_files.get(served_name)
            if existing is not None and existing.resolve() != file_path.resolve():
                stem = Path(served_name).stem
                suffix = Path(served_name).suffix
                counter = 1
                while True:
                    candidate = f"{stem}_{counter}{suffix}"
                    if candidate not in self._served_files:
                        served_name = candidate
                        break
                    counter += 1
            self._served_files[served_name] = file_path

        size = file_path.stat().st_size
        url = f"http://{self.local_ip}:{HTTP_PORT}/files/{quote(served_name)}"
        payload = {
            "type": "file",
            "id": card_id,
            "sender": self.pc_name,
            "filename": served_name,
            "size": size,
            "url": url,
            "timestamp": int(time.time() * 1000),
        }

        if self._client_ws is not None and not self._client_ws.closed and self._client_target is not None:
            hub_ip, hub_port, _ = self._client_target
            self._schedule_hub_upload(file_path, served_name, size, card_id, hub_ip, hub_port)
        else:
            self._schedule_broadcast(payload)
        return payload

    def _schedule_hub_upload(
        self,
        file_path: Path,
        filename: str,
        size: int,
        card_id: str,
        hub_ip: str,
        hub_port: int,
    ) -> None:
        loop = self._loop
        if not loop or not loop.is_running():
            return

        async def _upload() -> None:
            async def _file_gen():
                sent = 0
                last_emit = 0.0
                with open(file_path, "rb") as f:
                    while True:
                        chunk = f.read(CHUNK_SIZE)
                        if not chunk:
                            break
                        sent += len(chunk)
                        now = time.monotonic()
                        if now - last_emit >= 0.08:
                            last_emit = now
                            self._emit("transfer_progress", {"id": card_id, "done": sent, "total": size})
                        yield chunk

            try:
                timeout = aiohttp.ClientTimeout(total=None, connect=10)
                headers = {
                    "X-Filename": quote(filename),
                    "X-Sender": quote(self.pc_name),
                    "X-Message-Id": card_id,
                    "Content-Length": str(size),
                }
                async with aiohttp.ClientSession(timeout=timeout) as session:
                    async with session.post(
                        f"http://{hub_ip}:{hub_port}/upload?filename={quote(filename)}",
                        data=_file_gen(),
                        headers=headers,
                    ) as resp:
                        if resp.status >= 400:
                            raise RuntimeError(f"HTTP {resp.status}")
                self._emit("transfer_progress", {"id": card_id, "done": size, "total": size})
            except Exception as exc:
                self._emit("remote_file_error", {"id": card_id, "error": str(exc)})

        loop.call_soon_threadsafe(lambda: asyncio.create_task(_upload()))

    def disconnect_all(self) -> None:
        loop = self._loop
        if loop and loop.is_running():
            loop.call_soon_threadsafe(lambda: asyncio.create_task(self._close_all_ws()))

    async def _close_all_ws(self) -> None:
        current = asyncio.current_task()
        if self._client_task is not None and self._client_task is not current:
            self._client_task.cancel()
            self._client_task = None
        if self._client_ws is not None:
            try:
                await self._client_ws.close()
            except Exception:
                pass
            self._client_ws = None
        self._client_target = None

        for ws in list(self._ws_clients.keys()):
            try:
                await ws.close()
            except Exception:
                pass
        self._ws_clients.clear()
        self._emit_connection_state()

    def _schedule_broadcast(self, payload: dict[str, Any]) -> None:
        loop = self._loop
        if loop and loop.is_running():
            loop.call_soon_threadsafe(lambda: asyncio.create_task(self._broadcast_json(payload)))

    async def _broadcast_json(self, payload: dict[str, Any]) -> None:
        raw = json.dumps(payload, ensure_ascii=False)
        if self._client_ws is not None and not self._client_ws.closed:
            try:
                await self._client_ws.send_str(raw)
            except Exception:
                pass

        dead: list[web.WebSocketResponse] = []
        for ws in list(self._ws_clients.keys()):
            try:
                await ws.send_str(raw)
            except Exception:
                dead.append(ws)
        for ws in dead:
            self._ws_clients.pop(ws, None)
        if dead:
            self._emit_connection_state()

    async def _handle_upload(self, request: web.Request) -> web.Response:
        content_type = request.headers.get("Content-Type", "")
        sender = unquote(request.headers.get("X-Sender") or request.query.get("sender") or self._primary_device_name)
        saved_results: list[dict[str, Any]] = []

        if "multipart/form-data" in content_type.lower():
            reader = await request.multipart()
            while True:
                part = await reader.next()
                if part is None:
                    break
                if part.filename is None and part.name != "file":
                    if part.name == "sender":
                        try:
                            val = (await part.text()).strip()
                            if val:
                                sender = val
                        except Exception:
                            pass
                    continue

                raw_name = part.filename or request.headers.get("X-Filename") or f"upload_{int(time.time())}"
                target_path = unique_target_path(self.downloads_dir, raw_name)
                transfer_id = str(uuid.uuid4())
                total_hint = 0
                try:
                    total_hint = int(request.headers.get("X-File-Size") or request.headers.get("Content-Length") or 0)
                except ValueError:
                    total_hint = 0

                self._emit(
                    "upload_started",
                    {
                        "id": transfer_id,
                        "filename": target_path.name,
                        "local_path": str(target_path),
                        "size": total_hint,
                        "sender": sender,
                    },
                )

                received = 0
                last_emit = 0.0
                try:
                    with open(target_path, "wb") as f:
                        while True:
                            chunk = await part.read_chunk(CHUNK_SIZE)
                            if not chunk:
                                break
                            f.write(chunk)
                            received += len(chunk)
                            now = time.monotonic()
                            if now - last_emit >= 0.08:
                                last_emit = now
                                self._emit(
                                    "transfer_progress",
                                    {"id": transfer_id, "done": received, "total": max(total_hint, received)},
                                )
                except Exception:
                    if target_path.exists():
                        try:
                            target_path.unlink()
                        except OSError:
                            pass
                    raise

                self._emit(
                    "upload_finished",
                    {
                        "id": transfer_id,
                        "filename": target_path.name,
                        "local_path": str(target_path),
                        "size": received,
                        "sender": sender,
                    },
                )
                saved_results.append(
                    {
                        "filename": target_path.name,
                        "size": received,
                        "url": f"http://{self.local_ip}:{HTTP_PORT}/files/{quote(target_path.name)}",
                    }
                )
        else:
            raw_name = (
                request.headers.get("X-Filename")
                or request.query.get("filename")
                or f"upload_{int(time.time())}"
            )
            raw_name = unquote(raw_name)
            target_path = unique_target_path(self.downloads_dir, raw_name)
            transfer_id = str(uuid.uuid4())
            total_hint = request.content_length or 0

            self._emit(
                "upload_started",
                {
                    "id": transfer_id,
                    "filename": target_path.name,
                    "local_path": str(target_path),
                    "size": total_hint,
                    "sender": sender,
                },
            )

            received = 0
            last_emit = 0.0
            try:
                with open(target_path, "wb") as f:
                    async for chunk in request.content.iter_chunked(CHUNK_SIZE):
                        if not chunk:
                            continue
                        f.write(chunk)
                        received += len(chunk)
                        now = time.monotonic()
                        if now - last_emit >= 0.08:
                            last_emit = now
                            self._emit(
                                "transfer_progress",
                                {"id": transfer_id, "done": received, "total": max(total_hint, received)},
                            )
            except Exception:
                if target_path.exists():
                    try:
                        target_path.unlink()
                    except OSError:
                        pass
                raise

            self._emit(
                "upload_finished",
                {
                    "id": transfer_id,
                    "filename": target_path.name,
                    "local_path": str(target_path),
                    "size": received,
                    "sender": sender,
                },
            )
            saved_results.append(
                {
                    "filename": target_path.name,
                    "size": received,
                    "url": f"http://{self.local_ip}:{HTTP_PORT}/files/{quote(target_path.name)}",
                }
            )

        if not saved_results:
            return web.json_response({"status": "error", "message": "No file received"}, status=400)

        first = saved_results[0]
        return web.json_response(
            {
                "status": "ok",
                "filename": first["filename"],
                "size": first["size"],
                "url": first["url"],
                "files": saved_results,
            }
        )

    async def _handle_download(self, request: web.Request) -> web.StreamResponse:
        req_name = unquote(request.match_info["filename"])
        safe_name = sanitize_filename(req_name)

        file_path: Optional[Path] = None
        with self._served_lock:
            file_path = self._served_files.get(req_name) or self._served_files.get(safe_name)

        if file_path is None or not file_path.is_file():
            candidate = (self.downloads_dir / safe_name).resolve()
            if candidate.parent == self.downloads_dir.resolve() and candidate.is_file():
                file_path = candidate

        if file_path is None or not file_path.is_file():
            raise web.HTTPNotFound(text="File not found")

        file_size = file_path.stat().st_size
        start = 0
        end = file_size - 1
        status = 200

        range_header = request.headers.get("Range")
        if range_header and range_header.startswith("bytes="):
            spec = range_header[6:].strip()
            parts = spec.split("-", 1)
            try:
                if parts[0]:
                    start = int(parts[0])
                if len(parts) > 1 and parts[1]:
                    end = int(parts[1])
                if start < 0 or end >= file_size or start > end:
                    return web.Response(status=416, headers={"Content-Range": f"bytes */{file_size}"})
                status = 206
            except ValueError:
                start = 0
                end = file_size - 1

        content_length = max(0, end - start + 1)
        headers = {
            "Accept-Ranges": "bytes",
            "Content-Length": str(content_length),
            "Content-Disposition": f"attachment; filename*=UTF-8''{quote(file_path.name)}",
            "Content-Type": "application/octet-stream",
        }
        if status == 206:
            headers["Content-Range"] = f"bytes {start}-{end}/{file_size}"

        response = web.StreamResponse(status=status, headers=headers)
        await response.prepare(request)

        sent = 0
        last_emit = 0.0
        with open(file_path, "rb") as f:
            f.seek(start)
            remaining = content_length
            while remaining > 0:
                chunk = f.read(min(CHUNK_SIZE, remaining))
                if not chunk:
                    break
                await response.write(chunk)
                remaining -= len(chunk)
                sent += len(chunk)
                now = time.monotonic()
                if now - last_emit >= 0.08:
                    last_emit = now
                    self._emit(
                        "download_progress",
                        {"filename": req_name, "done": start + sent, "total": file_size},
                    )

        await response.write_eof()
        self._emit("download_progress", {"filename": req_name, "done": file_size, "total": file_size})
        return response

    def download_remote_file(
        self,
        url: str,
        filename: str,
        card_id: str,
        on_done: Optional[Callable[[Optional[Path], Optional[str]], None]] = None,
    ) -> None:
        """Download a remote file into Downloads\\WendyDrop asynchronously."""
        loop = self._loop
        if not loop or not loop.is_running():
            return

        async def _worker() -> None:
            target_path = unique_target_path(self.downloads_dir, filename)
            try:
                timeout = aiohttp.ClientTimeout(total=None, connect=10)
                async with aiohttp.ClientSession(timeout=timeout) as session:
                    async with session.get(url) as resp:
                        if resp.status >= 400:
                            raise RuntimeError(f"HTTP {resp.status}")
                        total = resp.content_length or 0
                        done = 0
                        last_emit = 0.0
                        with open(target_path, "wb") as f:
                            async for chunk in resp.content.iter_chunked(CHUNK_SIZE):
                                if not chunk:
                                    continue
                                f.write(chunk)
                                done += len(chunk)
                                now = time.monotonic()
                                if now - last_emit >= 0.08:
                                    last_emit = now
                                    self._emit(
                                        "transfer_progress",
                                        {"id": card_id, "done": done, "total": max(total, done)},
                                    )
                self._emit("remote_file_saved", {"id": card_id, "local_path": str(target_path), "size": done})
                if on_done:
                    on_done(target_path, None)
            except Exception as exc:
                if target_path.exists():
                    try:
                        target_path.unlink()
                    except OSError:
                        pass
                self._emit("remote_file_error", {"id": card_id, "error": str(exc)})
                if on_done:
                    on_done(None, str(exc))

        loop.call_soon_threadsafe(lambda: asyncio.create_task(_worker()))

    def fetch_remote_bytes(self, url: str, max_bytes: int, callback: Callable[[Optional[bytes]], None]) -> None:
        """Fetch small remote image bytes for thumbnail previews."""
        loop = self._loop
        if not loop or not loop.is_running():
            callback(None)
            return

        async def _worker() -> None:
            try:
                timeout = aiohttp.ClientTimeout(total=8, connect=4)
                async with aiohttp.ClientSession(timeout=timeout) as session:
                    async with session.get(url) as resp:
                        if resp.status >= 400:
                            callback(None)
                            return
                        if resp.content_length and resp.content_length > max_bytes:
                            callback(None)
                            return
                        buf = bytearray()
                        async for chunk in resp.content.iter_chunked(65536):
                            buf.extend(chunk)
                            if len(buf) > max_bytes:
                                callback(None)
                                return
                        callback(bytes(buf))
            except Exception:
                callback(None)

        loop.call_soon_threadsafe(lambda: asyncio.create_task(_worker()))
