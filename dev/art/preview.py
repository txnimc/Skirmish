"""Renders a preview sheet of the weapon textures into docs/items.png (icons on top, in-hand textures below)."""
import os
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
    w = pad + 8 * (cell + pad)
    h = pad + 2 * (cell + pad + label)
    sheet = Image.new('RGBA', (w, h), (45, 45, 52, 255))
    draw = ImageDraw.Draw(sheet)
    col = 0
    for weapon in ('greatsword', 'halberd'):
        for tier in TIERS:
            x = pad + col * (cell + pad)
            for row, suffix in enumerate(('', '_in_hand')):
                y = pad + row * (cell + pad + label)
                sheet.paste(tile(Image.open(os.path.join(TEX, f'{tier}_{weapon}{suffix}.png')).convert('RGBA'), cell), (x, y))
                draw.text((x + 4, y + cell + 4), f'{tier} {weapon}{" (in hand, 32px)" if suffix else " (16px)"}', fill=(220, 220, 220, 255))
            col += 1
    sheet.save(OUT)
    print(os.path.normpath(OUT))

if __name__ == '__main__':
    main()
