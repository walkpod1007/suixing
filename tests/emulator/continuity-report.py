"""Verify a synthetic Field continuity run. Reads only the numeric progress CSV."""
import argparse
from collections import Counter
import csv
from datetime import timedelta
import json
from math import ceil
from pathlib import Path

HEADER = ["round", "type", "elapsedMs", "afterSendMs", "readback", "stream", "pssKb", "permits"]


def summarize(file, expected):
    with Path(file).open(encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle)
        if reader.fieldnames != HEADER:
            raise ValueError("Only the synthetic metrics format is supported")
        rows = list(reader)
    if len(rows) != expected or not 1 <= expected <= 2000:
        raise ValueError(f"Expected {expected} complete turns, found {len(rows)}")
    elapsed = restores = streamed = 0
    memory = []
    timings = []
    modes = Counter()
    for seq, row in enumerate(rows, 1):
        if None in row or any(not row.get(k) for k in HEADER):
            raise ValueError(f"Missing or unexpected column at {seq}")
        if not all(row[k].isascii() and row[k].isdigit() for k in HEADER if k not in ("type", "readback", "stream")):
            raise ValueError(f"Invalid counter at {seq}")
        if int(row["round"]) != seq or int(row["permits"]) != seq:
            raise ValueError(f"Non-consecutive turn or continuation at {seq}")
        if row["stream"] not in ("True", "False") or row["readback"] not in ("True", "False"):
            raise ValueError(f"Invalid event at {seq}")
        mode = "first" if seq == 1 else "title" if seq % 29 == 0 else "card" if seq % 13 == 0 else "pause" if seq % 7 == 0 else "follow"
        if row["type"] != mode and not (seq > 1 and row["type"] == "midnight"):
            raise ValueError(f"Scenario mismatch at {seq}")
        modes[row["type"]] += 1
        restored = row["readback"] == "True"
        if restored != (seq % 11 == 0 and row["type"] != "midnight"):
            raise ValueError(f"Restore mismatch at {seq}")
        restores += restored
        streamed += row["stream"] == "True"
        took = int(row["afterSendMs"])
        end = int(row["elapsedMs"])
        if took < 1 or end - elapsed < took:
            raise ValueError(f"Invalid completion time at {seq}")
        elapsed = end
        timings.append(took)
        if int(row["pssKb"]):
            memory.append(int(row["pssKb"]))
    timings.sort()
    return {
        "source": "Android virtual device with a synthetic Gemini UI and simulated dictation",
        "turns": expected, "continuations": int(rows[-1]["permits"]), "restores": restores,
        "original_question_checks": expected // 10, "reopens_without_listening": expected // 8,
        "interim_text_observed": streamed, "scenarios": dict(sorted(modes.items())),
        "duration": str(timedelta(seconds=elapsed // 1000)), "elapsed_ms": elapsed,
        "synthetic_commit_to_final_ms": {
            "p50": timings[ceil(expected * .50)-1], "p95": timings[ceil(expected * .95)-1],
            "max": timings[-1]
        },
        "app_pss_kib": {"samples": len(memory), "first": memory[0], "last": memory[-1],
                        "maximum_observed": max(memory)} if memory else None
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", type=Path)
    parser.add_argument("--turns", type=int, required=True)
    args = parser.parse_args()
    print(json.dumps(summarize(args.csv, args.turns), indent=2))
