#!/usr/bin/env python3
"""Проверка собранной ПК-версии: desktop_check.py <программа> <папка снимков>.

Запускает программу с пустыми данными и ждёт, что она создаст проект с заданиями, найдёт rustc
и сама засчитает задание, когда его файл сохранили с верным решением, — как это делает RustRover."""
import json
import os
import platform
import subprocess
import sys
import tempfile
import time
from pathlib import Path


class Desktop:
    """ПК-версия со своими данными: обычные настройки пользователя не трогает."""

    def __init__(self, launcher: str, shots: str, code: str | None = None):
        self.shots = Path(shots).resolve()
        self.shots.mkdir(parents=True, exist_ok=True)
        self.dir = Path(tempfile.mkdtemp(prefix="rust-steps-"))
        self.data, self.project = self.dir / "data", self.dir / "project"
        self.data.mkdir()
        settings = {"device": "c0ffee01", "name": "Проверочный ПК", "workspace": str(self.project), **({"code": code} if code else {})}
        (self.data / "settings.json").write_text(json.dumps(settings), "utf-8")
        self.log = open(self.shots / "desktop.log", "wb")
        self.process = subprocess.Popen([str(Path(launcher).resolve())], env={**os.environ, "RUST_STEPS_DATA": str(self.data)}, stdout=self.log, stderr=self.log)

    def read(self, name: str) -> dict:
        try:
            return json.loads((self.data / name).read_text("utf-8"))
        except (OSError, ValueError):
            return {}

    def wait(self, what: str, check, seconds: int = 90):
        end = time.time() + seconds
        while time.time() < end:
            if self.process.poll() is not None:
                raise SystemExit(f"Программа закрылась сама (код {self.process.returncode}), ждали: {what}\n{self.text()}")
            if value := check():
                print("✓", what, flush=True)
                return value
            time.sleep(1)
        raise SystemExit(f"✗ не дождались: {what}\n{self.text()}")

    def text(self) -> str:
        return (self.shots / "desktop.log").read_text("utf-8", "replace")[-4000:]

    def file(self, task: str) -> Path:
        return self.project / "src" / task.split("-")[0] / (task.replace("-", "_") + ".rs")

    def solve(self, task: str, before: str, after: str):
        """Правит файл задания так, как это сделал бы человек в RustRover."""
        path = self.file(task)
        text = path.read_text("utf-8")
        if before not in text:
            raise SystemExit(f"В {path} нет «{before}»:\n{text}")
        path.write_text(text.replace(before, after, 1), "utf-8")
        self.wait(f"решение {task} из файла засчитано", lambda: task in self.read("progress.json").get("done", {}))

    def shot(self, name: str):
        path = str(self.shots / f"{name}.png")
        command = {
            "Windows": ["powershell", "-NoProfile", "-Command", "Add-Type -AssemblyName System.Windows.Forms,System.Drawing; $b=[Windows.Forms.SystemInformation]::VirtualScreen; $i=New-Object Drawing.Bitmap $b.Width,$b.Height; [Drawing.Graphics]::FromImage($i).CopyFromScreen($b.Location,[Drawing.Point]::Empty,$b.Size); $i.Save('" + path + "')"],
            "Darwin": ["screencapture", "-x", path],
        }.get(platform.system(), ["import", "-window", "root", path])
        done = subprocess.run(command, capture_output=True, text=True)
        print("снимок", name, "" if done.returncode == 0 else done.stderr.strip()[:300], flush=True)

    def close(self):
        self.process.terminate()
        try:
            self.process.wait(20)
        except subprocess.TimeoutExpired:
            self.process.kill()


