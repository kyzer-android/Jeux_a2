"""Dessine les avatars et les écrit en images vectorielles Android (res/drawable/avatar_*.xml).
Usage : python outils/avatars.py [dossier d'aperçu SVG]"""
import math, pathlib, sys

RES = pathlib.Path(__file__).parent.parent / "app/src/main/res/drawable"
N = "#2A1320"  # encre des yeux et du nez


def ell(x, y, rx, ry=None):
    ry = ry or rx
    return f"M{x-rx},{y}a{rx},{ry} 0 1 0 {2*rx},0a{rx},{ry} 0 1 0 {-2*rx},0z"


def both(f):
    """Une forme et son miroir."""
    return f(1) + f(-1)


def eyes(y=52, dx=14, r=5.2):
    return [(N, both(lambda s: ell(50+s*dx, y, r, r*1.15))), ("#FFFFFF", both(lambda s: ell(50+s*dx+1.8, y-2.2, 1.7)))]


def smile(y, w=7, c=N):
    return [(c, f"M{50-w},{y}q{w/2},{w*.9} {w},0q{w/2},{w*.9} {w},0l1.6,1.2q{-w/2-1},{w*1.2} {-w-1.6},{w*.45}q{-w/2-.6},{w*.75} {-w-1.6},{-w*.45}z")]


def ears(x, y, r, c, inner=None, ri=None):
    out = [(c, both(lambda s: ell(50+s*x, y, r)))]
    return out + ([(inner, both(lambda s: ell(50+s*x, y+1, ri)))] if inner else [])


def pointy(c, inner, x1=33, y1=12, base=8):
    def tri(s, k):
        return f"M{50+s*(x1+3-k)},{44-k}L{50+s*(x1-1-k*.2)},{y1+k*2.2}L{50+s*(base+k)},{33-k*.2}z"
    return [(c, both(lambda s: tri(s, 0))), (inner, both(lambda s: tri(s, 5)))]


