from __future__ import annotations

import asyncio
import json
import os
import socket
import tempfile
import time
from pathlib import Path

import aiohttp
from PySide6.QtCore import Qt
from PySide6.QtTest import QTest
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
        assert info["deviceType"] == "windows"
        assert info["deviceName"] == server.pc_name
        assert len(info["pin"]) == 5 and info["pin"].isdigit()
        assert info["port"] == HTTP_PORT
        assert info["name"] == server.pc_name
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
    prev_appdata = os.environ.get("APPDATA")
    with tempfile.TemporaryDirectory() as tmp:
        os.environ["APPDATA"] = tmp
        try:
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
            assert not hasattr(win.waiting_page, "history_badge")
            assert win.waiting_page.nearby_panel.count_badge is None
            # Left-aligned header and aligned full-width subfolders
            assert win.waiting_page.logo_box.x() == win.waiting_page.nearby_panel.x()
            assert win.waiting_page.nearby_panel.x() == win.waiting_page.create_folder.x() == win.waiting_page.join_folder.x()
            assert (
                win.waiting_page.nearby_panel.width()
                == win.waiting_page.create_folder.width()
                == win.waiting_page.join_folder.width()
            )
            assert win.waiting_page.customize_btn.geometry().right() <= win.waiting_page.content.width() - 20
            # All 3 collapsible subfolders start collapsed and can expand + collapse back cleanly
            for folder in (win.waiting_page.nearby_panel, win.waiting_page.create_folder, win.waiting_page.join_folder):
                assert not folder.is_expanded
                assert not folder.content_container.isVisible()
                assert folder.content_container.maximumHeight() == 0
                QTest.mouseClick(
                    folder.header_btn,
                    Qt.MouseButton.LeftButton,
                    pos=folder.title_lbl.geometry().center(),
                )
                for _ in range(25):
                    app.processEvents()
                    time.sleep(0.02)
                assert folder.is_expanded and folder.content_container.isVisible()
                assert folder.content_container.maximumHeight() == 16777215
                QTest.mouseClick(
                    folder.header_btn,
                    Qt.MouseButton.LeftButton,
                    pos=folder.chevron_lbl.geometry().center(),
                )
                for _ in range(25):
                    app.processEvents()
                    time.sleep(0.02)
                assert not folder.is_expanded
                assert not folder.content_container.isVisible()
                assert folder.content_container.maximumHeight() == 0

            # Click directly on child title rect of "Создать сессию" header to expand & check chevron/buttons
            QTest.mouseClick(
                win.waiting_page.create_folder.header_btn,
                Qt.MouseButton.LeftButton,
                pos=win.waiting_page.create_folder.title_lbl.geometry().center(),
            )
            for _ in range(25):
                app.processEvents()
                time.sleep(0.02)
            assert win.waiting_page.create_folder.is_expanded
            assert win.waiting_page.create_folder.drawer.isVisible()
            assert win.waiting_page.create_folder.drawer.maximumHeight() == 16777215
            qr_geom_before = win.waiting_page.qr_label.geometry()
            regen_geom_before = win.waiting_page.regen_btn.geometry()
            old_pin = win.server.pin
            QTest.mouseClick(win.waiting_page.regen_btn, Qt.MouseButton.LeftButton)
            for _ in range(25):
                app.processEvents()
                time.sleep(0.02)
            assert win.server.pin != old_pin or len(win.server.pin) == 5
            assert win.waiting_page.pin_label.text() == win.server.pin
            assert win.waiting_page.qr_label.geometry() == qr_geom_before
            assert win.waiting_page.regen_btn.geometry() == regen_geom_before
            QTest.mouseClick(win.waiting_page.copy_btn, Qt.MouseButton.LeftButton)
            app.processEvents()
            assert QApplication.clipboard().text() == win.server.pin

            # Open "Создать сессию" -> "Запустить сессию" click transitions to chat_page, then return manually
            QTest.mouseClick(win.waiting_page.start_session_btn, Qt.MouseButton.LeftButton)
            for _ in range(30):
                app.processEvents()
                time.sleep(0.02)
            assert win.stack.currentWidget() is win.chat_page
            win._on_disconnect()
            for _ in range(30):
                app.processEvents()
                time.sleep(0.02)
            assert win.stack.currentWidget() is win.waiting_page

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
                        assert info["deviceType"] == "windows"
                        assert info["deviceName"] == win.server.pc_name
                        assert len(info["pin"]) == 5 and info["pin"].isdigit()
                        assert info["port"] == HTTP_PORT
                        assert info["name"] == win.server.pc_name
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
                            assert ws_msg["sender"] == win.server.pc_name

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

            # Peer disconnect must NOT kick user out of the open room; only status updates
            assert win.stack.currentWidget() is win.chat_page, "Expected user to stay in chat_page after peer disconnect"
            assert "Ожидание подключения" in win.chat_page.status_sub_label.text()
            assert win.chat_page.participants_btn.text() == "Онлайн: 1"
            print("Permanent room status update on peer disconnect OK")

            # Manual leave room returns to waiting_page
            win._on_disconnect()
            for _ in range(35):
                app.processEvents()
                time.sleep(0.02)
            assert win.stack.currentWidget() is win.waiting_page, "Expected waiting_page after manual disconnect"
            print("UI manual disconnect transition OK")

            # Verify nearby devices discovery dict, click anywhere on card (child label transparent to mouse), and join_peer_requested signal
            # Expand nearby_panel BEFORE device arrives, then receive beacon and click card at real viewport coords
            QTest.mouseClick(win.waiting_page.nearby_panel.header_btn, Qt.MouseButton.LeftButton)
            for _ in range(25):
                app.processEvents()
                time.sleep(0.02)
            win.server.handle_nearby_beacon_json(
                json.dumps(
                    {
                        "app": "WendyDrop",
                        "deviceName": "Богдан S22",
                        "deviceType": "android",
                        "ip": "192.168.0.155",
                        "port": 8080,
                        "pin": "54361",
                    }
                )
            )
            for _ in range(15):
                app.processEvents()
                time.sleep(0.02)
            assert any(d["ip"] == "192.168.0.155" for d in win.server.nearby_devices_snapshot())
            assert win.waiting_page.nearby_panel.drawer.isVisible()
            assert win.waiting_page.nearby_panel.drawer.maximumHeight() == 16777215
            card = next(c for c in win.waiting_page.nearby_panel._cards if c.device.get("ip") == "192.168.0.155")
            assert card.width() == win.waiting_page.nearby_panel.width()
            w_at = win.waiting_page.scroll.viewport().childAt(
                card.mapTo(win.waiting_page.scroll.viewport(), card.name_lbl.geometry().center())
            )
            assert w_at is card
            clicked_peers: list[tuple[str, int, str, str]] = []
            win.waiting_page.nearby_panel.connect_requested.connect(
                lambda ip, port, pin, name: clicked_peers.append((ip, port, pin, name))
            )
            QTest.mouseClick(card, Qt.MouseButton.LeftButton, pos=card.name_lbl.geometry().center())
            app.processEvents()
            assert clicked_peers == [("192.168.0.155", 8080, "54361", "Богдан S22")]
            assert win.waiting_page.nearby_panel.status_hint_lbl.isVisible()
            assert "Богдан S22" in win.waiting_page.nearby_panel.status_hint_lbl.text()
            print("NearbyDeviceCard click via child rect OK")

            # End-to-end test: real peer WS server -> click NearbyDeviceCard -> PC enters chat_page!
            peer_ready = threading.Event()
            peer_stop = threading.Event()
            peer_port_box: list[int] = []

            async def _run_mock_hub() -> None:
                from aiohttp import web as aio_web

                async def _ws_handler(request: aio_web.Request) -> aio_web.WebSocketResponse:
                    ws_srv = aio_web.WebSocketResponse()
                    await ws_srv.prepare(request)
                    await ws_srv.send_json({"type": "online_count", "count": 2})
                    await ws_srv.send_json(
                        {
                            "type": "history_sync",
                            "messages": [
                                {"type": "text", "id": "hub1", "sender": "HubPhone", "text": "Подключились!", "timestamp": 1700000020000}
                            ],
                        }
                    )
                    async for _ in ws_srv:
                        pass
                    return ws_srv

                peer_app = aio_web.Application()
                peer_app.router.add_get("/ws", _ws_handler)
                runner = aio_web.AppRunner(peer_app, access_log=None)
                await runner.setup()
                site = aio_web.TCPSite(runner, "127.0.0.2", 0)
                await site.start()
                port = site._server.sockets[0].getsockname()[1]  # type: ignore[union-attr]
                peer_port_box.append(port)
                peer_ready.set()
                while not peer_stop.is_set():
                    await asyncio.sleep(0.05)
                await runner.cleanup()

            t_hub = threading.Thread(target=lambda: asyncio.run(_run_mock_hub()), daemon=True)
            t_hub.start()
            assert peer_ready.wait(timeout=3.0)
            mock_port = peer_port_box[0]
            win.server.handle_nearby_beacon_json(
                json.dumps(
                    {
                        "app": "WendyDrop",
                        "deviceName": "MockHubPhone",
                        "deviceType": "android",
                        "ip": "127.0.0.2",
                        "port": mock_port,
                        "pin": "77889",
                    }
                )
            )
            for _ in range(15):
                app.processEvents()
                time.sleep(0.02)
            mock_card = next(c for c in win.waiting_page.nearby_panel._cards if c.device.get("pin") == "77889")
            QTest.mouseClick(mock_card, Qt.MouseButton.LeftButton, pos=mock_card.name_lbl.geometry().center())
            for _ in range(40):
                app.processEvents()
                time.sleep(0.02)
                if win.stack.currentWidget() is win.chat_page:
                    break
            assert win.stack.currentWidget() is win.chat_page, "Expected clicking NearbyDeviceCard to enter chat_page"
            assert win.chat_page.device_label.text() == "MockHubPhone"
            peer_stop.set()
            t_hub.join(timeout=3.0)
            win._on_disconnect()
            for _ in range(30):
                app.processEvents()
                time.sleep(0.02)
            assert win.stack.currentWidget() is win.waiting_page
            print("End-to-end NearbyDeviceCard click -> chat_page OK")

            # Verify find_nearby_by_pin matches active beacon and misses unknown PIN
            found_by_pin = win.server.find_nearby_by_pin("54361")
            assert found_by_pin is not None and found_by_pin["ip"] == "192.168.0.155"
            assert win.server.find_nearby_by_pin("99999") is None

            # Expand "Подключиться к комнате" via header click, verify 5-digit PIN join & error message on missing PIN
            QTest.mouseClick(win.waiting_page.join_folder.header_btn, Qt.MouseButton.LeftButton)
            for _ in range(25):
                app.processEvents()
                time.sleep(0.02)
            assert win.waiting_page.join_folder.drawer.isVisible()
            assert win.waiting_page.join_folder.drawer.maximumHeight() == 16777215
            joined_pins: list[str] = []
            win.waiting_page.join_pin_requested.connect(joined_pins.append)
            win.waiting_page.pin_join_edit.setText("20434")
            QTest.mouseClick(win.waiting_page.manual_join_btn, Qt.MouseButton.LeftButton)
            for _ in range(55):
                app.processEvents()
                time.sleep(0.02)
            assert "20434" in joined_pins
            assert "не найдена в Wi-Fi" in win.waiting_page.manual_error_lbl.text()
            print("JoinRoomFolder 5-digit PIN search & error feedback OK")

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
        finally:
            if prev_appdata is None:
                os.environ.pop("APPDATA", None)
            else:
                os.environ["APPDATA"] = prev_appdata


if __name__ == "__main__":
    test_network_detection()
    test_server_and_ui()
    print("ALL TESTS PASSED")
