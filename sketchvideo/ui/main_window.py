"""Professional desktop interface for SketchVideo Studio."""

from pathlib import Path
from typing import Optional
import tempfile
import uuid
import logging

from PyQt5.QtCore import Qt, QThread, pyqtSignal, QTimer, QByteArray
from PyQt5.QtGui import QPixmap, QImage, QKeySequence
from PyQt5.QtWidgets import (
    QMainWindow, QWidget, QAction, QVBoxLayout, QHBoxLayout, QListWidget,
    QListWidgetItem, QLabel, QPushButton, QFileDialog, QComboBox, QSpinBox,
    QDoubleSpinBox, QTextEdit, QLineEdit, QSplitter, QGroupBox, QFormLayout,
    QProgressBar, QStatusBar, QMessageBox, QMenuBar, QToolBar, QFrame,
)

from sketchvideo.core.models import Project, Scene
from sketchvideo.core.project_store import ProjectStore
from sketchvideo.core.script_parser import parse_script
from sketchvideo.scene.manager import create_scenes_from_text, match_images_to_scenes
from sketchvideo.audio.editor import validate_audio
from sketchvideo.rendering.scene_renderer import SceneRenderer
from sketchvideo.video.ffmpeg import FFmpegEncoder, RenderCancelled


class RenderWorker(QThread):
    progress = pyqtSignal(float, str)
    finished_ok = pyqtSignal(str)
    failed = pyqtSignal(str)

    def __init__(self, project: Project, output: Path, scene: Optional[Scene] = None,
                 chromakey: bool = False, effect: str = "pencil") -> None:
        super().__init__()
        self.project = project
        self.output = output
        self.scene = scene
        self.chromakey = chromakey
        self.effect = effect
        self.cancelled = False

    def cancel(self) -> None:
        self.cancelled = True

    def run(self) -> None:
        try:
            encoder = FFmpegEncoder()
            callback = lambda value, label: self.progress.emit(value, label)
            if self.scene:
                encoder.render_scene(
                    self.project, self.scene, self.output, callback,
                    lambda: self.cancelled, self.effect,
                )
            else:
                encoder.render_project(
                    self.project, self.output, callback,
                    lambda: self.cancelled, self.effect, self.chromakey,
                )
            self.finished_ok.emit(str(self.output))
        except RenderCancelled:
            self.failed.emit("Render cancelled")
        except Exception as exc:
            self.failed.emit(str(exc))


