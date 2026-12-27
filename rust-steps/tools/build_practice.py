#!/usr/bin/env python3
"""content/*.md → composeResources/files/practice.json, с проверкой каждого задания настоящим rustc.

    python3 tools/build_practice.py            проверить всё и собрать
    python3 tools/build_practice.py ch04       проверить одну главу (без сборки)

Формат файла главы:

    === <id> | <страница книги> | <сложность 1–3> | <название>
    условие (абзацы; `код`)
    --- hint            сколько угодно
    --- start           заготовка: с тестами обязана НЕ проходить
    --- solution        решение: обязано проходить
    --- tests           содержимое mod tests без обёртки

    ??? <страница книги>
    вопрос; может содержать блок ```rust out=текст``` или ```rust err=E0382``` или ```rust panic```
    + верный вариант
    - неверный вариант
    > пояснение
"""
import json
import re
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/commonMain/composeResources/files"
MARK = "// ───────── Проверка: ниже ничего менять не нужно ─────────"
MAIN = "fn main() {\n    // Здесь можно запускать и пробовать свой код.\n}"
RUSTC = ["rustc", "--edition", "2024", "-A", "warnings", "--color", "never"]


def with_main(code: str) -> str:
    code = code.strip("\n")
    return code if re.search(r"^fn main\s*\(", code, re.M) else code + "\n\n" + MAIN


def full(user: str, tests: str) -> str:
    body = "\n".join("    " + l if l.strip() else "" for l in tests.strip("\n").split("\n"))
    return f"{user.rstrip()}\n\n{MARK}\n#[cfg(test)]\nmod tests {{\n    use super::*;\n\n{body}\n}}\n"


def parse(path: Path):
    tasks, quiz, cur, part = [], [], None, None
    fence = False
    for n, line in enumerate(path.read_text(encoding="utf-8").split("\n"), 1):
        if line.startswith("=== "):
            i, page, level, title = [x.strip() for x in line[4:].split("|", 3)]
            cur = {"id": i, "page": page, "level": int(level), "title": title, "text": [], "hints": [], "start": [], "solution": [], "tests": []}
            tasks.append(cur)
            part = cur["text"]
        elif line.startswith("??? "):
            cur = {"page": line[4:].strip(), "q": [], "a": [], "why": []}
            quiz.append(cur)
            part, fence = cur["q"], False
        elif cur is None:
            continue
        elif "id" in cur and line.startswith("--- "):
            name = line[4:].strip()
            if name == "hint":
                part = []
                cur["hints"].append(part)
            else:
                part = cur[name]
        elif "q" in cur and part is not None:
            if line.startswith("```"):
                fence = not fence
            if not fence and re.match(r"^[+-] ", line):
                cur["a"].append((line[0] == "+", line[2:].strip()))
            elif not fence and line.startswith("> "):
                cur["why"].append(line[2:].strip())
            else:
                part.append(line)
        else:
            part.append(line)
    for t in tasks:
        t["text"] = "\n".join(t["text"]).strip()
        t["hints"] = ["\n".join(h).strip() for h in t["hints"]]
        for k in ("start", "solution"):
            t[k] = with_main("\n".join(t[k]))
        t["tests"] = "\n".join(t["tests"]).strip("\n")
    for i, q in enumerate(quiz):
        body = "\n".join(q["q"]).strip()
        m = re.search(r"```(\w+)([^\n]*)\n(.*?)\n```", body, re.S)
        q["code"], q["check"] = (m.group(3), m.group(2).strip()) if m else (None, "")
        q["q"] = (body[:m.start()] + body[m.end():]).strip() if m else body
        q["why"] = " ".join(q["why"])
        q["file"] = path.name
    return tasks, quiz


def run(code: str, test: bool):
    with tempfile.TemporaryDirectory() as d:
        src, exe = Path(d) / "a.rs", Path(d) / "a"
        src.write_text(code, encoding="utf-8")
        c = subprocess.run(RUSTC + (["--test"] if test else []) + ["-o", str(exe), str(src)], capture_output=True, text=True)
        if c.returncode:
            return "compile", c.stderr
        try:
            r = subprocess.run([str(exe)], capture_output=True, text=True, timeout=20)
        except subprocess.TimeoutExpired:
            return "timeout", ""
        return ("ok" if r.returncode == 0 else "fail"), r.stdout + r.stderr


