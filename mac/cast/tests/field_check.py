#!/usr/bin/env python3
"""Read-only USB and offline media evidence for the Cast final field checklist."""

import argparse
import csv
import json
import math
import os
from pathlib import Path
import re
import shlex
import shutil
import statistics
import subprocess
import sys
import time


APP = "local.aicodeck.pro8.cast"
MAX_TIMESTAMP = (1 << 63) - 1


def output(*command, timeout=8):
    return subprocess.check_output(command, text=True, stderr=subprocess.PIPE, timeout=timeout)


def resolve_adb():
    candidates = [os.environ.get("VIBE_ADB")]
    for name in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        if root := os.environ.get(name):
            candidates.append(str(Path(root) / "platform-tools/adb"))
    candidates.extend([
        "/opt/homebrew/bin/adb",
        "/opt/homebrew/share/android-commandlinetools/platform-tools/adb",
        str(Path.home() / "Library/Android/sdk/platform-tools/adb"),
        shutil.which("adb"),
    ])
    for path in candidates:
        if path and os.access(path, os.X_OK):
            return path
    raise ValueError("找不到 adb。可用 VIBE_ADB 指定 SDK platform-tools 下的 adb。")


class USB:
    def __init__(self, serial):
        self.adb = resolve_adb()
        rows = self.devices()
        matches = [row for row in rows if row[1] == "device" and (serial is None or row[0] == serial)]
        if len(matches) != 1:
            raise ValueError("需要一台已授权的 USB 目标；多台时用 --serial 指定 adb devices -l 中的序列号。")
        self.serial = matches[0][0]

    def devices(self):
        return [row for line in output(self.adb, "devices", "-l").splitlines()
                if len(row := line.split()) >= 3 and any(v.startswith("usb:") for v in row[2:])]

    def state(self):
        return next((row[1] for row in self.devices() if row[0] == self.serial), "absent")

    def run(self, *command):
        return output(self.adb, "-s", self.serial, *command)

    def shell(self, *command):
        return self.run("shell", shlex.join(command))

    def last_present(self):
        listing = self.shell("dumpsys", "SurfaceFlinger", "--list")
        name = next((row for row in listing.splitlines() if row.startswith(f"SurfaceView - {APP}/")), None)
        if name is None:
            return None
        dump = self.shell("dumpsys", "SurfaceFlinger", "--latency", name)
        points = [int(fields[1]) for row in dump.splitlines()[1:]
                  if len(fields := row.split()) == 3 and fields[1].isdigit()
                  and 0 < int(fields[1]) < MAX_TIMESTAMP]
        return max(points, default=0)

    def snapshot(self):
        package = self.shell("dumpsys", "package", APP)
        uid = re.search(r"\buserId=(\d+)", package)
        audio = self.shell("dumpsys", "audio") if uid else ""
        return {
            "time": time.strftime("%Y-%m-%d %H:%M:%S %z"),
            "surface_present_ns": self.last_present(),
            "cast_audio_started": bool(uid and re.search(
                rf"u/pid:{uid[1]}/\d+[^\n]*state:started", audio)),
            "receiver_reverse": any(row.split()[-2:-1] == ["tcp:28761"]
                                    for row in self.run("reverse", "--list").splitlines()),
        }

    def doctor(self):
        properties = ("ro.product.model", "ro.build.fingerprint", "ro.build.version.sdk",
                      "ro.product.cpu.abilist", "sys.usb.state")
        details = {key: self.shell("getprop", key).strip() for key in properties}
        details["display_size"] = self.shell("wm", "size").strip()
        details["display_density"] = self.shell("wm", "density").strip()
        details["memory"] = self.shell("cat", "/proc/meminfo").splitlines()[0].strip()
        details["webview"] = next((row.strip() for row in self.shell(
            "dumpsys", "webviewupdate").splitlines() if "Current WebView package" in row), None)
        package = self.shell("dumpsys", "package", APP)
        details["cast_package"] = [row.strip() for row in package.splitlines()
                                   if "versionName=" in row or "versionCode=" in row]
        inventory = self.shell("pm", "list", "features").splitlines()
        details["usb_audio_features"] = [row for row in inventory
                                         if "android.hardware.usb" in row or "android.hardware.microphone" in row]
        return details


def wait_for(action, timeout):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            if (result := action()) is not None:
                return result
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
            pass  # A pending physical USB change can interrupt an ADB read.
        time.sleep(0.15)
    return None


