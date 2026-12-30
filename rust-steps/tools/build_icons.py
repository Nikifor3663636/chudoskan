#!/usr/bin/env python3
"""Иконки Phosphor (MIT) → Icons.kt.   python3 tools/build_icons.py <node_modules/@phosphor-icons/core/assets>"""
import re
import sys
from pathlib import Path

ICONS = {  # имя в коде: (файл, насыщенность)
    "Home": ("house", "regular"), "Plan": ("list-checks", "regular"), "Practice": ("terminal-window", "regular"), "Chart": ("chart-bar", "regular"), "Gear": ("gear-six", "regular"),
    "Back": ("arrow-left", "regular"), "Next": ("caret-right", "bold"), "Down": ("caret-down", "bold"), "Close": ("x", "bold"), "More": ("dots-three-vertical", "bold"),
    "Search": ("magnifying-glass", "regular"), "Clear": ("x-circle", "fill"), "Check": ("check", "bold"),
    "Book": ("book-open", "regular"), "Topics": ("notebook", "regular"), "Clock": ("clock", "regular"), "Code": ("code", "bold"), "Question": ("question", "regular"),
    "Bookmark": ("bookmark-simple", "regular"), "BookmarkFill": ("bookmark-simple", "fill"), "Note": ("note-pencil", "regular"), "TextSize": ("text-aa", "regular"),
    "Globe": ("globe-simple", "regular"), "Copy": ("copy", "regular"), "Play": ("play", "fill"), "Pause": ("pause", "fill"), "Flame": ("flame", "fill"),
    "Bulb": ("lightbulb", "regular"), "Retry": ("arrow-clockwise", "bold"), "Undo": ("arrow-u-up-left", "bold"), "Redo": ("arrow-u-up-right", "bold"),
    "Desktop": ("desktop", "regular"), "Phone": ("device-mobile", "regular"), "Qr": ("qr-code", "regular"), "Keyboard": ("keyboard", "regular"), "Sync": ("arrows-clockwise", "regular"),
    "Warning": ("warning", "fill"), "Info": ("info", "regular"), "List": ("list-bullets", "bold"), "Unlink": ("link-break", "regular"),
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
