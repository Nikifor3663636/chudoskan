#!/usr/bin/env python3
"""Телефон и ПК вместе: phone_check.py <apk> <программа для ПК> <папка снимков>. Эмулятор уже запущен.

Ставит APK, привязывает его к настоящей ПК-версии ссылкой из QR-кода и проверяет обе стороны:
решённое в файле на ПК появляется на телефоне, а решённое на телефоне — в файле на ПК."""
import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from desktop_check import Desktop

APP = "app.ruststeps"
CODE = "ABCDEFGHJKMNPQRS"  # буквы из алфавита кодов связи, без похожих I, L, O


def adb(*args: str, check=True) -> str:
    done = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=120)
    if check and done.returncode != 0:
        raise SystemExit(f"adb {' '.join(args)}: {done.stdout}{done.stderr}")
    return done.stdout


def shell(command: str, check=True) -> str:
    return adb("shell", command, check=check)


class Phone:
    def __init__(self, pc: Desktop):
        self.pc = pc

    def shot(self, name: str):
        time.sleep(1.2)
        with open(self.pc.shots / f"{name}.png", "wb") as f:
            subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=60)
        print("снимок", name, flush=True)

    def nodes(self) -> list[tuple[str, tuple[int, int, int, int]]]:
        for _ in range(5):
            shell("uiautomator dump /sdcard/ui.xml", check=False)
            try:
                root = ET.fromstring(shell("cat /sdcard/ui.xml", check=False))
            except ET.ParseError:
                time.sleep(1)
                continue
            out = []
            for n in root.iter("node"):
                text = n.get("text") or n.get("content-desc") or ""
                box = tuple(map(int, re.findall(r"-?\d+", n.get("bounds", ""))))
                if text and len(box) == 4:
                    out.append((text, box))
            return out
        return []

    def find(self, text: str, seconds=30, scroll=False):
        end = time.time() + seconds
        while time.time() < end:
            found = [b for t, b in self.nodes() if text == t] or [b for t, b in self.nodes() if text in t]
            if found:
                return found[-1]
            if scroll:
                shell("input swipe 540 1500 540 900 300")
            time.sleep(1)
        self.shot("not-found")
        raise SystemExit(f"✗ На экране нет «{text}». Есть: {[t for t, _ in self.nodes()]}")

    def tap(self, text: str, **kw):
        l, t, r, b = self.find(text, **kw)
        shell(f"input tap {(l + r) // 2} {(t + b) // 2}")
        time.sleep(1.2)

    def progress(self) -> dict:
        try:
            return json.loads(shell(f"cat /data/data/{APP}/files/progress.json", check=False))
        except ValueError:
            return {}

    def alive(self):
        crash = [l for l in adb("logcat", "-d", "-b", "crash").splitlines() if APP in l or "FATAL" in l]
        if crash or not shell(f"pidof {APP}", check=False).strip():
            print(adb("logcat", "-d", "-t", "400"))
            raise SystemExit("✗ Приложение упало:\n" + adb("logcat", "-d", "-b", "crash")[-6000:])


def type_text(text: str):
    """`input text` понимает только ASCII, пробел передаётся как %s."""
    quoted = text.replace(" ", "%s").replace("'", "'\\''")
    shell(f"input text '{quoted}'")


