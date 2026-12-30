"""Unit tests for tools/soak-report.py covering 4-hour endurance, outdoor USB gaps, and privacy guards."""
import csv
import importlib.util
from pathlib import Path
import tempfile

ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("soak_report", ROOT / "tools" / "soak-report.py")
soak_report = importlib.util.module_from_spec(spec)
spec.loader.exec_module(soak_report)


def make_row(i, elapsed, connected=True, **overrides):
    base = {
        "sample": str(i),
        "elapsedSec": str(elapsed),
        "connected": "1" if connected else "0",
        "pid": "18420" if connected else "0",
        "pssKb": str(92000 + (i % 40) * 80) if connected else "0",
        "batteryPct": str(max(15, 95 - elapsed // 400)) if connected else "-1",
        "tempTenthC": str(315 + (i % 15)) if connected else "-1",
        "unlocked": "1" if connected else "0",
        "linkRunning": "1" if connected else "0",
        "linkLive": "1" if connected else "0",
        "turns": str(i // 12),
        "modelOk": str(i // 15),
        "androidReq": str(i // 60),
        "failed": "0",
        "sentEvents": str(i // 10),
        "geminiEnabled": "1" if connected else "0",
        "geminiPhase": "idle",
        "geminiResult": "ok",
        "submitted": str(i // 15),
        "returned": str(i // 15),
        "continued": str(max(0, i // 15 - 1)),
        "saved": str(i // 15),
        "rollovers": "1" if elapsed >= 10000 else "0",
        "storageError": "0",
        "firstTextMs": str(1450 + (i % 7) * 90) if i >= 15 else "0",
        "totalMs": str(4200 + (i % 9) * 180) if i >= 15 else "0",
        "phrasePending": "0",
        "phraseHeld": str(i // 20),
        "phraseJoined": str(i // 25),
        "phraseExpired": "1" if elapsed > 7200 else "0",
        "phraseCancelled": "2" if elapsed > 3600 else "0",
        "pauseSec": "9" if elapsed >= 3600 else "6",
        "dailyNamed": "1" if i >= 15 else "0",
        "dailyRestored": str(i // 90),
        "walkState": "GUIDING" if 1800 <= elapsed <= 5400 else "IDLE",
        "walkStatus": "guiding" if 1800 <= elapsed <= 5400 else "idle",
        "walkApiCalls": "2" if elapsed >= 1800 else "0",
        "walkGps": "1" if 1800 <= elapsed <= 5400 else "0",
        "fixSources": "3" if 1800 <= elapsed <= 5400 else "0",
        "fixFused": "1" if 1800 <= elapsed <= 5400 else "0",
        "fixReceived": str(max(0, (min(elapsed, 5400) - 1800) // 2)) if elapsed >= 1800 else "0",
        "fixDiscarded": str(max(0, (min(elapsed, 5400) - 1800) // 18)) if elapsed >= 1800 else "0",
        "fixMeters": str(8 + (i % 19)) if (connected and 1800 <= elapsed <= 5400) else "0",
        "interpActive": "0",
        "interpTranslated": str(i // 80),
        "subEnabled": "0",
        "subLinked": "0",
        "subPackets": "0",
        "subInvalid": "0",
        "wakeActive": "1" if connected else "0",
        "wakeTriggers": str(i // 120),
        "filmActive": "0",
        "filmUpdates": "0",
        "crashCount": "0",
    }
    base.update({k: str(v) for k, v in overrides.items()})
    return base


def test_four_hour_soak_with_outdoor_unplug():
    with tempfile.TemporaryDirectory() as tmp:
        csv_file = Path(tmp) / "phone-soak.csv"
        rows = []
        # 961 samples at 15s cadence = 14,400s (exact 4.0 hours), with two outdoor unplug windows
        for idx in range(1, 962):
            sec = (idx - 1) * 15
            online = not (2400 <= sec < 3300 or 9000 <= sec < 9600)
            rows.append(make_row(idx, sec, connected=online))
        with csv_file.open("w", encoding="utf-8", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=soak_report.HEADER)
            writer.writeheader()
            writer.writerows(rows)

        summary = soak_report.summarize(csv_file)
        assert summary["elapsed_seconds"] == 14400
        assert summary["elapsed_hours"] == 4.0
        assert summary["target_4h_progress_pct"] == 100.0
        assert summary["usb_disconnect_windows"] == 2
        assert summary["health"]["healthy"] is True
        assert summary["health"]["crashes"] == 0
        assert summary["health"]["pid_restarts"] == 0
        assert summary["native_speech_phrases"]["held_delta"] == 961 // 20
        assert summary["native_speech_phrases"]["joined_delta"] == 961 // 25
        assert summary["native_speech_phrases"]["pause_seconds_last"] == 9
        assert summary["gemini_continuity"]["daily_restored_delta"] == 961 // 90
        assert summary["walking_fixes"]["fused_observed"] is True
        assert summary["walking_fixes"]["received_delta"] == 1800
        assert summary["walking_fixes"]["accuracy_meters"]["min"] >= 8
        assert summary["walking_fixes"]["accuracy_meters"]["max"] <= 26
        md = soak_report.to_markdown(summary)
        assert "通過（無崩潰與儲存異常）" in md
        assert "100.0%" in md

        # Verify PII / arbitrary text in status token is strictly rejected
        bad_file = Path(tmp) / "bad.csv"
        rows[5]["walkStatus"] = "台北車站 25.0478,121.5170"
        with bad_file.open("w", encoding="utf-8", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=soak_report.HEADER)
            writer.writeheader()
            writer.writerows(rows)
        rejected = False
        try:
            soak_report.summarize(bad_file)
        except ValueError:
            rejected = True
        assert rejected, "Expected free-text/PII token to be rejected"


if __name__ == "__main__":
    test_four_hour_soak_with_outdoor_unplug()
    print("PASS soak-report: 4-hour 961-sample endurance, 2 outdoor USB unplug gaps, and PII guard OK")
