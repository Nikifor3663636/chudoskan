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
    finally:
        pc.close()