def usb_trials(device, count, path):
    evidence = []
    with path.open("x", encoding="utf-8"):
        pass
    try:
        for trial in range(1, count + 1):
            print(f"第 {trial}/{count} 轮。保持设备供电并让标准档显示动态画面。", flush=True)
            input("画面连续更新后按回车开始监测。")
            baseline = device.last_present()
            if not baseline or wait_for(
                    lambda: time.monotonic() if (device.last_present() or 0) > baseline else None, 5) is None:
                raise ValueError("拔线前没有持续呈现。恢复画面后再试。")
            baseline = device.last_present()
            if not baseline:
                raise ValueError("拔线前基线已消失。按提示开始下一次运行。")
            print("现在拔下 USB 数据线。", flush=True)
            offline = wait_for(lambda: time.monotonic() if device.state() != "device" else None, 90)
            if offline is None:
                raise ValueError("90 秒内未观察到离线。")
            print("已观察到离线。现在插回 USB，等待自动回画。", flush=True)
            online = wait_for(lambda: time.monotonic() if device.state() == "device" else None, 90)
            if online is None:
                evidence.append({"trial": trial, "outcome": "ADB 未重新在线"})
                break
            try:
                post_attach = device.last_present()
            except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
                post_attach = None
            baseline = max(baseline, post_attach or 0)
            first = wait_for(lambda: time.monotonic() if (device.last_present() or 0) > baseline else None, 15)
            elapsed = round(first - online, 3) if first is not None else None
            row = {"trial": trial, "adb_to_observed_fresh_present_s": elapsed,
                   "outcome": "达到目标" if elapsed is not None and elapsed <= 5 else "超时或无新呈现"}
            evidence.append(row)
            print(json.dumps(row, ensure_ascii=False), flush=True)
    finally:
        path.write_text(json.dumps(evidence, ensure_ascii=False, indent=2) + "\n")
    return len(evidence) == count and all(row["outcome"] == "达到目标" for row in evidence)


def measurements(path, mode, unit, fps):
    if unit == "frames" and (fps is None or not math.isfinite(fps) or fps <= 0):
        raise ValueError("使用帧号必须通过 --fps 指定原片固定帧率。变帧率用 seconds。")
    before, after = ("mac", "pro8") if mode == "video" else ("flash", "sound")
    values = []
    ids = set()
    with path.open(encoding="utf-8-sig", newline="") as file:
        rows = csv.DictReader(file)
        if not set(("id", before, after)).issubset(rows.fieldnames or []):
            raise ValueError(f"缺少 CSV 列：id,{before},{after}")
        for row in rows:
            ident = row["id"].strip()
            a, b = float(row[before]), float(row[after])
            if not ident or ident in ids or not all(math.isfinite(x) and x >= 0 for x in (a, b)):
                raise ValueError(f"第 {rows.line_num} 行的编号或时间无效。")
            if unit == "frames" and not all(x.is_integer() for x in (a, b)):
                raise ValueError(f"第 {rows.line_num} 行帧编号需要整数。")
            ids.add(ident)
            values.append((b - a) * (1000 / fps if unit == "frames" else 1000))
    if not values:
        raise ValueError("CSV 没有样本。")
    if mode == "video" and any(value < 0 for value in values):
        raise ValueError("画面延迟出现负值。先核对两端编号和首次呈现标记。")
    def p95(series):
        return sorted(series)[math.ceil(.95 * len(series)) - 1]
    report = {"samples": len(values), "p50_ms": round(statistics.median(values), 3),
              "p95_ms": round(p95(values), 3), "range_ms": [round(min(values), 3), round(max(values), 3)]}
    if mode == "av":
        report["absolute_p95_ms"] = round(p95(list(map(abs, values))), 3)
        report["timing"] = "正值表示声音在闪光之后"
        report["outcome"] = "样本不足" if len(values) < 30 else "待按确认的音画门槛评估"
    else:
        report["outcome"] = ("样本不足" if len(values) < 30 else
                             "达到目标" if p95(values) <= 160 + 1e-6 else "超过画面 P95 160 ms")
    return report


def media_frames(file, path):
    probe = shutil.which("ffprobe")
    if probe is None:
        raise ValueError("frames 需要本机已安装 ffprobe。")
    metadata = json.loads(output(probe, "-v", "error", "-select_streams", "v:0", "-show_frames",
                                 "-show_entries", "frame=best_effort_timestamp_time", "-of", "json",
                                 str(file.resolve()), timeout=90))
    frames = metadata.get("frames", [])
    if not frames or any("best_effort_timestamp_time" not in row for row in frames):
        raise ValueError("原片缺少可用视频帧时间戳。")
    with path.open("x", encoding="utf-8", newline="") as target:
        rows = csv.writer(target)
        rows.writerow(("frame", "seconds"))
        rows.writerows((index, row["best_effort_timestamp_time"]) for index, row in enumerate(frames))
    print(f"{len(frames)} 帧已写入 {path}")