class MainWindow(QMainWindow):
    def __init__(self, parent=None) -> None:
        super().__init__(parent)
        self.logger = logging.getLogger("SketchVideoStudio")
        self.project = Project()
        self.project_path: Optional[Path] = None
        self.current_scene_index = -1
        self.preview_progress = 0.0
        self.play_timer = QTimer(self)
        self.play_timer.timeout.connect(self._advance_preview)
        self.render_worker: Optional[RenderWorker] = None
        self._build_ui()
        self._apply_theme()
        self._bind_shortcuts()
        self.autosave = QTimer(self)
        self.autosave.setInterval(30000)
        self.autosave.timeout.connect(self.save_project_quiet)
        self.autosave.start()
        self.status.showMessage("Ready")

    def _build_ui(self) -> None:
        self.setWindowTitle("SketchVideo Studio")
        self.resize(1280, 800)
        self.status = QStatusBar()
        self.setStatusBar(self.status)
        self.progress = QProgressBar()
        self.progress.setRange(0, 100)
        self.progress.setValue(0)
        self.progress.setVisible(False)
        self.status.addPermanentWidget(self.progress)

        root = QWidget()
        layout = QHBoxLayout(root)
        layout.setContentsMargins(8, 8, 8, 8)
        splitter = QSplitter(Qt.Horizontal)

        left = QWidget()
        left_layout = QVBoxLayout(left)
        left_layout.setContentsMargins(0, 0, 0, 0)
        left_layout.addWidget(QLabel("Scenes"))
        self.scene_list = QListWidget()
        self.scene_list.setDragDropMode(QListWidget.InternalMove)
        self.scene_list.currentRowChanged.connect(self._select_scene)
        self.scene_list.model().rowsMoved.connect(self._scene_rows_moved)
        left_layout.addWidget(self.scene_list, 1)
        scene_buttons = QHBoxLayout()
        self.add_button = QPushButton("Add")
        self.delete_button = QPushButton("Delete")
        self.up_button = QPushButton("Up")
        self.down_button = QPushButton("Down")
        scene_buttons.addWidget(self.add_button)
        scene_buttons.addWidget(self.delete_button)
        scene_buttons.addWidget(self.up_button)
        scene_buttons.addWidget(self.down_button)
        left_layout.addLayout(scene_buttons)
        self.add_button.clicked.connect(self.add_scene)
        self.delete_button.clicked.connect(self.delete_scene)
        self.up_button.clicked.connect(lambda: self.move_scene(-1))
        self.down_button.clicked.connect(lambda: self.move_scene(1))

        center = QWidget()
        center_layout = QVBoxLayout(center)
        center_layout.setContentsMargins(0, 0, 0, 0)
        preview_frame = QFrame()
        preview_layout = QVBoxLayout(preview_frame)
        preview_layout.setContentsMargins(6, 6, 6, 6)
        self.preview = QLabel()
        self.preview.setMinimumSize(640, 360)
        self.preview.setAlignment(Qt.AlignCenter)
        self.preview.setStyleSheet("background: #111; border-radius: 6px;")
        preview_layout.addWidget(self.preview)
        center_layout.addWidget(preview_frame, 1)

        controls = QHBoxLayout()
        self.play_button = QPushButton("Play")
        self.stop_button = QPushButton("Stop")
        self.preview_low_button = QPushButton("Preview: Low")
        controls.addWidget(self.play_button)
        controls.addWidget(self.stop_button)
        controls.addWidget(self.preview_low_button)
        controls.addStretch()
        center_layout.addLayout(controls)
        self.play_button.clicked.connect(self.play_preview)
        self.stop_button.clicked.connect(self.stop_preview)
        self.preview_low_button.clicked.connect(self.refresh_preview)

        right = QWidget()
        right_layout = QVBoxLayout(right)
        right_layout.setContentsMargins(0, 0, 0, 0)
        properties = QGroupBox("Scene properties")
        form = QFormLayout(properties)
        self.title_edit = QLineEdit()
        self.text_edit = QTextEdit()
        self.type_combo = QComboBox()
        self.type_combo.addItems(["text", "image", "text_image"])
        self.duration_spin = QDoubleSpinBox()
        self.duration_spin.setRange(0.5, 300)
        self.duration_spin.setDecimals(1)
        self.speed_spin = QDoubleSpinBox()
        self.speed_spin.setRange(0.1, 10)
        self.speed_spin.setDecimals(1)
        self.texture_spin = QDoubleSpinBox()
        self.texture_spin.setRange(0, 1)
        self.texture_spin.setDecimals(2)
        self.title_edit.textChanged.connect(self._save_property)
        self.text_edit.textChanged.connect(self._save_property)
        self.type_combo.currentTextChanged.connect(self._save_property)
        self.duration_spin.valueChanged.connect(self._save_property)
        self.speed_spin.valueChanged.connect(self._save_property)
        self.texture_spin.valueChanged.connect(self._save_property)
        form.addRow("Title", self.title_edit)
        form.addRow("Text", self.text_edit)
        form.addRow("Type", self.type_combo)
        form.addRow("Duration (sec)", self.duration_spin)
        form.addRow("Draw speed", self.speed_spin)
        form.addRow("Pencil texture", self.texture_spin)
        right_layout.addWidget(properties)

        project_group = QGroupBox("Project & export")
        project_form = QFormLayout(project_group)
        self.width_spin = QSpinBox()
        self.width_spin.setRange(640, 3840)
        self.height_spin = QSpinBox()
        self.height_spin.setRange(360, 2160)
        self.fps_spin = QSpinBox()
        self.fps_spin.setRange(10, 60)
        self.effect_combo = QComboBox()
        self.effect_combo.addItems(["pencil", "diagonal", "contour"])
        self.chromakey_combo = QComboBox()
        self.chromakey_combo.addItems(["No transparent key", "Green chromakey MP4"])
        self.width_spin.setValue(self.project.width)
        self.height_spin.setValue(self.project.height)
        self.fps_spin.setValue(self.project.fps)
        self.width_spin.valueChanged.connect(self._save_project_settings)
        self.height_spin.valueChanged.connect(self._save_project_settings)
        self.fps_spin.valueChanged.connect(self._save_project_settings)
        project_form.addRow("Width", self.width_spin)
        project_form.addRow("Height", self.height_spin)
        project_form.addRow("FPS", self.fps_spin)
        project_form.addRow("Effect", self.effect_combo)
        project_form.addRow("Export", self.chromakey_combo)
        right_layout.addWidget(project_group)

        export_layout = QHBoxLayout()
        self.export_scene_button = QPushButton("Export scene")
        self.export_button = QPushButton("Export MP4")
        self.cancel_button = QPushButton("Cancel")
        export_layout.addWidget(self.export_scene_button)
        export_layout.addWidget(self.export_button)
        export_layout.addWidget(self.cancel_button)
        right_layout.addLayout(export_layout)
        self.export_scene_button.clicked.connect(self.export_scene)
        self.export_button.clicked.connect(self.export_project)
        self.cancel_button.clicked.connect(self.cancel_render)

        splitter.addWidget(left)
        splitter.addWidget(center)
        splitter.addWidget(right)
        splitter.setSizes([220, 760, 300])
        layout.addWidget(splitter)
        self.setCentralWidget(root)

        self._build_menus()

    def _build_menus(self) -> None:
        file_menu = self.menuBar().addMenu("&File")
        actions = [
            ("&New Project", "Ctrl+N", self.new_project),
            ("&Open Project", "Ctrl+O", self.open_project),
            ("&Save Project", "Ctrl+S", self.save_project),
            ("Save Project &As", "Ctrl+Shift+S", self.save_project_as),
        ]
        for label, shortcut, callback in actions:
            action = QAction(label, self)
            action.setShortcut(QKeySequence(shortcut))
            action.triggered.connect(callback)
            file_menu.addAction(action)
        file_menu.addSeparator()
        import_menu = file_menu.addMenu("&Import")
        import_script = QAction("Script TXT...", self)
        import_script.triggered.connect(self.import_script)
        import_images = QAction("Images...", self)
        import_images.triggered.connect(self.import_images)
        import_audio = QAction("Audio...", self)
        import_audio.triggered.connect(self.import_audio)
        import_menu.addActions([import_script, import_images, import_audio])

        scene_menu = self.menuBar().addMenu("&Scene")
        for label, shortcut, callback in (
            ("Add Scene", "Ctrl+Return", self.add_scene),
            ("Delete Scene", "Delete", self.delete_scene),
        ):
            action = QAction(label, self)
            action.setShortcut(QKeySequence(shortcut))
            action.triggered.connect(callback)
            scene_menu.addAction(action)

        toolbar = QToolBar("Main")
        toolbar.setMovable(False)
        self.addToolBar(toolbar)
        toolbar.addAction(file_menu.actions()[0])
        toolbar.addAction(file_menu.actions()[1])
        toolbar.addAction(file_menu.actions()[2])

    def _apply_theme(self) -> None:
        self.setStyleSheet("""
            QMainWindow, QWidget { background-color: #171a1f; color: #edf1f5; }
            QGroupBox { border: 1px solid #343a42; border-radius: 6px; margin-top: 8px; font-weight: 600; }
            QGroupBox::title { subcontrol-origin: margin; left: 10px; padding: 0 4px; }
            QListWidget, QTextEdit, QLineEdit, QSpinBox, QDoubleSpinBox, QComboBox {
                background: #20242b; border: 1px solid #3a414b; border-radius: 4px;
                padding: 5px; selection-background-color: #3f7cac;
            }
            QListWidget::item { padding: 8px; border-bottom: 1px solid #2d333b; }
            QListWidget::item:selected { background: #356a96; }
            QPushButton { background: #2c323a; border: 1px solid #424a55; border-radius: 5px; padding: 7px 10px; }
            QPushButton:hover { background: #3a424d; }
            QPushButton:pressed { background: #244b69; }
            QProgressBar { border: 1px solid #424a55; border-radius: 4px; text-align: center; }
            QProgressBar::chunk { background: #4d9de0; }
            QMenuBar, QMenu, QToolBar { background: #1d2127; }
        """)

    def _bind_shortcuts(self) -> None:
        self.play_button.setShortcut(QKeySequence(Qt.Key_Space))

    def _save_project_settings(self) -> None:
        self.project.width = self.width_spin.value()
        self.project.height = self.height_spin.value()
        self.project.fps = self.fps_spin.value()
        self.refresh_preview()

    def new_project(self) -> None:
        if self.project.scenes and not self._confirm_discard():
            return
        self.project = Project()
        self.project_path = None
        self.scene_list.clear()
        self.preview.clear()
        self.setWindowTitle("SketchVideo Studio")

    def open_project(self) -> None:
        path, _ = QFileDialog.getOpenFileName(self, "Open project", "", "SketchVideo Project (*.skvp)")
        if not path:
            return
        try:
            self.project = ProjectStore().load(Path(path))
            self.project_path = Path(path)
            self._reload_scene_list()
            self.setWindowTitle(f"SketchVideo Studio — {Path(path).name}")
        except Exception as exc:
            self._error("Open failed", str(exc))

    def save_project(self) -> None:
        if not self.project_path:
            self.save_project_as()
            return
        try:
            ProjectStore().save(self.project, self.project_path)
            self.status.showMessage(f"Saved {self.project_path.name}", 3000)
        except Exception as exc:
            self._error("Save failed", str(exc))

    def save_project_as(self) -> None:
        path, _ = QFileDialog.getSaveFileName(self, "Save project", "Untitled.skvp",
                                             "SketchVideo Project (*.skvp)")
        if not path:
            return
        if not path.lower().endswith(".skvp"):
            path += ".skvp"
        self.project_path = Path(path)
        self.save_project()

    def save_project_quiet(self) -> None:
        if self.project_path:
            try:
                ProjectStore().save(self.project, self.project_path)
                self.status.showMessage("Auto-saved", 2000)
            except Exception:
                pass

    def import_script(self) -> None:
        path, _ = QFileDialog.getOpenFileName(
            self, "Import script", "", "Text files (*.txt *.md *.rst *.csv)"
        )
        if not path:
            return
        try:
            scenes = parse_script(Path(path))
            self.project.scenes = scenes
            self._reload_scene_list()
            self.status.showMessage(f"Imported {len(scenes)} scenes", 3000)
        except Exception as exc:
            self._error("Import failed", str(exc))

    def import_images(self) -> None:
        paths, _ = QFileDialog.getOpenFileNames(
            self, "Import images", "", "Images (*.png *.jpg *.jpeg *.webp)"
        )
        if not paths:
            return
        try:
            if not self.project.scenes:
                self.project.scenes = [
                    Scene(
                        str(uuid.uuid4()),
                        f"Scene {index}",
                        "",
                        "image",
                        str(path),
                        5.0,
                    )
                    for index, path in enumerate([Path(p) for p in paths], start=1)
                ]
            else:
                self.project.scenes = match_images_to_scenes(
                    self.project.scenes, [Path(p) for p in paths]
                )
            self._reload_scene_list()
            self.status.showMessage(f"Imported and matched {len(paths)} images", 3000)
        except Exception as exc:
            self._error("Image import failed", str(exc))

    def import_audio(self) -> None:
        path, _ = QFileDialog.getOpenFileName(
            self, "Import audio", "", "Audio (*.mp3 *.wav *.m4a *.aac *.flac *.ogg)"
        )
        if not path:
            return
        if not validate_audio(Path(path)):
            self._error("Invalid audio", "Unsupported or unreadable audio file")
            return
        self.project.audio_path = path
        self.status.showMessage(f"Audio added: {Path(path).name}", 3000)

    def add_scene(self) -> None:
        scene = Scene(str(uuid.uuid4()), f"Scene {len(self.project.scenes) + 1}", "", "text", duration=5.0)
        self.project.scenes.append(scene)
        item = QListWidgetItem(scene.title or f"Scene {len(self.project.scenes)}")
        item.setData(Qt.UserRole, scene.id)
        self.scene_list.addItem(item)
        self.scene_list.setCurrentRow(len(self.project.scenes) - 1)

    def delete_scene(self) -> None:
        row = self.scene_list.currentRow()
        if row < 0:
            return
        del self.project.scenes[row]
        self.scene_list.takeItem(row)
        if self.project.scenes:
            self.scene_list.setCurrentRow(min(row, len(self.project.scenes) - 1))
        else:
            self.current_scene_index = -1
            self.preview.clear()

    def move_scene(self, offset: int) -> None:
        row = self.scene_list.currentRow()
        target = row + offset
        if row < 0 or target < 0 or target >= len(self.project.scenes):
            return
        self.project.scenes[row], self.project.scenes[target] = (
            self.project.scenes[target], self.project.scenes[row]
        )
        self._reload_scene_list(target)

    def _scene_rows_moved(self, *args) -> None:
        if not self.project.scenes:
            return
        by_id = {scene.id: scene for scene in self.project.scenes}
        reordered = []
        for row in range(self.scene_list.count()):
            scene_id = self.scene_list.item(row).data(Qt.UserRole)
            if scene_id in by_id:
                reordered.append(by_id[scene_id])
        if len(reordered) == len(self.project.scenes):
            self.project.scenes = reordered
            self.scene_list.setCurrentRow(
                min(self.scene_list.currentRow(), len(reordered) - 1)
            )

    def _reload_scene_list(self, select: int = 0) -> None:
        self.scene_list.blockSignals(True)
        self.scene_list.clear()
        for index, scene in enumerate(self.project.scenes, start=1):
            label = scene.title or f"Scene {index}"
            item = QListWidgetItem(label)
            item.setData(Qt.UserRole, scene.id)
            self.scene_list.addItem(item)
        self.scene_list.blockSignals(False)
        if self.project.scenes:
            self.scene_list.setCurrentRow(min(select, len(self.project.scenes) - 1))
        else:
            self.current_scene_index = -1

    def _select_scene(self, row: int) -> None:
        self._save_property()
        self.current_scene_index = row
        if row < 0 or row >= len(self.project.scenes):
            return
        scene = self.project.scenes[row]
        self.title_edit.blockSignals(True)
        self.text_edit.blockSignals(True)
        self.type_combo.blockSignals(True)
        self.duration_spin.blockSignals(True)
        self.speed_spin.blockSignals(True)
        self.texture_spin.blockSignals(True)
        self.title_edit.setText(scene.title)
        self.text_edit.setPlainText(scene.text)
        self.type_combo.setCurrentText(scene.scene_type)
        self.duration_spin.setValue(scene.duration)
        self.speed_spin.setValue(scene.draw_speed)
        self.texture_spin.setValue(scene.texture_intensity)
        self.title_edit.blockSignals(False)
        self.text_edit.blockSignals(False)
        self.type_combo.blockSignals(False)
        self.duration_spin.blockSignals(False)
        self.speed_spin.blockSignals(False)
        self.texture_spin.blockSignals(False)
        self.preview_progress = 0.0
        self.refresh_preview()

    def _save_property(self, *args) -> None:
        if self.current_scene_index < 0 or self.current_scene_index >= len(self.project.scenes):
            return
        scene = self.project.scenes[self.current_scene_index]
        scene.title = self.title_edit.text()
        scene.text = self.text_edit.toPlainText()
        scene.scene_type = self.type_combo.currentText()
        scene.duration = self.duration_spin.value()
        scene.draw_speed = self.speed_spin.value()
        scene.texture_intensity = self.texture_spin.value()
        row = self.scene_list.currentRow()
        if row >= 0:
            self.scene_list.item(row).setText(scene.title or f"Scene {row + 1}")
        self.preview_progress = 0.0
        self.refresh_preview()

    def refresh_preview(self) -> None:
        if self.current_scene_index < 0 or self.current_scene_index >= len(self.project.scenes):
            return
        scene = self.project.scenes[self.current_scene_index]
        try:
            renderer = SceneRenderer(self.project.width, self.project.height, self.project.background_color)
            frame = renderer.render_frame(scene, self.preview_progress,
                                          self.effect_combo.currentText(), preview=True)
            data = frame.tobytes("raw", "RGB")
            image = QImage(data, frame.width, frame.height, frame.width * 3, QImage.Format_RGB888)
            pixmap = QPixmap.fromImage(image)
            self.preview.setPixmap(pixmap.scaled(
                self.preview.size(), Qt.KeepAspectRatio, Qt.SmoothTransformation
            ))
        except Exception as exc:
            self.status.showMessage(f"Preview error: {exc}", 4000)

    def play_preview(self) -> None:
        if self.current_scene_index < 0:
            return
        self.preview_progress = 0.0
        self.play_timer.start(33)

    def stop_preview(self) -> None:
        self.play_timer.stop()
        self.preview_progress = 0.0
        self.refresh_preview()

    def _advance_preview(self) -> None:
        scene = self.project.scenes[self.current_scene_index]
        increment = 0.033 * scene.draw_speed / max(1.0, scene.duration)
        self.preview_progress = min(1.0, self.preview_progress + increment)
        self.refresh_preview()
        if self.preview_progress >= 1.0:
            self.play_timer.stop()

    def _pick_output(self, default_name: str) -> Optional[Path]:
        path, _ = QFileDialog.getSaveFileName(
            self, "Export video", default_name, "MP4 video (*.mp4)"
        )
        if not path:
            return None
        if not path.lower().endswith(".mp4"):
            path += ".mp4"
        return Path(path)

    def export_project(self) -> None:
        if not self.project.scenes:
            self._error("Nothing to export", "Add at least one scene")
            return
        output = self._pick_output("SketchVideo.mp4")
        if not output:
            return
        chromakey = self.chromakey_combo.currentIndex() == 1
        self._start_render(output, chromakey=chromakey)

    def export_scene(self) -> None:
        row = self.scene_list.currentRow()
        if row < 0:
            self._error("No scene selected", "Select a scene before exporting")
            return
        output = self._pick_output(f"Scene-{row + 1}.mp4")
        if output:
            self._start_render(output, scene=self.project.scenes[row])

    def _start_render(self, output: Path, scene: Optional[Scene] = None,
                      chromakey: bool = False) -> None:
        if self.render_worker and self.render_worker.isRunning():
            self._error("Render in progress", "Cancel the current render first")
            return
        self.progress.setVisible(True)
        self.progress.setValue(0)
        self.render_worker = RenderWorker(
            self.project, output, scene, chromakey, self.effect_combo.currentText()
        )
        self.render_worker.progress.connect(self._render_progress)
        self.render_worker.finished_ok.connect(self._render_finished)
        self.render_worker.failed.connect(self._render_failed)
        self.render_worker.start()

    def _render_progress(self, value: float, label: str) -> None:
        self.progress.setValue(int(value * 100))
        self.status.showMessage(label)

    def _render_finished(self, path: str) -> None:
        self.progress.setVisible(False)
        self.status.showMessage(f"Export complete: {Path(path).name}", 5000)
        QMessageBox.information(self, "Export complete", f"Video saved to:\n{path}")

    def _render_failed(self, message: str) -> None:
        self.progress.setVisible(False)
        self.status.showMessage(message, 5000)
        if message != "Render cancelled":
            self._error("Export failed", message)

    def cancel_render(self) -> None:
        if self.render_worker and self.render_worker.isRunning():
            self.render_worker.cancel()
            self.status.showMessage("Cancelling render...")

    def _error(self, title: str, message: str) -> None:
        QMessageBox.critical(self, title, message)

    def _confirm_discard(self) -> bool:
        answer = QMessageBox.question(
            self, "Create new project", "Discard unsaved project changes?",
            QMessageBox.Yes | QMessageBox.No, QMessageBox.No,
        )
        return answer == QMessageBox.Yes

    def closeEvent(self, event) -> None:
        if self.project_path:
            self.save_project_quiet()
        event.accept()
