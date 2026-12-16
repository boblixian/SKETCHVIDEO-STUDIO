"""Application bootstrap and Qt lifecycle."""

import sys

from PyQt5.QtWidgets import QApplication

from sketchvideo.ui.main_window import MainWindow


def run() -> int:
    app = QApplication(sys.argv)
    app.setApplicationName("SketchVideo Studio")
    app.setOrganizationName("SketchVideo")
    window = MainWindow()
    window.show()
    return app.exec_()