def check_task(t):
    errors = []
    if len(t["hints"]) < 1:
        errors.append("нет подсказки")
    state, log = run(full(t["solution"], t["tests"]), True)
    if state != "ok":
        errors.append(f"решение не проходит ({state}):\n{log[:1500]}")
    state, _ = run(full(t["start"], t["tests"]), True)
    if state == "ok":
        errors.append("заготовка уже проходит тесты")
    # Файл открывают в RustRover как программу — без тестов он тоже должен собираться.
    state, log = run(t["solution"], False)
    if state != "ok":
        errors.append(f"решение не запускается как программа ({state}):\n{log[:800]}")
    return t["id"], errors


def check_quiz(q):
    errors = []
    if sum(ok for ok, _ in q["a"]) < 1 or len(q["a"]) < 2:
        errors.append("нужны варианты и хотя бы один верный")
    if not q["why"]:
        errors.append("нет пояснения")
    c = q["check"]
    if q["code"] and c:
        code = q["code"] if "fn main" in q["code"] else "fn main() {\n" + q["code"] + "\n}"
        state, log = run(code, False)
        if c.startswith("out="):
            want = c[4:].replace("\\n", "\n")
            if state != "ok" or log.strip() != want.strip():
                errors.append(f"ожидалось {want!r}, вышло {state}: {log[:300]!r}")
        elif c.startswith("err="):
            if state != "compile" or (c[4:] and c[4:] not in log):
                errors.append(f"ожидалась ошибка {c[4:]}, вышло {state}: {log[:400]}")
        elif c == "panic":
            if state != "fail" or "panicked" not in log:
                errors.append(f"ожидалась паника, вышло {state}: {log[:300]}")
        elif c == "ok" and state != "ok":
            errors.append(f"не работает: {state} {log[:400]}")
    return f"{q['file']}: {q['q'][:60]}", errors


def main():
    only = sys.argv[1] if len(sys.argv) > 1 else ""
    tasks, quiz = [], []
    for f in sorted((ROOT / "content").glob(f"{only}*.md")):
        a, b = parse(f)
        tasks += a
        quiz += b
    toc = json.loads((RES / "book/toc.json").read_text(encoding="utf-8"))
    order = [p["id"] for c in toc["chapters"] for p in [c] + c["pages"]]
    bad = 0
    ids = [t["id"] for t in tasks]
    for i in {i for i in ids if ids.count(i) > 1}:
        print("повтор id", i)
        bad += 1
    for x in tasks + quiz:
        if x["page"] not in order:
            print("нет страницы", x["page"])
            bad += 1
    with ThreadPoolExecutor(4) as pool:
        for name, errors in list(pool.map(check_task, tasks)) + list(pool.map(check_quiz, quiz)):
            for e in errors:
                bad += 1
                print(f"✗ {name}: {e}")
    print(f"заданий: {len(tasks)}, вопросов: {len(quiz)}, ошибок: {bad}")
    if bad:
        sys.exit(1)
    if only:
        return
    tasks.sort(key=lambda t: (order.index(t["page"]), t["id"]))
    quiz.sort(key=lambda q: order.index(q["page"]))
    count = {}
    out = []
    for q in quiz:
        n = count[q["page"]] = count.get(q["page"], 0) + 1
        out.append({"id": f"{re.match(r'(?:ch|appendix-)[0-9-]+[0-9]', q['page'])[0]}-q{n}", "page": q["page"], "q": q["q"], "code": q["code"],
                    "options": [a for _, a in q["a"]], "right": [i for i, (ok, _) in enumerate(q["a"]) if ok], "why": q["why"]})
    qids = [q["id"] for q in out]
    assert len(set(qids)) == len(qids), "повтор id вопроса"
    data = {"mark": MARK, "tasks": tasks, "quiz": out}
    (RES / "practice.json").write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")
    covered = {x["page"] for x in tasks + quiz}
    print("без практики:", ", ".join(p for p in order if p not in covered and not re.search(r"-00|title|foreword|appendix", p)) or "нет таких разделов")


if __name__ == "__main__":
    main()
