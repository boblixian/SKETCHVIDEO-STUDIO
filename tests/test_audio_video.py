from pathlib import Path

from sketchvideo.audio.editor import validate_audio


def test_audio_extension_validation(tmp_path):
    wav = tmp_path / "audio.wav"
    wav.write_bytes(b"RIFF")
    bad = tmp_path / "video.mp4"
    bad.write_bytes(b"x")
    assert validate_audio(wav)
    assert not validate_audio(bad)
