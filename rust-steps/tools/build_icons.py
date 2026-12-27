#!/usr/bin/env python3
"""Иконки Phosphor (MIT) → Icons.kt.   python3 tools/build_icons.py <node_modules/@phosphor-icons/core/assets>"""
import re
import sys
from pathlib import Path

ICONS = {  # имя в коде: (файл, насыщенность)
    "Today": ("sun-horizon", "regular"), "TodayFill": ("sun-horizon", "fill"),
    "Book": ("book-open", "regular"), "BookFill": ("book-open", "fill"),
    "Code": ("code", "bold"), "CodeFill": ("terminal-window", "fill"), "Practice": ("terminal-window", "regular"),
    "Chart": ("chart-bar", "regular"), "ChartFill": ("chart-bar", "fill"),
    "Gear": ("gear-six", "regular"), "GearFill": ("gear-six", "fill"),
    "Back": ("caret-left", "bold"), "Forward": ("caret-right", "bold"), "Down": ("caret-down", "bold"),
    "Search": ("magnifying-glass", "bold"), "Clear": ("x-circle", "fill"), "Close": ("x", "bold"),
    "Check": ("check", "bold"), "CheckCircle": ("check-circle", "fill"), "Circle": ("circle", "regular"), "Cross": ("x-circle", "fill"),
    "Bookmark": ("bookmark-simple", "regular"), "BookmarkFill": ("bookmark-simple", "fill"),
    "Note": ("note-pencil", "regular"), "TextSize": ("text-aa", "regular"), "Globe": ("globe-simple", "regular"), "Link": ("arrow-square-out", "regular"),
    "Copy": ("copy", "regular"), "Play": ("play", "fill"), "Pause": ("pause", "fill"), "Timer": ("timer", "fill"),
    "Flame": ("flame", "fill"), "Bulb": ("lightbulb", "fill"), "Eye": ("eye", "fill"), "Reset": ("arrow-counter-clockwise", "bold"),
    "Desktop": ("desktop", "fill"), "Phone": ("device-mobile", "fill"), "Qr": ("qr-code", "regular"), "Keyboard": ("keyboard", "regular"),
    "Sync": ("arrows-clockwise", "bold"), "Moon": ("moon", "fill"), "Target": ("target", "fill"), "Trophy": ("trophy", "fill"),
    "Warning": ("warning", "fill"), "Question": ("question", "fill"), "Info": ("info", "fill"), "Folder": ("folder", "fill"),
    "List": ("list-bullets", "bold"), "Quote": ("chat-centered-text", "fill"), "Power": ("power", "bold"), "Shield": ("shield-check", "fill"),
    "Undo": ("arrow-u-up-left", "bold"), "Redo": ("arrow-u-up-right", "bold"), "Unlink": ("link-break", "bold"),
}
src = Path(sys.argv[1])
out = ["package app.ruststeps.ui.kit", "", "import androidx.compose.ui.graphics.Color", "import androidx.compose.ui.graphics.SolidColor",
       "import androidx.compose.ui.graphics.vector.ImageVector", "import androidx.compose.ui.graphics.vector.addPathNodes", "import androidx.compose.ui.unit.dp", "",
       "/** Иконки Phosphor (MIT). Файл создаёт tools/build_icons.py. */", "object Icons {",
       "    private fun icon(name: String, vararg paths: String) = lazy {",
       "        ImageVector.Builder(name, 24.dp, 24.dp, 256f, 256f).apply {",
       "            for (p in paths) addPath(addPathNodes(p), fill = SolidColor(Color.Black))", "        }.build()", "    }", ""]
for name, (file, weight) in ICONS.items():
    svg = (src / weight / (file + ("" if weight == "regular" else "-" + weight) + ".svg")).read_text()
    paths = re.findall(r'<path d="([^"]+)"', svg)
    assert paths and not re.search(r"<(circle|rect|line|poly|ellipse)", svg), name
    out.append(f"    val {name} by icon(\"{name}\", " + ", ".join(f'"{p}"' for p in paths) + ")")
out += ["}", ""]
target = Path(__file__).resolve().parent.parent / "app/src/commonMain/kotlin/app/ruststeps/ui/kit/Icons.kt"
target.parent.mkdir(parents=True, exist_ok=True)
target.write_text("\n".join(out))
print(len(ICONS), "иконок")
