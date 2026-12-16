from pathlib import Path

from sketchvideo.audio.editor import validate_audio
from sketchvideo.video.ffmpeg import FFmpegEncoder


def test_audio_extension_validation(tmp_path):
    wav = tmp_path / "audio.wav"
    wav.write_bytes(b"RIFF")
    bad = tmp_path / "video.mp4"
    bad.write_bytes(b"x")
    assert validate_audio(wav)
    assert not validate_audio(bad)


def test_ffmpeg_comes_from_bundled_wheel():
    import imageio_ffmpeg

    encoder = FFmpegEncoder()
    assert Path(encoder.ffmpeg) == Path(imageio_ffmpeg.get_ffmpeg_exe())
    assert Path(encoder.ffmpeg).is_file()
