"""Rewrite Focus renderer CSS colours to CSS variables and emit a light/dark palette.

Usage: python themeify.py <render-dir> <out-palette.tsv> [--write]
"""
import colorsys
import re
import sys
from pathlib import Path

FILES = ["FocusedActionPageRenderer.java", "FocusActionPickerRenderer.java",
         "FocusActionSearchRenderer.java", "FocusAgentBarRenderer.java", "FocusLauncherRenderer.java"]

DECL = re.compile(r"(?<![\w-])([a-z-]+)(\s*:\s*)([^;{}'\"]*?#[0-9a-fA-F]{3,8}\b[^;{}'\"]*|[^;{}'\"]*?rgba?\([^;{}'\"]*)(?=\s*[;}])")
HEX = re.compile(r"#([0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{3})\b")
RGBA = re.compile(r"rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*(?:,\s*([\d.]+)\s*)?\)")


def role(prop):
    if prop in ("color",):
        return "fg"
    if prop.startswith("background"):
        return "bg"
    if prop.startswith("border") or prop.startswith("outline"):
        return "bd"
    if prop in ("box-shadow", "text-shadow"):
        return "sh"
    return None


def norm_hex(h):
    h = h.lower()
    if len(h) == 3:
        h = "".join(c * 2 for c in h)
    return h


palette = {}  # name -> (light css, role, r, g, b, a)


def var_for(r, prop, light, rgb, a):
    if r == "sh" and rgb == (0, 0, 0):
        return None  # black shadows work in both themes
    if r is None:
        return None
    if light.startswith("#"):
        key = norm_hex(light[1:])
    else:
        key = "%d-%d-%d-%s" % (rgb + (str(a).replace(".", "_"),))
    name = "--fa-%s-%s" % (r, key)
    palette.setdefault(name, (light, r, rgb, a))
    return "var(%s)" % name


def rewrite_value(prop, value):
    r = role(prop)
    if r is None:
        return value

    def hex_sub(m):
        h = norm_hex(m.group(1))
        rgb = tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))
        a = round(int(h[6:8], 16) / 255, 2) if len(h) == 8 else 1
        v = var_for(r, prop, m.group(0), rgb, a)
        return v or m.group(0)

    def rgba_sub(m):
        rgb = tuple(int(m.group(i)) for i in (1, 2, 3))
        a = float(m.group(4)) if m.group(4) else 1
        v = var_for(r, prop, m.group(0), rgb, a)
        return v or m.group(0)

    value = HEX.sub(hex_sub, value)
    value = RGBA.sub(rgba_sub, value)
    return value


def rewrite_line(line):
    if "out.println" not in line and not line.strip().startswith('"') and not line.strip().startswith("+"):
        return line
    if "var(--fa-" in line:
        return line
    return DECL.sub(lambda m: m.group(1) + m.group(2) + rewrite_value(m.group(1), m.group(3)), line)


# ---- dark palette ----

def clamp(x, lo=0.0, hi=1.0):
    return max(lo, min(hi, x))


def dark_for(r, rgb, a):
    h, l, s = colorsys.rgb_to_hls(*(c / 255 for c in rgb))
    if r == "bg":
        if s > 0.35 and 0.25 < l < 0.75:
            # accent fill (buttons, bars): keep hue, slightly deeper
            l2 = l * 0.85
            s2 = s * 0.85
        else:
            # surfaces: invert, keep it in the dark band
            l2 = 0.09 + (1 - l) * 0.35
            s2 = min(s, 0.25)
    elif r == "fg":
        if l > 0.9:
            l2, s2 = l, s  # white text sits on accent fills
        elif s > 0.35:
            l2 = clamp(0.62 + (0.5 - l) * 0.2, 0.6, 0.78)  # coloured text: lift
            s2 = min(s, 0.6)
        else:
            l2 = clamp(0.95 - l * 0.6, 0.55, 0.93)
            s2 = min(s, 0.2)
    elif r == "bd":
        if s > 0.35 and l < 0.6:
            l2 = clamp(l + 0.12, 0.35, 0.6)
            s2 = s * 0.8
        else:
            l2 = clamp(0.16 + (1 - l) * 0.45, 0.2, 0.45)
            s2 = min(s, 0.2)
    else:  # sh
        l2 = 0.0 if l > 0.5 else l
        s2 = s
    rr, gg, bb = (round(c * 255) for c in colorsys.hls_to_rgb(h, clamp(l2), clamp(s2)))
    if a < 1:
        if r == "bg" and l > 0.9:
            return "rgba(%d,%d,%d,%s)" % (rr, gg, bb, a)
        return "rgba(%d,%d,%d,%s)" % (rr, gg, bb, a)
    return "#%02x%02x%02x" % (rr, gg, bb)


def main():
    d = Path(sys.argv[1])
    out = Path(sys.argv[2])
    write = "--write" in sys.argv
    for f in FILES:
        p = d / f
        text = p.read_text(encoding="utf-8")
        lines = text.split("\n")
        new = [rewrite_line(l) for l in lines]
        changed = sum(1 for a, b in zip(lines, new) if a != b)
        print(f, "lines changed:", changed)
        if write:
            p.write_text("\n".join(new), encoding="utf-8", newline="")
    with out.open("w", encoding="utf-8") as fh:
        for name in sorted(palette):
            light, r, rgb, a = palette[name]
            fh.write("%s\t%s\t%s\n" % (name, light, dark_for(r, rgb, a)))
    print(len(palette), "variables")


if __name__ == "__main__":
    main()
