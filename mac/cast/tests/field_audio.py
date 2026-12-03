#!/usr/bin/env python3
"""Build and run the isolated Phase 7 USB speaker or microphone field fixture."""

import argparse
from concurrent.futures import ThreadPoolExecutor
import math
import os
from pathlib import Path
import re
import secrets
import socket
import struct
import subprocess
import sys
import tempfile
import time

from field_check import USB, wait_for


PACKAGE = "local.aicodeck.qa.fieldaudio"
COMPONENT = PACKAGE + "/local.aicodeck.pro8.cast.FieldAudioActivity"
ANDROID = Path(__file__).resolve().parents[3] / "android/cast"


def command(*args, **options):
    subprocess.run(args, check=True, **options)


def build(out):
    sdk = Path(os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME")
               or "/opt/homebrew/share/android-commandlinetools")
    tools = sdk / "build-tools" / os.environ.get("ANDROID_BUILD_TOOLS_VERSION", "34.0.0")
    android = sdk / "platforms/android-34/android.jar"
    bundled = Path("/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home")
    java = Path(os.environ["JAVA_HOME"]) if "JAVA_HOME" in os.environ else bundled
    if not android.is_file() or not (java / "bin/javac").is_file():
        raise ValueError("需要 Android SDK Platform 34 和 JDK 17。可设置 ANDROID_SDK_ROOT 和 JAVA_HOME。")
    env = {**os.environ, "JAVA_HOME": str(java)}
    fixture = ANDROID / "tests/field-audio"
    (out / "classes").mkdir()
    (out / "dex").mkdir()
    command(java / "bin/javac", "--release", "8", "-encoding", "UTF-8", "-cp", android, "-d", out / "classes",
            fixture / "FieldAudioActivity.java", ANDROID / "src/local/aicodeck/pro8/cast/CastAudio.java")
    command(java / "bin/jar", "cf", out / "classes.jar", "-C", out / "classes", ".")
    command(tools / "d8", "--min-api", "28", "--lib", android, "--output", out / "dex",
            out / "classes.jar", env=env)
    unsigned = out / "unsigned.apk"
    command(tools / "aapt2", "link", "-I", android, "--manifest", fixture / "AndroidManifest.xml", "-o", unsigned)
    command("zip", "-q", "-j", unsigned, out / "dex/classes.dex")
    command(tools / "zipalign", "-f", "4", unsigned, out / "aligned.apk")
    key = out / "qa.keystore"
    command(java / "bin/keytool", "-genkeypair", "-keystore", key, "-storepass", "android",
            "-keypass", "android", "-alias", "field", "-keyalg", "RSA", "-validity", "365",
            "-dname", "CN=Aico Deck Temporary Field QA")
    apk = out / "field-audio.apk"
    command(tools / "apksigner", "sign", "--ks", key, "--ks-pass", "pass:android",
            "--out", apk, out / "aligned.apk", env=env)
    command(tools / "apksigner", "verify", apk, env=env)
    return apk


def speaker(peer):
    samples = [int(1600 * math.sin(2 * math.pi * 750 * index / 48000)) for index in range(960)]
    tone = b"".join(struct.pack("<hh", x, x) for x in samples)
    silence = bytes(len(tone))
    began = time.monotonic()
    for index in range(300):
        time.sleep(max(0, began + index * .02 - time.monotonic()))
        block = tone if index % 50 < 18 else silence
        peer.sendall(struct.pack(">H", len(block)) + block)
    peer.sendall(b"\0\0")
    print("Mac 已发送 6 秒合成试音。请记录 Pro 8 实际听到的声音、音量及停止时是否静音。")


def speaker_check(device, peer, uid):
    def playing():
        dump = device.shell("dumpsys", "audio")
        return re.search(rf"u/pid:{uid}/\d+[^\n]*state:started", dump)

    with ThreadPoolExecutor(max_workers=1) as workers:
        active = workers.submit(wait_for, playing, 7)
        speaker(peer)
        if active.result() is None:
            raise ValueError("试音期间未观察到验收包的活动 AudioTrack。")
    if wait_for(lambda: True if not playing() else None, 5) is None:
        raise ValueError("试音结束后音轨仍为活动状态。")
    if device.last_present():
        raise ValueError("试音结束时仍存在正式投屏呈现层，需先退出原投屏。")
    print("X08A 观测到活动 AudioTrack，试音结束后已释放。")


