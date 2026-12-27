#!/usr/bin/env python3
"""Собирает «The Rust Programming Language» в ресурсы приложения.

    git clone https://github.com/rust-lang/book                  <EN>
    git -C <EN> worktree add --detach <EN-OLD> fb0215d9^
    git clone --depth 1 https://github.com/rust-lang-ru/book     <RU>
    python3 tools/build_book.py --en <EN> --ru <RU> --ru-listings <EN-OLD>

Перевод сделан с редакции до октября 2024 года (fb0215d9 — начало перенумерации глав), поэтому код для
русских страниц берётся из неё: иначе под русским текстом оказались бы листинги с чужими номерами.

На выходе — app/src/commonMain/composeResources/files/book/:
    toc.json            оглавление (порядок и имена глав — как в английском оригинале)
    en/<id>.json        страница целиком: список блоков
    ru/<id>.json        то же для перевода

mdBook сам подставляет листинги ({{#rustdoc_include}}), прячет служебные строки и рисует подписи.
Приложение не показывает HTML, поэтому всё это делается здесь, а на экран идут готовые блоки.
"""
import argparse
import html
import json
import re
import subprocess
import sys
from pathlib import Path

from markdown_it import MarkdownIt

OUT = Path(__file__).resolve().parent.parent / "app/src/commonMain/composeResources/files/book"

# В переводе ещё нет главы про async, поэтому главы 18–21 оригинала там идут под номерами 17–20.
RU_FILES = {
    "ch18-00-oop": "ch17-00-oop",
    "ch18-01-what-is-oo": "ch17-01-what-is-oo",
    "ch18-02-trait-objects": "ch17-02-trait-objects",
    "ch18-03-oo-design-patterns": "ch17-03-oo-design-patterns",
    "ch19-00-patterns": "ch18-00-patterns",
    "ch19-01-all-the-places-for-patterns": "ch18-01-all-the-places-for-patterns",
    "ch19-02-refutability": "ch18-02-refutability",
    "ch19-03-pattern-syntax": "ch18-03-pattern-syntax",
    "ch20-00-advanced-features": "ch19-00-advanced-features",
    "ch20-01-unsafe-rust": "ch19-01-unsafe-rust",
    "ch20-02-advanced-traits": "ch19-03-advanced-traits",
    "ch20-03-advanced-types": "ch19-04-advanced-types",
    "ch20-04-advanced-functions-and-closures": "ch19-05-advanced-functions-and-closures",
    "ch20-05-macros": "ch19-06-macros",
    "ch21-00-final-project-a-web-server": "ch20-00-final-project-a-web-server",
    "ch21-01-single-threaded": "ch20-01-single-threaded",
    "ch21-02-multithreaded": "ch20-02-multithreaded",
    "ch21-03-graceful-shutdown-and-cleanup": "ch20-03-graceful-shutdown-and-cleanup",
}
# Заголовки главы 17: перевода текста нет, но оглавление должно читаться целиком.
RU_TITLES = {
    "ch17-00-async-await": "Основы асинхронного программирования: async, await, футуры и потоки данных",
    "ch17-01-futures-and-syntax": "Футуры и синтаксис async",
    "ch17-02-concurrency-with-async": "Конкурентность с помощью async",
    "ch17-03-more-futures": "Работа с любым числом футур",
    "ch17-04-streams": "Потоки данных: футуры по порядку",
    "ch17-05-traits-for-async": "Подробнее о трейтах для async",
    "ch17-06-futures-tasks-threads": "Футуры, задачи и потоки",
}
RU_TO_ID = {v: k for k, v in RU_FILES.items()}

SITE = "https://doc.rust-lang.org/book/"
ANCHOR = re.compile(r"^\s*(//|#|<!--)?\s*ANCHOR(_END)?:\s*([\w-]+).*$")
INCLUDE = re.compile(r"\{\{#(rustdoc_include|include)\s+([^}]+?)\s*\}\}")
missing: list[str] = []


