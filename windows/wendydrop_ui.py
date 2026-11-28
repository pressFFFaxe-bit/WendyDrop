from __future__ import annotations

import os
import subprocess
import time
import uuid
from datetime import datetime
from pathlib import Path
from typing import Any, Optional

import qrcode
from PIL import Image, ImageDraw
from PySide6.QtCore import (
    QAbstractAnimation,
    QBuffer,
    QEasingCurve,
    QIODevice,
    QObject,
    QPoint,
    QPropertyAnimation,
    QRect,
    Qt,
    QTimer,
    Signal,
    Slot,
)
from PySide6.QtGui import (
    QColor,
    QDragEnterEvent,
    QDropEvent,
    QIcon,
    QImage,
    QKeyEvent,
    QPainter,
    QPaintEvent,
    QPixmap,
)
from PySide6.QtWidgets import (
    QApplication,
    QColorDialog,
    QDialog,
    QFileDialog,
    QFrame,
    QGraphicsOpacityEffect,
    QHBoxLayout,
    QLabel,
    QMainWindow,
    QMenu,
    QPlainTextEdit,
    QProgressBar,
    QPushButton,
    QScrollArea,
    QSizePolicy,
    QSlider,
    QStackedWidget,
    QVBoxLayout,
    QWidget,
)

from theme_config import (
    ThemeConfig,
    clear_bg_image,
    copy_bg_image,
    hex_to_rgb,
    hex_to_rgba,
    load_theme_config,
    reset_theme_config,
    save_theme_config,
    shift_rgb,
)
from wendydrop_net import HTTP_PORT, WendyDropServer


BG_COLOR = "#000000"
CARD_COLOR = "#050505"
CARD_BORDER = "#1F1F1F"
ACCENT_COLOR = "#FFFFFF"
TEXT_PRIMARY = "#FFFFFF"
TEXT_SECONDARY = "#8E8E93"
IMAGE_EXTS = {".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp"}

ANIM_DURATION_MS = 220


def format_size(size_bytes: int) -> str:
    if size_bytes <= 0:
        return "0 Б"
    units = ("Б", "КБ", "МБ", "ГБ", "ТБ")
    val = float(size_bytes)
    for unit in units:
        if val < 1024.0 or unit == units[-1]:
            if unit == "Б":
                return f"{int(val)} {unit}"
            return f"{val:.1f} {unit}"
        val /= 1024.0
    return f"{size_bytes} Б"


def format_time(ts: Any) -> str:
    try:
        num = float(ts)
        if num > 1e12:
            num /= 1000.0
        if num > 0:
            return datetime.fromtimestamp(num).strftime("%H:%M")
    except (TypeError, ValueError, OSError):
        pass
    return datetime.now().strftime("%H:%M")


def make_qr_pixmap(payload: str, size: int = 232) -> QPixmap:
    """Render a crisp pure-black QR code on a padded pure-white rounded card."""
    qr = qrcode.QRCode(
        version=None,
        error_correction=qrcode.constants.ERROR_CORRECT_M,
        box_size=10,
        border=2,
    )
    qr.add_data(payload)
    qr.make(fit=True)
    qr_img = qr.make_image(fill_color="#000000", back_color="#FFFFFF").convert("RGBA")
    qr_img = qr_img.resize((size - 24, size - 24), Image.Resampling.NEAREST)

    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(canvas)
    draw.rounded_rectangle([(0, 0), (size - 1, size - 1)], radius=18, fill="#FFFFFF")
    canvas.paste(qr_img, (12, 12), qr_img)

    buf = QBuffer()
    buf.open(QIODevice.OpenModeFlag.WriteOnly)
    canvas.save(buf, format="PNG")
    qimg = QImage.fromData(bytes(buf.data()), "PNG")
    return QPixmap.fromImage(qimg)


def create_app_icon() -> QIcon:
    """Generate a minimalist pure monochrome WendyDrop icon programmatically."""
    size = 128
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([(4, 4), (size - 5, size - 5)], radius=28, fill="#050505", outline="#FFFFFF", width=5)
    draw.polygon([(64, 24), (96, 70), (64, 102), (32, 70)], fill="#FFFFFF")
    draw.ellipse([(48, 56), (80, 88)], fill="#000000")

    buf = QBuffer()
    buf.open(QIODevice.OpenModeFlag.WriteOnly)
    img.save(buf, format="PNG")
    qimg = QImage.fromData(bytes(buf.data()), "PNG")
    return QIcon(QPixmap.fromImage(qimg))


def open_local_file(path: Path) -> None:
    if path.exists():
        os.startfile(str(path))  # type: ignore[attr-defined]


def show_in_folder(path: Path) -> None:
    if path.exists():
        subprocess.Popen(["explorer", "/select,", str(path)])


def animate_widget_fade_in(
    widget: QWidget,
    duration_ms: int = ANIM_DURATION_MS,
    start_opacity: float = 0.0,
    clear_effect_on_finish: bool = True,
) -> QPropertyAnimation:
    """Fade a widget in smoothly and optionally remove the effect after completion."""
    effect = QGraphicsOpacityEffect(widget)
    effect.setOpacity(start_opacity)
    widget.setGraphicsEffect(effect)

    anim = QPropertyAnimation(effect, b"opacity", widget)
    anim.setDuration(duration_ms)
    anim.setStartValue(start_opacity)
    anim.setEndValue(1.0)
    anim.setEasingCurve(QEasingCurve.Type.OutCubic)

    def _cleanup() -> None:
        if clear_effect_on_finish and widget.graphicsEffect() is effect:
            widget.setGraphicsEffect(None)

    anim.finished.connect(_cleanup)
    widget._fade_anim = anim  # type: ignore[attr-defined]
    anim.start(QAbstractAnimation.DeletionPolicy.DeleteWhenStopped)
    return anim


