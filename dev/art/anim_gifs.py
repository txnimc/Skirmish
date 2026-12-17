"""GIFs (one frame a tick, normal speed) from the anim.txt shots: python dev/art/anim_gifs.py <shots dir> <out dir> [suffix]"""
import glob, os, re, sys
from PIL import Image


def main():
    shots, out = sys.argv[1], sys.argv[2]
    suffix = sys.argv[3] if len(sys.argv) > 3 else ''
    os.makedirs(out, exist_ok=True)
    groups = {}
    for f in sorted(glob.glob(os.path.join(shots, '*.png'))):
        m = re.match(r'(.+)_(\d\d)\.png$', os.path.basename(f))
        if m:
            groups.setdefault(m.group(1), []).append(f)
    for name, files in groups.items():
        frames = []
        for f in files:
            im = Image.open(f).convert('RGB')
            w, h = im.size
            # the mob in the middle of the view
            im = im.crop((w * 0.28, h * 0.05, w * 0.72, h * 0.95)).resize((360, 420))
            frames.append(im.convert('P', palette=Image.ADAPTIVE))
        frames[0].save(os.path.join(out, f'{name}{suffix}.gif'), save_all=True, append_images=frames[1:], duration=50, loop=0)
    print(len(groups), 'gifs in', out)


if __name__ == '__main__':
    main()