# ---------- подстановка листингов ----------

def read_listing(src_dir: Path, spec: str, lang: str):
    path, _, sel = spec.partition(":")
    file = src_dir / path
    if "listing-09-13/src/main.rs" in path and lang == "ru":
        file, sel = file.with_name("lib.rs"), ""  # в той редакции листинг уже стал библиотекой
    if not file.exists():
        missing.append(f"{lang}: {spec}")
        return None, None, None
    lines = file.read_text(encoding="utf-8").split("\n")
    if lines and lines[-1] == "":
        lines.pop()
    keep = [True] * len(lines)
    if sel:
        parts = sel.split(":")
        if re.fullmatch(r"\d*", parts[0]):
            start = int(parts[0]) if parts[0] else 1
            end = start if len(parts) == 1 else (int(parts[1]) if parts[1] else len(lines))
            keep = [start <= i + 1 <= end for i in range(len(lines))]
        else:
            inside, found = False, False
            for i, line in enumerate(lines):
                m = ANCHOR.match(line)
                if m and m.group(3) == parts[0]:
                    inside, found = not m.group(2), True
                keep[i] = inside
            if not found:
                missing.append(f"{lang}: {spec} (нет якоря)")
                keep = [True] * len(lines)
    pairs = [(l, k) for l, k in zip(lines, keep) if not ANCHOR.match(l)]
    shown = [l for l, k in pairs if k]
    return "\n".join(shown), "\n".join(l for l, _ in pairs), str(file)


def strip_hidden(code: str):
    """mdBook прячет строки, начинающиеся с «# »; для запуска они нужны."""
    shown, full = [], []
    for line in code.split("\n"):
        s = line.lstrip()
        if s == "#" or s.startswith("# "):
            full.append(s[2:])
            continue
        if s.startswith("##"):
            line = line.replace("##", "#", 1)
        shown.append(line)
        full.append(line)
    return "\n".join(shown), "\n".join(full)


def dedent(code: str) -> str:
    lines = code.split("\n")
    pad = min((len(l) - len(l.lstrip(" ")) for l in lines if l.strip()), default=0)
    return "\n".join(l[pad:] for l in lines).strip("\n")


# ---------- исходник → чистый markdown ----------

def prepare(text: str) -> str:
    """Всё, что mdBook пишет HTML-тегами, превращаем в метки «@@…@@», которые разбираем сами."""
    out, fence = [], None
    for raw in text.replace("\r\n", "\n").split("\n"):
        body = raw
        prefix = ""
        m = re.match(r"^((?:> ?)+)(.*)$", raw)
        if m and fence is None:
            prefix, body = m.group(1), m.group(2)
        f = re.match(r"^\s*(?:> ?)*\s*(```+|~~~+)", raw)
        if f:
            fence = None if fence else f.group(1)
            out.append(raw)
            continue
        if fence:
            out.append(raw)
            continue
        out.append(prefix + body)
    text = "\n".join(out)

    # вне блоков кода
    parts = re.split(r"(^(?:> ?)*[ \t]*```[^\n]*\n.*?^(?:> ?)*[ \t]*```[ \t]*$)", text, flags=re.S | re.M)
    for i in range(0, len(parts), 2):
        p = parts[i]
        p = re.sub(r"<!--.*?-->", "", p, flags=re.S)

        def listing(m):
            attrs = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(1)))
            return "\n\n@@L" + json.dumps(attrs, ensure_ascii=True).encode().hex() + "@@\n\n"

        p = re.sub(r"<Listing\b((?:[^>\"]|\"[^\"]*\")*)>", listing, p)
        p = re.sub(r"</Listing>", "\n\n@@E@@\n\n", p)
        p = re.sub(r'^((?:> ?)*)\s*<span class="filename">(.*?)</span>\s*$',
                   lambda m: f"{m.group(1)}\n{m.group(1)}@@F{html.unescape(m.group(2)).encode().hex()}@@\n{m.group(1)}", p, flags=re.M | re.S)
        p = re.sub(r'^((?:> ?)*)\s*<span\s+class="caption">(.*?)</span>\s*$',
                   lambda m: f"{m.group(1)}\n{m.group(1)}@@C{m.group(2).encode().hex()}@@\n{m.group(1)}", p, flags=re.M | re.S)
        p = re.sub(r"<figcaption>(.*?)</figcaption>", lambda m: f"\n\n@@C{m.group(1).encode().hex()}@@\n\n", p, flags=re.S)
        p = re.sub(r"</?figure[^>]*>", "\n\n", p)

        def image(m):
            attrs = dict(re.findall(r'(\w+)="([^"]*)"', m.group(0), flags=re.S))
            alt = re.sub(r"\s+", " ", html.unescape(html.unescape(attrs.get("alt", ""))).replace("<br>", " "))
            name = re.sub(r"\?.*$", "", attrs["src"]).rsplit("/", 1)[-1]
            if "ferris" in attrs["src"]:
                return ""
            return "\n\n@@I" + json.dumps({"src": name, "alt": alt}, ensure_ascii=True).encode().hex() + "@@\n\n"

        p = re.sub(r"<img\b[^>]*>", image, p, flags=re.S)
        p = re.sub(r'<a (?:id|name)="[^"]*">\s*</a>', "", p)
        parts[i] = p
    return "".join(parts)


