#!/usr/bin/env python3
"""Start a disposable Android emulator and open Hex in Settings search."""

import argparse
import os
from pathlib import Path
import re
import socket
import subprocess
import sys
import tempfile
import time
from xml.etree import ElementTree

ANDROID = Path(__file__).resolve().parents[1]
IME = "ly.anoma.hex/.keyboard.HexKeyboard"


def shell(command, *args, timeout=15):
    result = subprocess.run([command, *args], check=True, capture_output=True,
                            text=True, timeout=timeout)
    return result.stdout


def make_avd(source_name, home, name):
    source_home = Path(os.environ.get("ANDROID_AVD_HOME") or
                       Path(os.environ.get("ANDROID_USER_HOME") or Path.home() / ".android") / "avd")
    pointer = source_home / f"{source_name}.ini"
    source = dict(line.split("=", 1) for line in pointer.read_text().splitlines() if "=" in line)
    source_config = Path(source["path"]) / "config.ini"
    config = dict(line.split("=", 1) for line in source_config.read_text().splitlines() if "=" in line)
    if config.get("abi.type") != "arm64-v8a":
        raise ValueError("Choose an ARM64 AVD for Hex's debug APK")
    target = source["target"]
    avd = home / f"{name}.avd"
    avd.mkdir()
    (home / f"{name}.ini").write_text(f"avd.ini.encoding=UTF-8\npath={avd}\ntarget={target}\n")
    # Reuse the installed system image and screen dimensions with fresh guest storage.
    keys = ("abi.type", "image.sysdir.1", "tag.id", "tag.ids", "hw.cpu.arch",
            "hw.lcd.density", "hw.lcd.height", "hw.lcd.width", "hw.ramSize",
            "disk.dataPartition.size", "PlayStore.enabled")
    settings = [f"{key}={config[key]}" for key in keys if key in config]
    settings.extend((f"AvdId={name}", f"target={target}", "hw.keyboard=yes", "hw.audioInput=no"))
    (avd / "config.ini").write_text("\n".join(settings) + "\n")


def wait_for(label, deadline, process, check):
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"Emulator exited while waiting for {label}")
        try:
            if check():
                return
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ElementTree.ParseError):
            pass
        time.sleep(1)
    raise RuntimeError(f"Timed out waiting for {label}")


def open_search(adb, process, deadline):
    adb("shell", "am", "start", "-a", "android.settings.SETTINGS")

    def focus_search():
        adb("shell", "uiautomator", "dump", "/data/local/tmp/hex-ui.xml")
        xml = adb("exec-out", "cat", "/data/local/tmp/hex-ui.xml")
        nodes = list(ElementTree.fromstring(xml.strip()).iter("node"))
        for node in nodes:
            name = node.get("resource-id", "").rsplit("/", 1)[-1]
            if (name in ("search_action_bar", "search_bar", "open_search_view_edit_text")
                    or node.get("text", "").lower() == "search settings"):
                x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.attrib["bounds"]))
                adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
                return True
        return False

    wait_for("the Settings search control", deadline, process, focus_search)
    wait_for("the Hex keyboard to appear", deadline, process,
             lambda: "mInputShown=true" in adb("shell", "dumpsys", "input_method"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--avd", required=True, help="existing ARM64 AVD to use as a template")
    parser.add_argument("--apk", type=Path, default=ANDROID / "app/build/outputs/apk/debug/app-debug.apk")
    parser.add_argument("--port", type=int, default=5580, help="even emulator console port")
    parser.add_argument("--timeout", type=int, default=180, help="seconds allowed for startup")
    parser.add_argument("command", nargs=argparse.REMAINDER, help="optional smoke command after --")
    args = parser.parse_args()
    if not (5554 <= args.port <= 5682 and args.port % 2 == 0) or args.timeout < 1:
        parser.error("Use an even port from 5554 to 5682 and a positive timeout")
    if not re.fullmatch(r"[A-Za-z0-9_.-]+", args.avd) or args.avd in (".", ".."):
        parser.error("Use an AVD name from emulator -list-avds")
    if not args.apk.is_file():
        parser.error(f"Build the debug APK first or pass --apk. Missing {args.apk}")
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
               or Path.home() / "Library/Android/sdk").expanduser().resolve()
    adb_path = sdk / "platform-tools/adb"
    emulator = sdk / "emulator/emulator"
    serial = f"emulator-{args.port}"

    def adb(*command, timeout=12):
        return shell(adb_path, "-s", serial, *command, timeout=timeout)

    log_dir = ANDROID / "build" / "emulator-smoke"
    log_dir.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="hex-avd-") as scratch:
        home = Path(scratch)
        name = home.name
        log = log_dir / f"{name}.log"
        process = None
        try:
            for port in (args.port, args.port + 1):
                with socket.socket() as probe:
                    probe.bind(("127.0.0.1", port))
            make_avd(args.avd, home, name)
            env = {**os.environ, "ANDROID_HOME": str(sdk), "ANDROID_AVD_HOME": scratch}
            with log.open("w") as output:
                process = subprocess.Popen(
                    [emulator, "-avd", name, "-port", str(args.port), "-no-window",
                     "-no-audio", "-no-snapshot"], env=env, stdout=output, stderr=subprocess.STDOUT)
            deadline = time.monotonic() + args.timeout
            wait_for("the disposable AVD to connect", deadline, process,
                     lambda: adb("emu", "avd", "name").splitlines()[0:1] == [name])
            wait_for("Android to boot", deadline, process,
                     lambda: adb("shell", "getprop", "sys.boot_completed").strip() == "1")
            adb("shell", "wm", "dismiss-keyguard")
            wait_for("Android to unlock", deadline, process,
                     lambda: "RUNNING_UNLOCKED" in adb("shell", "dumpsys", "activity", "users"))
            adb("install", str(args.apk.resolve()), timeout=60)
            adb("shell", "settings", "put", "secure", "show_ime_with_hard_keyboard", "1")
            adb("shell", "ime", "enable", IME)
            adb("shell", "ime", "set", IME)
            if adb("shell", "settings", "get", "secure", "default_input_method").strip() != IME:
                raise RuntimeError("Android did not select Hex as the current input method")
            open_search(adb, process, time.monotonic() + 35)
            print(f"Hex is active in Settings search on {serial}. Emulator log at {log}", flush=True)
            command = args.command[1:] if args.command[:1] == ["--"] else args.command
            if command:
                env.update(ANDROID_SERIAL=serial, PATH=f"{adb_path.parent}{os.pathsep}{env.get('PATH', '')}")
                return subprocess.run(command, env=env).returncode
            return 0
        except (OSError, KeyError, ValueError, RuntimeError, subprocess.SubprocessError) as exc:
            detail = (getattr(exc, "stderr", None) or "").strip()
            print(f"{serial}: {exc}\n{detail}\nEmulator log at {log}", file=sys.stderr)
            return 1
        finally:
            if process is not None and process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


if __name__ == "__main__":
    sys.exit(main())
