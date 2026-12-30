"""Summarize a privacy-safe real-phone ADB soak run (up to 4+ hours).
Reads only numeric and status-code columns from phone-soak.csv; rejects any unexpected or free-text fields.
"""
import argparse
import csv
from datetime import timedelta
import json
from math import ceil
from pathlib import Path

HEADER = [
    "sample", "elapsedSec", "connected", "pid", "pssKb", "batteryPct", "tempTenthC",
    "unlocked", "linkRunning", "linkLive", "turns", "modelOk", "androidReq", "failed",
    "sentEvents", "geminiEnabled", "geminiPhase", "geminiResult", "submitted", "returned",
    "continued", "saved", "rollovers", "storageError", "firstTextMs", "totalMs",
    "phrasePending", "phraseHeld", "phraseJoined", "phraseExpired", "phraseCancelled", "pauseSec", "dailyNamed", "dailyRestored",
    "walkState", "walkStatus", "walkApiCalls", "walkGps", "fixSources", "fixFused",
    "fixReceived", "fixDiscarded", "fixMeters", "interpActive", "interpTranslated",
    "subEnabled", "subLinked", "subPackets", "subInvalid", "wakeActive", "wakeTriggers",
    "filmActive", "filmUpdates", "crashCount"
]

BOOL_COLS = {
    "connected", "unlocked", "linkRunning", "linkLive", "geminiEnabled", "storageError",
    "phrasePending", "walkGps", "fixFused", "interpActive", "subEnabled", "subLinked",
    "wakeActive", "filmActive"
}

ENUM_COLS = {"geminiPhase", "geminiResult", "walkState", "walkStatus"}
INT_COLS = set(HEADER) - BOOL_COLS - ENUM_COLS
SAFE_TOKEN = set("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-")


def _pct(sorted_vals, q):
    if not sorted_vals:
        return 0
    idx = max(0, min(len(sorted_vals) - 1, ceil(len(sorted_vals) * q) - 1))
    return sorted_vals[idx]


def _delta(values):
    """Accumulate monotonic counter deltas across process or service restarts."""
    if len(values) < 2:
        return values[0] if values else 0
    total = 0
    prev = values[0]
    for cur in values[1:]:
        if cur >= prev:
            total += cur - prev
        else:
            total += cur
        prev = cur
    return total


