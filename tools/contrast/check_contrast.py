"""Checks the contrast of every colour pair the page uses, in both themes.

The colours are read from the custom properties in src/main/resources/static/styles.css, so the check
cannot drift from the stylesheet. Text needs 4.5:1 (WCAG AA); borders, focus rings and button fills that
show where a control is need 3:1 (WCAG 1.4.11). The dark set is written twice in the stylesheet (system
setting and switch); the two must be the same. Exits 1 if any pair fails. No packages needed.

    python3 tools/contrast/check_contrast.py
"""
import re
import sys
from pathlib import Path

STYLES = Path(__file__).resolve().parents[2] / "src/main/resources/static/styles.css"

TEXT = 4.5
UI = 3.0

# (foreground, background, minimum, where it is used)
PAIRS = [
    ("text", "page", TEXT, "body text on the page"),
    ("text", "surface", TEXT, "text on a card"),
    ("text", "surface-sunk", TEXT, "selected EL/EN and theme pills"),
    ("text-muted", "page", TEXT, "secondary text on the page"),
    ("text-muted", "surface", TEXT, "hints, file names, dates on a card"),
    ("text-muted", "surface-sunk", TEXT, "unselected pills"),
    ("text-muted", "busy-bg", TEXT, "drop area label while a file is dragged over"),
    ("on-accent", "accent", TEXT, "primary button"),
    ("on-accent", "accent-hover", TEXT, "primary button, hovered"),
    ("check-text", "check-bg", TEXT, "duplicate warning"),
    ("check-text", "surface", TEXT, "'needs a look' note under a field"),
    ("text", "check-bg", TEXT, "value in a highlighted field"),
    ("error-text", "error-bg", TEXT, "error status line"),
    ("error-text", "surface", TEXT, "refused-field note under a field"),
    ("text", "error-bg", TEXT, "value in a refused field"),
    ("ok-text", "ok-bg", TEXT, "success status line"),
    ("busy-text", "busy-bg", TEXT, "progress status line"),
    ("text", "busy-bg", TEXT, "drop area hint while a file is dragged over"),
    ("focus", "page", UI, "focus ring on the page"),
    ("focus", "surface", UI, "focus ring on a card"),
    ("control-border", "page", UI, "input border on the page"),
    ("control-border", "surface", UI, "button border on a card"),
    ("check-border", "surface", UI, "border of a highlighted field"),
    ("error-text", "error-bg", UI, "border of a refused field"),
    ("accent", "surface", UI, "primary button fill on a card"),
    ("accent", "page", UI, "selected tab underline"),
]


def block(css, selector):
    match = re.search(re.escape(selector) + r"\s*\{([^{}]*)\}", css)
    if not match:
        sys.exit(f"No block for {selector} in {STYLES}")
    return dict(re.findall(r"--([\w-]+):\s*(#[0-9A-Fa-f]{6})\s*;", match.group(1)))


def luminance(hex_colour):
    def channel(value):
        value /= 255
        return value / 12.92 if value <= 0.04045 else ((value + 0.055) / 1.055) ** 2.4
    r, g, b = (int(hex_colour[i:i + 2], 16) for i in (1, 3, 5))
    return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)


def ratio(first, second):
    lighter, darker = sorted((luminance(first), luminance(second)), reverse=True)
    return (lighter + 0.05) / (darker + 0.05)


def main():
    css = STYLES.read_text(encoding="utf-8")
    light = block(css, ":root")
    dark = {**light, **block(css, ':root[data-theme="dark"]')}
    system_dark = {**light, **block(css, ':root:not([data-theme="light"])')}
    failures = 0
    if dark != system_dark:
        differing = sorted(name for name in dark if dark[name] != system_dark.get(name))
        print(f"FAIL  the two dark sets differ: {', '.join(differing)}")
        failures += 1
    for theme, colours in (("light", light), ("dark", dark)):
        print(f"\n{theme}")
        for fg, bg, minimum, where in PAIRS:
            value = ratio(colours[fg], colours[bg])
            ok = value >= minimum
            failures += not ok
            print(f"  {'ok  ' if ok else 'FAIL'}  {value:5.2f}:1 (needs {minimum}:1)  {fg} on {bg}: {where}")
    print(f"\n{'All pairs pass.' if failures == 0 else f'{failures} failing.'}")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
