"""Verify the two built-in beta.7 demo exports and optional browser references."""
from pathlib import Path
import argparse
import runpy

import av
import numpy as np


def compare(got, reference):
    """Both converters must recover identical timing and preserve the glyph shapes."""
    with av.open(str(got)) as actual, av.open(str(reference)) as target:
        count = 0
        decoded = iter(actual.decode(video=0))
        for b in target.decode(video=0):
            a = next(decoded, None)
            if a is None or a.pts*a.time_base != b.pts*b.time_base or a.duration*a.time_base != b.duration*b.time_base:
                raise ValueError(f"timing mismatch at frame {count}")
            alpha = a.to_ndarray(format="rgba")[:, :, 3].astype(np.int16)
            other = b.to_ndarray(format="rgba")[:, :, 3]
            if np.count_nonzero(np.abs(alpha-other) > 4) >= 25:
                raise ValueError(f"alpha mismatch at frame {count}")
            count += 1
        if not count or next(decoded, None) is not None:
            raise ValueError("unexpected frame count")
        print(f"PASS {got.name} vs {reference.name} / {count} holds")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    parser.add_argument("--black-reference", type=Path)
    parser.add_argument("--green-reference", type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[2]
    verify = runpy.run_path(str(root / "tests/emulator/check-green.py"))["verify_alpha"]
    for mode, last, reference in (("black", 8650, args.black_reference),
                                  ("green", 8667, args.green_reference)):
        path = args.directory / f"{mode}.mov"
        # The 30 fps green export advances at the first frame after 8650 ms.
        verify(path, expected_ms=[0, 1700, 4400, 7200, last], expected_count=5)
        if reference:
            compare(path, reference)


if __name__ == "__main__":
    main()
