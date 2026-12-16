import os

os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")

from PyQt5.QtWidgets import QApplication

from sketchvideo.ui.main_window import MainWindow


def test_main_window_smoke(qapp=None):
    app = QApplication.instance() or QApplication([])
    window = MainWindow()
    window.add_scene()
    assert len(window.project.scenes) == 1
    window.delete_scene()
    assert not window.project.scenes
