"""Draws the Villages: Rebuilt item icons (16x16, vanilla style) and a preview sheet."""
import math, os, sys
from PIL import Image, ImageDraw

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)

def hexc(h):
    h = h.lstrip('#')
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)

def seg_dist(px, py, ax, ay, bx, by):
    dx, dy = bx - ax, by - ay
    t = max(0, min(1, ((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)))
    return math.hypot(px - (ax + t * dx), py - (ay + t * dy))

def line(ax, ay, bx, by, w):
    return {(x, y) for x in range(16) for y in range(16) if seg_dist(x + .5, y + .5, ax, ay, bx, by) <= w / 2}

def poly(pts):
    out = set()
    for x in range(16):
        for y in range(16):
            px, py = x + .5, y + .5
            inside = False
            j = len(pts) - 1
            for i in range(len(pts)):
                xi, yi = pts[i]; xj, yj = pts[j]
                if (yi > py) != (yj > py) and px < (xj - xi) * (py - yi) / (yj - yi) + xi:
                    inside = not inside
                j = i
            if inside:
                out.add((x, y))
    return out

def rot_rect(cx, cy, length, width, ang):
    ux, uy = math.cos(ang), math.sin(ang)
    vx, vy = -uy, ux
    l, w = length / 2, width / 2
    return poly([(cx + ux * l + vx * w, cy + uy * l + vy * w), (cx + ux * l - vx * w, cy + uy * l - vy * w),
                 (cx - ux * l - vx * w, cy - uy * l - vy * w), (cx - ux * l + vx * w, cy - uy * l + vy * w)])

class Icon:
    def __init__(self):
        self.px = {}   # (x,y) -> (ramp, part)
        self.parts = 0

    def add(self, pixels, ramp):
        """ramp: [outline, dark, mid, light]"""
        self.parts += 1
        for p in pixels:
            self.px[p] = (ramp, self.parts)

    def set(self, pixels, color):
        for p in pixels:
            if p in self.px:
                self.px[p] = ([color] * 4, self.px[p][1])

    def render(self):
        img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
        for (x, y), (ramp, part) in self.px.items():
            def same(dx, dy):
                q = self.px.get((x + dx, y + dy))
                return q is not None and q[1] == part
            def filled(dx, dy):
                return (x + dx, y + dy) in self.px
            if not all(filled(dx, dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                c = ramp[0]                       # outline: the shape's edge
            elif not same(1, 0) or not same(0, 1):
                c = ramp[1]                       # against another part, lower right: shadow
            elif not same(-1, 0) or not same(0, -1) or not same(-1, -1):
                c = ramp[3]                       # upper left: light
            else:
                c = ramp[2]
            img.putpixel((x, y), hexc(c))
        return img

WOOD = ['#28190a', '#4a3519', '#6b4f23', '#94733a']
IRON = ['#1f1f1f', '#6d6d6d', '#a9a9a9', '#e4e4e4']
COPPER = ['#3a1f12', '#8a4a2b', '#c06a42', '#e7a17a']
STONE = ['#202020', '#5a5a5a', '#7f7f7f', '#a6a6a6']
RED = ['#2e0c0c', '#7a1d1d', '#a82c2c', '#d6514a']
GOLD = ['#3d2a05', '#b08519', '#e1b62d', '#fff1a0']
PAPER = ['#3a2a14', '#b79f72', '#dcc79a', '#f4e8c6']
EMERALD = ['#0b3317', '#178a3a', '#2ac35a', '#9ff2b4']

def handle(ic, x0, y0, n, w=3, band=None, at=(), cols=None):
    """A vanilla-style haft: a w-pixel staircase from (x0,y0) up and right, n steps, shaded across its width."""
    ic.parts += 1
    cols = cols or ({3: [WOOD[1], WOOD[2], WOOD[3]], 4: [WOOD[0], WOOD[1], WOOD[3], WOOD[2]]}[w])
    for i in range(n):
        x, y = x0 + i, y0 - i
        for k in range(w):
            if i == 0 and k == w - 1:
                continue                                   # round the butt off
            c = cols[k]
            if band and i in at:
                c = band[[1, 2, 3, 2][k] if w == 4 else [1, 2, 3][k]]
            ic.px[(x + k, y)] = ([c] * 4, ic.parts)

icons = {}

# Village Hammer: an all-wood mallet, seen at an angle: a log head with its sawn end showing, a green grip
LOGSIDE = ['#2e1f0c', '#5a401d', '#7a5a2e', '#a07c46']
GRIP = ['#123510', '#24601f', '#3d8a33', '#62b052']
ic = Icon()
handle(ic, 0, 15, 8, 4, GRIP, (1, 2, 3))
ax, ay = 8.9, 5.3
ux, uy = math.sqrt(.5), math.sqrt(.5)
vx, vy = math.sqrt(.5), -math.sqrt(.5)
HL, HW, FU = 3.4, 3.5, 2.2
ic.parts += 1
body = ic.parts
for x in range(16):
    for y in range(16):
        dx, dy = x + .5 - ax, y + .5 - ay
        u, v = dx * ux + dy * uy, dx * vx + dy * vy
        if -HL <= u <= HL and abs(v) <= HW:
            if abs(v) > HW - 0.8 or u < -HL + 0.75:
                c = LOGSIDE[0]
            elif v > 0.8:
                c = LOGSIDE[3]
            elif v > -0.7:
                c = LOGSIDE[2]
            else:
                c = LOGSIDE[1]
            ic.px[(x, y)] = ([c] * 4, body)
fx, fy = ax + ux * HL, ay + uy * HL
ic.parts += 1
for x in range(16):
    for y in range(16):
        dx, dy = x + .5 - fx, y + .5 - fy
        u, v = dx * ux + dy * uy, dx * vx + dy * vy
        r = math.hypot(u / FU, v / HW)
        if r <= 1.0:
            c = '#2e1f0c' if r > 0.8 else '#d2ae72' if r > 0.58 else '#9c7842' if r > 0.4 else '#f4e2b4'
            ic.px[(x, y)] = ([c] * 4, ic.parts)
icons['village_hammer'] = ic.render()

# Pathway Tool: a copper-bladed spade
ic = Icon()
handle(ic, 0, 14, 8)
ic.add(rot_rect(8.6, 7.4, 1.6, 3.0, -math.pi / 4), WOOD)
ic.add(poly([(7.8, 4.6), (9.6, 1.6), (14.8, 1.2), (14.4, 6.4), (11.4, 8.2)]), COPPER)
icons['pathway_tool'] = ic.render()

# Palisade Tool: a stone hatchet, a coloured binding on the haft (one colour per profile)
def palisade(band):
    ic = Icon()
    handle(ic, 0, 14, 12, 3, band, (6, 7))
    ic.add(poly([(4.6, 3.2), (6.8, 0.8), (10.0, 1.0), (12.4, 3.4), (10.0, 5.6), (7.4, 5.4), (5.4, 7.0)]), STONE)
    return ic.render()
icons['palisade_tool'] = palisade(RED)
icons['palisade_tool_2'] = palisade(['#0c1a33', '#1d4a8a', '#2f6fd0', '#7fb0f0'])
icons['palisade_tool_3'] = palisade(['#2a2405', '#8a7a12', '#d8c22a', '#f7ec8f'])

# Deconstruction Tool: a red crowbar, an iron claw at the top, a flat chisel at the bottom
ic = Icon()
ic.add(line(3.0, 13.2, 10.6, 5.6, 3.0), RED)
ic.add(line(10.2, 6.0, 11.4, 2.6, 2.2) | line(11.4, 2.6, 13.8, 2.0, 2.0) | line(13.8, 2.0, 14.4, 4.2, 1.8), IRON)
ic.add(line(1.4, 14.6, 3.4, 12.6, 2.4), IRON)
icons['deconstruction_tool'] = ic.render()

# Village Charter: a scroll on rods, an emerald seal
ic = Icon()
ic.add(poly([(3.5, 3.5), (12.5, 3.5), (12.5, 12.5), (3.5, 12.5)]), PAPER)
ic.add(line(2.6, 3.0, 13.4, 3.0, 2.0), WOOD)
ic.add(line(2.6, 13.0, 13.4, 13.0, 2.0), WOOD)
ic.set({(5, 6), (6, 6), (7, 6), (8, 6), (9, 6), (10, 6), (5, 8), (6, 8), (7, 8), (8, 8), (5, 10), (6, 10), (7, 10)}, '#7a5a30')
ic.add({(10, 9), (11, 9), (10, 10), (11, 10), (9, 10), (12, 10), (10, 11), (11, 11)}, EMERALD)
icons['village_charter'] = ic.render()

# Builder's Stake: a pointed post, a gold banner fastened along it and lifting off in the wind, trimmed white
ic = Icon()
handle(ic, 0, 14, 10)
ic.px[(0, 15)] = ([WOOD[0]] * 4, ic.parts)
post = set(ic.px)
SPANS = {1: (13, 15), 2: (12, 15), 3: (12, 15), 4: (12, 15), 5: (12, 15), 6: (11, 14), 7: (10, 14),
         8: (9, 13), 9: (8, 12), 10: (7, 11), 11: (6, 9)}
cloth = {(x, y) for y, (x0, x1) in SPANS.items() for x in range(x0, x1 + 1)} - {(15, 3), (15, 4)}
FOLD = {6: 3, 7: 3, 8: 3, 9: 3, 10: 2, 11: 2, 12: 1, 13: 2, 14: 3, 15: 3}
ic.parts += 1
for (x, y) in cloth:
    edge = any((x + dx, y + dy) not in cloth and (x + dx, y + dy) not in post
               for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
    f = FOLD[x]
    c = ('#ffffff' if f > 1 else '#d0d0d0') if edge else GOLD[f]
    ic.px[(x, y)] = ([c] * 4, ic.parts)
icons['builders_stake'] = ic.render()

for name, img in icons.items():
    img.save(os.path.join(OUT, name + '.png'))

# the preview sheet: each icon big, on a light and a dark backdrop, with its name
S = 12
names = list(icons)
sheet = Image.new('RGBA', (len(names) * (16 * S + 24) + 24, 2 * (16 * S + 24) + 60), (198, 198, 198, 255))
d = ImageDraw.Draw(sheet)
for i, n in enumerate(names):
    x = 24 + i * (16 * S + 24)
    for row, bg in enumerate([(139, 139, 139, 255), (40, 40, 48, 255)]):
        y = 24 + row * (16 * S + 24)
        d.rectangle([x - 4, y - 4, x + 16 * S + 4, y + 16 * S + 4], fill=bg)
        sheet.alpha_composite(icons[n].resize((16 * S, 16 * S), Image.NEAREST), (x, y))
    d.text((x, 2 * (16 * S + 24) + 30), n, fill=(20, 20, 20, 255))
sheet.save(os.path.join(OUT, '..', 'icon_preview.png'))
print('ok', len(icons))
