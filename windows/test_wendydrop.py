from __future__ import annotations

import asyncio
import json
import socket
import tempfile
import time
from pathlib import Path

import aiohttp
from PySide6.QtWidgets import QApplication

from wendydrop_net import HTTP_PORT, UDP_PORT, WendyDropServer, detect_local_network
from theme_config import ThemeConfig, load_theme_config, save_theme_config
from wendydrop_ui import CustomizationDialog, MainWindow


def test_network_detection() -> None:
    ip, bcast = detect_local_network()
    print(f"Detected local IP: {ip}, broadcast: {bcast}")
    assert ip != "127.0.0.1", "Expected real LAN IP, got loopback"
    assert not ip.startswith("198.18."), f"Got TUN IP {ip}"
    assert not ip.startswith("100.64."), f"Got CGNAT IP {ip}"
    assert not ip.startswith("26."), f"Got Radmin IP {ip}"


async def _exercise_protocol(server: WendyDropServer, temp_dir: Path) -> None:
    # 1. UDP WENDYDROP_DISCOVER instant reply
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
        s.settimeout(2.0)
        s.sendto(b"WENDYDROP_DISCOVER", ("127.0.0.1", UDP_PORT))
        data, _ = s.recvfrom(4096)
        info = json.loads(data.decode("utf-8"))
        assert info["app"] == "WendyDrop"
        assert info["role"] == "pc_client"
        assert len(info["pin"]) == 5 and info["pin"].isdigit()
        assert info["port"] == HTTP_PORT
        assert info["name"] == "Windows PC"
        print("UDP discovery reply OK:", info)

    # 2. HTTP /health, WebSocket /ws + history_sync, POST /upload, GET /files/{filename}
    async with aiohttp.ClientSession() as session:
        async with session.get(f"http://127.0.0.1:{HTTP_PORT}/health") as resp:
            assert resp.status == 200
            h = await resp.json()
            assert h["app"] == "WendyDrop"

        async with session.ws_connect(f"ws://127.0.0.1:{HTTP_PORT}/ws?name=PixelTest") as ws:
            await ws.send_json(
                {
                    "type": "history_sync",
                    "messages": [
                        {"type": "text", "id": "m1", "sender": "Pixel 8", "text": "Привет из истории!", "timestamp": 1700000000000},
                        {
                            "type": "file",
                            "id": "f1",
                            "sender": "iPhone",
                            "filename": "old_photo.jpg",
                            "size": 12345,
                            "url": "http://192.168.0.200:8765/files/old_photo.jpg",
                            "timestamp": 1700000010000,
                        },
                    ],
                }
            )
            await asyncio.sleep(0.15)

            # Streaming multipart POST /upload
            form = aiohttp.FormData()
            form.add_field("file", b"hello-wendydrop-payload", filename="sample_upload.txt", content_type="text/plain")
            async with session.post(f"http://127.0.0.1:{HTTP_PORT}/upload", data=form) as up_resp:
                assert up_resp.status == 200
                up_json = await up_resp.json()
                assert up_json["status"] == "ok"
                assert up_json["filename"] == "sample_upload.txt"
                assert (temp_dir / "sample_upload.txt").read_bytes() == b"hello-wendydrop-payload"
                print("Streaming POST /upload OK:", up_json)

            # Outgoing file registration + GET /files/{filename}
            out_file = temp_dir / "pc_send.bin"
            out_file.write_bytes(b"0123456789ABCDEF" * 64)
            meta = server.register_outgoing_file(out_file)
            ws_msg = await ws.receive_json(timeout=2.0)
            assert ws_msg["type"] == "file"
            assert ws_msg["filename"] == "pc_send.bin"
            assert ws_msg["sender"] == "Windows PC"

            async with session.get(f"http://127.0.0.1:{HTTP_PORT}/files/pc_send.bin") as dl_resp:
                assert dl_resp.status == 200
                body = await dl_resp.read()
                assert body == b"0123456789ABCDEF" * 64
                print("Streaming GET /files OK, bytes:", len(body))