# ---------- строки: [текст, стиль, ссылка] ----------
# стиль — сумма: 1 жирный, 2 курсив, 4 код

def link(href: str, lang: str):
    href = href.strip()
    m = re.match(r"^(?:%5B|\[)?(https?://[^\]%]+)(?:%5D|\])\(", href)  # опечатка перевода: [адрес](адрес) внутри ссылки
    if m:
        return m.group(1)
    if href.startswith("#"):
        return href
    m = re.match(r"^(?:https://doc\.rust-lang\.org/(?:stable/)?book/)?(ch\d\d-\d\d[\w-]*|appendix-[\w-]+|title-page|foreword)\.(?:html|md)(#.*)?$", href)
    if m:
        page = m.group(1)
        if lang == "ru":
            page = RU_TO_ID.get(page, page)
        return "book:" + page + (m.group(2) or "")
    if href.startswith("../"):
        return "https://doc.rust-lang.org/" + href[3:]
    if re.match(r"^[a-z]+:", href):
        return href
    return SITE + href


def inline(children, lang: str):
    runs, style, href, tags = [], 0, None, []

    def add(text, extra=0):
        if not text:
            return
        run = [text, style | extra] + ([href] if href else [])
        if runs and runs[-1][1:] == run[1:]:
            runs[-1][0] += text
        else:
            runs.append(run)

    for t in children or []:
        if t.type == "text":
            add(t.content)
        elif t.type == "code_inline":
            add(t.content, 4)
        elif t.type == "softbreak":
            add(" ")
        elif t.type == "hardbreak":
            add("\n")
        elif t.type == "strong_open":
            style |= 1
        elif t.type == "strong_close":
            style &= ~1
        elif t.type == "em_open":
            style |= 2
        elif t.type == "em_close":
            style &= ~2
        elif t.type == "link_open":
            href = link(t.attrs["href"], lang)
        elif t.type == "link_close":
            href = None
        elif t.type == "html_inline":
            tag = re.match(r"<(/?)(\w+)", t.content)
            if not tag:
                continue
            name, close = tag.group(2).lower(), bool(tag.group(1))
            bit = {"code": 4, "kbd": 4, "em": 2, "i": 2, "strong": 1, "b": 1, "h": 1}.get(name)
            if bit:
                style = style & ~bit if close else style | bit
            elif name == "br":
                add("\n")
            elif name == "a":
                m = re.search(r'href="([^"]*)"', t.content)
                href = None if close else (link(m.group(1), lang) if m else None)
            elif name in ("sup", "sub", "span", "p", "pre"):
                pass
            else:
                # «Vec<T>» в тексте перевода без обратных кавычек — это не тег.
                add(t.content)
        elif t.type == "image":
            add(t.content)
    # внутри <code>…</code> разметка markdown уже снята; лишние пробелы по краям убираем
    while runs and not runs[0][0].strip():
        runs.pop(0)
    while runs and not runs[-1][0].strip():
        runs.pop()
    if runs:
        runs[0][0] = runs[0][0].lstrip()
        runs[-1][0] = runs[-1][0].rstrip()
    return runs


