# WendyDrop

Локальный Wi-Fi хаб и быстрый обмен сообщениями и файлами между **Android** и **Windows** без интернета.

## Возможности
- **Работа полностью в локальной сети (Wi-Fi / Точка доступа)** — без облачных серверов и ограничений на размер файлов.
- **Мгновенное подключение по QR-коду или 5-значному PIN** (UDP Broadcast маяк `45678` + `WENDYDROP_DISCOVER`).
- **Синхронизация истории чата** (`history_sync` по WebSocket при подключении).
- **Потоковая передача файлов** (`POST /upload` и `GET /files/{filename}` с поддержкой `Range`-запросов).
- **Единый чат Android ↔ Android ↔ Windows PC** с миниатюрами фото, быстрым открытием/установкой `.apk` и меню действий на карточках файлов.
- **Гибкая кастомизация интерфейса**: выбор фоновых изображений для экрана ожидания и чата, затемнение обоев, настройка цвета и прозрачности карточек/кнопок и цвета текста.

## Структура репозитория
- `android/` — исходный код Android-приложения на Kotlin + Jetpack Compose + Ktor + OkHttp (`minSdk 24`, `targetSdk 36`).
- `windows/` — исходный код десктопного клиента для Windows на Python (`PySide6`, `aiohttp`, `qrcode`, `Pillow`).

## Сборка из исходников

### Android
```bash
cd android
# Пропишите путь к Android SDK в local.properties: sdk.dir=...
./gradlew assembleDebug
```

### Windows
```powershell
cd windows
python -m venv venv
.\venv\Scripts\pip.exe install -r requirements.txt
python main.py
```

Для сборки автономного `.exe`:
```powershell
.\venv\Scripts\pyinstaller.exe --noconfirm --clean --onefile --windowed --name WendyDrop main.py
```
