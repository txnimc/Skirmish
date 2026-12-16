"""Renders a preview sheet of the weapon textures into docs/items.png (icons on top, in-hand textures below)."""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
TEX = os.path.join(HERE, '..', '..', 'src', 'main', 'resources', 'assets', 'skirmish', 'textures', 'item')
OUT = os.path.join(HERE, '..', '..', 'docs', 'items.png')
TIERS = ('copper', 'iron', 'diamond', 'netherite')

def tile(img, cell):
    bg = Image.new('RGBA', (cell, cell), (139, 139, 139, 255))
    k = cell // img.size[0]
    big = img.resize((img.size[0] * k, img.size[1] * k), Image.NEAREST)
    bg.alpha_composite(big, ((cell - big.size[0]) // 2, (cell - big.size[1]) // 2))
    return bg

def main():
    cell, pad, label = 192, 12, 22
    w = pad + 12 * (cell + pad)
    h = pad + 2 * (cell + pad + label)
    sheet = Image.new('RGBA', (w, h), (45, 45, 52, 255))
    draw = ImageDraw.Draw(sheet)
    col = 0
    for weapon in ('greatsword', 'halberd', 'mace'):
        for tier in TIERS:
            x = pad + col * (cell + pad)
            for row, suffix in enumerate(('', '_in_hand')):
                y = pad + row * (cell + pad + label)
                sheet.paste(tile(Image.open(os.path.join(TEX, f'{tier}_{weapon}{suffix}.png')).convert('RGBA'), cell), (x, y))
                draw.text((x + 4, y + cell + 4), f'{tier} {weapon}{" (in hand, 32px)" if suffix else " (16px)"}', fill=(220, 220, 220, 255))
            col += 1
    sheet.save(OUT)
    print(os.path.normpath(OUT))
    compare()


def compare():
    """docs/vanilla_compare.png: per tier, vanilla's sword beside the greatsword and mace (icon, in hand) at one pixel size."""
    import vanilla_weapons as v
    k, pad = 10, 20
    w = pad + (16 + 16 + 32 + 16 + 32) * k + 5 * pad
    h = pad + len(TIERS) * (32 * k + pad) + 20
    sheet = Image.new('RGBA', (w, h), (139, 139, 139, 255))
    draw = ImageDraw.Draw(sheet)
    x = pad
    for name, size in (('vanilla sword', 16), ('greatsword', 16), ('greatsword in hand', 32), ('mace', 16), ('mace in hand', 32)):
        draw.text((x, 4), name, fill=(20, 20, 20, 255))
        x += size * k + pad
    for row, tier in enumerate(TIERS):
        y = 20 + pad + row * (32 * k + pad)
        imgs = [v.load(v.JAR, f'{tier}_sword')] + [Image.open(os.path.join(TEX, f'{tier}_{n}.png')).convert('RGBA')
                for n in ('greatsword', 'greatsword_in_hand', 'mace', 'mace_in_hand')]
        x = pad
        for img in imgs:
            big = img.resize((img.size[0] * k, img.size[1] * k), Image.NEAREST)
            sheet.alpha_composite(big, (x, y + 32 * k - big.size[1]))
            x += big.size[0] + pad
    out = os.path.join(HERE, '..', '..', 'docs', 'vanilla_compare.png')
    sheet.save(out)
    print(os.path.normpath(out))

if __name__ == '__main__':
    main()