def plain(runs):
    return "".join(r[0] for r in runs)


# ---------- markdown → блоки ----------

FLAGS = {"does_not_compile": "nocompile", "panics": "panics", "should_panic": "panics", "not_desired_behavior": "wrong"}


class Page:
    def __init__(self, md: MarkdownIt, src_dir: Path, lang: str):  # src_dir — папка src, рядом с которой listings
        self.md, self.src, self.lang = md, src_dir, lang
        self.used: dict[str, int] = {}

    def rich(self, text: str):
        return inline(self.md.parseInline(text)[0].children, self.lang)

    def anchor(self, text: str) -> str:
        """Те же якоря, что делает mdBook: по ним работают ссылки «глава#раздел»."""
        s = "".join(c.lower() if c.isalnum() or c in "_-" else "-" if c.isspace() else "" for c in text.strip())
        n = self.used.get(s, 0)
        self.used[s] = n + 1
        return s if n == 0 else f"{s}-{n}"

    def code(self, token):
        info = [x.strip() for x in token.info.split(",") if x.strip()]
        lang = info[0] if info else ""
        text = token.content.rstrip("\n")
        full = None
        m = INCLUDE.search(text)
        if m and text.strip() == m.group(0):
            shown, whole, _ = read_listing(self.src, m.group(2), self.lang)
            if shown is None:
                return None
            text = shown
            if m.group(1) == "rustdoc_include":
                full = whole
        elif m:
            text = INCLUDE.sub(lambda x: read_listing(self.src, x.group(2), self.lang)[0] or "", text)
        if lang == "rust":
            text, visible_full = strip_hidden(text)
            if full is None and visible_full != text:
                full = visible_full
            if full is not None:
                full = strip_hidden(full)[1]
        block = {"t": "code", "lang": lang, "text": dedent(text)}
        flags = sorted({FLAGS[x] for x in info if x in FLAGS})
        if flags:
            block["flags"] = flags
        if lang == "rust":
            source = full if full is not None else text
            # Запускать можно только самостоятельные программы: есть main, без внешних крейтов и ввода.
            if re.search(r"\bfn main\s*\(\s*\)", source) and "ignore" not in info[1:] \
                    and not re.search(r"\b(trpl|rand|tokio|futures)::|\bstdin\(\)|env::args|TcpListener|^\s*mod \w+;", source, re.M):
                block["run"] = 1
                if source.strip("\n") != block["text"]:
                    block["full"] = source.strip("\n")
        return block

    def blocks(self, tokens):
        out, i = [], 0
        listing, filename = None, None
        while i < len(tokens):
            t = tokens[i]
            if t.type == "heading_open":
                runs = inline(tokens[i + 1].children, self.lang)
                out.append({"t": "h", "l": int(t.tag[1]), "r": runs, "id": self.anchor(plain(runs))})
                i += 3
                continue
            if t.type == "paragraph_open":
                raw = tokens[i + 1].content.strip()
                i += 3
                marks = re.fullmatch(r"@@([A-Z])([0-9a-f]*)@@", raw)
                if not marks:
                    runs = inline(tokens[i - 2].children, self.lang)
                    if runs:
                        out.append({"t": "p", "r": runs})
                    continue
                kind, data = marks.group(1), bytes.fromhex(marks.group(2)).decode()
                if kind == "L":
                    listing = json.loads(data)
                    listing["_at"] = len(out)
                elif kind == "E":
                    if listing:
                        num, cap = listing.get("number"), listing.get("caption")
                        word = "Листинг" if self.lang == "ru" else "Listing"
                        runs = self.rich(html.unescape(cap)) if cap else []
                        if num:
                            runs = [[f"{word} {num}" + (": " if runs else ""), 1]] + runs
                        if runs:
                            out.append({"t": "cap", "r": runs})
                        if listing.get("file-name"):
                            for b in out[listing["_at"]:]:
                                if b["t"] == "code":
                                    b["file"] = html.unescape(listing["file-name"])
                                    break
                    listing = None
                elif kind == "F":
                    filename = re.sub(r"^(Файл|Имя файла|Filename|File)\s*:\s*", "", re.sub(r"<[^>]+>", "", data)).strip()
                elif kind == "C":
                    runs = self.rich(data)
                    if runs:
                        out.append({"t": "cap", "r": runs})
                elif kind == "I":
                    img = json.loads(data)
                    out.append({"t": "img", "src": re.sub(r"\.\w+$", "", img["src"]), "alt": img["alt"]})
                continue
            if t.type in ("fence", "code_block"):
                block = self.code(t)
                if block:
                    if filename:
                        block["file"] = filename
                        filename = None
                    out.append(block)
                i += 1
                continue
            if t.type in ("bullet_list_open", "ordered_list_open"):
                end = self.close(tokens, i)
                items, j = [], i + 1
                while j < end:
                    e = self.close(tokens, j)
                    items.append(self.blocks(tokens[j + 1:e]))
                    j = e + 1
                block = {"t": "list", "items": items}
                if t.type.startswith("ordered"):
                    block["start"] = int(t.attrs.get("start", 1))
                out.append(block)
                i = end + 1
                continue
            if t.type == "blockquote_open":
                end = self.close(tokens, i)
                out.append({"t": "note", "b": self.blocks(tokens[i + 1:end])})
                i = end + 1
                continue
            if t.type == "table_open":
                end = self.close(tokens, i)
                rows, row = [], None
                for x in tokens[i + 1:end]:
                    if x.type == "tr_open":
                        row = []
                    elif x.type == "tr_close":
                        rows.append(row)
                    elif x.type == "inline":
                        row.append(inline(x.children, self.lang))
                out.append({"t": "table", "rows": rows})
                i = end + 1
                continue
            if t.type == "hr":
                out.append({"t": "hr"})
            elif t.type == "html_block":
                text = re.sub(r"<[^>]+>", "", t.content).strip()
                if text:
                    runs = self.rich(t.content.strip())
                    if runs:
                        out.append({"t": "p", "r": runs})
            i += 1
        return out

    @staticmethod
    def close(tokens, i):
        depth = 0
        for j in range(i, len(tokens)):
            depth += tokens[j].nesting
            if depth == 0:
                return j
        raise ValueError("незакрытый блок")


