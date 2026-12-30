#!/usr/bin/env python3
"""Телефон и ПК вместе: phone_check.py <apk> <программа для ПК> <папка снимков>. Эмулятор уже запущен.

Ставит APK, проверяет код без ПК, привязывает телефон к настоящей ПК-версии ссылкой из QR-кода и проверяет обе стороны:
решённое в файле на ПК появляется на телефоне, а решённое на телефоне — в файле на ПК."""
import json
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from desktop_check import Desktop

APP = "app.ruststeps"
CODE = "ABCDEFGHJKMNPQRS"  # буквы из алфавита кодов связи, без похожих I, L, O
PRACTICE = json.loads((Path(__file__).parent / "../app/src/commonMain/composeResources/files/practice.json").read_text("utf-8"))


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
        self.wrong: list[str] = []

    def mismatch(self, want: str):
        """Код в редакторе не тот. Проверка не пройдена, но идём дальше: за один запуск видно все ошибки, а не первую."""
        self.wrong.append(f"✗ Ждали:\n{want!r}\nа в редакторе:\n{self.code()!r}")
        print(self.wrong[-1], flush=True)
        about = re.compile(r"InputMethod|InputDispatcher|InputConnection|InputEvent|ImeTracker|latin|" + re.escape(APP), re.I)
        print(*[l for l in adb("logcat", "-d", "-v", "time", "-t", "600", check=False).splitlines() if about.search(l)][-60:], sep="\n    ", flush=True)

    def shot(self, name: str):
        """Снимок и сразу проверка: экран не пустой, текст не залезает под системные панели и за края."""
        time.sleep(1.2)
        path = self.pc.shots / f"{name}.png"
        with open(path, "wb") as f:
            subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=60)
        out = subprocess.run(["identify", "-format", "%w %h %[fx:mean] %[fx:standard_deviation]", str(path)], capture_output=True, text=True).stdout.split()
        nodes = [n for n in self.nodes() if n[1][2] > n[1][0] and n[1][3] > n[1][1]]
        print(f"снимок {name}: {out}\n   ", " | ".join(f"{t[:40]!r}@{b[0]},{b[1]}-{b[2]},{b[3]}" for t, b in nodes), flush=True)
        if len(out) == 4:
            width, height, spread = int(out[0]), int(out[1]), float(out[3])
            if spread < 0.01:
                raise SystemExit(f"✗ {name}: экран пустой")
            top, bottom = self.bars()
            for t, (l, tp, r, b) in nodes:
                if l < 0 or r > width or tp < 0 or b > height:
                    raise SystemExit(f"✗ {name}: «{t}» вылезает за край: {l},{tp}-{r},{b} при {width}×{height}")
            first = min((b[1] for _, b in nodes), default=0)
            print(f"    строка состояния {top}, панель навигации {bottom}, верхний текст {first}")

    def bars(self) -> tuple[int, int]:
        """Высота строки состояния и панели навигации в точках."""
        text = shell("dumpsys window", check=False)
        def height(kind: str) -> int:
            m = re.search(kind + r"[^\n]*?(?:frame|mFrame)=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", text)
            return int(m[4]) - int(m[2]) if m else 0
        return height("(?:statusBars|ITYPE_STATUS_BAR)"), height("(?:navigationBars|ITYPE_NAVIGATION_BAR)")

    def nodes(self) -> list[tuple[str, tuple[int, int, int, int]]]:
        for _ in range(6):
            # Пока экран меняется каждую секунду, uiautomator может не дождаться покоя: повторяем.
            said = shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml 2>&1", check=False)
            try:
                root = ET.fromstring(shell("cat /sdcard/ui.xml", check=False))
            except ET.ParseError:
                print("    экран не прочитан:", said.strip()[:120], flush=True)
                time.sleep(1)
                continue
            out = []
            for n in root.iter("node"):
                box = tuple(map(int, re.findall(r"-?\d+", n.get("bounds", ""))))
                out += [(n.get(k), box) for k in ("text", "content-desc") if n.get(k) and len(box) == 4]
            return out
        return []

    def keys(self) -> dict[str, tuple[int, int]]:
        """Клавиши экранной клавиатуры и где они. До Android 11 посмотреть на них нельзя."""
        shell("rm -f /sdcard/keys.xml; uiautomator dump --windows /sdcard/keys.xml", check=False)
        try:
            root = ET.fromstring(shell("cat /sdcard/keys.xml", check=False))
        except ET.ParseError:
            return {}
        out = {}
        for n in root.iter("node"):
            name, box = n.get("content-desc") or n.get("text"), [*map(int, re.findall(r"-?\d+", n.get("bounds", "")))]
            if name and len(box) == 4 and "inputmethod" in n.get("package", ""):
                out[name.lower()] = ((box[0] + box[2]) // 2, (box[1] + box[3]) // 2)
        return out

    def code(self) -> str:
        """Что сейчас в редакторе."""
        return next((t for t, _ in self.nodes() if "fn " in t), "")

    def find(self, text: str, seconds=30, scroll=False):
        end = time.time() + seconds
        while time.time() < end:
            nodes = self.nodes()
            found = [b for t, b in nodes if text == t] or [b for t, b in nodes if text in t or re.fullmatch(text, t)]
            if found:
                return found[-1]
            if scroll:
                shell("input swipe 540 1500 540 900 300")
            time.sleep(1)
        self.alive()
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
    """`input text` понимает только ASCII, пробел передаётся как %s.

    Печатаем по частям: у всех клавиш одного вызова одно время, а нажатия старше 10 секунд Android выбрасывает."""
    for part in re.findall(r".{1,24}(?= |$)", text):
        quoted = part.replace(" ", "%s").replace("'", "'\\''")
        shell(f"input text '{quoted}'")


def scanner(phone: Phone):
    """Сканер QR-кодов приходит из сервисов Google, и на эмуляторе его может не быть. Тогда приложение предлагает ввести код."""
    phone.tap("Настройки")
    phone.tap("Сканировать QR-код")
    window = lambda: next(iter(re.findall(r"mCurrentFocus=.*?(\S+)}", shell("dumpsys window", check=False))), "")
    end = time.time() + 40
    while time.time() < end:
        seen, focus = [t for t, _ in phone.nodes()], window()
        if note := next((t for t in seen if "Введите код с экрана ПК" in t or "введите код с экрана ПК" in t), None):
            phone.shot("03-scanner")
            print("✓ сканера нет, приложение предлагает ввести код:", note, flush=True)
            break
        if "com.google.android.gms/" in focus:
            print("✓ открылся сканер Google:", focus, seen[:12], flush=True)
            break
        time.sleep(1)
    else:
        raise SystemExit(f"✗ «Сканировать QR-код» ничего не открыла: {window()}")
    for _ in range(4):
        if f"{APP}.MainActivity" in window() and "Сканировать QR-код" in (seen := [t for t, _ in phone.nodes()]) and "Закрыть" not in seen:
            return
        shell("input keyevent 4")
        time.sleep(1.5)
    raise SystemExit(f"✗ Из сканера не вернуться: {window()} {[t for t, _ in phone.nodes()]}")


def fingers(phone: Phone):
    """Код пальцами: экранная клавиатура меняет текст не как внешняя, а целыми словами, скобки идут с панели символов."""
    task = next(t for t in PRACTICE["tasks"] if t["id"] == "ch02-00-a")
    phone.tap("Практика")
    phone.tap(task["title"], scroll=True)
    l, t, r, _ = phone.find("Редактор кода")
    shell(f"input tap {(l + r) // 2} {t + 20}; sleep 2; input keyevent 122")  # курсор — в начало строки
    keys = phone.keys()
    enter, delete, space = (next((k for k in keys if re.match(name, k)), "") for name in ("enter|new ?line|return", "delete|backspace", "space"))
    if not all(k in keys for k in [*"letmu", enter, delete, space]):
        print(f"⚠ клавиш на экране не видно: {sorted(keys)}", flush=True)
        return

    def press(*names: str):
        shell("; ".join("input tap {} {}; sleep 0.3".format(*keys[k]) for k in names))
        time.sleep(0.5)

    # Два пробела подряд клавиатуры любят превращать в точку, а в коде это отступ.
    press(enter, *"let", space, *"mut", space, space)
    phone.tap("{}")
    press("l")
    phone.shot("23-fingers")
    if phone.code() != "\nlet mut  {l}" + task["start"]:
        return phone.mismatch("\nlet mut  {l}" + task["start"])
    press(*[delete] * 12)
    if phone.code() != task["start"]:
        return phone.mismatch(task["start"])
    print("✓ экранная клавиатура и панель символов работают вместе", flush=True)


def main():
    apk, launcher, shots = sys.argv[1:4]
    adb("root", check=False)
    time.sleep(3)
    adb("wait-for-device")
    # Клавиатура на экране нужна, даже если у эмулятора есть «настоящая».
    shell("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put secure show_ime_with_hard_keyboard 1")
    sdk = int(shell("getprop ro.build.version.sdk").strip())
    print("Android", shell("getprop ro.build.version.release").strip(), shell("wm size").strip(), shell("wm density").strip())
    pc = Desktop(launcher, shots, CODE)
    phone = Phone(pc)
    back = lambda: (shell("input keyevent 4"), time.sleep(1.2))
    try:
        pc.wait("проект с заданиями создан", lambda: pc.file("ch01-02-a").exists() and (pc.project / "Cargo.toml").exists())
        pc.solve("ch01-02-a", '"Привет, мир"', '"Привет, Rust!"')

        adb("install", "-r", apk)
        version = re.search(r"versionName=(\S+)", shell(f"dumpsys package {APP}"))[1]
        if f"app-version={version}\n" not in next(Path(launcher).resolve().parents[1].rglob("RustSteps.cfg")).read_text("utf-8"):
            raise SystemExit(f"✗ на телефоне версия {version}, а на ПК другая")
        print("✓ версия на телефоне и ПК одинаковая:", version, flush=True)
        adb("logcat", "-c", check=False)
        shell(f"am start -W -n {APP}/.MainActivity")
        phone.find("Начать обучение")
        phone.shot("01-home")
        phone.alive()

        # Без ПК код проверяет настоящий Rust Playground. Сервер чужой: если он не ответил, остальное проверяем дальше.
        phone.tap("Практика")
        phone.shot("02-practice")
        phone.tap("Первое приветствие")
        phone.tap("Поставить счёт времени на паузу")
        phone.tap("Проверить")
        phone.find("Прове(рено: Rust Playground|рить не удалось)", seconds=90)
        phone.shot("03-playground")
        seen = [t for t, _ in phone.nodes()]
        ok = "Проверено: Rust Playground" in seen and "Пройдено тестов: 0 из 1" in seen
        print("✓ без ПК код проверил Rust Playground" if ok else f"⚠ Rust Playground не проверил код: {seen}", flush=True)
        back()
        scanner(phone)

        # Ссылка из QR-кода: 10.0.2.2 — так эмулятор видит компьютер, на котором запущен.
        shell(f"am start -W -a android.intent.action.VIEW -d 'ruststeps://pair?c={CODE}&h=10.0.2.2&p=47878&n=PC'")
        phone.find("Подключить «PC»[?]")
        phone.shot("04-question")
        phone.tap("Подключить")
        pc.wait("решённое на ПК дошло до телефона", lambda: "ch01-02-a" in phone.progress().get("done", {}))
        phone.shot("04-paired")
        phone.tap("Настройки")
        phone.find("Проверочный ПК")
        phone.find("на связи")
        phone.shot("05-settings")

        phone.tap("Практика")
        phone.tap("Счётчик не считает", scroll=True)
        phone.shot("06-task")
        phone.tap("Проверить")
        phone.find("Не компилируется", seconds=60)
        phone.find("Проверено: Проверочный ПК")
        phone.shot("07-compile-error")

        # Экран сам прокрутился к ответу: возвращаемся к коду, как сделал бы человек.
        shell("input swipe 540 800 540 2000 300")
        time.sleep(1)
        l, t, r, b = phone.find("count_visitors()", seconds=10)
        shell(f"input tap {(l + r) // 2} {t + 20}")
        time.sleep(1.5)
        phone.find("Редактор кода")
        phone.shot("08-keyboard")
        # Клавиатуре предложена латиница, но не одна она: в заданиях есть русские строки. И никаких исправлений: mut — не must.
        field = shell("dumpsys input_method", check=False)
        kinds, flags = ([int(x, 16) for x in re.findall(name + r"=0x([0-9a-f]+)", field)] for name in ("inputType", "imeOptions"))
        if not any(x & 0x80000 for x in kinds) or any(x & 0x80000000 for x in flags) or "hintLocales=[en]" not in field:
            raise SystemExit(f"✗ клавиатуре предложено не то: {[*map(hex, kinds)]} {[*map(hex, flags)]} {re.findall('hintLocales=.*', field)}")
        print("✓ в коде нет автозамены и доступна русская раскладка", flush=True)
        # Стираем всё и печатаем заново быстрее человека: скобки, которые закрываются сами, не должны удвоиться.
        code = "fn count_visitors() -> u32 { let mut visitors = 0; visitors += 1; visitors += 2; visitors } fn main() {}"
        for attempt in range(3):
            if sdk >= 31:
                shell("input keycombination 113 29")  # Ctrl+A
            else:
                now = phone.code()
                shell("input keyevent" + " 20" * (now.count("\n") + 1) + " 123" + " 67" * len(now))  # вниз, в конец строки, стереть
            type_text(code)
            time.sleep(1)
            if attempt == 0:
                phone.shot("09-typed")
            if phone.code() == code:
                print("✓ код набран без искажений", flush=True)
                break
            phone.mismatch(code)
        phone.tap("Проверить")
        pc.wait("решённое на телефоне дошло до ПК", lambda: "ch03-01-a" in pc.read("progress.json").get("done", {}))
        phone.find("Верно")
        phone.shot("10-solved")
        pc.wait("код с телефона записан в файл проекта", lambda: "let mut visitors" in pc.file("ch03-01-a").read_text("utf-8"))
        phone.alive()

        # Тема целиком: теория, вопрос, ответ.
        phone.tap("Назад")
        phone.tap("План")
        phone.shot("11-plan")
        phone.tap("1. С чего начать", scroll=True)
        phone.shot("12-section")
        phone.tap("1.1. Установка", scroll=True)
        phone.shot("13-theory")
        phone.tap("Шаг 2: вопрос")
        q = next(q for q in PRACTICE["quiz"] if q["id"] == "ch01-01-q1")
        phone.find(q["q"].replace("`", ""))
        phone.shot("14-quiz")
        phone.tap(q["options"][q["right"][0]].replace("`", ""))
        phone.tap("Ответить")
        phone.find("Верно")
        phone.shot("15-quiz-right")
        pc.wait("ответ с телефона дошёл до ПК", lambda: pc.read("progress.json").get("quiz", {}).get(q["id"], {}).get("v"))
        spent = pc.wait("время с телефона дошло до ПК", lambda: {d: t for d, t in pc.read("progress.json").get("time", {}).items() if d != pc.device})
        print("   ", spent)
        back()

        phone.tap("Прогресс")
        phone.shot("16-progress")
        shell("cmd uimode night yes", check=False)
        time.sleep(1)
        phone.shot("17-progress-dark")
        phone.tap("Главная")
        phone.shot("18-home-dark")
        phone.tap("Продолжить")
        phone.shot("19-theory-dark")
        shell("cmd uimode night no; settings put system font_scale 1.3", check=False)
        time.sleep(1)
        phone.shot("20-theory-large")
        shell("settings put system font_scale 1.0; settings put system accelerometer_rotation 0; settings put system user_rotation 1", check=False)
        time.sleep(2)
        phone.shot("21-landscape")
        shell("settings put system user_rotation 0", check=False)
        phone.alive()

        # Прогресс переживает закрытие приложения, связь восстанавливается сама.
        done = phone.progress()["done"]
        shell(f"am force-stop {APP}")
        pc.solve("ch03-01-b", "// затените spaces её длиной", "let spaces = spaces.len();")
        shell(f"am start -W -n {APP}/.MainActivity")
        pc.wait("после перезапуска связь восстановилась", lambda: {*done, "ch03-01-b"} <= {*phone.progress().get("done", {})})
        phone.shot("22-restarted")
        phone.alive()
        fingers(phone)
        phone.alive()
        if phone.wrong:
            raise SystemExit("\n".join(phone.wrong))
        print("Всё сходится.")
    except SystemExit:
        print("На экране телефона:", *(f"    {t!r}" for t, _ in phone.nodes()), sep="\n", flush=True)
        raise
    finally:
        with open(pc.shots / "logcat.txt", "w", encoding="utf-8") as f:
            f.write(adb("logcat", "-d", check=False))
        pc.close()


if __name__ == "__main__":
    main()