def summarize(csv_path):
    path = Path(csv_path)
    with path.open(encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle)
        if reader.fieldnames != HEADER:
            raise ValueError("Unexpected CSV columns; only privacy-safe soak headers are accepted")
        rows = list(reader)
    if not rows:
        raise ValueError("No soak samples recorded")

    prev_elapsed = -1
    online_rows = []
    pids = []
    pss = []
    temps = []
    batteries = []
    meters = []
    first_ms = []
    total_ms = []
    usb_gaps = 0
    was_connected = True

    for idx, row in enumerate(rows, 1):
        if None in row or any(row.get(k, "") == "" for k in HEADER):
            raise ValueError(f"Missing column value at sample {idx}")
        for col in INT_COLS:
            val = row[col]
            if not (val.isascii() and (val.isdigit() or (col in ("batteryPct", "tempTenthC") and val == "-1"))):
                raise ValueError(f"Non-numeric counter in {col} at sample {idx}: {val!r}")
        for col in BOOL_COLS:
            if row[col] not in ("0", "1"):
                raise ValueError(f"Invalid boolean flag in {col} at sample {idx}")
        for col in ENUM_COLS:
            token = row[col]
            if len(token) > 32 or not set(token) <= SAFE_TOKEN:
                raise ValueError(f"Unsafe status token in {col} at sample {idx}")

        if int(row["sample"]) != idx:
            raise ValueError(f"Non-sequential sample number at {idx}")
        elapsed = int(row["elapsedSec"])
        if elapsed < prev_elapsed:
            raise ValueError(f"Non-monotonic elapsedSec at sample {idx}")
        prev_elapsed = elapsed

        is_conn = row["connected"] == "1"
        if not is_conn:
            if was_connected:
                usb_gaps += 1
            was_connected = False
            continue
        was_connected = True
        online_rows.append(row)

        pid = int(row["pid"])
        if pid > 0 and (not pids or pids[-1] != pid):
            pids.append(pid)
        mem = int(row["pssKb"])
        if mem > 0:
            pss.append(mem)
        bat = int(row["batteryPct"])
        if bat >= 0:
            batteries.append(bat)
        temp = int(row["tempTenthC"])
        if temp > 0:
            temps.append(temp)
        err_m = int(row["fixMeters"])
        if err_m > 0:
            meters.append(err_m)
        f_ms = int(row["firstTextMs"])
        if f_ms > 0 and (not first_ms or first_ms[-1] != f_ms):
            first_ms.append(f_ms)
        t_ms = int(row["totalMs"])
        if t_ms > 0 and (not total_ms or total_ms[-1] != t_ms):
            total_ms.append(t_ms)

    total_sec = int(rows[-1]["elapsedSec"])
    hours = total_sec / 3600.0
    crashes = max((int(r["crashCount"]) for r in online_rows), default=0)
    storage_errors = sum(1 for r in online_rows if r["storageError"] == "1")
    live_samples = sum(1 for r in online_rows if r["linkLive"] == "1")
    running_samples = sum(1 for r in online_rows if r["linkRunning"] == "1")

    def series(key):
        return [int(r[key]) for r in online_rows]

    pss_sorted = sorted(pss)
    meters_sorted = sorted(meters)
    first_sorted = sorted(first_ms)
    total_sorted = sorted(total_ms)
    pss_drift = (pss[-1] - pss[0]) if len(pss) >= 2 else 0
    pss_drift_per_hr = round(pss_drift / hours, 1) if hours >= 0.05 and len(pss) >= 2 else 0.0

    pid_restarts = max(0, len(pids) - 1)
    warnings = []
    if crashes > 0:
        warnings.append(f"偵測到 {crashes} 次 com.dog3c.field 崩潰紀錄")
    if storage_errors > 0:
        warnings.append("偵測到本機對話加密儲存異常 (storageError=true)")
    if pid_restarts > 0:
        warnings.append(f"App 行程 PID 變更 {pid_restarts} 次（可能曾重裝或被系統回收）")
    if pss_sorted and pss_drift > 45000:
        warnings.append(f"PSS 記憶體淨增長較高 (+{pss_drift} KiB)")

    return {
        "source": "Real Android device over ADB (privacy-safe LinkService counters only)",
        "samples_total": len(rows),
        "samples_online": len(online_rows),
        "usb_disconnect_windows": usb_gaps,
        "elapsed_seconds": total_sec,
        "elapsed_hours": round(hours, 2),
        "duration": str(timedelta(seconds=total_sec)),
        "target_4h_progress_pct": round(min(100.0, total_sec * 100.0 / 14400.0), 1),
        "health": {
            "healthy": len(warnings) == 0,
            "crashes": crashes,
            "storage_errors": storage_errors,
            "distinct_pids": len(pids),
            "pid_restarts": pid_restarts,
            "warnings": warnings,
        },
        "memory_pss_kib": {
            "first": pss[0],
            "last": pss[-1],
            "p50": _pct(pss_sorted, 0.50),
            "p95": _pct(pss_sorted, 0.95),
            "max": pss_sorted[-1],
            "net_drift_kib": pss_drift,
            "drift_kib_per_hour": pss_drift_per_hr,
        } if pss else None,
        "device_battery": {
            "start_pct": batteries[0] if batteries else None,
            "end_pct": batteries[-1] if batteries else None,
            "max_temp_c": round(max(temps) / 10.0, 1) if temps else None,
        },
        "spare_link": {
            "service_running_samples": running_samples,
            "glasses_live_samples": live_samples,
            "live_ratio_pct": round(live_samples * 100.0 / len(online_rows), 1) if online_rows else 0.0,
            "turns_delta": _delta(series("turns")),
            "events_sent_delta": _delta(series("sentEvents")),
            "failed_turns_delta": _delta(series("failed")),
        },
        "native_speech_phrases": {
            "held_delta": _delta(series("phraseHeld")),
            "joined_delta": _delta(series("phraseJoined")),
            "expired_delta": _delta(series("phraseExpired")),
            "cancelled_delta": _delta(series("phraseCancelled")),
            "pause_seconds_last": int(online_rows[-1]["pauseSec"]) if online_rows else 6,
        },
        "gemini_continuity": {
            "submitted_delta": _delta(series("submitted")),
            "returned_delta": _delta(series("returned")),
            "continued_delta": _delta(series("continued")),
            "saved_delta": _delta(series("saved")),
            "rollovers_delta": _delta(series("rollovers")),
            "daily_named_delta": _delta(series("dailyNamed")),
            "daily_restored_delta": _delta(series("dailyRestored")),
            "first_text_ms_p50": _pct(first_sorted, 0.50) if first_sorted else None,
            "total_ms_p50": _pct(total_sorted, 0.50) if total_sorted else None,
            "total_ms_p95": _pct(total_sorted, 0.95) if total_sorted else None,
        },
        "walking_fixes": {
            "fused_observed": any(r["fixFused"] == "1" for r in online_rows),
            "max_sources": max(series("fixSources"), default=0),
            "received_delta": _delta(series("fixReceived")),
            "discarded_delta": _delta(series("fixDiscarded")),
            "routes_api_calls_delta": _delta(series("walkApiCalls")),
            "accuracy_meters": {
                "samples": len(meters_sorted),
                "min": meters_sorted[0],
                "p50": _pct(meters_sorted, 0.50),
                "p95": _pct(meters_sorted, 0.95),
                "max": meters_sorted[-1],
            } if meters_sorted else None,
        },
        "extras": {
            "translations_delta": _delta(series("interpTranslated")),
            "subtitle_packets_delta": _delta(series("subPackets")),
            "subtitle_invalid_delta": _delta(series("subInvalid")),
            "wake_triggers_delta": _delta(series("wakeTriggers")),
            "green_film_updates_delta": _delta(series("filmUpdates")),
        },
    }