def main():
    apk, launcher, shots = sys.argv[1:4]
    adb("root", check=False)
    time.sleep(3)
    adb("wait-for-device")
    shell("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put secure show_ime_with_hard_keyboard 0")
    print("Android", shell("getprop ro.build.version.release").strip(), shell("wm size").strip(), shell("wm density").strip())
    pc = Desktop(launcher, shots, CODE)
    phone = Phone(pc)
    try:
        pc.wait("проект с заданиями создан", lambda: pc.file("ch01-02-a").exists() and (pc.project / "Cargo.toml").exists())
        pc.solve("ch01-02-a", '"Привет, мир"', '"Привет, Rust!"')

        adb("install", "-r", apk)
        adb("logcat", "-c", check=False)
        shell(f"am start -W -n {APP}/.MainActivity")
        phone.find("Сегодня")
        phone.shot("01-today")
        phone.alive()

        # Ссылка из QR-кода: 10.0.2.2 — так эмулятор видит компьютер, на котором запущен.
        shell(f"am start -W -a android.intent.action.VIEW -d 'ruststeps://pair?c={CODE}&h=10.0.2.2&p=47878&n=PC'")
        pc.wait("решённое на ПК дошло до телефона", lambda: "ch01-02-a" in phone.progress().get("done", {}))
        phone.shot("02-paired")
        phone.tap("Настройки")
        phone.find("Проверочный ПК")
        phone.shot("03-settings")
        pc.shot("pc-settings")

        phone.tap("Практика")
        phone.shot("04-practice")
        phone.tap("Счётчик не считает", scroll=True)
        phone.shot("05-task")
        phone.tap("Проверить")
        phone.find("mut", seconds=60)  # rustc на ПК объяснил, чего не хватает
        phone.shot("06-compile-error")

        l, t, r, b = phone.find("count_visitors", seconds=10)
        shell(f"input tap {(l + r) // 2} {t + 20}")
        time.sleep(1)
        phone.shot("07-keyboard")
        # Ctrl+A и новый код поверх: скобки, которые закрываются сами, не должны удвоиться.
        if int(shell("getprop ro.build.version.sdk").strip()) >= 31:
            shell("input keycombination 113 29")
            type_text("fn count_visitors() -> u32 { let mut visitors = 0; visitors += 1; visitors += 2; visitors } fn main() {}")
            time.sleep(1)
            phone.shot("08-typed")
            shell("input keyevent 4")
            time.sleep(1)
            phone.tap("Проверить", scroll=True)
            pc.wait("решённое на телефоне дошло до ПК", lambda: "ch03-01-a" in pc.read("progress.json").get("done", {}))
            phone.shot("09-solved")
            pc.wait("код с телефона записан в файл проекта", lambda: "let mut visitors" in pc.file("ch03-01-a").read_text("utf-8"))
        phone.alive()

        shell("input keyevent 4")
        time.sleep(1)
        phone.tap("Книга")
        phone.shot("10-book")
        phone.tap("С чего начать", scroll=True)
        phone.shot("11-chapter")
        phone.tap("Прогресс")
        phone.shot("12-progress")
        shell("cmd uimode night yes", check=False)
        time.sleep(1)
        phone.shot("13-progress-dark")
        phone.tap("Сегодня")
        phone.shot("14-today-dark")
        phone.tap("Продолжить", seconds=5) if any("Продолжить" in t for t, _ in phone.nodes()) else phone.tap("Начать")
        phone.shot("15-read-dark")
        shell("cmd uimode night no; settings put system font_scale 1.3", check=False)
        time.sleep(1)
        phone.shot("16-read-large")
        shell("settings put system font_scale 1.0; settings put system accelerometer_rotation 0; settings put system user_rotation 1", check=False)
        time.sleep(2)
        phone.shot("17-landscape")
        shell("settings put system user_rotation 0", check=False)
        phone.alive()

        # Прогресс переживает закрытие приложения, связь восстанавливается сама.
        done = phone.progress()["done"]
        shell(f"am force-stop {APP}")
        pc.solve("ch03-01-b", "// затените spaces её длиной", "let spaces = spaces.len();")
        shell(f"am start -W -n {APP}/.MainActivity")
        pc.wait("после перезапуска связь восстановилась", lambda: {*done, "ch03-01-b"} <= {*phone.progress().get("done", {})})
        phone.shot("18-restarted")
        phone.alive()
        print("Всё сходится.")
    finally:
        with open(pc.shots / "logcat.txt", "w", encoding="utf-8") as f:
            f.write(adb("logcat", "-d", check=False))
        pc.close()


if __name__ == "__main__":
    main()
