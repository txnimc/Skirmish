"""Contact sheets and GIFs from live shot sequences named <sequence>_<NN>.png (one shot a tick), e.g. turning.txt's.

Run after the playtest: python dev/art/live_sheets.py <shots folder> [out folder]
Third-person sequences (a name containing _tf or _tb) are cropped to the player.
"""
import os, re, sys, collections
from PIL import Image, ImageDraw

NAME = re.compile(r'(.+)_(\d\d)\.png')

def main():
    shots = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'docs', 'swings')
    os.makedirs(out, exist_ok=True)
    groups = collections.defaultdict(list)
    for f in sorted(os.listdir(shots)):
        m = NAME.fullmatch(f)
        if m: groups[m.group(1)].append((int(m.group(2)), os.path.join(shots, f)))
    for name, frames in sorted(groups.items()):
        frames.sort()
        w, h, cols = 320, 180, 6
        rows = (len(frames) + cols - 1) // cols
        sheet = Image.new('RGB', (cols * w, rows * h), (20, 20, 20))
        gif = []
        for i, (n, path) in enumerate(frames):
            im = Image.open(path).convert('RGB')
            if '_tf' in name or '_tb' in name:
                W, H = im.size
                im = im.crop((W * 0.25, H * 0.2, W * 0.75, H * 0.75)).resize((W, H), Image.LANCZOS)
            gif.append(im.resize((400, 225), Image.LANCZOS).quantize(64))
            cell = im.resize((w, h))
            ImageDraw.Draw(cell).text((6, 4), f'tick {n}', fill=(255, 255, 80))
            sheet.paste(cell, ((i % cols) * w, (i // cols) * h))
        sheet.save(os.path.join(out, name + '.jpg'), quality=82)
        durations = [100] * len(gif)
        durations[-1] = 600
        gif[0].save(os.path.join(out, name + '.gif'), save_all=True, append_images=gif[1:], duration=durations, loop=0)
        print(name, len(frames))

if __name__ == '__main__':
    main()
