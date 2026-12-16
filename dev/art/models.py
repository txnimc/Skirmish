"""Writes the item definitions and models for the greatsword, halberd and mace.

The in-hand models are vanilla's handheld transforms scaled up, with the translation moved so the grip stays in the
hand (the display scale works around the texture's centre, the hand holds the weapon near its lower-left end).
Run: python dev/art/models.py
"""
import json, math, os

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, '..', '..', 'src', 'main', 'resources', 'assets', 'skirmish')
TIERS = ('copper', 'iron', 'diamond', 'netherite')

HANDHELD = {
    'thirdperson_righthand': ([0, -90, 55], [0, 4.0, 0.5], 0.85),
    'firstperson_righthand': ([0, -90, 25], [1.13, 3.2, 1.13], 0.68),
    'thirdperson_lefthand': ([0, 90, -55], [0, 4.0, 0.5], 0.85),
    'firstperson_lefthand': ([0, 90, -25], [1.13, 3.2, 1.13], 0.68),
}

def rot(deg, v):
    """Joml rotationXYZ: R = Rx * Ry * Rz."""
    x, y, z = v
    a = math.radians(deg[2]); x, y = x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)
    a = math.radians(deg[1]); x, z = x * math.cos(a) + z * math.sin(a), -x * math.sin(a) + z * math.cos(a)
    a = math.radians(deg[0]); y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    return x, y, z

def in_hand(grip, first, third):
    """grip: where the hand holds it, in model units from the centre; first/third: scale factors over vanilla."""
    display = {}
    for name, (r, t, k0) in HANDHELD.items():
        if name.endswith('lefthand'):
            # the left hand mirrors the right one: same translation, the rotation's y and z negated
            right = display[name.replace('left', 'right')]
            display[name] = dict(right, rotation=r)
            continue
        f = first if name.startswith('first') else third
        k = k0 * f
        d = rot(r, tuple((k - k0) * g for g in grip))
        display[name] = {'rotation': r, 'translation': [round(t[i] - d[i], 2) for i in range(3)], 'scale': [round(k, 3)] * 3}
    return {'parent': 'minecraft:item/handheld', 'display': display}

def write(path, data):
    path = os.path.join(RES, path)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', newline='\n') as f:
        json.dump(data, f, indent=2); f.write('\n')

def main():
    # grip points: halberd at the lower hand on the shaft. The greatsword and mace in-hand textures are 32x32 at
    # vanilla's pixel size (twice a vanilla item) with the handle where a vanilla sword's is: scaled 2x about the point
    # (-8, -8), the handle lands exactly where vanilla holds a sword
    write('models/item/greatsword_in_hand.json', in_hand((-8.0, -8.0, 0), 2.0, 2.0))
    # the mace a little smaller in first person, so its head shows while it is held at rest
    write('models/item/mace_in_hand.json', in_hand((-9.33, -9.33, 0), 1.6, 2.0))  # (the grip, not the corner, kept in place)
    write('models/item/halberd_in_hand.json', in_hand((-3.0, -3.0, 0), 1.3, 1.6))
    for weapon in ('greatsword', 'halberd', 'mace'):
        for tier in TIERS:
            n = f'{tier}_{weapon}'
            write(f'models/item/{n}.json', {'parent': 'minecraft:item/handheld', 'textures': {'layer0': f'skirmish:item/{n}'}})
            write(f'models/item/{n}_in_hand.json', {'parent': f'skirmish:item/{weapon}_in_hand', 'textures': {'layer0': f'skirmish:item/{n}_in_hand'}})
            write(f'items/{n}.json', {'model': {
                'type': 'minecraft:select', 'property': 'minecraft:display_context',
                'cases': [{'when': ['gui', 'ground', 'fixed', 'on_shelf'], 'model': {'type': 'minecraft:model', 'model': f'skirmish:item/{n}'}}],
                'fallback': {'type': 'minecraft:model', 'model': f'skirmish:item/{n}_in_hand'}},
                'swap_animation_scale': 1.95 if weapon == 'halberd' else 1.6})

if __name__ == '__main__':
    main()