def audio_onsets(file, path, threshold):
    ffmpeg = shutil.which("ffmpeg")
    if ffmpeg is None:
        raise ValueError("pulses 需要本机已安装 ffmpeg。")
    if not math.isfinite(threshold) or not -90 <= threshold < 0:
        raise ValueError("--threshold-db 必须在 [-90, 0) dBFS。")
    filters = (
        "bandpass=f=1800:width_type=h:width=140,aresample=48000,"
        "asetnsamples=n=480:p=0,astats=metadata=1:reset=1,"
        "ametadata=mode=print:key=lavfi.astats.Overall.Peak_level:file=-"
    )
    text = output(ffmpeg, "-nostdin", "-hide_banner", "-loglevel", "error", "-copyts",
                  "-i", str(file.resolve()), "-map", "0:a:0", "-vn", "-af", filters,
                  "-f", "null", "-", timeout=90)
    hits = []
    stamp = None
    active = False
    for line in text.splitlines():
        if match := re.search(r"pts_time:([^ ]+)", line):
            stamp = float(match[1])
        elif stamp is not None and line.startswith("lavfi.astats.Overall.Peak_level="):
            peak = float(line.split("=", 1)[1])
            if peak >= threshold and not active:
                hits.append((stamp, peak))
            active = peak >= threshold
    with path.open("x", encoding="utf-8", newline="") as target:
        rows = csv.writer(target)
        rows.writerow(("candidate", "seconds", "threshold_crossing_dbfs"))
        rows.writerows((index, stamp, peak) for index, (stamp, peak) in enumerate(hits, 1))
    print(f"{len(hits)} 个声响候选已写入 {path}，需听原片确认单一起音。")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", help="USB 目标序列号，多台设备时必填")
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("doctor", help="读设备/固件/已安装版本")
    snapshot = sub.add_parser("watch", help="记录音轨和画面呈现状态，不保存屏幕或声音")
    snapshot.add_argument("--seconds", type=int, default=15)
    usb = sub.add_parser("usb", help="提示物理拔插并计时")
    usb.add_argument("--rounds", type=int, default=5)
    usb.add_argument("--out", type=Path, required=True)
    latency = sub.add_parser("measure", help="从现场人工标记计算 P50/P95")
    latency.add_argument("mode", choices=("video", "av"))
    latency.add_argument("csv", type=Path)
    latency.add_argument("--unit", choices=("frames", "seconds"), default="seconds")
    latency.add_argument("--fps", type=float)
    frames = sub.add_parser("frames", help="用 ffprobe 生成原片帧时间戳")
    frames.add_argument("video", type=Path)
    frames.add_argument("--out", type=Path, required=True)
    pulses = sub.add_parser("pulses", help="列出原片中 1.8 kHz 声响的候选起点")
    pulses.add_argument("video", type=Path)
    pulses.add_argument("--out", type=Path, required=True)
    pulses.add_argument("--threshold-db", type=float, default=-35)
    args = parser.parse_args()
    try:
        if args.command == "measure":
            print(json.dumps(measurements(args.csv, args.mode, args.unit, args.fps),
                             ensure_ascii=False, indent=2))
            return 0
        if args.command == "frames":
            media_frames(args.video, args.out)
            return 0
        if args.command == "pulses":
            audio_onsets(args.video, args.out, args.threshold_db)
            return 0
        device = USB(args.serial)
        if args.command == "doctor":
            print(json.dumps(device.doctor(), ensure_ascii=False, indent=2))
        elif args.command == "usb":
            if args.rounds < 1:
                raise ValueError("--rounds 至少为 1")
            return 0 if usb_trials(device, args.rounds, args.out) else 1
        else:
            if args.seconds < 1:
                raise ValueError("--seconds 至少为 1")
            deadline = time.monotonic() + args.seconds
            while time.monotonic() < deadline:
                try:
                    row = device.snapshot() if device.state() == "device" else {"usb": device.state()}
                    print(json.dumps(row, ensure_ascii=False), flush=True)
                except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
                    print(json.dumps({"usb": "ADB 采样中断"}), flush=True)
                time.sleep(.5)
        return 0
    except (OSError, ValueError, TypeError, AttributeError, EOFError, subprocess.SubprocessError) as exc:
        print(f"取证中止：{exc}", file=sys.stderr)
        return 2
    except KeyboardInterrupt:
        return 130


if __name__ == "__main__":
    sys.exit(main())
