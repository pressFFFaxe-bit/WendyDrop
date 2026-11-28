from __future__ import annotations

import ctypes
import sys

from PySide6.QtWidgets import QApplication

from wendydrop_ui import MainWindow


def main() -> int:
    # Ensure crisp taskbar grouping on Windows
    try:
        ctypes.windll.shell32.SetCurrentProcessExplicitAppUserModelID("WendyDrop.Desktop.Client")
    except Exception:
        pass

    app = QApplication(sys.argv)
    app.setApplicationName("WendyDrop")
    app.setOrganizationName("WendyDrop")

    window = MainWindow()
    window.show()
    return app.exec()


if __name__ == "__main__":
    sys.exit(main())