A = {
    "renard": ("#6A4BD1", "#2D1C72", pointy("#F1722F", "#5A2140") + [
        ("#F1722F", "M50,86C30,80 15,62 18,42C26,28 74,28 82,42C85,62 70,80 50,86z"),
        ("#FFF4E6", "M17,52C30,50 44,60 50,74C56,60 70,50 83,52C82,68 66,82 50,87C34,82 18,68 17,52z")]
        + eyes(54, 16) + [(N, ell(50, 74, 5.5, 4.2))]),
    "hibou": ("#1F9E8F", "#0B5560", pointy("#8A5633", "#5D3620", 30, 14, 10) + [
        ("#8A5633", ell(50, 56, 34, 33)), ("#D9A56B", both(lambda s: ell(50+s*14.5, 50, 17))), ("#FFF6E3", both(lambda s: ell(50+s*14.5, 50, 12.5))),
        (N, both(lambda s: ell(50+s*13.5, 51, 7.2))), ("#FFFFFF", both(lambda s: ell(50+s*13.5+2.4, 48, 2.4))),
        ("#FFB52E", "M43,60h14L50,74z"), ("#D9A56B", "M36,78q4,6 8,0q3,7 6,1q3,6 6,-1q4,6 8,0q-14,16 -28,0z")]),
    "chat": ("#F05A7E", "#8E1F4F", pointy("#4A4F63", "#F7A8B8") + [
        ("#4A4F63", ell(50, 56, 35, 30)), ("#FFFFFF", ell(50, 69, 15, 11)),
        ("#8DF0B0", both(lambda s: ell(50+s*16, 52, 7.4))), (N, both(lambda s: ell(50+s*16, 52, 2.8, 6.4))), ("#FFFFFF", both(lambda s: ell(50+s*16+2, 49, 1.6))),
        ("#F7A8B8", "M45.500,63h9L50,68.500z"),
        ("#FFFFFF", both(lambda s: f"M{50+s*24},64l{s*20},-4v2.200zM{50+s*24},69l{s*20},2v-2.200z"))] + smile(70, 5)),
    "panda": ("#7BC950", "#2F7A3A", ears(29, 27, 13, "#26222E") + [
        ("#FFFFFF", ell(50, 55, 36, 32)), ("#26222E", both(lambda s: f"M{50+s*8},50C{50+s*8},38 {50+s*28},40 {50+s*28},56C{50+s*28},68 {50+s*8},64 {50+s*8},50z")),
        ("#FFFFFF", both(lambda s: ell(50+s*16.5, 52, 5.4))), (N, both(lambda s: ell(50+s*16.5, 52.5, 3.8))), ("#FFFFFF", both(lambda s: ell(50+s*16.5+1.4, 51, 1.3))),
        ("#26222E", ell(50, 67, 5.5, 4))] + smile(72, 6)),
    "lapin": ("#FFB347", "#C75A1E", [
        ("#F3EDF7", both(lambda s: f"M{50+s*6},40C{50+s*4},18 {50+s*12},2 {50+s*21},5C{50+s*31},9 {50+s*28},28 {50+s*24},42z")),
        ("#F7A8B8", both(lambda s: f"M{50+s*12},36C{50+s*11},20 {50+s*15},11 {50+s*20},12C{50+s*25},14 {50+s*23},28 {50+s*20},36z")),
        ("#F3EDF7", ell(50, 60, 31, 28)), ("#F7A8B8", both(lambda s: ell(50+s*21, 67, 5.5, 4)))]
        + eyes(56, 13.5) + [("#E8718D", "M45.500,64h9L50,69z"), ("#FFFFFF", "M46,73h7.600v7h-7.600z"), ("#D8CFE0", "M49.500,73h.8v7h-.8z")]),
    "ours": ("#3D8BFF", "#173C96", ears(27, 28, 13, "#9A5B34", "#E3A877", 7) + [
        ("#9A5B34", ell(50, 55, 35, 32)), ("#F0C79A", ell(50, 68, 17, 13))] + eyes(50, 15) + [(N, ell(50, 63, 6, 4.4))] + smile(69, 6)),
    "grenouille": ("#FF8A5C", "#B52B47", [
        ("#4CB944", both(lambda s: ell(50+s*20, 32, 15))), ("#4CB944", ell(50, 58, 37, 28)), ("#A8E07A", ell(50, 71, 25, 13)),
        ("#FFFFFF", both(lambda s: ell(50+s*20, 32, 10))), (N, both(lambda s: ell(50+s*19, 33, 5.6))), ("#FFFFFF", both(lambda s: ell(50+s*19+2, 30.5, 1.9))),
        ("#2E7D32", both(lambda s: ell(50+s*5, 50, 1.6))), ("#1F5C25", "M28,60q22,18 44,0l1.600,2q-23.600,20 -47.200,0z"), ("#FF9EAE", both(lambda s: ell(50+s*28, 58, 4.5, 3.2)))]),
    "koala": ("#B06BFF", "#4C1F96", ears(31, 38, 17, "#8D9BB0", "#F3C6D3", 10) + [
        ("#A3B1C6", ell(50, 55, 32, 31))] + eyes(51, 16) + [(N, "M50,48C57,48 58,56 57,63C56,71 44,71 43,63C42,56 43,48 50,48z"), ("#5C4458", ell(47.500, 54, 2, 4))] + smile(74, 6)),
    "robot": ("#2EC4B6", "#0B5A6A", [
        ("#E6EEF4", "M48,12h4v16h-4z"), ("#FFB03A", ell(50, 12, 6)), ("#8EA3B5", "M14,46h10v20h-10zM76,46h10v20h-10z"),
        ("#E6EEF4", "M34,27h32a13,13 0 0 1 13,13v28a13,13 0 0 1 -13,13h-32a13,13 0 0 1 -13,-13v-28a13,13 0 0 1 13,-13z"),
        ("#132A3A", "M38,37h24a11,11 0 0 1 0,24h-24a11,11 0 0 1 0,-24z"), ("#6FF7E2", both(lambda s: ell(50+s*12, 49, 5.4))),
        ("#8EA3B5", "M41,68h18a2.500,2.500 0 0 1 0,5h-18a2.500,2.500 0 0 1 0,-5z")]),
}

for name, (top, bottom, shapes) in A.items():
    body = "\n".join(f'    <path android:fillColor="{c}" android:pathData="{d}" />' for c, d in shapes)
    RES.mkdir(parents=True, exist_ok=True)
    (RES / f"avatar_{name}.xml").write_text(f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Généré par outils/avatars.py : ne pas modifier à la main. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"
    android:width="96dp" android:height="96dp" android:viewportWidth="100" android:viewportHeight="100">
    <path android:pathData="M0,0h100v100h-100z">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="50" android:startY="0" android:endX="50" android:endY="100"
                android:startColor="{top}" android:endColor="{bottom}" />
        </aapt:attr>
    </path>
{body}
</vector>
''', encoding="utf-8")

if len(sys.argv) > 1:
    out = []
    for i, (name, (top, bottom, shapes)) in enumerate(A.items()):
        g = "".join(f'<path fill="{c}" d="{d}"/>' for c, d in shapes)
        out.append(f'<g transform="translate({i%5*110+5},{i//5*110+5})"><linearGradient id="g{i}" x2="0" y2="1"><stop stop-color="{top}"/><stop offset="1" stop-color="{bottom}"/></linearGradient>'
                   f'<clipPath id="c{i}"><circle cx="50" cy="50" r="50"/></clipPath><g clip-path="url(#c{i})"><rect width="100" height="100" fill="url(#g{i})"/>{g}</g></g>')
    pathlib.Path(sys.argv[1], "avatars.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 560 230">{"".join(out)}</svg>')