def _paint_background(widget: QWidget, bg_color: str, bg_pixmap: Optional[QPixmap], dim: float) -> None:
    painter = QPainter(widget)
    painter.setRenderHint(QPainter.RenderHint.SmoothPixmapTransform, True)
    rect = widget.rect()
    painter.fillRect(rect, QColor(bg_color))
    if bg_pixmap is not None and not bg_pixmap.isNull() and rect.width() > 0 and rect.height() > 0:
        scaled = bg_pixmap.scaled(
            rect.size(),
            Qt.AspectRatioMode.KeepAspectRatioByExpanding,
            Qt.TransformationMode.SmoothTransformation,
        )
        sx = max(0, (scaled.width() - rect.width()) // 2)
        sy = max(0, (scaled.height() - rect.height()) // 2)
        painter.drawPixmap(rect, scaled, QRect(sx, sy, rect.width(), rect.height()))
        if dim > 0.0:
            painter.fillRect(rect, QColor(0, 0, 0, int(max(0.0, min(0.85, dim)) * 255)))


def _sub_text_rgba(text_color: str) -> str:
    if text_color.upper() == "#FFFFFF":
        return "#8E8E93"
    return hex_to_rgba(text_color, 0.72)


def _elevated_card_rgba(card_color: str, alpha: float) -> str:
    r, g, b = hex_to_rgb(card_color)
    delta = 14 if (r + g + b) < 380 else -18
    return hex_to_rgba(shift_rgb(card_color, delta), alpha)


def _border_rgba(text_color: str, strong: bool = False) -> str:
    return hex_to_rgba(text_color, 0.28 if strong else 0.16)


class ServerBridge(QObject):
    event_received = Signal(str, object)
    remote_bytes_ready = Signal(str, object)


class WaitingPage(QWidget):
    regenerate_requested = Signal()
    customize_requested = Signal()

    def __init__(self, parent: Optional[QWidget] = None):
        super().__init__(parent)
        self._current_pin = ""
        self._qr_anim: Optional[QPropertyAnimation] = None
        self._pin_anim: Optional[QPropertyAnimation] = None
        self._bg_color = BG_COLOR
        self._bg_pixmap: Optional[QPixmap] = None
        self._bg_image_path = ""
        self._bg_dim = 0.35

        root = QVBoxLayout(self)
        root.setContentsMargins(32, 28, 32, 28)
        root.setSpacing(14)

        root.addStretch(1)

        # Header
        self.title_label = QLabel("WendyDrop")
        self.title_label.setAlignment(Qt.AlignmentFlag.AlignCenter)
        root.addWidget(self.title_label)

        self.status_label = QLabel("Ожидание подключения главного телефона по Wi-Fi...")
        self.status_label.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.status_label.setWordWrap(True)
        root.addWidget(self.status_label)

        root.addSpacing(8)

        # Center Card
        self.card = QFrame()
        self.card.setObjectName("WaitingCard")
        self.card.setMaximumWidth(420)
        card_layout = QVBoxLayout(self.card)
        card_layout.setContentsMargins(28, 28, 28, 24)
        card_layout.setSpacing(16)
        card_layout.setAlignment(Qt.AlignmentFlag.AlignCenter)

        self.qr_label = QLabel()
        self.qr_label.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.qr_label.setFixedSize(236, 236)
        card_layout.addWidget(self.qr_label, 0, Qt.AlignmentFlag.AlignCenter)

        self.pin_caption = QLabel("PIN-КОД ПОДКЛЮЧЕНИЯ")
        self.pin_caption.setAlignment(Qt.AlignmentFlag.AlignCenter)
        card_layout.addWidget(self.pin_caption)

        pin_row = QHBoxLayout()
        pin_row.setSpacing(12)
        pin_row.setAlignment(Qt.AlignmentFlag.AlignCenter)

        self.pin_label = QLabel("00000")
        self.pin_label.setTextInteractionFlags(Qt.TextInteractionFlag.TextSelectableByMouse)
        pin_row.addWidget(self.pin_label)

        self.copy_btn = QPushButton("Копировать")
        self.copy_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.copy_btn.clicked.connect(self._copy_pin)
        pin_row.addWidget(self.copy_btn)
        card_layout.addLayout(pin_row)

        # Hidden IP badge that retains exact layout height so nothing shifts
        self.ip_label = QLabel("Локальный IP: 0.0.0.0:8765")
        self.ip_label.setAlignment(Qt.AlignmentFlag.AlignCenter)
        ip_sp = self.ip_label.sizePolicy()
        ip_sp.setRetainSizeWhenHidden(True)
        self.ip_label.setSizePolicy(ip_sp)
        self.ip_label.setAttribute(Qt.WidgetAttribute.WA_TransparentForMouseEvents, True)
        self.ip_label.setVisible(False)
        card_layout.addWidget(self.ip_label)

        self.regen_btn = QPushButton("Сгенерировать новый код")
        self.regen_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.regen_btn.clicked.connect(self.regenerate_requested.emit)
        card_layout.addWidget(self.regen_btn)

        card_wrap = QHBoxLayout()
        card_wrap.addStretch(1)
        card_wrap.addWidget(self.card)
        card_wrap.addStretch(1)
        root.addLayout(card_wrap)

        self.hint_label = QLabel("Сканируйте QR-код в WendyDrop на телефоне или введите 5-значный PIN")
        self.hint_label.setAlignment(Qt.AlignmentFlag.AlignCenter)
        root.addWidget(self.hint_label)

        root.addStretch(1)

        # Top-right customization button (floating so centered layout stays unshifted)
        self.customize_btn = QPushButton("⚙", self)
        self.customize_btn.setToolTip("Кастомизация")
        self.customize_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.customize_btn.setFixedSize(40, 40)
        self.customize_btn.clicked.connect(self.customize_requested.emit)
        self.customize_btn.raise_()

        self.apply_theme(ThemeConfig())

    def resizeEvent(self, event: Any) -> None:
        super().resizeEvent(event)
        self.customize_btn.move(self.width() - self.customize_btn.width() - 18, 16)

    def paintEvent(self, event: QPaintEvent) -> None:
        _paint_background(self, self._bg_color, self._bg_pixmap, self._bg_dim)

    def apply_theme(self, cfg: ThemeConfig) -> None:
        self._bg_color = cfg.waiting_bg_color
        self._bg_dim = cfg.waiting_bg_dim
        if cfg.waiting_bg_image != self._bg_image_path:
            self._bg_image_path = cfg.waiting_bg_image
            self._bg_pixmap = QPixmap(cfg.waiting_bg_image) if cfg.waiting_bg_image else None

        tc = cfg.text_color
        sub = _sub_text_rgba(tc)
        card_rgba = hex_to_rgba(cfg.card_color, cfg.card_alpha)
        btn_rgba = _elevated_card_rgba(cfg.card_color, cfg.card_alpha)
        btn_hover = _elevated_card_rgba(cfg.card_color, min(1.0, cfg.card_alpha + 0.12))
        border_col = _border_rgba(tc, strong=False)
        border_strong = _border_rgba(tc, strong=True)

        self.title_label.setStyleSheet(
            f"font-size: 30px; font-weight: 700; color: {tc}; letter-spacing: 0.5px; background: transparent;"
        )
        self.status_label.setStyleSheet(f"font-size: 14px; color: {sub}; background: transparent;")
        self.hint_label.setStyleSheet(f"font-size: 12px; color: {sub}; background: transparent;")
        self.card.setStyleSheet(
            f"""
            QFrame#WaitingCard {{
                background-color: {card_rgba};
                border: 1px solid {border_col};
                border-radius: 20px;
            }}
            """
        )
        self.pin_caption.setStyleSheet(
            f"font-size: 11px; font-weight: 600; color: {sub}; letter-spacing: 1.4px; background: transparent;"
        )
        self.pin_label.setStyleSheet(
            f"font-family: 'Consolas', 'Cascadia Mono', monospace; font-size: 36px; font-weight: 700; "
            f"color: {tc}; letter-spacing: 6px; background: transparent;"
        )
        self.ip_label.setStyleSheet(
            f"font-size: 13px; color: {sub}; background-color: {btn_rgba}; border-radius: 8px; padding: 6px 12px;"
        )
        self.copy_btn.setStyleSheet(
            f"""
            QPushButton {{
                background-color: {btn_rgba};
                color: {tc};
                border: 1px solid {border_col};
                border-radius: 10px;
                padding: 8px 14px;
                font-size: 13px;
                font-weight: 600;
            }}
            QPushButton:hover {{
                background-color: {btn_hover};
                border-color: {tc};
            }}
            """
        )
        self.regen_btn.setStyleSheet(
            f"""
            QPushButton {{
                background-color: {btn_rgba};
                color: {tc};
                border: 1px solid {border_strong};
                border-radius: 12px;
                padding: 10px 18px;
                font-size: 13px;
                font-weight: 600;
            }}
            QPushButton:hover {{
                background-color: {btn_hover};
                border-color: {tc};
            }}
            """
        )
        self.customize_btn.setStyleSheet(
            f"""
            QPushButton {{
                background-color: {btn_rgba};
                color: {tc};
                border: 1px solid {border_strong};
                border-radius: 12px;
                font-size: 17px;
            }}
            QPushButton:hover {{
                background-color: {btn_hover};
                border-color: {tc};
            }}
            """
        )
        self.update()

    def update_connection_info(self, ip: str, port: int, pin: str, animate: bool = False) -> None:
        self._current_pin = pin
        qr_payload = f"WENDYDROP_PC:{ip}:{port}:{pin}"
        new_qr = make_qr_pixmap(qr_payload, size=232)

        def _apply() -> None:
            self.pin_label.setText(pin)
            self.ip_label.setText(f"Локальный IP: {ip}:{port}")
            self.qr_label.setPixmap(new_qr)
            self.qr_label.setToolTip(qr_payload)

        if not animate:
            _apply()
            return

        self._fade_refresh_target(self.qr_label, "_qr_anim", _apply)
        self._fade_refresh_target(self.pin_label, "_pin_anim", None)

    def _fade_refresh_target(self, target: QWidget, attr_name: str, on_midway: Any) -> None:
        prev = getattr(self, attr_name, None)
        if prev is not None:
            try:
                prev.stop()
            except RuntimeError:
                pass

        effect = QGraphicsOpacityEffect(target)
        effect.setOpacity(1.0)
        target.setGraphicsEffect(effect)

        fade_out = QPropertyAnimation(effect, b"opacity", target)
        fade_out.setDuration(110)
        fade_out.setStartValue(1.0)
        fade_out.setEndValue(0.15)
        fade_out.setEasingCurve(QEasingCurve.Type.OutCubic)

        def _after_out() -> None:
            if on_midway is not None:
                on_midway()
            fade_in = QPropertyAnimation(effect, b"opacity", target)
            fade_in.setDuration(ANIM_DURATION_MS)
            fade_in.setStartValue(0.15)
            fade_in.setEndValue(1.0)
            fade_in.setEasingCurve(QEasingCurve.Type.OutCubic)

            def _clean() -> None:
                if target.graphicsEffect() is effect:
                    target.setGraphicsEffect(None)

            fade_in.finished.connect(_clean)
            setattr(self, attr_name, fade_in)
            fade_in.start(QAbstractAnimation.DeletionPolicy.DeleteWhenStopped)

        fade_out.finished.connect(_after_out)
        setattr(self, attr_name, fade_out)
        fade_out.start(QAbstractAnimation.DeletionPolicy.DeleteWhenStopped)

    def _copy_pin(self) -> None:
        if not self._current_pin:
            return
        QApplication.clipboard().setText(self._current_pin)
        self.copy_btn.setText("Скопировано!")
        QTimer.singleShot(1500, lambda: self.copy_btn.setText("Копировать"))


class TextBubbleWidget(QFrame):
    def __init__(
        self,
        sender: str,
        text: str,
        timestamp: str,
        is_self: bool,
        theme: ThemeConfig,
        parent: Optional[QWidget] = None,
    ):
        super().__init__(parent)
        self.setStyleSheet("background: transparent; border: none;")
        self.is_self = is_self
        outer = QHBoxLayout(self)
        outer.setContentsMargins(0, 2, 0, 2)

        self.bubble = QFrame()
        self.bubble.setMaximumWidth(460)
        self.bubble.setSizePolicy(QSizePolicy.Policy.Maximum, QSizePolicy.Policy.Minimum)

        b_layout = QVBoxLayout(self.bubble)
        b_layout.setContentsMargins(14, 10, 14, 9)
        b_layout.setSpacing(4)

        self.sender_lbl: Optional[QLabel] = None
        if not is_self:
            self.sender_lbl = QLabel(sender)
            b_layout.addWidget(self.sender_lbl)

        self.msg_lbl = QLabel(text)
        self.msg_lbl.setWordWrap(True)
        self.msg_lbl.setTextInteractionFlags(Qt.TextInteractionFlag.TextSelectableByMouse)
        b_layout.addWidget(self.msg_lbl)

        self.time_lbl = QLabel(timestamp)
        self.time_lbl.setAlignment(Qt.AlignmentFlag.AlignRight)
        b_layout.addWidget(self.time_lbl)

        if is_self:
            outer.addStretch(1)
            outer.addWidget(self.bubble)
        else:
            outer.addWidget(self.bubble)
            outer.addStretch(1)

        self.apply_theme(theme)

    def apply_theme(self, cfg: ThemeConfig) -> None:
        tc = cfg.text_color
        sub = _sub_text_rgba(tc)
        bg = _elevated_card_rgba(cfg.card_color, cfg.card_alpha) if self.is_self else hex_to_rgba(cfg.card_color, cfg.card_alpha)
        border = _border_rgba(tc, strong=self.is_self)
        self.bubble.setStyleSheet(
            f"""
            QFrame {{
                background-color: {bg};
                border: 1px solid {border};
                border-radius: 16px;
            }}
            """
        )
        if self.sender_lbl is not None:
            self.sender_lbl.setStyleSheet(f"font-size: 11px; font-weight: 700; color: {tc}; border: none; background: transparent;")
        self.msg_lbl.setStyleSheet(f"font-size: 14px; color: {tc}; border: none; background: transparent; line-height: 1.35;")
        self.time_lbl.setStyleSheet(f"font-size: 10px; color: {sub}; border: none; background: transparent;")


class FileCardWidget(QFrame):
    download_requested = Signal(str, str, str)

    def __init__(
        self,
        card_id: str,
        sender: str,
        filename: str,
        size_bytes: int,
        timestamp: str,
        is_self: bool,
        theme: ThemeConfig,
        local_path: Optional[Path] = None,
        remote_url: str = "",
        in_progress: bool = False,
        parent: Optional[QWidget] = None,
    ):
        super().__init__(parent)
        self.setStyleSheet("background: transparent; border: none;")
        self.card_id = card_id
        self.filename = filename
        self.size_bytes = size_bytes
        self.is_self = is_self
        self.local_path = local_path
        self.remote_url = remote_url

        outer = QHBoxLayout(self)
        outer.setContentsMargins(0, 3, 0, 3)

        self.card = QFrame()
        self.card.setMaximumWidth(400)
        self.card.setMinimumWidth(270)
        self.card.setCursor(Qt.CursorShape.PointingHandCursor)

        layout = QVBoxLayout(self.card)
        layout.setContentsMargins(14, 12, 14, 12)
        layout.setSpacing(8)

        self.sender_lbl: Optional[QLabel] = None
        if not is_self:
            self.sender_lbl = QLabel(sender)
            layout.addWidget(self.sender_lbl)

        self.thumb_label = QLabel()
        self.thumb_label.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.thumb_label.setVisible(False)
        self.thumb_label.setStyleSheet("border: none; border-radius: 10px; background-color: #000000;")
        layout.addWidget(self.thumb_label)

        info_row = QHBoxLayout()
        info_row.setSpacing(10)

        ext = Path(filename).suffix.lstrip(".").upper()[:4] or "FILE"
        self.badge = QLabel(ext)
        self.badge.setFixedSize(44, 44)
        self.badge.setAlignment(Qt.AlignmentFlag.AlignCenter)
        info_row.addWidget(self.badge)

        text_col = QVBoxLayout()
        text_col.setSpacing(2)
        self.name_label = QLabel(filename)
        self.name_label.setToolTip(filename)
        self.name_label.setWordWrap(True)
        text_col.addWidget(self.name_label)

        self.meta_label = QLabel(f"{format_size(size_bytes)}  •  {timestamp}")
        text_col.addWidget(self.meta_label)
        info_row.addLayout(text_col, 1)
        layout.addLayout(info_row)

        self.progress = QProgressBar()
        self.progress.setFixedHeight(6)
        self.progress.setTextVisible(False)
        self.progress.setRange(0, 100)
        self.progress.setValue(0 if in_progress else 100)
        self.progress.setVisible(in_progress)
        layout.addWidget(self.progress)

        btn_row = QHBoxLayout()
        btn_row.setSpacing(8)

        self.open_btn = QPushButton("Открыть")
        self.open_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.open_btn.clicked.connect(self._on_primary_action)
        btn_row.addWidget(self.open_btn)

        self.folder_btn = QPushButton("Показать в папке")
        self.folder_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.folder_btn.clicked.connect(self._on_show_folder)
        btn_row.addWidget(self.folder_btn)

        btn_row.addStretch(1)
        layout.addLayout(btn_row)

        self.card.mousePressEvent = self._on_card_click  # type: ignore[method-assign]

        if is_self:
            outer.addStretch(1)
            outer.addWidget(self.card)
        else:
            outer.addWidget(self.card)
            outer.addStretch(1)

        self._refresh_buttons()
        self.apply_theme(theme)
        if self.local_path and self.local_path.exists():
            self._load_local_thumbnail()

    def apply_theme(self, cfg: ThemeConfig) -> None:
        tc = cfg.text_color
        sub = _sub_text_rgba(tc)
        bg = _elevated_card_rgba(cfg.card_color, cfg.card_alpha) if self.is_self else hex_to_rgba(cfg.card_color, cfg.card_alpha)
        btn_bg = _elevated_card_rgba(cfg.card_color, min(1.0, cfg.card_alpha + 0.05))
        btn_hover = _elevated_card_rgba(cfg.card_color, min(1.0, cfg.card_alpha + 0.16))
        border = _border_rgba(tc, strong=self.is_self)
        border_subtle = _border_rgba(tc, strong=False)

        self.card.setStyleSheet(
            f"""
            QFrame {{
                background-color: {bg};
                border: 1px solid {border};
                border-radius: 16px;
            }}
            """
        )
        if self.sender_lbl is not None:
            self.sender_lbl.setStyleSheet(f"font-size: 11px; font-weight: 700; color: {tc}; border: none; background: transparent;")
        self.badge.setStyleSheet(
            f"""
            QLabel {{
                background-color: {btn_bg};
                color: {tc};
                border: 1px solid {border};
                border-radius: 11px;
                font-size: 11px;
                font-weight: 700;
            }}
            """
        )
        self.name_label.setStyleSheet(f"font-size: 13px; font-weight: 600; color: {tc}; border: none; background: transparent;")
        self.meta_label.setStyleSheet(f"font-size: 11px; color: {sub}; border: none; background: transparent;")
        self.progress.setStyleSheet(
            f"""
            QProgressBar {{
                background-color: rgba(0, 0, 0, 0.35);
                border: none;
                border-radius: 3px;
            }}
            QProgressBar::chunk {{
                background-color: {tc};
                border-radius: 3px;
            }}
            """
        )
        btn_style = f"""
            QPushButton {{
                background-color: {btn_bg};
                color: {tc};
                border: 1px solid {border_subtle};
                border-radius: 9px;
                padding: 6px 12px;
                font-size: 12px;
                font-weight: 600;
            }}
            QPushButton:hover {{
                background-color: {btn_hover};
                border-color: {tc};
            }}
        """
        self.open_btn.setStyleSheet(btn_style)
        self.folder_btn.setStyleSheet(btn_style)

    def _is_image(self) -> bool:
        return Path(self.filename).suffix.lower() in IMAGE_EXTS

    def _load_local_thumbnail(self) -> None:
        if not self.local_path or not self.local_path.exists() or not self._is_image():
            return
        pix = QPixmap(str(self.local_path))
        if not pix.isNull():
            scaled = pix.scaled(320, 190, Qt.AspectRatioMode.KeepAspectRatio, Qt.TransformationMode.SmoothTransformation)
            self.thumb_label.setPixmap(scaled)
            self.thumb_label.setVisible(True)

    def set_thumbnail_bytes(self, data: bytes) -> None:
        if not data or not self._is_image():
            return
        pix = QPixmap()
        if pix.loadFromData(data):
            scaled = pix.scaled(320, 190, Qt.AspectRatioMode.KeepAspectRatio, Qt.TransformationMode.SmoothTransformation)
            self.thumb_label.setPixmap(scaled)
            self.thumb_label.setVisible(True)

    def set_progress(self, done: int, total: int) -> None:
        self.progress.setVisible(True)
        if total > 0:
            pct = max(0, min(100, int(done * 100 / total)))
            self.progress.setRange(0, 100)
            self.progress.setValue(pct)
            self.meta_label.setText(f"{format_size(done)} / {format_size(total)}")
        else:
            self.progress.setRange(0, 0)
            self.meta_label.setText(f"{format_size(done)}")

    def mark_complete(self, local_path: Optional[Path] = None, size_bytes: Optional[int] = None) -> None:
        if local_path is not None:
            self.local_path = local_path
        if size_bytes is not None:
            self.size_bytes = size_bytes
        self.progress.setRange(0, 100)
        self.progress.setValue(100)
        self.progress.setVisible(False)
        self.meta_label.setText(f"{format_size(self.size_bytes)}  •  {datetime.now().strftime('%H:%M')}")
        self._refresh_buttons()
        if self.local_path and self.local_path.exists():
            self._load_local_thumbnail()

    def mark_error(self, error_text: str) -> None:
        self.progress.setVisible(False)
        self.meta_label.setText(f"Ошибка: {error_text}")
        self._refresh_buttons()

    def _refresh_buttons(self) -> None:
        has_local = self.local_path is not None and self.local_path.exists()
        if has_local:
            self.open_btn.setText("Открыть")
            self.open_btn.setEnabled(True)
            self.folder_btn.setVisible(True)
        elif self.remote_url:
            self.open_btn.setText("Скачать")
            self.open_btn.setEnabled(True)
            self.folder_btn.setVisible(False)
        else:
            self.open_btn.setText("Загрузка...")
            self.open_btn.setEnabled(False)
            self.folder_btn.setVisible(False)

    def _on_card_click(self, event: Any) -> None:
        if event.button() == Qt.MouseButton.LeftButton:
            self._on_primary_action()

    def _on_primary_action(self) -> None:
        if self.local_path and self.local_path.exists():
            open_local_file(self.local_path)
        elif self.remote_url:
            self.open_btn.setEnabled(False)
            self.open_btn.setText("Скачивание...")
            self.progress.setVisible(True)
            self.progress.setValue(0)
            self.download_requested.emit(self.card_id, self.remote_url, self.filename)

    def _on_show_folder(self) -> None:
        if self.local_path and self.local_path.exists():
            show_in_folder(self.local_path)


class ChatInputEdit(QPlainTextEdit):
    send_pressed = Signal()

    def __init__(self, parent: Optional[QWidget] = None):
        super().__init__(parent)
        self.setPlaceholderText("Напишите сообщение... (Enter — отправить, Shift+Enter — новая строка)")
        self.setFixedHeight(44)
        self.textChanged.connect(self._adjust_height)

    def _adjust_height(self) -> None:
        doc_height = int(self.document().size().height()) + 16
        self.setFixedHeight(max(44, min(116, doc_height)))

    def keyPressEvent(self, event: QKeyEvent) -> None:
        if event.key() in (Qt.Key.Key_Return, Qt.Key.Key_Enter) and not (
            event.modifiers() & Qt.KeyboardModifier.ShiftModifier
        ):
            self.send_pressed.emit()
            return
        super().keyPressEvent(event)


class ChatPage(QWidget):
    disconnect_requested = Signal()
    customize_requested = Signal()
    send_text_requested = Signal(str)
    attach_files_requested = Signal(list)
    download_remote_requested = Signal(str, str, str)

    def __init__(self, parent: Optional[QWidget] = None):
        super().__init__(parent)
        self._theme = ThemeConfig()
        self._bg_color = BG_COLOR
        self._bg_pixmap: Optional[QPixmap] = None
        self._bg_image_path = ""
        self._bg_dim = 0.45

        self._participants: list[dict[str, Any]] = []
        self._cards_by_id: dict[str, FileCardWidget] = {}
        self._cards_by_filename: dict[str, FileCardWidget] = {}
        self._bubbles: list[TextBubbleWidget] = []
        self._seen_message_ids: set[str] = set()
        self._recent_uploads: dict[str, tuple[str, float]] = {}

        root = QVBoxLayout(self)
        root.setContentsMargins(0, 0, 0, 0)
        root.setSpacing(0)

        # Header
        self.header = QFrame()
        h_layout = QHBoxLayout(self.header)
        h_layout.setContentsMargins(20, 14, 20, 14)
        h_layout.setSpacing(10)

        self.status_dot = QLabel("●")
        h_layout.addWidget(self.status_dot)

        title_col = QVBoxLayout()
        title_col.setSpacing(1)
        self.device_label = QLabel("Главный телефон")
        title_col.addWidget(self.device_label)

        self.status_sub_label = QLabel("Подключено")
        title_col.addWidget(self.status_sub_label)
        h_layout.addLayout(title_col)

        h_layout.addStretch(1)

        self.participants_btn = QPushButton("Онлайн: 2")
        self.participants_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.participants_btn.clicked.connect(self._show_participants_menu)
        h_layout.addWidget(self.participants_btn)

        self.customize_btn = QPushButton("⚙")
        self.customize_btn.setToolTip("Кастомизация")
        self.customize_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.customize_btn.setFixedSize(36, 34)
        self.customize_btn.clicked.connect(self.customize_requested.emit)
        h_layout.addWidget(self.customize_btn)

        self.disconnect_btn = QPushButton("Отключиться")
        self.disconnect_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.disconnect_btn.clicked.connect(self.disconnect_requested.emit)
        h_layout.addWidget(self.disconnect_btn)

        root.addWidget(self.header)

        # Feed (transparent so painted background shows cleanly)
        self.scroll = QScrollArea()
        self.scroll.setWidgetResizable(True)
        self.scroll.setFrameShape(QFrame.Shape.NoFrame)
        self.scroll.viewport().setStyleSheet("background: transparent;")

        self.feed_container = QWidget()
        self.feed_container.setStyleSheet("background: transparent;")
        self.feed_layout = QVBoxLayout(self.feed_container)
        self.feed_layout.setContentsMargins(20, 16, 20, 16)
        self.feed_layout.setSpacing(8)
        self.feed_layout.addStretch(1)

        self.empty_hint = QLabel("История сообщений синхронизируется автоматически.\nПеретащите файлы сюда или напишите сообщение ниже.")
        self.empty_hint.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.feed_layout.addWidget(self.empty_hint)
        self.feed_layout.addStretch(1)

        self.scroll.setWidget(self.feed_container)
        root.addWidget(self.scroll, 1)

        # Bottom input bar
        self.bottom_bar = QFrame()
        b_layout = QHBoxLayout(self.bottom_bar)
        b_layout.setContentsMargins(16, 12, 16, 12)
        b_layout.setSpacing(10)

        self.attach_btn = QPushButton("+ Файл")
        self.attach_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.attach_btn.setFixedHeight(44)
        self.attach_btn.clicked.connect(self._pick_files)
        b_layout.addWidget(self.attach_btn, 0, Qt.AlignmentFlag.AlignBottom)

        self.input_edit = ChatInputEdit()
        self.input_edit.send_pressed.connect(self._send_text)
        b_layout.addWidget(self.input_edit, 1)

        self.send_btn = QPushButton("Отправить")
        self.send_btn.setCursor(Qt.CursorShape.PointingHandCursor)
        self.send_btn.setFixedHeight(44)
        self.send_btn.clicked.connect(self._send_text)
        b_layout.addWidget(self.send_btn, 0, Qt.AlignmentFlag.AlignBottom)

        root.addWidget(self.bottom_bar)
        self.apply_theme(self._theme)

    def paintEvent(self, event: QPaintEvent) -> None:
        _paint_background(self, self._bg_color, self._bg_pixmap, self._bg_dim)

    def apply_theme(self, cfg: ThemeConfig) -> None:
        self._theme = cfg
        self._bg_color = cfg.chat_bg_color
        self._bg_dim = cfg.chat_bg_dim
        if cfg.chat_bg_image != self._bg_image_path:
            self._bg_image_path = cfg.chat_bg_image
            self._bg_pixmap = QPixmap(cfg.chat_bg_image) if cfg.chat_bg_image else None

        tc = cfg.text_color
        sub = _sub_text_rgba(tc)
        bar_rgba = hex_to_rgba(cfg.card_color, cfg.card_alpha)
        btn_rgba = _elevated_card_rgba(cfg.card_color, cfg.card_alpha)
        btn_hover = _elevated_card_rgba(cfg.card_color, min(1.0, cfg.card_alpha + 0.14))
        border_col = _border_rgba(tc, strong=False)
        border_strong = _border_rgba(tc, strong=True)
        send_text = "#000000" if tc.upper() != "#000000" else "#FFFFFF"

        self.header.setStyleSheet(
            f"""
            QFrame {{
                background-color: {bar_rgba};
                border-bottom: 1px solid {border_col};
            }}
            """
        )
        self.status_dot.setStyleSheet(f"color: {tc}; font-size: 13px; border: none; background: transparent;")
        self.device_label.setStyleSheet(f"font-size: 15px; font-weight: 700; color: {tc}; border: none; background: transparent;")
        self.status_sub_label.setStyleSheet(f"font-size: 12px; color: {sub}; border: none; background: transparent;")

        pill_style = f"""
            QPushButton {{
                background-color: {btn_rgba};
                color: {tc};
                border: 1px solid {border_col};
                border-radius: 10px;
                padding: 7px 12px;
                font-size: 12px;
                font-weight: 600;
            }}
            QPushButton:hover {{
                background-color: {btn_hover};
                border-color: {tc};
            }}
        """
        self.participants_btn.setStyleSheet(pill_style)
        self.disconnect_btn.setStyleSheet(pill_style)
        self.customize_btn.setStyleSheet(
            f"""
            QPushButton {{
                background-color: {btn_rgba};
                color: {tc};
                border: 1px solid {border_col};
                border-radius: 10px;
                font-size: 16px;
            }}
            QPushButton:hover {{
                background-color: {btn_hover};
                border-color: {tc};
            }}
            """
        )

        self.scroll.setStyleSheet(
            f"""
            QScrollArea {{
                background: transparent;
                border: none;
            }}
            QScrollBar:vertical {{
                background: transparent;
                width: 8px;
                margin: 4px 2px 4px 2px;
            }}
            QScrollBar::handle:vertical {{
                background: {border_strong};
                border-radius: 4px;
                min-height: 28px;
            }}
            QScrollBar::handle:vertical:hover {{
                background: {tc};
            }}
            QScrollBar::add-line:vertical, QScrollBar::sub-line:vertical {{
                height: 0px;
            }}
            """
        )
        if self.empty_hint is not None:
            self.empty_hint.setStyleSheet(f"color: {sub}; font-size: 13px; padding: 24px; background: transparent;")

        self.bottom_bar.setStyleSheet(
            f"""
            QFrame {{
                background-color: {bar_rgba};
                border-top: 1px solid {border_col};
            }}
            """
        )
        self.attach_btn.setStyleSheet(
            f"""
            QPushButton {{
                background-color: {btn_rgba};
                color: {tc};
                border: 1px solid {border_col};
                border-radius: 12px;
                padding: 0 14px;
                font-size: 13px;
                font-weight: 600;
            }}
            QPushButton:hover {{
                background-color: {btn_hover};
                border-color: {tc};
            }}
            """
        )
        self.input_edit.setStyleSheet(
            f"""
            QPlainTextEdit {{
                background-color: rgba(0, 0, 0, 0.55);
                color: {tc};
                border: 1px solid {border_strong};
                border-radius: 12px;
                padding: 10px 12px;
                font-size: 14px;
            }}
            QPlainTextEdit:focus {{
                border-color: {tc};
            }}
            """
        )
        self.send_btn.setStyleSheet(
            f"""
            QPushButton {{
                background-color: {tc};
                color: {send_text};
                border: none;
                border-radius: 12px;
                padding: 0 18px;
                font-size: 13px;
                font-weight: 700;
            }}
            QPushButton:hover {{
                background-color: {hex_to_rgba(tc, 0.85)};
            }}
            """
        )

        for bubble in self._bubbles:
            bubble.apply_theme(cfg)
        for card in self._cards_by_id.values():
            card.apply_theme(cfg)
        self.update()

    def clear_chat(self) -> None:
        self._cards_by_id.clear()
        self._cards_by_filename.clear()
        self._bubbles.clear()
        self._seen_message_ids.clear()
        self._recent_uploads.clear()

        while self.feed_layout.count() > 0:
            item = self.feed_layout.takeAt(0)
            w = item.widget()
            if w is not None:
                w.deleteLater()

        self.feed_layout.addStretch(1)
        self.empty_hint = QLabel("История сообщений синхронизируется автоматически.\nПеретащите файлы сюда или напишите сообщение ниже.")
        self.empty_hint.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.empty_hint.setStyleSheet(f"color: {_sub_text_rgba(self._theme.text_color)}; font-size: 13px; padding: 24px; background: transparent;")
        self.feed_layout.addWidget(self.empty_hint)
        self.feed_layout.addStretch(1)

    def _hide_empty_hint(self) -> None:
        if self.empty_hint is not None and self.empty_hint.isVisible():
            self.empty_hint.setVisible(False)

    def _append_widget(self, widget: QWidget, animate: bool = True) -> None:
        self._hide_empty_hint()
        self.feed_layout.addWidget(widget)
        if animate:
            animate_widget_fade_in(widget, duration_ms=ANIM_DURATION_MS, start_opacity=0.0, clear_effect_on_finish=True)
        QTimer.singleShot(30, self._scroll_to_bottom)

    def _scroll_to_bottom(self) -> None:
        bar = self.scroll.verticalScrollBar()
        bar.setValue(bar.maximum())

    def update_header(self, device_name: str, participants: list[Any]) -> None:
        self.device_label.setText(device_name or "Главный телефон")
        normalized: list[dict[str, Any]] = []
        for p in participants:
            if isinstance(p, dict):
                normalized.append(p)
            elif isinstance(p, str):
                normalized.append({"name": p})
        self._participants = normalized
        count = max(1, len(normalized))
        self.participants_btn.setText(f"Онлайн: {count}")

    def _show_participants_menu(self) -> None:
        menu = QMenu(self)
        menu.setStyleSheet(
            f"""
            QMenu {{
                background-color: {CARD_COLOR};
                color: {TEXT_PRIMARY};
                border: 1px solid {CARD_BORDER};
                border-radius: 10px;
                padding: 6px;
            }}
            QMenu::item {{
                padding: 6px 14px;
                border-radius: 6px;
            }}
            """
        )
        if not self._participants:
            menu.addAction("Windows PC (этот ПК)")
        else:
            for p in self._participants:
                name = str(p.get("name") or p.get("deviceName") or "Участник")
                if p.get("is_self"):
                    name = f"{name} (вы)"
                menu.addAction(f"●  {name}")
        pos = self.participants_btn.mapToGlobal(QPoint(0, self.participants_btn.height() + 4))
        menu.exec(pos)

    def _pick_files(self) -> None:
        paths, _ = QFileDialog.getOpenFileNames(self, "Выберите файлы для отправки")
        if paths:
            self.attach_files_requested.emit(paths)

    def _send_text(self) -> None:
        text = self.input_edit.toPlainText().strip()
        if not text:
            return
        self.input_edit.clear()
        self.send_text_requested.emit(text)

    def add_text_message(self, msg_id: str, sender: str, text: str, ts: Any, is_self: bool) -> None:
        if msg_id and msg_id in self._seen_message_ids:
            return
        if msg_id:
            self._seen_message_ids.add(msg_id)
        bubble = TextBubbleWidget(
            sender=sender,
            text=text,
            timestamp=format_time(ts),
            is_self=is_self,
            theme=self._theme,
        )
        self._bubbles.append(bubble)
        self._append_widget(bubble, animate=True)

    def add_file_card(
        self,
        card_id: str,
        sender: str,
        filename: str,
        size_bytes: int,
        ts: Any,
        is_self: bool,
        local_path: Optional[Path] = None,
        remote_url: str = "",
        in_progress: bool = False,
    ) -> FileCardWidget:
        if card_id in self._cards_by_id:
            return self._cards_by_id[card_id]

        if not is_self and filename in self._recent_uploads:
            existing_id, upload_time = self._recent_uploads[filename]
            if time.monotonic() - upload_time < 8.0 and existing_id in self._cards_by_id:
                existing_card = self._cards_by_id[existing_id]
                if remote_url and not existing_card.remote_url:
                    existing_card.remote_url = remote_url
                if card_id:
                    self._seen_message_ids.add(card_id)
                return existing_card

        if card_id:
            self._seen_message_ids.add(card_id)

        card = FileCardWidget(
            card_id=card_id,
            sender=sender,
            filename=filename,
            size_bytes=size_bytes,
            timestamp=format_time(ts),
            is_self=is_self,
            theme=self._theme,
            local_path=local_path,
            remote_url=remote_url,
            in_progress=in_progress,
        )
        card.download_requested.connect(self.download_remote_requested.emit)
        self._cards_by_id[card_id] = card
        self._cards_by_filename[filename] = card
        if not is_self and local_path is not None:
            self._recent_uploads[filename] = (card_id, time.monotonic())
        self._append_widget(card, animate=True)
        return card

    def update_card_progress(self, card_id_or_name: str, done: int, total: int) -> None:
        card = self._cards_by_id.get(card_id_or_name) or self._cards_by_filename.get(card_id_or_name)
        if card is not None:
            card.set_progress(done, total)
            if done >= total > 0:
                card.mark_complete(size_bytes=total)

    def complete_card(self, card_id: str, local_path: Optional[Path], size_bytes: int) -> None:
        card = self._cards_by_id.get(card_id)
        if card is not None:
            card.mark_complete(local_path=local_path, size_bytes=size_bytes)
            if local_path is not None:
                self._recent_uploads[card.filename] = (card_id, time.monotonic())

    def error_card(self, card_id: str, error_text: str) -> None:
        card = self._cards_by_id.get(card_id)
        if card is not None:
            card.mark_error(error_text)

    def set_thumbnail_bytes(self, card_id: str, data: bytes) -> None:
        card = self._cards_by_id.get(card_id)
        if card is not None:
            card.set_thumbnail_bytes(data)


class CustomizationDialog(QDialog):
    theme_changed = Signal(object)

    BG_PRESETS = ["#000000", "#0B0F17", "#121212", "#141A24", "#1A1424", "#0E1F1A", "#241215"]
    CARD_PRESETS = ["#050505", "#1C1E21", "#2C313A", "#152847", "#271842", "#133329", "#3B151A", "#FFFFFF"]
    TEXT_PRESETS = ["#FFFFFF", "#D1D1D6", "#00E5FF", "#32D74B", "#FFD60A", "#FF453A", "#000000"]

    def __init__(self, initial: ThemeConfig, parent: Optional[QWidget] = None):
        super().__init__(parent)
        self.setWindowTitle("Кастомизация WendyDrop")
        self.setMinimumWidth(440)
        self.setStyleSheet(
            """
            QDialog {
                background-color: #050505;
                color: #FFFFFF;
                font-family: 'Segoe UI Variable', 'Segoe UI', sans-serif;
            }
            QLabel {
                color: #FFFFFF;
            }
            QPushButton {
                background-color: #111111;
                color: #FFFFFF;
                border: 1px solid #2C2F33;
                border-radius: 9px;
                padding: 6px 12px;
                font-size: 12px;
                font-weight: 600;
            }
            QPushButton:hover {
                background-color: #1B1B1B;
                border-color: #FFFFFF;
            }
            QSlider::groove:horizontal {
                height: 4px;
                background: #2C2F33;
                border-radius: 2px;
            }
            QSlider::handle:horizontal {
                background: #FFFFFF;
                width: 14px;
                height: 14px;
                margin: -5px 0;
                border-radius: 7px;
            }
            """
        )
        self._cfg = ThemeConfig(**initial.__dict__)

        root = QVBoxLayout(self)
        root.setContentsMargins(18, 16, 18, 16)
        root.setSpacing(12)

        # 1. Waiting screen background
        w_box, w_lay = self._make_section("Экран ожидания")
        w_img_row = QHBoxLayout()
        w_pick = QPushButton("Выбрать фото...")
        w_pick.clicked.connect(lambda: self._pick_bg_image("waiting"))
        w_clear = QPushButton("Убрать")
        w_clear.clicked.connect(lambda: self._clear_bg_image("waiting"))
        w_color = QPushButton("Цвет фона...")
        w_color.clicked.connect(lambda: self._pick_color("waiting_bg_color"))
        w_img_row.addWidget(w_pick)
        w_img_row.addWidget(w_clear)
        w_img_row.addWidget(w_color)
        w_lay.addLayout(w_img_row)
        w_lay.addLayout(self._make_swatches(self.BG_PRESETS, "waiting_bg_color"))
        self.w_dim_lbl, self.w_dim_slider = self._make_slider(
            "Затемнение фона", 0, 85, int(self._cfg.waiting_bg_dim * 100), self._on_w_dim
        )
        w_lay.addWidget(self.w_dim_lbl)
        w_lay.addWidget(self.w_dim_slider)
        root.addWidget(w_box)

        # 2. Chat screen background
        c_box, c_lay = self._make_section("Экран чата")
        c_img_row = QHBoxLayout()
        c_pick = QPushButton("Выбрать фото...")
        c_pick.clicked.connect(lambda: self._pick_bg_image("chat"))
        c_clear = QPushButton("Убрать")
        c_clear.clicked.connect(lambda: self._clear_bg_image("chat"))
        c_color = QPushButton("Цвет фона...")
        c_color.clicked.connect(lambda: self._pick_color("chat_bg_color"))
        c_img_row.addWidget(c_pick)
        c_img_row.addWidget(c_clear)
        c_img_row.addWidget(c_color)
        c_lay.addLayout(c_img_row)
        c_lay.addLayout(self._make_swatches(self.BG_PRESETS, "chat_bg_color"))
        self.c_dim_lbl, self.c_dim_slider = self._make_slider(
            "Затемнение фона", 0, 85, int(self._cfg.chat_bg_dim * 100), self._on_c_dim
        )
        c_lay.addWidget(self.c_dim_lbl)
        c_lay.addWidget(self.c_dim_slider)
        root.addWidget(c_box)

        # 3. Cards & buttons
        b_box, b_lay = self._make_section("Карточки, кнопки и пузыри")
        b_top = QHBoxLayout()
        b_top.addLayout(self._make_swatches(self.CARD_PRESETS, "card_color"))
        b_pick = QPushButton("Цвет...")
        b_pick.clicked.connect(lambda: self._pick_color("card_color"))
        b_top.addWidget(b_pick)
        b_lay.addLayout(b_top)
        self.alpha_lbl, self.alpha_slider = self._make_slider(
            "Прозрачность блоков", 15, 100, int(self._cfg.card_alpha * 100), self._on_alpha
        )
        b_lay.addWidget(self.alpha_lbl)
        b_lay.addWidget(self.alpha_slider)
        root.addWidget(b_box)

        # 4. Text color
        t_box, t_lay = self._make_section("Текст и акценты")
        t_top = QHBoxLayout()
        t_top.addLayout(self._make_swatches(self.TEXT_PRESETS, "text_color"))
        t_pick = QPushButton("Цвет...")
        t_pick.clicked.connect(lambda: self._pick_color("text_color"))
        t_top.addWidget(t_pick)
        t_lay.addLayout(t_top)
        root.addWidget(t_box)

        # Footer
        foot = QHBoxLayout()
        reset_btn = QPushButton("Сбросить по умолчанию")
        reset_btn.clicked.connect(self._on_reset)
        close_btn = QPushButton("Готово")
        close_btn.clicked.connect(self.accept)
        foot.addWidget(reset_btn)
        foot.addStretch(1)
        foot.addWidget(close_btn)
        root.addLayout(foot)

    def _make_section(self, title: str) -> tuple[QFrame, QVBoxLayout]:
        frame = QFrame()
        frame.setStyleSheet("QFrame { background-color: #000000; border: 1px solid #1F1F1F; border-radius: 12px; }")
        lay = QVBoxLayout(frame)
        lay.setContentsMargins(12, 10, 12, 10)
        lay.setSpacing(8)
        lbl = QLabel(title)
        lbl.setStyleSheet("font-size: 13px; font-weight: 700; color: #FFFFFF; border: none;")
        lay.addWidget(lbl)
        return frame, lay

    def _make_swatches(self, colors: list[str], field: str) -> QHBoxLayout:
        row = QHBoxLayout()
        row.setSpacing(6)
        for hex_col in colors:
            btn = QPushButton()
            btn.setFixedSize(24, 24)
            btn.setCursor(Qt.CursorShape.PointingHandCursor)
            btn.setStyleSheet(
                f"QPushButton {{ background-color: {hex_col}; border: 1px solid #3A3D42; border-radius: 12px; padding: 0; }}"
                f"QPushButton:hover {{ border: 2px solid #FFFFFF; }}"
            )
            btn.clicked.connect(lambda _=False, c=hex_col, f=field: self._set_field(f, c))
            row.addWidget(btn)
        row.addStretch(1)
        return row

    def _make_slider(self, prefix: str, minimum: int, maximum: int, value: int, slot: Any) -> tuple[QLabel, QSlider]:
        lbl = QLabel(f"{prefix}: {value}%")
        lbl.setStyleSheet("font-size: 11px; color: #8E8E93; border: none;")
        slider = QSlider(Qt.Orientation.Horizontal)
        slider.setRange(minimum, maximum)
        slider.setValue(value)
        slider.valueChanged.connect(slot)
        return lbl, slider

    def _emit_update(self) -> None:
        self._cfg = self._cfg.clamped()
        save_theme_config(self._cfg)
        self.theme_changed.emit(self._cfg)

    def _set_field(self, field: str, value: Any) -> None:
        setattr(self._cfg, field, value)
        self._emit_update()

    def _pick_bg_image(self, slot: str) -> None:
        path, _ = QFileDialog.getOpenFileName(
            self,
            "Выберите фоновое изображение",
            "",
            "Изображения (*.png *.jpg *.jpeg *.webp)",
        )
        if not path:
            return
        copied = copy_bg_image(path, slot)
        if copied:
            if slot == "waiting":
                self._cfg.waiting_bg_image = copied
            else:
                self._cfg.chat_bg_image = copied
            self._emit_update()

    def _clear_bg_image(self, slot: str) -> None:
        clear_bg_image(slot)
        if slot == "waiting":
            self._cfg.waiting_bg_image = ""
        else:
            self._cfg.chat_bg_image = ""
        self._emit_update()

    def _pick_color(self, field: str) -> None:
        initial = QColor(getattr(self._cfg, field))
        chosen = QColorDialog.getColor(initial, self, "Выберите цвет")
        if chosen.isValid():
            self._set_field(field, chosen.name().upper())

    def _on_w_dim(self, val: int) -> None:
        self.w_dim_lbl.setText(f"Затемнение фона: {val}%")
        self._cfg.waiting_bg_dim = val / 100.0
        self._emit_update()

    def _on_c_dim(self, val: int) -> None:
        self.c_dim_lbl.setText(f"Затемнение фона: {val}%")
        self._cfg.chat_bg_dim = val / 100.0
        self._emit_update()

    def _on_alpha(self, val: int) -> None:
        self.alpha_lbl.setText(f"Прозрачность блоков: {val}%")
        self._cfg.card_alpha = val / 100.0
        self._emit_update()

    def _on_reset(self) -> None:
        self._cfg = reset_theme_config()
        self.w_dim_slider.blockSignals(True)
        self.c_dim_slider.blockSignals(True)
        self.alpha_slider.blockSignals(True)
        self.w_dim_slider.setValue(int(self._cfg.waiting_bg_dim * 100))
        self.c_dim_slider.setValue(int(self._cfg.chat_bg_dim * 100))
        self.alpha_slider.setValue(int(self._cfg.card_alpha * 100))
        self.w_dim_lbl.setText(f"Затемнение фона: {int(self._cfg.waiting_bg_dim * 100)}%")
        self.c_dim_lbl.setText(f"Затемнение фона: {int(self._cfg.chat_bg_dim * 100)}%")
        self.alpha_lbl.setText(f"Прозрачность блоков: {int(self._cfg.card_alpha * 100)}%")
        self.w_dim_slider.blockSignals(False)
        self.c_dim_slider.blockSignals(False)
        self.alpha_slider.blockSignals(False)
        self.theme_changed.emit(self._cfg)


class DropOverlay(QFrame):
    def __init__(self, parent: Optional[QWidget] = None):
        super().__init__(parent)
        self.setVisible(False)
        self.setAttribute(Qt.WidgetAttribute.WA_TransparentForMouseEvents, True)
        self.setStyleSheet(
            f"""
            QFrame {{
                background-color: rgba(0, 0, 0, 0.86);
                border: 2px dashed {ACCENT_COLOR};
                border-radius: 16px;
            }}
            """
        )
        layout = QVBoxLayout(self)
        layout.setAlignment(Qt.AlignmentFlag.AlignCenter)
        lbl = QLabel("Отпустите файлы, чтобы отправить в WendyDrop")
        lbl.setAlignment(Qt.AlignmentFlag.AlignCenter)
        lbl.setStyleSheet(f"font-size: 18px; font-weight: 700; color: {TEXT_PRIMARY}; border: none; background: transparent;")
        layout.addWidget(lbl)

        self._opacity_effect = QGraphicsOpacityEffect(self)
        self._opacity_effect.setOpacity(0.0)
        self.setGraphicsEffect(self._opacity_effect)
        self._anim: Optional[QPropertyAnimation] = None

    def fade_show(self) -> None:
        self._animate_to(1.0, show_first=True)

    def fade_hide(self) -> None:
        self._animate_to(0.0, show_first=False)

    def _animate_to(self, target_opacity: float, show_first: bool) -> None:
        if self._anim is not None:
            try:
                self._anim.stop()
            except RuntimeError:
                pass
        if show_first:
            self.setVisible(True)
            self.raise_()

        start_val = self._opacity_effect.opacity()
        anim = QPropertyAnimation(self._opacity_effect, b"opacity", self)
        anim.setDuration(ANIM_DURATION_MS)
        anim.setStartValue(start_val)
        anim.setEndValue(target_opacity)
        anim.setEasingCurve(QEasingCurve.Type.OutCubic)

        def _done() -> None:
            if target_opacity <= 0.01:
                self.setVisible(False)

        anim.finished.connect(_done)
        self._anim = anim
        anim.start(QAbstractAnimation.DeletionPolicy.DeleteWhenStopped)


class MainWindow(QMainWindow):
    def __init__(self):
        super().__init__()
        self.setWindowTitle("WendyDrop")
        self.setMinimumSize(540, 660)
        self.resize(740, 780)
        self.setAcceptDrops(True)
        self.setWindowIcon(create_app_icon())
        self.setStyleSheet(
            f"""
            QMainWindow {{
                background-color: {BG_COLOR};
                color: {TEXT_PRIMARY};
                font-family: 'Segoe UI Variable', 'Segoe UI', sans-serif;
            }}
            QWidget {{
                font-family: 'Segoe UI Variable', 'Segoe UI', sans-serif;
            }}
            """
        )

        self._theme = load_theme_config()

        self.bridge = ServerBridge()
        self.bridge.event_received.connect(self._on_server_event, Qt.ConnectionType.QueuedConnection)
        self.bridge.remote_bytes_ready.connect(self._on_remote_thumb, Qt.ConnectionType.QueuedConnection)

        self.server = WendyDropServer(
            on_event=lambda ev, data: self.bridge.event_received.emit(ev, data),
        )

        self.stack = QStackedWidget()
        self.stack.setStyleSheet(f"background-color: {BG_COLOR};")
        self.setCentralWidget(self.stack)

        self.waiting_page = WaitingPage()
        self.waiting_page.regenerate_requested.connect(self._on_regenerate_pin)
        self.waiting_page.customize_requested.connect(self._open_customization)

        self.chat_page = ChatPage()
        self.chat_page.disconnect_requested.connect(self._on_disconnect)
        self.chat_page.customize_requested.connect(self._open_customization)
        self.chat_page.send_text_requested.connect(self._on_send_text)
        self.chat_page.attach_files_requested.connect(self._on_send_files)
        self.chat_page.download_remote_requested.connect(self._on_download_remote)

        self.stack.addWidget(self.waiting_page)
        self.stack.addWidget(self.chat_page)
        self.stack.setCurrentWidget(self.waiting_page)

        self._apply_theme(self._theme)

        self._page_anim: Optional[QPropertyAnimation] = None
        self._target_page: QWidget = self.waiting_page

        self.drop_overlay = DropOverlay(self)

        self.waiting_page.update_connection_info(self.server.local_ip, HTTP_PORT, self.server.pin, animate=False)
        self.server.start()

    @Slot()
    def _open_customization(self) -> None:
        dlg = CustomizationDialog(self._theme, self)
        dlg.theme_changed.connect(self._apply_theme)
        dlg.exec()

    @Slot(object)
    def _apply_theme(self, cfg: Any) -> None:
        if not isinstance(cfg, ThemeConfig):
            return
        self._theme = cfg
        self.waiting_page.apply_theme(cfg)
        self.chat_page.apply_theme(cfg)

    def _switch_page(self, target: QWidget, on_switched: Any = None) -> None:
        if self._target_page is target and self.stack.currentWidget() is target:
            if on_switched:
                on_switched()
            return

        self._target_page = target
        current = self.stack.currentWidget()
        if self._page_anim is not None:
            try:
                self._page_anim.stop()
            except RuntimeError:
                pass
            self._page_anim = None

        if current is None or current is target:
            self.stack.setCurrentWidget(target)
            if on_switched:
                on_switched()
            return

        out_effect = QGraphicsOpacityEffect(current)
        out_effect.setOpacity(1.0)
        current.setGraphicsEffect(out_effect)

        fade_out = QPropertyAnimation(out_effect, b"opacity", current)
        fade_out.setDuration(ANIM_DURATION_MS)
        fade_out.setStartValue(1.0)
        fade_out.setEndValue(0.0)
        fade_out.setEasingCurve(QEasingCurve.Type.OutCubic)

        def _after_out() -> None:
            if current.graphicsEffect() is out_effect:
                current.setGraphicsEffect(None)
            if self._target_page is not target:
                return
            self.stack.setCurrentWidget(target)
            if on_switched:
                on_switched()

            in_effect = QGraphicsOpacityEffect(target)
            in_effect.setOpacity(0.0)
            target.setGraphicsEffect(in_effect)

            fade_in = QPropertyAnimation(in_effect, b"opacity", target)
            fade_in.setDuration(ANIM_DURATION_MS)
            fade_in.setStartValue(0.0)
            fade_in.setEndValue(1.0)
            fade_in.setEasingCurve(QEasingCurve.Type.OutCubic)

            def _after_in() -> None:
                if target.graphicsEffect() is in_effect:
                    target.setGraphicsEffect(None)

            fade_in.finished.connect(_after_in)
            self._page_anim = fade_in
            fade_in.start(QAbstractAnimation.DeletionPolicy.DeleteWhenStopped)

        fade_out.finished.connect(_after_out)
        self._page_anim = fade_out
        fade_out.start(QAbstractAnimation.DeletionPolicy.DeleteWhenStopped)

    def resizeEvent(self, event: Any) -> None:
        super().resizeEvent(event)
        self.drop_overlay.setGeometry(12, 12, self.width() - 24, self.height() - 24)

    def dragEnterEvent(self, event: QDragEnterEvent) -> None:
        if event.mimeData().hasUrls():
            urls = [u for u in event.mimeData().urls() if u.isLocalFile() and Path(u.toLocalFile()).is_file()]
            if urls:
                event.acceptProposedAction()
                self.drop_overlay.fade_show()
                return
        event.ignore()

    def dragLeaveEvent(self, event: Any) -> None:
        self.drop_overlay.fade_hide()
        super().dragLeaveEvent(event)

    def dropEvent(self, event: QDropEvent) -> None:
        self.drop_overlay.fade_hide()
        if not event.mimeData().hasUrls():
            return
        files = [u.toLocalFile() for u in event.mimeData().urls() if u.isLocalFile() and Path(u.toLocalFile()).is_file()]
        if not files:
            return
        event.acceptProposedAction()
        if self.stack.currentWidget() is self.chat_page:
            self._on_send_files(files)
        else:
            self.waiting_page.status_label.setText("Сначала подключите главный телефон, затем перетащите файлы")

    def closeEvent(self, event: Any) -> None:
        self.server.stop()
        super().closeEvent(event)

    @Slot()
    def _on_regenerate_pin(self) -> None:
        new_pin = self.server.regenerate_pin()
        self.waiting_page.update_connection_info(self.server.local_ip, HTTP_PORT, new_pin, animate=True)

    @Slot()
    def _on_disconnect(self) -> None:
        self.server.disconnect_all()
        self.waiting_page.update_connection_info(self.server.local_ip, HTTP_PORT, self.server.pin, animate=False)
        self._switch_page(self.waiting_page, on_switched=self.chat_page.clear_chat)

    @Slot(str)
    def _on_send_text(self, text: str) -> None:
        msg_id = str(uuid.uuid4())
        payload = self.server.send_text_message(text, msg_id=msg_id)
        self.chat_page.add_text_message(
            msg_id=msg_id,
            sender=self.server.pc_name,
            text=text,
            ts=payload["timestamp"],
            is_self=True,
        )

    @Slot(list)
    def _on_send_files(self, paths: list[str]) -> None:
        for raw_path in paths:
            p = Path(raw_path)
            if not p.is_file():
                continue
            msg_id = str(uuid.uuid4())
            meta = self.server.register_outgoing_file(p, msg_id=msg_id)
            card = self.chat_page.add_file_card(
                card_id=msg_id,
                sender=self.server.pc_name,
                filename=meta["filename"],
                size_bytes=meta["size"],
                ts=meta["timestamp"],
                is_self=True,
                local_path=p,
                remote_url=meta["url"],
                in_progress=False,
            )
            card.progress.setVisible(True)
            card.progress.setValue(0)
            card.meta_label.setText(f"{format_size(meta['size'])}  •  Готов к передаче")

    @Slot(str, str, str)
    def _on_download_remote(self, card_id: str, url: str, filename: str) -> None:
        self.server.download_remote_file(url=url, filename=filename, card_id=card_id)

    @Slot(str, object)
    def _on_remote_thumb(self, card_id: str, data: object) -> None:
        if isinstance(data, (bytes, bytearray)) and data:
            self.chat_page.set_thumbnail_bytes(card_id, bytes(data))

    @Slot(str, object)
    def _on_server_event(self, event_type: str, data: Any) -> None:
        if event_type == "server_ready" and isinstance(data, dict):
            self.waiting_page.update_connection_info(data["ip"], data["port"], data["pin"], animate=False)
            return

        if event_type == "server_warning":
            self.waiting_page.status_label.setText(str(data))
            return

        if event_type == "connection_changed" and isinstance(data, dict):
            if data.get("connected"):
                self.chat_page.update_header(
                    data.get("device_name", "Главный телефон"),
                    data.get("participants", []),
                )
                self._switch_page(self.chat_page)
            else:
                self.waiting_page.status_label.setText("Ожидание подключения главного телефона по Wi-Fi...")
                self.waiting_page.update_connection_info(self.server.local_ip, HTTP_PORT, self.server.pin, animate=False)
                self._switch_page(self.waiting_page, on_switched=self.chat_page.clear_chat)
            return

        if event_type == "participants_updated" and isinstance(data, dict):
            self.chat_page.update_header(
                data.get("device_name", "Главный телефон"),
                data.get("participants", []),
            )
            return

        if event_type == "history_sync" and isinstance(data, list):
            for msg in data:
                if isinstance(msg, dict):
                    self._render_incoming_ws_message(msg)
            return

        if event_type == "ws_message" and isinstance(data, dict):
            self._render_incoming_ws_message(data)
            return

        if event_type == "upload_started" and isinstance(data, dict):
            self.chat_page.add_file_card(
                card_id=data["id"],
                sender=data.get("sender", "Главный телефон"),
                filename=data["filename"],
                size_bytes=int(data.get("size") or 0),
                ts=time.time(),
                is_self=False,
                local_path=Path(data["local_path"]),
                in_progress=True,
            )
            return

        if event_type == "transfer_progress" and isinstance(data, dict):
            self.chat_page.update_card_progress(data["id"], int(data["done"]), int(data["total"]))
            return

        if event_type == "download_progress" and isinstance(data, dict):
            self.chat_page.update_card_progress(data["filename"], int(data["done"]), int(data["total"]))
            return

        if event_type == "upload_finished" and isinstance(data, dict):
            self.chat_page.complete_card(
                card_id=data["id"],
                local_path=Path(data["local_path"]),
                size_bytes=int(data["size"]),
            )
            return

        if event_type == "remote_file_saved" and isinstance(data, dict):
            self.chat_page.complete_card(
                card_id=data["id"],
                local_path=Path(data["local_path"]),
                size_bytes=int(data["size"]),
            )
            return

        if event_type == "remote_file_error" and isinstance(data, dict):
            self.chat_page.error_card(data["id"], str(data.get("error", "Не удалось скачать")))

    def _render_incoming_ws_message(self, msg: dict[str, Any]) -> None:
        mtype = str(msg.get("type", "text")).lower()
        sender = str(msg.get("sender") or msg.get("author") or msg.get("from") or "Устройство")
        is_self = sender == self.server.pc_name or bool(msg.get("isSelf"))
        ts = msg.get("timestamp") or msg.get("time") or msg.get("ts") or time.time()
        msg_id = str(msg.get("id") or msg.get("messageId") or "")

        if mtype == "file" or (msg.get("filename") or msg.get("fileName")):
            filename = str(msg.get("filename") or msg.get("fileName") or msg.get("name") or "file")
            size_val = int(msg.get("size") or msg.get("fileSize") or 0)
            url = str(msg.get("url") or msg.get("fileUrl") or msg.get("downloadUrl") or "")
            card_id = msg_id or f"ws_{filename}_{ts}"

            candidate_local = self.server.downloads_dir / filename
            local_path = candidate_local if candidate_local.is_file() else None

            self.chat_page.add_file_card(
                card_id=card_id,
                sender=sender,
                filename=filename,
                size_bytes=size_val,
                ts=ts,
                is_self=is_self,
                local_path=local_path,
                remote_url=url,
                in_progress=False,
            )

            if local_path is None and url and Path(filename).suffix.lower() in IMAGE_EXTS:
                self.server.fetch_remote_bytes(
                    url,
                    max_bytes=5 * 1024 * 1024,
                    callback=lambda b, cid=card_id: self.bridge.remote_bytes_ready.emit(cid, b),
                )
            return

        text = str(msg.get("text") or msg.get("content") or msg.get("message") or msg.get("body") or "")
        if not text:
            return
        final_id = msg_id or f"txt_{hash((sender, text, str(ts)))}"
        self.chat_page.add_text_message(
            msg_id=final_id,
            sender=sender,
            text=text,
            ts=ts,
            is_self=is_self,
        )
