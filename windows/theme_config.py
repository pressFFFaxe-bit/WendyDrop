from __future__ import annotations

import json
import os
import shutil
from dataclasses import asdict, dataclass
from pathlib import Path


def appdata_dir() -> Path:
    base = Path(os.environ.get("APPDATA") or (Path.home() / "AppData" / "Roaming"))
    target = base / "WendyDrop"
    target.mkdir(parents=True, exist_ok=True)
    return target


def config_path() -> Path:
    return appdata_dir() / "theme_config.json"


@dataclass
class ThemeConfig:
    waiting_bg_color: str = "#000000"
    waiting_bg_image: str = ""
    waiting_bg_dim: float = 0.35
    chat_bg_color: str = "#000000"
    chat_bg_image: str = ""
    chat_bg_dim: float = 0.45
    card_color: str = "#050505"
    card_alpha: float = 1.0
    text_color: str = "#FFFFFF"

    def clamped(self) -> "ThemeConfig":
        return ThemeConfig(
            waiting_bg_color=self.waiting_bg_color or "#000000",
            waiting_bg_image=self.waiting_bg_image or "",
            waiting_bg_dim=max(0.0, min(0.85, float(self.waiting_bg_dim))),
            chat_bg_color=self.chat_bg_color or "#000000",
            chat_bg_image=self.chat_bg_image or "",
            chat_bg_dim=max(0.0, min(0.85, float(self.chat_bg_dim))),
            card_color=self.card_color or "#050505",
            card_alpha=max(0.15, min(1.0, float(self.card_alpha))),
            text_color=self.text_color or "#FFFFFF",
        )


def hex_to_rgb(hex_color: str, fallback: tuple[int, int, int] = (5, 5, 5)) -> tuple[int, int, int]:
    cleaned = (hex_color or "").strip().lstrip("#")
    if len(cleaned) == 6:
        try:
            return int(cleaned[0:2], 16), int(cleaned[2:4], 16), int(cleaned[4:6], 16)
        except ValueError:
            pass
    return fallback


def hex_to_rgba(hex_color: str, alpha: float) -> str:
    r, g, b = hex_to_rgb(hex_color)
    a = max(0.0, min(1.0, float(alpha)))
    return f"rgba({r}, {g}, {b}, {a:.3f})"


def shift_rgb(hex_color: str, delta: int) -> str:
    r, g, b = hex_to_rgb(hex_color)
    nr = max(0, min(255, r + delta))
    ng = max(0, min(255, g + delta))
    nb = max(0, min(255, b + delta))
    return f"#{nr:02X}{ng:02X}{nb:02X}"


def copy_bg_image(src_file: str, slot: str) -> str:
    src = Path(src_file)
    if not src.is_file():
        return ""
    suffix = src.suffix.lower() if src.suffix else ".png"
    dst_dir = appdata_dir()
    for old in dst_dir.glob(f"bg_{slot}.*"):
        try:
            old.unlink()
        except OSError:
            pass
    dst = dst_dir / f"bg_{slot}{suffix}"
    shutil.copy2(src, dst)
    return str(dst)


def clear_bg_image(slot: str) -> None:
    dst_dir = appdata_dir()
    for old in dst_dir.glob(f"bg_{slot}.*"):
        try:
            old.unlink()
        except OSError:
            pass


def load_theme_config() -> ThemeConfig:
    path = config_path()
    if not path.is_file():
        return ThemeConfig()
    try:
        raw = json.loads(path.read_text(encoding="utf-8"))
        if not isinstance(raw, dict):
            return ThemeConfig()
        defaults = ThemeConfig()
        w_img = str(raw.get("waiting_bg_image") or "")
        if w_img and not Path(w_img).is_file():
            w_img = ""
        c_img = str(raw.get("chat_bg_image") or "")
        if c_img and not Path(c_img).is_file():
            c_img = ""
        return ThemeConfig(
            waiting_bg_color=str(raw.get("waiting_bg_color") or defaults.waiting_bg_color),
            waiting_bg_image=w_img,
            waiting_bg_dim=float(raw.get("waiting_bg_dim", defaults.waiting_bg_dim)),
            chat_bg_color=str(raw.get("chat_bg_color") or defaults.chat_bg_color),
            chat_bg_image=c_img,
            chat_bg_dim=float(raw.get("chat_bg_dim", defaults.chat_bg_dim)),
            card_color=str(raw.get("card_color") or defaults.card_color),
            card_alpha=float(raw.get("card_alpha", defaults.card_alpha)),
            text_color=str(raw.get("text_color") or defaults.text_color),
        ).clamped()
    except Exception:
        return ThemeConfig()


def save_theme_config(cfg: ThemeConfig) -> None:
    clean = cfg.clamped()
    path = config_path()
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(asdict(clean), ensure_ascii=False, indent=2), encoding="utf-8")


def reset_theme_config() -> ThemeConfig:
    clear_bg_image("waiting")
    clear_bg_image("chat")
    cfg = ThemeConfig()
    save_theme_config(cfg)
    return cfg
