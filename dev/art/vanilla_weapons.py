"""Draws the greatsword and mace textures in vanilla's own style: the vanilla sword's handle and guard, pixel for pixel,
and vanilla's tier colours. Icons are 16x16; in-hand textures are 32x32 at vanilla's pixel size (the in-hand models
are drawn twice the size of a vanilla item, see models.py), the handle where a vanilla sword's is.

Each part is a run of pixels per row (vanilla tools are drawn on the diagonal, one row a step), shaded with the iron
sword's colour letters and recoloured per tier by the colours vanilla's own swords use.
Run: python dev/art/vanilla_weapons.py [client jar]   (default: the 26.4 client jar in the Gradle cache)
"""
import io, os, sys, zipfile
from collections import Counter
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', '..', 'src', 'main', 'resources', 'assets', 'skirmish', 'textures', 'item')
JAR = os.path.expanduser('~/.gradle/caches/neoformruntime/artifacts/minecraft_26.4_client.jar')
TIERS = ('copper', 'iron', 'diamond', 'netherite')

# the iron sword's colours by letter (light to dark), and the wood
IRON = {'W': '#ffffff', 'L': '#d8d8d8', 'M': '#bebebe', 'S': '#969696', 'D': '#6b6b6b', 'O': '#444444', 'K': '#181818'}
WOOD = {'h': '#896727', 'm': '#684e1e', 'o': '#493615', 'k': '#281e0b'}


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))


def load(jar, name):
    with zipfile.ZipFile(jar) as z:
        return Image.open(io.BytesIO(z.read(f'assets/minecraft/textures/item/{name}.png'))).convert('RGBA')


def palette(jar, tier):
    """Iron colour -> this tier's colour, as vanilla's swords map them (the commonest pairing where they differ)."""
    iron, other = load(jar, 'iron_sword'), load(jar, f'{tier}_sword')
    votes = {}
    for y in range(16):
        for x in range(16):
            a, b = iron.getpixel((x, y)), other.getpixel((x, y))
            if a[3] and b[3]:
                votes.setdefault(a[:3], Counter())[b[:3]] += 1
    return {k: v.most_common(1)[0][0] for k, v in votes.items()}


def handle(jar, tier):
    """The vanilla sword's handle, guard and pommel: its pixels below and left of where the blade leaves the guard."""
    sword = load(jar, f'{tier}_sword')
    keep = {}
    for y in range(16):
        for x in range(16):
            p = sword.getpixel((x, y))
            # the blade is the band x + y in 13..17 above row 9; everything else lower left is the hilt
            if p[3] and (y >= 8 or x <= 4) and not (y == 8 and x >= 6) and not (y == 9 and x >= 7):
                keep[(x, y)] = p
    return keep


def blade_rows(top, bottom, right_edge, length):
    """
    Rows of a straight blade on the diagonal, one pixel wider than vanilla's: in row y the outline O at x = r - 5 - (y - top)
    ... the dark outline K at r - (y - top). Returns {(x, y): letter}.
    {top}: the tip row; {bottom}: the last blade row; {right_edge}: x of the tip's right end.
    """
    px = {}
    n = bottom - top
    for i, y in enumerate(range(top, bottom + 1)):
        c = right_edge - i + 1          # where K would be
        o = c - 5
        f = i / max(1, n)               # 0 at the tip, 1 at the guard
        if i == 0:
            for x in range(c - 4, min(c, 16 * 4)):
                px[(x, y)] = 'O'
            continue
        if f < 0.3:
            inner = 'WMMW'
        elif f < 0.65:
            inner = 'WMLL'
        else:
            inner = 'LMLS'
        if i == 1:
            inner = 'WWW'
            o += 1
        row = 'O' + inner + 'K'
        for j, ch in enumerate(row):
            px[(o + j, y)] = ch
    return px


def compose(size, parts):
    img = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    for (x, y), col in parts.items():
        if 0 <= x < size and 0 <= y < size:
            img.putpixel((x, y), col)
    return img