def to_markdown(report):
    h = report["health"]
    mem = report["memory_pss_kib"]
    link = report["spare_link"]
    ph = report["native_speech_phrases"]
    gem = report["gemini_continuity"]
    walk = report["walking_fixes"]
    bat = report["device_battery"]
    acc = walk["accuracy_meters"]

    verdict = "通過（無崩潰與儲存異常）" if h["healthy"] else "需留意（" + "；".join(h["warnings"]) + "）"
    lines = [
        "# 隨行 Suixing · 實機 ADB 續航與實戴觀測報告",
        "",
        f"- **綜合判定**：{verdict}",
        f"- **累積時長**：`{report['duration']}`（{report['elapsed_hours']} 小時，4 小時目標完成度 {report['target_4h_progress_pct']}%）",
        f"- **取樣筆數**：總計 {report['samples_total']} 筆（USB 在線 {report['samples_online']} 筆，拔線外出區段 {report['usb_disconnect_windows']} 次）",
        f"- **程序穩定度**：崩潰 `{h['crashes']}` 次 · 儲存錯誤 `{h['storage_errors']}` 次 · PID 重啟 `{h['pid_restarts']}` 次",
    ]
    if mem:
        lines.append(
            f"- **記憶體 (PSS)**：起始 `{mem['first']} KiB` → 結束 `{mem['last']} KiB`（P50 `{mem['p50']}` / P95 `{mem['p95']}` / 峰值 `{mem['max']} KiB`，每小時漂移 `{mem['drift_kib_per_hour']} KiB/h`）"
        )
    if bat["start_pct"] is not None:
        temp_note = f"，最高電池溫度 `{bat['max_temp_c']} °C`" if bat["max_temp_c"] is not None else ""
        lines.append(f"- **電量與溫度**：`{bat['start_pct']}%` → `{bat['end_pct']}%`{temp_note}")
    lines.extend([
        "",
        "## 核心實測指標（分段續聽 · 步行定位誤差 · Gemini 同日恢復）",
        "",
        f"- **語音分段與停頓 (`Field phrases`)**：停頓設定 `{ph['pause_seconds_last']} 秒` · 暫存續聽 `{ph['held_delta']}` 次 · 合併送出 `{ph['joined_delta']}` 次 · 逾時放棄 `{ph['expired_delta']}` 次 · 取消 `{ph['cancelled_delta']}` 次",
        f"- **步行融合定位 (`Field fixes`)**：Fused 啟用 `{'是' if walk['fused_observed'] else '否'}` · 最多定位源 `{walk['max_sources']}` · 接收 `{walk['received_delta']}` 筆 · 濾除過舊或弱訊號 `{walk['discarded_delta']}` 筆 · Routes 規劃呼叫 `{walk['routes_api_calls_delta']}` 次",
    ])
    if acc:
        lines.append(
            f"- **實測定位誤差分布**：最小 `{acc['min']} m` · P50 `{acc['p50']} m` · P95 `{acc['p95']} m` · 最大 `{acc['max']} m`（共 {acc['samples']} 筆有效誤差樣本）"
        )
    else:
        lines.append("- **實測定位誤差分布**：本時段尚未啟動步行定位")
    lat_note = ""
    if gem["first_text_ms_p50"] is not None or gem["total_ms_p50"] is not None:
        lat_note = f"（首字 P50 `{gem['first_text_ms_p50']} ms`，完答 P50 `{gem['total_ms_p50']} ms` / P95 `{gem['total_ms_p95']} ms`）"
    lines.extend([
        f"- **Gemini 原生接續 (`Field gemini/daily`)**：送出 `{gem['submitted_delta']}` 題 · 完成 `{gem['returned_delta']}` 題 · 同串續問 `{gem['continued_delta']}` 次 · 當日命名 `{gem['daily_named_delta']}` 次 · 找回原串 `{gem['daily_restored_delta']}` 次 · 加密保存 `{gem['saved_delta']}` 題 · 交接換串 `{gem['rollovers_delta']}` 次{lat_note}",
        f"- **眼鏡通道 (`Field link`)**：在線比例 `{link['live_ratio_pct']}%` · 語音回合 `{link['turns_delta']}` 次 · 推送事件 `{link['events_sent_delta']}` 次 · 失敗回覆 `{link['failed_turns_delta']}` 次",
        "",
        "*註：本報告僅讀取 `LinkService` 數值計數器與系統記憶體／電量統計，不含任何對話文字、地點名稱、座標或通行碼。*",
        "",
    ])
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", type=Path, help="Path to phone-soak.csv")
    parser.add_argument("--json", type=Path, help="Optional path to write JSON summary")
    parser.add_argument("--markdown", type=Path, help="Optional path to write Markdown report")
    args = parser.parse_args()

    report = summarize(args.csv)
    if args.json:
        args.json.parent.mkdir(parents=True, exist_ok=True)
        args.json.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    md = to_markdown(report)
    if args.markdown:
        args.markdown.parent.mkdir(parents=True, exist_ok=True)
        args.markdown.write_text(md, encoding="utf-8")
    print(md)


if __name__ == "__main__":
    main()
