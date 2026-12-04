#!/usr/bin/env python3
"""Save one real Pro 8 screen exactly as displayed; no taps or app switching."""

import argparse
from pathlib import Path
import re
import subprocess

ADB = "/opt/homebrew/share/android-commandlinetools/platform-tools/adb"
OUTPUT = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="USB serial from adb devices -l")
    parser.add_argument("--name", required=True, help="PNG filename, e.g. live-source-picker.png")
    args = parser.parse_args()
    if Path(args.name).name != args.name or not args.name.lower().endswith(".png"):
        parser.error("--name must be a PNG filename without a directory")
    subprocess.run([ADB, "-s", args.serial, "get-state"], check=True, capture_output=True, timeout=10)
    image = subprocess.check_output(
        [ADB, "-s", args.serial, "exec-out", "screencap", "-p"], timeout=20)
    if len(image) < 1000 or not image.startswith(b"\x89PNG"):
        raise RuntimeError("设备未返回有效截图")
    target = OUTPUT / args.name
    with target.open("xb") as result:
        result.write(image)
    print(target)


if __name__ == "__main__":
    main()