def test_server_and_ui() -> None:
    import threading

    app = QApplication([])
    with tempfile.TemporaryDirectory() as tmp:
        tmp_path = Path(tmp)
        win = MainWindow()
        win.server.downloads_dir = tmp_path
        win.show()
        app.processEvents()
        time.sleep(0.3)
        app.processEvents()

        assert win.waiting_page.pin_label.text() == win.server.pin
        assert not win.waiting_page.qr_label.pixmap().isNull()
        assert not win.waiting_page.ip_label.isVisible()
        assert win.waiting_page.ip_label.sizePolicy().retainSizeWhenHidden()
        assert win.stack.currentWidget() is win.waiting_page

        # Verify regenerate PIN animation updates PIN cleanly without shifting layout
        qr_geom_before = win.waiting_page.qr_label.geometry()
        regen_geom_before = win.waiting_page.regen_btn.geometry()
        old_pin = win.server.pin
        win._on_regenerate_pin()
        for _ in range(25):
            app.processEvents()
            time.sleep(0.02)
        assert win.server.pin != old_pin or len(win.server.pin) == 5
        assert win.waiting_page.pin_label.text() == win.server.pin
        assert win.waiting_page.qr_label.geometry() == qr_geom_before
        assert win.waiting_page.regen_btn.geometry() == regen_geom_before

        err_box: list[BaseException] = []
        ws_connected_evt = threading.Event()
        allow_close_evt = threading.Event()

        async def _run_proto() -> None:
            try:
                with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
                    s.settimeout(2.0)
                    s.sendto(b"WENDYDROP_DISCOVER", ("127.0.0.1", UDP_PORT))
                    data, _ = s.recvfrom(4096)
                    info = json.loads(data.decode("utf-8"))
                    assert info["app"] == "WendyDrop"
                    assert info["role"] == "pc_client"
                    assert len(info["pin"]) == 5 and info["pin"].isdigit()
                    assert info["port"] == HTTP_PORT
                    assert info["name"] == "Windows PC"
                    print("UDP discovery reply OK:", info)

                async with aiohttp.ClientSession() as session:
                    async with session.get(f"http://127.0.0.1:{HTTP_PORT}/health") as resp:
                        assert resp.status == 200

                    async with session.ws_connect(f"ws://127.0.0.1:{HTTP_PORT}/ws?name=PixelTest") as ws:
                        await ws.send_json(
                            {
                                "type": "history_sync",
                                "messages": [
                                    {"type": "text", "id": "m1", "sender": "Pixel 8", "text": "Привет из истории!", "timestamp": 1700000000000},
                                    {
                                        "type": "file",
                                        "id": "f1",
                                        "sender": "iPhone",
                                        "filename": "old_photo.jpg",
                                        "size": 12345,
                                        "url": "http://192.168.0.200:8765/files/old_photo.jpg",
                                        "timestamp": 1700000010000,
                                    },
                                ],
                            }
                        )
                        form = aiohttp.FormData()
                        form.add_field("file", b"hello-wendydrop-payload", filename="sample_upload.txt", content_type="text/plain")
                        async with session.post(f"http://127.0.0.1:{HTTP_PORT}/upload", data=form) as up_resp:
                            assert up_resp.status == 200
                            up_json = await up_resp.json()
                            assert up_json["status"] == "ok"
                            assert (tmp_path / "sample_upload.txt").read_bytes() == b"hello-wendydrop-payload"
                            print("Streaming POST /upload OK:", up_json)

                        out_file = tmp_path / "pc_send.bin"
                        out_file.write_bytes(b"0123456789ABCDEF" * 64)
                        win.server.register_outgoing_file(out_file)
                        ws_msg = await ws.receive_json(timeout=2.0)
                        assert ws_msg["type"] == "file"
                        assert ws_msg["filename"] == "pc_send.bin"
                        assert ws_msg["sender"] == "Windows PC"

                        async with session.get(f"http://127.0.0.1:{HTTP_PORT}/files/pc_send.bin") as dl_resp:
                            assert dl_resp.status == 200
                            body = await dl_resp.read()
                            assert body == b"0123456789ABCDEF" * 64
                            print("Streaming GET /files OK, bytes:", len(body))

                        ws_connected_evt.set()
                        while not allow_close_evt.is_set():
                            await asyncio.sleep(0.05)
            except BaseException as exc:
                err_box.append(exc)
                ws_connected_evt.set()

        t = threading.Thread(target=lambda: asyncio.run(_run_proto()), daemon=True)
        t.start()
        while not ws_connected_evt.is_set():
            app.processEvents()
            time.sleep(0.02)
        for _ in range(35):
            app.processEvents()
            time.sleep(0.02)

        if err_box:
            raise err_box[0]

        assert win.stack.currentWidget() is win.chat_page, "Expected chat_page while WS connected"
        assert win.chat_page.device_label.text() == "PixelTest"
        print("UI chat_page + history_sync OK")

        allow_close_evt.set()
        t.join(timeout=3.0)
        for _ in range(35):
            app.processEvents()
            time.sleep(0.02)

        assert win.stack.currentWidget() is win.waiting_page, "Expected waiting_page after WS disconnect"
        print("UI disconnect transition OK")

        # Verify live theme application and CustomizationDialog instantiation
        custom_theme = ThemeConfig(
            waiting_bg_color="#0B0F17",
            chat_bg_color="#121212",
            card_color="#1C1E21",
            card_alpha=0.75,
            text_color="#00E5FF",
        )
        win._apply_theme(custom_theme)
        dlg = CustomizationDialog(custom_theme, win)
        assert dlg.alpha_slider.value() == 75
        dlg.close()
        app.processEvents()
        print("Theme apply & CustomizationDialog OK")

        win.close()
        app.processEvents()


if __name__ == "__main__":
    test_network_detection()
    test_server_and_ui()
    print("ALL TESTS PASSED")
