#!/usr/bin/env python3
"""Inspect, apply or restore the Pro 8 keyboard layout and default HOME over USB."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import sys
import time

PACKAGE = "local.aicodeck.pro8"
ENTRY = PACKAGE + "/.HomeEntry"
LAYOUT = PACKAGE + "/" + PACKAGE + ".PowerKeyboardLayouts/pro8_power"
RESOLVER = "android/com.android.internal.app.ResolverActivity"


def adb(*args):
    return subprocess.check_output(["adb", "-d", *args], text=True).strip()


def shell(*args):
    return adb("shell", *args)


def input_state(*args):
    package_path = shell("pm", "path", PACKAGE)
    if not package_path.startswith("package:"):
        raise RuntimeError("请先安装 Aico Deck APK")
    apk = package_path.splitlines()[0].removeprefix("package:")
    process = subprocess.run(
        ["adb", "-d", "shell", "env", "CLASSPATH=" + apk, "app_process", "/system/bin",
         PACKAGE + ".PowerKeyShell", *args],
        text=True, capture_output=True,
    )
    for line in reversed(process.stdout.splitlines()):
        try:
            result = json.loads(line)
        except json.JSONDecodeError:
            continue
        if isinstance(result, dict) and "ok" in result:
            if not result["ok"]:
                raise RuntimeError(result.get("error", "系统未接受按键操作"))
            return result
    raise RuntimeError("无法读取按键助手结果")


def default_home():
    result = shell("pm", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN",
                   "-c", "android.intent.category.HOME")
    lines = result.splitlines()
    return lines[-1] if lines and "/" in lines[-1] else None


def is_vibe(component):
    return component in {ENTRY, PACKAGE + "/" + PACKAGE + ".HomeEntry"}


def layout_active():
    event_hub = shell("dumpsys", "input").split("Input Reader State:")[0]
    blocks = re.split(r"\n    -?\d+: ", event_hub)
    return any(block.startswith("mtk-pmic-keys\n") and
               re.search(r"HaveKeyboardLayoutOverlay:\s+true\b", block) for block in blocks)


def home_candidate():
    result = shell("pm", "query-activities", "--brief", "-a", "android.intent.action.MAIN",
                   "-c", "android.intent.category.HOME")
    return any(is_vibe(line.strip()) for line in result.splitlines())


def install_home():
    shell("cmd", "package", "set-home-activity", "--user", "0", ENTRY)
    if not is_vibe(default_home()):
        raise RuntimeError("系统未将 Aico Deck 选为默认 HOME")


def restore(record, serial):
    if record.get("schema") != 1 or record.get("serial") != serial:
        raise RuntimeError("恢复记录与当前设备不匹配")
    keys = input_state("inspect")
    if keys["descriptor"] != record.get("descriptor"):
        raise RuntimeError("按键设备已变化，停止恢复")
    before = record.get("layout")
    original = record.get("home")
    component_format = r"[A-Za-z0-9_.$/-]{1,500}"
    if (before is not None and (not isinstance(before, str) or not re.fullmatch(component_format, before))
            or original is not None and (not isinstance(original, str) or not re.fullmatch(component_format, original))):
        raise RuntimeError("恢复记录包含无效的组件")

    active_home = default_home()
    if not is_vibe(active_home) and active_home not in {original, RESOLVER, None}:
        raise RuntimeError("默认桌面已由其他操作修改，停止恢复")
    if keys["current"] == LAYOUT and before != LAYOUT:
        restored = input_state("restore", before or "none",
                               "keep" if record.get("vibe_layout_enabled") else "remove")
        if restored["current"] != before:
            raise RuntimeError("未恢复原按键布局")
    elif keys["current"] != before:
        raise RuntimeError("按键布局已由其他操作修改，停止恢复")

    if original and original != RESOLVER and default_home() != original:
        shell("cmd", "package", "set-home-activity", "--user", "0", original)
    if default_home() != original:
        raise RuntimeError("原默认桌面未恢复，请核对系统设置")
    print("已恢复原默认桌面和按键布局")
    if home_candidate():
        print("可在 Aico Deck 长按「设置」关闭候选桌面入口")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=("inspect", "stage", "apply", "restore"))
    parser.add_argument("--state", type=Path, default=Path(__file__).resolve().parent / "build/pro8-home-backup.json")
    options = parser.parse_args()
    serial = adb("get-serialno")
    keys = input_state("inspect")
    home = default_home()
    if options.action == "inspect":
        print(json.dumps({"home": home, "input": keys, "overlay_active": layout_active()}, ensure_ascii=False, indent=2))
        return
    if options.action == "restore":
        restore(json.loads(options.state.read_text()), serial)
        return

    if not keys["supported_layout"]:
        raise RuntimeError("此固件的 PMIC 唤醒策略不支持 HomeView 式的键位覆盖")

    if options.action == "stage":
        if is_vibe(home) or keys["current"] == LAYOUT or home_candidate():
            raise RuntimeError("备份前请恢复原桌面并关闭 Aico Deck 候选入口")
        record = {
            "schema": 1, "serial": serial, "descriptor": keys["descriptor"], "home": home,
            "layout": keys["current"], "vibe_layout_enabled": LAYOUT in keys["enabled_before"],
        }
        options.state.parent.mkdir(parents=True, exist_ok=True)
        with options.state.open("x", encoding="utf-8") as handle:
            json.dump(record, handle, ensure_ascii=False, indent=2)
        print("恢复记录：", options.state)
        print("请在 Aico Deck 长按「设置」并启用候选桌面入口")
        return

    record = json.loads(options.state.read_text())
    if (record.get("schema") != 1 or record.get("serial") != serial
            or record.get("descriptor") != keys["descriptor"] or record.get("layout") != keys["current"]):
        raise RuntimeError("备份与当前设备不匹配，或按键配置已发生变化")
    if home not in {record.get("home"), RESOLVER, None} or not home_candidate():
        raise RuntimeError("请确认已启用 Aico Deck 候选入口，原默认桌面选择没有被其他操作改动")
    try:
        checked = input_state("apply")
        if checked["current"] != LAYOUT:
            raise RuntimeError("按键布局尚未选中")
        for _ in range(10):
            if layout_active():
                break
            time.sleep(.35)
        else:
            raise RuntimeError("输入系统未加载 PMIC 覆盖")
        install_home()
        print("已启用 Aico Deck 默认桌面和 PMIC HOME 映射")
    except Exception:
        restore(record, serial)
        raise


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError) as error:
        print(str(error), file=sys.stderr)
        sys.exit(1)
