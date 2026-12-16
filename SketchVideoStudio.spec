# -*- mode: python ; coding: utf-8 -*-
import sys
import imageio_ffmpeg

block_cipher = None

ffmpeg_path = imageio_ffmpeg.get_ffmpeg_exe()

datas = []
binaries = []
if ffmpeg_path:
    binaries.append((ffmpeg_path, "bin"))

a = Analysis(
    ["main.py"],
    pathex=[],
    binaries=binaries,
    datas=datas,
    hiddenimports=[
        "PyQt5",
        "PyQt5.QtCore",
        "PyQt5.QtGui",
        "PyQt5.QtWidgets",
        "PIL",
        "ipaddress",
    ],
    hookspath=[],
    hooksconfig={},
    runtime_hooks=[],
    excludes=[],
    win_no_prefer_redirects=False,
    win_private_assemblies=False,
    cipher=block_cipher,
    noarchive=False,
)
pyz = PYZ(a.pure, a.zipped_data, cipher=block_cipher)
exe = EXE(
    pyz, a.scripts, [], exclude_binaries=True, name="SketchVideoStudio",
    debug=False, bootloader_ignore_signals=False, strip=False, upx=False,
)
coll = COLLECT(
    exe, a.binaries, a.zipfiles, a.datas, strip=False, upx=False,
    name="SketchVideoStudio",
)
if sys.platform == "darwin":
    app = BUNDLE(
        coll,
        name="SketchVideoStudio.app",
        icon=None,
        bundle_identifier="com.sketchvideo.studio",
        info_plist={
            "CFBundleShortVersionString": "1.0.0",
            "CFBundleVersion": "1",
            "LSMinimumSystemVersion": "10.14",
            "NSHighResolutionCapable": True,
        },
    )