def windows_frame(pc: Desktop):
    """Окно без системного заголовка: круглые кнопки на месте и работают, окно таскается за верх."""
    import ctypes
    from ctypes import wintypes

    user = ctypes.WinDLL("user32", use_last_error=True)
    gdi = ctypes.WinDLL("gdi32")
    user.SetProcessDPIAware()
    user.FindWindowW.restype = wintypes.HWND
    user.GetDC.restype = wintypes.HDC
    gdi.GetPixel.argtypes = [wintypes.HDC, ctypes.c_int, ctypes.c_int]
    for name in ("GetWindowRect", "IsIconic", "IsZoomed", "IsWindowVisible", "ShowWindow", "SetForegroundWindow"):
        getattr(user, name).argtypes = {"GetWindowRect": [wintypes.HWND, ctypes.POINTER(wintypes.RECT)], "ShowWindow": [wintypes.HWND, ctypes.c_int]}.get(name, [wintypes.HWND])

    window = pc.wait("окно открыто", lambda: user.FindWindowW(None, "Rust по шагам"))
    k = user.GetDpiForWindow(wintypes.HWND(window)) / 96

    def rect():
        r = wintypes.RECT()
        user.GetWindowRect(window, ctypes.byref(r))
        return r.left, r.top, r.right, r.bottom

    class Point(ctypes.Structure):
        _fields_ = [("x", ctypes.c_long), ("y", ctypes.c_long)]

    def origin():
        """Верхний левый угол содержимого: у окна Windows есть невидимая рамка для изменения размера."""
        p = Point(0, 0)
        user.ClientToScreen(wintypes.HWND(window), ctypes.byref(p))
        return p.x, p.y

    def at(x, y):
        ox, oy = origin()
        return int(ox + x * k), int(oy + y * k)

    def pixel(x, y):
        dc = user.GetDC(None)
        c = gdi.GetPixel(dc, *at(x, y))
        user.ReleaseDC(None, dc)
        return c & 255, c >> 8 & 255, c >> 16 & 255

    def mouse(flag):
        user.mouse_event(flag, 0, 0, 0, 0)
        time.sleep(0.12)

    def move(x, y):
        user.SetCursorPos(*at(x, y))
        time.sleep(0.12)

    def click(x, y):
        move(x - 3, y)
        move(x, y)
        mouse(2)
        mouse(4)
        time.sleep(0.8)

    def expect(what, ok, extra=""):
        print("✓" if ok else "✗", what, extra, flush=True)
        if not ok:
            pc.shot("frame-failed")
            raise SystemExit(f"✗ {what} {extra}\n{pc.text()}")

    user.SetForegroundWindow(window)
    move(700, 500)
    time.sleep(1)
    near = lambda a, b: all(abs(p - q) < 40 for p, q in zip(a, b))
    lights = [pixel(x, 24) for x in (24, 44, 64)]
    print("размер окна", rect(), "масштаб", k, "кнопки", lights, "верх справа", [pixel(x, 12) for x in (900, 1000, 1100, 1180)])
    expect("красная, жёлтая и зелёная кнопки на боковой панели", near(lights[0], (255, 95, 87)) and near(lights[1], (254, 188, 46)) and near(lights[2], (40, 200, 64)), lights)
    expect("системного заголовка нет", len({pixel(x, 12) for x in range(400, 1200, 20)}) == 1)

    before = rect()
    move(600, 12)
    mouse(2)
    for d in range(10, 90, 10):
        move(600 + 10, 12 + 10) if d == 10 else user.mouse_event(1, 10, 10, 0, 0)
        time.sleep(0.05)
    mouse(4)
    time.sleep(0.5)
    after = rect()
    expect("окно таскается за верх", after[0] != before[0] and after[2] - after[0] == before[2] - before[0], f"{before} → {after}")

    click(64, 24)
    expect("зелёная разворачивает", bool(user.IsZoomed(window)), rect())
    pc.shot("frame-maximized")
    click(64, 24)
    expect("и возвращает размер", not user.IsZoomed(window), rect())
    move(600, 12)
    for _ in range(2):
        mouse(2)
        mouse(4)
    time.sleep(0.8)
    expect("двойной щелчок по верху разворачивает", bool(user.IsZoomed(window)))
    user.ShowWindow(window, 9)
    time.sleep(0.8)

    # Кнопка на той же высоте, что и полоса перетаскивания: нажатие должно достаться ей.
    click(100, 108 + 3)  # «Книга»
    time.sleep(1.5)
    pc.shot("frame-book")
    width = (rect()[2] - rect()[0]) / k
    lang = lambda: pc.read("settings.json").get("lang", "ru")
    was = lang()
    for x in (width - 128, width - 136, width - 120):
        click(x, 25)
        time.sleep(1)
        if lang() != was:
            break
    expect("кнопки в верхней полосе нажимаются", lang() != was, f"язык книги {was} → {lang()}")
    pc.shot("frame-english")

    click(44, 24)
    expect("жёлтая сворачивает", bool(user.IsIconic(window)))
    user.ShowWindow(window, 9)
    time.sleep(1)
    click(24, 24)
    expect("красная прячет окно в трей", not user.IsWindowVisible(window) and pc.process.poll() is None)


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    pc = Desktop(sys.argv[1], sys.argv[2])
    try:
        pc.wait("проект с заданиями создан", lambda: pc.file("ch01-02-a").exists() and (pc.project / "Cargo.toml").exists())
        pc.wait("код связи создан", lambda: pc.read("settings.json").get("code"))
        time.sleep(5)
        pc.shot("start")
        pc.solve("ch01-02-a", '"Привет, мир"', '"Привет, Rust!"')
        time.sleep(1)
        pc.shot("solved")
        if platform.system() == "Windows":
            windows_frame(pc)
        print("Всё сходится.", pc.text())
    finally:
        pc.close()