def microphone(peer, source):
    blocks = []
    total = 0
    while size_bytes := source.read(2):
        size, = struct.unpack(">H", size_bytes)
        if size == 0:
            break
        if not 0 < size <= 1920 or size % 2:
            raise ValueError("麦克风帧长度无效")
        pcm = source.read(size)
        if len(pcm) != size:
            raise ValueError("麦克风帧中断")
        samples = [n for n, in struct.iter_unpack("<h", pcm)]
        blocks.append(math.sqrt(sum(x * x for x in samples) / len(samples)))
        total += len(samples)
        peer.sendall(b"\x01")
        if len(blocks) % 50 == 0:
            print(f"收到 {total / 48000:.1f} 秒，最近一秒峰值 RMS {max(blocks[-50:]):.1f}", flush=True)
    if not blocks:
        raise ValueError("Mac 没收到样本。确认已在 Pro 8 授权并点开始录音。")
    print(f"Mac 共收到 {total / 48000:.2f} 秒麦克风 PCM，分块最大 RMS {max(blocks):.1f}。")


def exercise(device, apk, mode):
    if device.shell("pm", "list", "packages", PACKAGE).strip():
        raise ValueError("设备已有同名独立验收包。请在设备设置核对后处理再重试。")
    with socket.socket() as server:
        server.bind(("127.0.0.1", 0))
        server.listen(1)
        server.settimeout(100)
        host_port = server.getsockname()[1]
        remote = f"tcp:{secrets.randbelow(16000) + 49152}"
        local = f"tcp:{host_port}"
        token = secrets.token_hex(16)
        installed = mapped = False
        try:
            device.run("install", str(apk))
            installed = True
            device.run("reverse", "--no-rebind", remote, local)
            mapped = True
            device.shell("am", "start", "-n", COMPONENT, "--ei", "port", remote.split(":")[1],
                         "--es", "token", token, "--es", "mode", mode)
            if mode == "mic":
                print("请在 Pro 8 点开始录音，亲自授予录音权限，再点开始。先安静一秒，再在设备旁拍两下手。", flush=True)
            with server.accept()[0] as peer, peer.makefile("rb") as source:
                peer.settimeout(4)
                size, = struct.unpack(">H", source.read(2))
                if size != len(token) or source.read(size) != token.encode():
                    raise ValueError("USB 验收连接认证失败。")
                if mode == "speaker":
                    match = re.search(r"\buserId=(\d+)", device.shell("dumpsys", "package", PACKAGE))
                    if not match:
                        raise ValueError("无法读取验收包 UID。")
                    speaker_check(device, peer, match[1])
                else:
                    microphone(peer, source)
        finally:
            if device.state() == "device":
                if mapped and any(row.split()[-2:] == [remote, local]
                                  for row in device.run("reverse", "--list").splitlines()):
                    device.run("reverse", "--remove", remote)
                if installed:
                    device.run("uninstall", PACKAGE)
            elif installed:
                print(f"设备离线。重新接通后在设备设置移除临时包 {PACKAGE}。", file=sys.stderr)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("speaker", "mic"))
    parser.add_argument("--serial")
    args = parser.parse_args()
    try:
        device = USB(args.serial)
        with tempfile.TemporaryDirectory(prefix="aico-field-audio-") as directory:
            exercise(device, build(Path(directory)), args.mode)
        return 0
    except subprocess.SubprocessError as error:
        print(f"声音验收命令未成功：{type(error).__name__}", file=sys.stderr)
        return 2
    except (ValueError, OSError, struct.error) as error:
        print(f"声音验收中止：{error}", file=sys.stderr)
        return 2
    except KeyboardInterrupt:
        return 130


if __name__ == "__main__":
    sys.exit(main())