def tidy(blocks):
    """Подпись, повторяющая номер листинга жирным, и пустые заметки."""
    out = []
    for b in blocks:
        if b["t"] == "note" and not b["b"]:
            continue
        if b["t"] == "cap" and b["r"]:
            m = re.match(r"^((?:Листинг|Рисунок|Таблица|Listing|Figure|Table)\s+[\w.-]+?)(:\s*|\s*$)", b["r"][0][0])
            if m and b["r"][0][1] == 0:
                rest = b["r"][0][0][m.end():]
                b["r"] = [[m.group(1) + (": " if m.group(2).strip() else ""), 1]] + ([[rest] + b["r"][0][1:]] if rest else []) + b["r"][1:]
        out.append(b)
    return out


def summary(path: Path):
    """[(имя файла, заголовок markdown, вложенность)]"""
    out = []
    for line in path.read_text(encoding="utf-8").split("\n"):
        for m in re.finditer(r"\[((?:[^\[\]]|\[[^\]]*\])+)\]\(([\w-]+)\.md\)", line):
            depth = 1 if re.match(r"^\s{2,}-", line) else 0
            out.append((m.group(2), m.group(1), depth))
    return out


def rev(repo: Path):
    r = subprocess.run(["git", "-C", str(repo), "log", "-1", "--format=%h %cs"], capture_output=True, text=True)
    return r.stdout.strip()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--en", type=Path, required=True)
    ap.add_argument("--ru", type=Path, required=True)
    ap.add_argument("--ru-listings", type=Path, required=True)
    a = ap.parse_args()
    md = MarkdownIt("commonmark").enable("table")
    dirs = {"en": a.en / "src", "ru": a.ru / "rustbook-ru/src"}
    code = {"en": a.en / "src", "ru": a.ru_listings / "src"}

    titles = {lang: {} for lang in dirs}
    for lang, d in dirs.items():
        for name, title, _ in summary(d / "SUMMARY.md"):
            pid = RU_TO_ID.get(name, name) if lang == "ru" else name
            titles[lang][pid] = plain(inline(md.parseInline(title)[0].children, lang))

    chapters, chapter = [], None
    for name, _, depth in summary(dirs["en"] / "SUMMARY.md"):
        page = {"id": name, "en": titles["en"][name], "ru": titles["ru"].get(name) or RU_TITLES.get(name)}
        m = re.match(r"ch(\d\d)-(\d\d)", name)
        app = re.match(r"appendix-(\d\d)", name)
        if m and m.group(1) != "00":
            page["num"] = str(int(m.group(1))) + (f".{int(m.group(2))}" if m.group(2) != "00" else "")
        elif app and app.group(1) != "00":
            page["num"] = chr(64 + int(app.group(1)))
        for lang, d in dirs.items():
            f = d / ((RU_FILES.get(name, name) if lang == "ru" else name) + ".md")
            if not f.exists():
                continue
            builder = Page(md, code[lang], lang)
            blocks = tidy(builder.blocks(md.parse(prepare(f.read_text(encoding="utf-8")))))
            # Заголовок страницы приложение рисует само.
            if blocks and blocks[0]["t"] == "h":
                page.setdefault(lang, plain(blocks[0]["r"]))
                blocks = blocks[1:]
            words = len(re.findall(r"\w+", " ".join(texts(blocks))))
            page.setdefault("words", {})[lang] = words
            target = OUT / lang / f"{name}.json"
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(json.dumps(blocks, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        if page["ru"] is None:
            page.pop("ru")
        for lang in ("en", "ru"):
            if lang in page:
                page[lang] = re.sub(r"^[A-GА-Я] ?[-—–] ?|^Приложение [А-ЯA-Z]\s?[:.—–-]\s?", "", page[lang]).strip()
        if depth == 0:
            chapter = {**page, "pages": []}
            chapters.append(chapter)
        else:
            chapter["pages"].append(page)

    toc = {"en": rev(a.en), "ru": rev(a.ru), "site": SITE, "chapters": chapters}
    (OUT / "toc.json").write_text(json.dumps(toc, ensure_ascii=False, indent=1), encoding="utf-8")
    if missing:
        print("Не найдены листинги:", *missing, sep="\n  ", file=sys.stderr)
    print(f"глав: {len(chapters)}, страниц EN: {len(list((OUT / 'en').glob('*.json')))}, RU: {len(list((OUT / 'ru').glob('*.json')))}, без листинга: {len(missing)}")


def texts(blocks):
    for b in blocks:
        if "r" in b:
            yield plain(b["r"])
        if b["t"] == "code":
            yield b["text"]
        if b["t"] == "list":
            for item in b["items"]:
                yield from texts(item)
        if b["t"] == "note":
            yield from texts(b["b"])
        if b["t"] == "table":
            for row in b["rows"]:
                for cell in row:
                    yield plain(cell)


if __name__ == "__main__":
    main()