def greatsword(jar, tier, size):
    pal = palette(jar, tier)
    dy = size - 16
    hilt = {(x, y + dy): c for (x, y), c in handle(jar, tier).items()}
    # the blade from the tip down to the guard; the icon's reaches the corner, the in-hand one is ~1.5 swords long
    top = 0 if size == 16 else 8
    right = 15 if size == 16 else 23
    blade = blade_rows(top, dy + 8, right, 0)
    out = dict(hilt)
    for (x, y), ch in blade.items():
        if (x, y) in hilt and y >= dy + 8:
            continue
        out[(x, y)] = pal.get(rgb(IRON[ch]), rgb(IRON[ch])) + (255,)
    # the icon's tip is clipped by the corner: close it with the outline
    if size == 16:
        for y in range(3):
            if (15, y) in out and y > 0:
                out[(15, y)] = pal.get(rgb(IRON['K']), rgb(IRON['K'])) + (255,)
    return compose(size, out)


def mace(jar, tier, size):
    """A two-handed hammer: a long wooden haft drawn like vanilla's tool handles, a metal head across its top."""
    pal = palette(jar, tier)
    big = size == 32
    # along (a) and across (b) the haft, which runs up and right through x + y = size: a = x - y, b = x + y - size
    a_head, head_len, half = (5, 8, 8) if big else (1, 6, 6)
    a_end = -27 if big else -11
    letters = {}
    for y in range(size):
        for x in range(size):
            a, b = x - y, x + y - size
            if a_head <= a <= a_head + head_len and abs(b) <= half:
                letters[(x, y)] = 'H'
            elif a_end <= a < a_head and -1 <= b <= 1:
                letters[(x, y)] = 'S' if a >= a_head - (3 if big else 2) else 'W'
    # the haft's end cap, as on vanilla tools
    cap = [(1 if big else 1, size - 2), (2, size - 2)] if False else []
    out = {}
    for (x, y), part in letters.items():
        a, b = x - y, x + y - size
        if part == 'W':  # wood: outline, light and mid alternating, dark outline
            ch = {-1: 'o', 0: 'h' if (y % 2 == 0) else 'm', 1: 'k'}[b]
            out[(x, y)] = rgb(WOOD[ch]) + (255,)
            continue
        same = lambda p: letters.get(p) == part or (part == 'S' and letters.get(p) == 'H')
        if part == 'S':  # the metal collar round the haft below the head
            ch = {-1: 'O', 0: 'M', 1: 'K'}[b]
        elif not same((x, y + 1)) or not same((x + 1, y)):
            ch = 'K'
        elif not same((x, y - 1)) or not same((x - 1, y)):
            ch = 'O'
        else:
            r = (b + half) / (2 * half)            # 0 at the upper-left end of the head, 1 at the lower-right
            top = (a - a_head) / head_len         # 0 by the haft, 1 at the head's top face
            if r < 0.2:
                ch = 'W'
            elif r < 0.45:
                ch = 'L' if top > 0.3 else 'M'
            elif r < 0.75:
                ch = 'M' if top > 0.3 else 'S'
            else:
                ch = 'S' if top > 0.3 else 'D'
            # the striking faces at both ends are a shade darker
            if abs(b) >= half - (2 if big else 1) and ch in 'WL':
                ch = 'M'
        out[(x, y)] = pal.get(rgb(IRON[ch]), rgb(IRON[ch])) + (255,)
    # vanilla's tool handles end in two dark pixels
    x0 = 1 if not big else 1
    for p in ((x0 + 1, size - 2), (x0 + 2, size - 2)) if False else ():
        out[p] = rgb(WOOD['k']) + (255,)
    return compose(size, out)


def main():
    jar = sys.argv[1] if len(sys.argv) > 1 else JAR
    os.makedirs(OUT, exist_ok=True)
    for tier in TIERS:
        greatsword(jar, tier, 16).save(os.path.join(OUT, f'{tier}_greatsword.png'))
        greatsword(jar, tier, 32).save(os.path.join(OUT, f'{tier}_greatsword_in_hand.png'))
        mace(jar, tier, 16).save(os.path.join(OUT, f'{tier}_mace.png'))
        mace(jar, tier, 32).save(os.path.join(OUT, f'{tier}_mace_in_hand.png'))
    print('written to', os.path.normpath(OUT))


if __name__ == '__main__':
    main()
