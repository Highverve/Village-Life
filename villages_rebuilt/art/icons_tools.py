"""Pathway and Palisade Tool icons in the style of the hand-drawn hammer/stake: outlined haft (A D B C rows), outlined head."""
import math, sys
from PIL import Image

OUT = sys.argv[1]
def hexc(h):
    return tuple(int(h.lstrip('#')[i:i + 2], 16) for i in (0, 2, 4)) + (255,)

# the stake's wood: outline, dark, light, mid
A, D, B, C = '#2e1f0c', '#4a3519', '#a07c46', '#7a5a2e'

def haft(px, top_y, bands=None):
    """Rows of A D B C stepping up and right from the bottom-left corner, like the stake's post; bands: {row y: ramp}."""
    px[(0, 15)] = A; px[(1, 15)] = C; px[(2, 15)] = C
    for y in range(14, top_y - 1, -1):
        x = 14 - y
        cols = [A, D, B, C]
        if bands and y in bands:
            r = bands[y]
            cols = [r[0], r[1], r[3], r[2]]
        for k, c in enumerate(cols):
            px[(x + k, y)] = c

def poly(pts):
    out = set()
    for x in range(16):
        for y in range(16):
            px_, py_ = x + .5, y + .5
            inside, j = False, len(pts) - 1
            for i in range(len(pts)):
                xi, yi = pts[i]; xj, yj = pts[j]
                if (yi > py_) != (yj > py_) and px_ < (xj - xi) * (py_ - yi) / (yj - yi) + xi:
                    inside = not inside
                j = i
            if inside:
                out.add((x, y))
    return out

def head(px, cells, ramp, lit=(-1, -1)):
    """Outline the shape's edge; inside, light toward `lit`, dark away from it, mid between."""
    o, dk, md, lt = ramp
    for (x, y) in cells:
        if any((x + dx, y + dy) not in cells for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            px[(x, y)] = o
        elif (x + lit[0], y) not in cells or (x, y + lit[1]) not in cells or \
                (x + lit[0] * 2, y) not in cells or (x, y + lit[1] * 2) not in cells:
            px[(x, y)] = lt if ((x - lit[0], y) in cells and (x, y - lit[1]) in cells) else md
        elif (x - lit[0], y) not in cells or (x, y - lit[1]) not in cells or \
                (x - lit[0] * 2, y) not in cells or (x, y - lit[1] * 2) not in cells:
            px[(x, y)] = dk
        else:
            px[(x, y)] = md

def save(px, name):
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for (x, y), c in px.items():
        if 0 <= x < 16 and 0 <= y < 16:
            img.putpixel((x, y), hexc(c))
    img.save(f'{OUT}/{name}.png')

COPPER = ['#3a1f12', '#8a4a2b', '#c06a42', '#e7a17a']
STONE = ['#1f1f1f', '#5a5a5a', '#8a8a8a', '#c4c4c4']

# Pathway Tool: a copper spade on a socketed haft
px = {}
haft(px, 7)
blade = poly([(7.6, 5.6), (9.4, 1.6), (12.6, 0.4), (15.6, 0.4), (15.6, 3.6), (14.4, 6.6), (10.4, 8.4)])
head(px, blade, COPPER)
for p in [(7, 7), (8, 7), (8, 8), (7, 8)]:          # the socket where the haft goes in
    px[p] = COPPER[0]
px[(8, 6)] = COPPER[0]
px[(9, 8)] = COPPER[0]
save(px, 'pathway_tool')

# Palisade Tool: a stone hatchet, the haft through the head, a coloured binding below it
BANDS = {
    'palisade_tool': ['#2e0c0c', '#7a1d1d', '#a82c2c', '#d6514a'],
    'palisade_tool_2': ['#1f2460', '#333d8a', '#5262b0', '#8a9ae0'],
    'palisade_tool_3': ['#3d2a05', '#b08519', '#e1b62d', '#fff1a0'],
}
for name, band in BANDS.items():
    px = {}
    haft(px, 2, {8: band, 7: band})
    bit = poly([(4.4, 0.2), (6.6, 0.4), (8.4, 2.2), (12.0, 2.2), (12.0, 5.8), (8.4, 5.8), (6.0, 8.8), (3.4, 8.2), (2.4, 4.4), (2.8, 1.6)])
    head(px, bit, STONE)
    for y in range(2, 6):                         # the haft shows through the back of the head
        x = 14 - y
        for k, c in enumerate([A, D, B, C]):
            if x + k >= 11:
                px[(x + k, y)] = c
    for x in range(12, 16):                       # and ends just above it
        px.pop((x, 1), None); px.pop((x, 0), None)
    px[(12, 2)] = A; px[(13, 2)] = A; px[(14, 2)] = A
    px.pop((15, 2), None)
    save(px, name)
print('ok')
