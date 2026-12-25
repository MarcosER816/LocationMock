#!/usr/bin/env python3
"""Lists the English texts of the app that have no Spanish one in ui/Spanish.kt, and Spanish ones nobody uses.

Run from anywhere: python3 tools/check_spanish.py   (exit code 1 if something is missing)
Texts are found by their looks (a literal with a space or a capital letter), so names and technical ones are listed
in IGNORE.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
APP = ROOT / "app/src/main/java/com/mockroute/app"
CORE = ROOT / "core/src/main/kotlin/com/mockroute/core"
FILES = [f for f in sorted(APP.rglob("*.kt")) if f.name not in ("I18n.kt", "Spanish.kt")] + [
    CORE / f for f in (
        "route/Routing.kt", "traffic/TrafficModel.kt", "plan/AccelerationPreset.kt", "plan/AutoSettings.kt",
        "plan/SpeedProfileGenerator.kt", "timeline/TimelineCodec.kt", "timeline/TimelinePlanner.kt",
        "streets/StreetPlanner.kt", "streets/RoadGraph.kt",
    )
]
# A value inside a text: ${...} (with up to two levels of nested braces and strings) or $name.
VALUE = r'\$\{(?:[^{}"]|"[^"]*"|\{(?:[^{}]|\{[^}]*\})*\})*\}|\$[a-zA-Z_]\w*'
LITERAL = re.compile(r'"((?:[^"\\$\n]|\\.|' + VALUE + r')*)"')
# Not shown to the user, or the same in every language.
SKIP_LINE = re.compile(r'^\s*(//|\*|/\*|import|package)|\bLog\.|\brequire(NotNull)?\(|\bcheck\(|IllegalStateException|@Suppress|Regex\(|reason = ')
IGNORE = re.compile(
    r'^(#[0-9A-F]+|\).append.*|OpenFreeMap|OpenMapTiles|WrongConstant|Xiaomi|com\.miui.*|&\w+;|read: %s|write: %s|%s \+ crossings|'
    r'[a-z0-9_./:%&?=\-]+|[A-Z][a-zA-Z]+(Service|Client|Cache|Search|Injector|Cleaner)|com\.mockroute.*|application/.*|'
    r'MockRoute.*|TomTom|OpenRouteService|GraphHopper|Google Maps|English|Español|Museo.*|OK|PASS|GET|POST|GPX|HH:mm|UTF-8|SHA-256|'
    r'Noto Sans.*|User-Agent|Accept|Content-Type|Authorization|LineString|Polygon|Point|Feature.*|DEPRECATION|Timeline|© .*|'
    r'TomTom \(historic\)|(at |exact path|approximate path|A→B only|typical;|jogging speed|everyday |brisk acc|ordinary car|passenger comf|'
    r'observed 1|morning rush|evening rush|, adjusted|route provider|standard |empty route|service destroyed|stop while).*|'
    r'TomTom traffic at .*|.*(<|\{|\}|\\b|\[|charset=|geo:|&l|\?q=|_).*|(%\.\d+f|%s|%d|≈|[ ,.+()/:×→%✓·!-]|km/h|km|min|mph|mi|ft|m/s²|m|s|h)+)$'
)


def template(text):
    return re.sub(VALUE, "%s", text).replace('\\"', '"').replace("\\$", "$")


spanish = (APP / "ui/Spanish.kt").read_text()
keys = [template(m.group(1)) for m in re.finditer(LITERAL.pattern + r"\s+to\s", spanish)]
known, used, missing = set(keys), set(), {}
patterns = [(k, re.compile("(.+?)".join(re.escape(p) for p in k.split("%s")))) for k in keys if "%s" in k]
for path in FILES:
    lines = path.read_text().split("\n")
    text = "\n".join("" if SKIP_LINE.search(line) else re.sub(r"\s//\s.*$", "", line) for line in lines)
    text = text.replace("'\"'", "' '")  # a quotation mark as a character
    text = re.sub(r'"\s*\+\s*\n?\s*"', "", text)  # texts written on several lines
    # Also the texts inside the values of other texts: "${I18n.tr("Top speed")}: ..."
    found = [m.group(1) for m in LITERAL.finditer(text)] + re.findall(r'I18n\.(?:tr|f)\("([^"]*)"', text)
    for literal in found:
        for part in re.split(r"\\n| · ", template(literal)):
            for t in (part, part.strip(), template(literal)):
                if t in known:
                    used.add(t)
            part = part.strip()
            if part in known or not re.search("[A-Za-z]{2}", part.replace("%s", "")) or IGNORE.match(part):
                continue
            whole = next((k for k, p in patterns if p.fullmatch(part)), None)  # a template with its value filled in
            if whole:
                used.add(whole)
            else:
                missing.setdefault(part, path.name)
print("\n".join(f"{name}: {text}" for text, name in missing.items()))
sources = "".join(f.read_text() for f in FILES)
unused = [k for k in keys if k not in used and f'"{k}"' not in sources]
print(f"{len(keys)} texts, {len(missing)} missing, {len(unused)} unused" + "".join(f"\n  unused: {k}" for k in unused))
sys.exit(1 if missing else 0)
