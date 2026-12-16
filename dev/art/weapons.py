"""Draws the halberd textures (16x16 icons, 32x32 in-hand) for every tier.

The weapons are described as shapes along the diagonal (A: 0 at the bottom-left corner to 30 at the top-right, B:
across it, negative towards the upper left), rasterised on the pixel grid and shaded like vanilla tools: a dark
outline (lighter on the upper-left side), a bright edge facing the light and darker steel towards the lower right.
Run: python dev/art/weapons.py  (writes into src/main/resources/assets/skirmish/textures/item)
"""
import os, sys
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', '..', 'src', 'main', 'resources', 'assets', 'skirmish', 'textures', 'item')

def hexes(*h): return [tuple(int(x[i:i + 2], 16) for i in (1, 3, 5)) for x in h]

# light .. dark, then outline (light side), outline (dark side): vanilla's own tool colours per tier
TIERS = {
    'copper':    hexes('#fdd4cb', '#fc9982', '#e3826c', '#9c4e31', '#803921', '#5f2c1c', '#421c11'),
    'iron':      hexes('#ffffff', '#d8d8d8', '#bebebe', '#969696', '#6b6b6b', '#444444', '#181818'),
    'diamond':   hexes('#a4fdf0', '#33ebcb', '#2bc7ac', '#1e8a77', '#156355', '#0e3f36', '#082520'),
    'netherite': hexes('#867b86', '#706770', '#5d565d', '#51444e', '#4f3c3e', '#4a2940', '#231012'),
}
WOOD = hexes('#896727', '#896727', '#684e1e', '#684e1e', '#493615', '#493615', '#281e0b')
WRAP = hexes('#ba5f34', '#ba5f34', '#a34b22', '#834121', '#67290b', '#67290b', '#411805')

def across(B, half):
    """0 on the upper-left (lit) side of a part, 1 on the lower-right side."""
    return max(0.0, min(1.0, (B + half) / (2 * half)))

def greatsword(A, B):
    if 0.4 <= A < 3.0 and abs(B) + abs(A - 1.7) * 0.7 <= 1.9: return 'pommel', across(B, 1.9)
    if 3.0 <= A < 8.8 and abs(B) <= 1.05: return 'wrap', across(B, 1.05)
    if 8.8 <= A < 11.4 and abs(B) <= 6.2: return 'guard', (A - 8.8) / 2.6 * 0.5 + across(B, 6.2) * 0.5
    if 11.4 <= A < 12.6 and abs(B) <= 1.7: return 'ricasso', across(B, 1.7)
    if 12.6 <= A <= 30.6:
        w = 3.1 if A < 25.0 else 3.1 * (30.4 - A) / 5.4 + 0.15
        if abs(B) <= w:
            return ('fuller', 0.5) if (abs(B) < 0.45 and A < 23.5) else ('blade', across(B, w))
    return None

def halberd(A, B):
    if 0.3 <= A < 1.6 and abs(B) <= 1.2: return 'cap', across(B, 1.2)
    if 1.6 <= A < 17.5 and abs(B) <= 1.05: return 'wood', across(B, 1.05)
    if 17.5 <= A < 23.0 and abs(B) <= 1.3: return 'socket', across(B, 1.3)
    if 23.0 <= A <= 30.4:
        w = 1.9 if A < 25.5 else 0.45 + 1.45 * (30.4 - A) / 4.9
        if abs(B) <= w: return 'blade', across(B, w)
    # axe blade, towards the upper left
    if -8.4 <= B < -1.0:
        d = -B
        hi = 22.8 + (d - 1.0) * 0.12          # the top edge, square to the shaft
        lo = 19.4 - (d - 1.0) * 0.6           # the bearded lower edge, sweeping down
        mid, span = (hi + lo) / 2, (hi - lo) / 2
        if lo <= A <= hi and d <= 8.2 - ((A - mid) / span) ** 2 * 0.9:
            r = (A - lo) / (hi - lo)
            return ('edge' if d > 6.7 - ((A - mid) / span) ** 2 * 0.9 else 'head'), r
    # back spike, towards the lower right, leaning to the butt
    if 1.0 <= B <= 4.2:
        c = 20.4 - (B - 1.0) * 0.6
        h = 0.4 + 0.9 * (4.2 - B) / 3.2
        if abs(A - c) <= h: return 'head', 1 - (A - c + h) / (2 * h)
    return None

# which ramp, and the shades (bright edge, light, mid, dark) used inside each part
PARTS = {
    'blade': ('tier', (0, 1, 2, 3)), 'fuller': ('tier', (3, 3, 4, 4)), 'ricasso': ('tier', (2, 3, 3, 4)),
    'guard': ('tier', (2, 3, 3, 4)), 'pommel': ('tier', (1, 2, 3, 4)), 'cap': ('tier', (2, 3, 3, 4)),
    'socket': ('tier', (2, 3, 4, 4)), 'head': ('tier', (1, 2, 2, 3)), 'edge': ('tier', (0, 0, 1, 1)),
    'wrap': ('wrap', (0, 1, 2, 3)), 'wood': ('wood', (0, 1, 2, 4)),
}

def draw(shape, tier, n):
    s = n / 16
    grid, across_ = {}, {}
    for y in range(n):
        for x in range(n):
            xp, yp = (x + 0.5) / s, (y + 0.5) / s
            A = xp + (16 - yp) - 1
            B = xp - (16 - yp)
            p = shape(A, B)
            if p: grid[(x, y)] = p[0]; across_[(x, y)] = p[1]
    ramps = {'tier': TIERS[tier], 'wood': WOOD, 'wrap': WRAP}
    img = Image.new('RGBA', (n, n), (0, 0, 0, 0))
    for (x, y), part in grid.items():
        ramp_name, shades = PARTS[part]
        ramp = ramps[ramp_name]
        # outline against empty space: upper-left side lighter, lower-right side darkest
        if part == 'fuller' and n <= 16:
            part = 'blade'  # too narrow to read on the icon
            ramp_name, shades = PARTS[part]
        if (x, y + 1) not in grid or (x + 1, y) not in grid:
            col = ramp[5] if part == 'guard' and n <= 16 else ramp[6]
        elif (x - 1, y) not in grid or (x, y - 1) not in grid:
            col = ramp[5] if part not in ('guard', 'wrap', 'wood') or n > 16 else ramp[4]
        else:
            r = across_[(x, y)]
            col = ramp[shades[0 if r < 0.22 else 1 if r < 0.5 else 2 if r < 0.78 else 3]]
        img.putpixel((x, y), col + (255,))
    return img

def main():
    os.makedirs(OUT, exist_ok=True)
    for name, shape in (('halberd', halberd),):  # the greatsword is drawn by vanilla_weapons.py
        for tier in TIERS:
            draw(shape, tier, 16).save(os.path.join(OUT, f'{tier}_{name}.png'))
            draw(shape, tier, 32).save(os.path.join(OUT, f'{tier}_{name}_in_hand.png'))
    print('written to', os.path.normpath(OUT))

if __name__ == '__main__':
    main()
