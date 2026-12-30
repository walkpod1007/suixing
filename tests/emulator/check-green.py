"""Decode the test-only AVD output with PyAV and NumPy."""
from pathlib import Path
import sys

import av
import numpy as np


def require(ok, message):
    if not ok:
        raise SystemExit(message)


def verify(path, green=True, expected_count=None):
    count, states = 0, set()
    with av.open(str(path)) as clip:
        require(len(clip.streams.video) == 1 and not clip.streams.audio, "expected silent video")
        stream = clip.streams.video[0]
        require(stream.codec_context.name == "h264", "expected AVC")
        if green:
            require(stream.average_rate == 30, "expected 30 fps")
        for frame in clip.decode(stream):
            require((frame.width, frame.height) == (1088, 448), "frame size")
            if green:
                require(abs(frame.time - count / 30) <= 0.0001, "nonuniform frame times")
            rgb = frame.to_ndarray(format="rgb24")
            corners = rgb[[3, 3, -4, -4], [3, -4, 3, -4]].astype(np.int16)
            target = [0, 255, 0] if green else [0, 0, 0]
            require(np.abs(corners - target).max() <= 4, f"{path.name} frame {count} background")
            sample = rgb[::4, ::4]
            if green:
                require(np.count_nonzero((sample > 210).all(axis=2)) > 5, "missing white ink")
                require(np.count_nonzero((sample < 60).all(axis=2)) > 5, "missing black outline")
            if len(states) < 5:
                states.add((sample[:, :, 1] < 150).tobytes())
            count += 1
    require(count > 0 and (expected_count is None or expected_count == count), "incorrect duration")
    if green:
        require(len(states) >= 3, "missing scene transitions")
    print(f"PASS {path.name} / {count} frames")


def verify_alpha(path, expected_ms=None, expected_count=None):
    """Require real straight alpha, not RGB black or baked checker squares."""
    pts = []
    with av.open(str(path)) as clip:
        require(len(clip.streams) == len(clip.streams.video) == 1, "only a silent video track")
        stream = clip.streams.video[0]
        require(stream.codec_context.name == "png", "lossless MOV samples")
        require(stream.codec_context.pix_fmt == "rgba", "RGBA pixel format")
        end = 0
        for frame in clip.decode(stream):
            require((frame.width, frame.height) == (1080, 440), "2x lens resolution")
            require(frame.pts == end and frame.duration > 0, "non-overlapping holds")
            pts.append(round(frame.pts * frame.time_base * 1000))
            end = frame.pts + frame.duration
            rgba = frame.to_ndarray(format="rgba")
            alpha = rgba[:, :, 3]
            require((alpha == 0).mean() > 0.6, "missing transparent background")
            require(np.count_nonzero((alpha > 0) & (alpha < 255)) > 10, "missing soft edges")
            require(alpha.max() > 100, "no visible HUD")
            require(np.all(rgba[alpha > 0, :3] == [0, 255, 0]), "dark or non-green fringe")
        require(len(pts) >= 3 and end == stream.duration, "missing final hold")
        if expected_count is not None:
            require(len(pts) == expected_count, "unexpected number of displayed captions")
        if expected_ms is not None:
            require(pts == expected_ms and clip.duration == 10_000_000, "demo timing")
    print(f"PASS {path.name} / {len(pts)} RGBA states")


if __name__ == "__main__":
    root = Path(sys.argv[1])
    if (root / "subtitle-replay.mov").exists():
        verify_alpha(root / "subtitle-replay.mov", expected_count=7)
        if not (root / "home-alpha.mov").exists():
            sys.exit(0)
    original = root / "home-alpha.mov"
    require(original.read_bytes() == (root / "album-alpha.mov").read_bytes(), "gallery mismatch")
    verify_alpha(original)
    verify(root / "green-demo.mp4", expected_count=300)
    verify(root / "black-demo.mp4", green=False)
