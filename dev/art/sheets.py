"""Puts the frames playtest's shots together: one contact sheet (and a GIF) per weapon, view and angle.

Run after the frames playtest: python dev/art/sheets.py [shots folder] [out folder]
"""
import os, re, sys, collections
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
SHOTS = os.path.join(HERE, '..', 'playtest', 'out', '26.4-fabric-client-frames', 'shots')
OUT = os.path.join(HERE, '..', '..', 'docs', 'swings')
NAME = re.compile(r'(fp|tf|tb)_(\w+?)_(\d+|stab)_(\d\d)_(\w+?)_(\d{3})\.png')

def main():
    shots = sys.argv[1] if len(sys.argv) > 1 else SHOTS
    out = sys.argv[2] if len(sys.argv) > 2 else OUT
    os.makedirs(out, exist_ok=True)
    groups = collections.defaultdict(list)
    for f in sorted(os.listdir(shots)):
        m = NAME.fullmatch(f)
        if m: groups[m.group(1, 2, 3)].append((int(m.group(4)), m.group(5), int(m.group(6)), os.path.join(shots, f)))
    for (cam, weapon, angle), frames in sorted(groups.items()):
        frames.sort()
        w, h = 320, 180
        cols = 6
        rows = (len(frames) + cols - 1) // cols
        sheet = Image.new('RGB', (cols * w, rows * h), (20, 20, 20))
        gif = []
        for i, (_, phase, p, path) in enumerate(frames):
            im = Image.open(path).convert('RGB')
            if cam != 'fp':  # third person: the player is small in the middle
                W, H = im.size
                im = im.crop((W * 0.3, H * 0.3, W * 0.7, H * 0.75)).resize((W, H), Image.LANCZOS)
            gif.append(im.resize((400, 225), Image.LANCZOS).quantize(64))
            cell = im.resize((w, h))
            d = ImageDraw.Draw(cell)
            d.text((6, 4), f'{phase} {p}%', fill=(255, 255, 80))
            sheet.paste(cell, ((i % cols) * w, (i // cols) * h))
        name = f'{weapon}_{angle}_{cam}'
        sheet.convert("RGB").save(os.path.join(out, name + ".jpg"), quality=82)
        durations = [140 if ph == 'windup' else 70 if ph == 'release' else 110 for _, ph, _, _ in frames]
        durations[-1] = 500
        gif[0].save(os.path.join(out, name + '.gif'), save_all=True, append_images=gif[1:], duration=durations, loop=0)
        print(name, len(frames))

if __name__ == '__main__':
    main()
