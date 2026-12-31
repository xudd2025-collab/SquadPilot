"""Calibrate sparse paired stroke probes from local 2640x1216 references."""
from pathlib import Path
from PIL import Image
import numpy as np

root = Path(__file__).resolve().parents[1]
# Name, reference, bounds in the 608-high design, comparison channel.
labels = [
    ('gear', 'start', (79, 107, 122, 150), 'g'),
    ('title', 'advanced', (302, 53, 436, 124), 'r'),
    ('close', 'advanced', (1009, 67, 1071, 118), 'r'),
    ('tab', 'advanced', (266, 293, 372, 318), 'b'),
    ('functions', 'current', (459, 233, 556, 261), 'g'),
    ('pve', 'off', (738, 234, 887, 257), 'g'),
    ('option', 'off', (739, 425, 893, 448), 'g'),
    ('ninja', 'menu', (339, 521, 434, 549), 'g'),
    ('rank', 'menu', (549, 521, 619, 549), 'g'),
    ('solo', 'ninja', (149, 119, 184, 256), 'g'),
    ('team', 'ninja', (149, 351, 184, 482), 'g'),
    ('fight', 'ninja', (1170, 441, 1296, 588), 'g'),
    ('damage', 'end', (204, 399, 290, 426), 'g'),
    ('combo', 'end', (308, 399, 393, 427), 'g'),
    ('reset', 'practice', (540, 16, 574, 46), 'r'),
    ('layout', 'practice', (678, 14, 712, 46), 'r'),
]
def pick(a, white):
    # Reward dense stroke interiors and spread samples across all characters.
    v = a.astype(float) if white else 255.0 - a
    score = np.maximum(v - 123, 0)
    for r in (1, 2, 3):
        area = np.lib.stride_tricks.sliding_window_view(np.pad(v, r, mode='edge'), (2*r+1, 2*r+1))
        score += np.maximum(area.min(axis=(-2,-1)) - 90, 0)
    yy,xx = np.indices(a.shape)
    points = []
    for _ in range(42):
        y,x = np.unravel_index(score.argmax(),a.shape)
        points.extend((x-a.shape[1]//2,y-a.shape[0]//2))
        score *= np.minimum(1, ((xx-x)**2+(yy-y)**2)/115)
    return np.array(points).reshape((-1,2))
with (root/'app/src/main/assets/duel.csv').open('w', encoding='ascii') as output:
    for name,ref,(x,y,x1,y1),channel in labels:
        with Image.open(root/f'.local/checks/duel_{ref}.png') as image:
            assert image.size == (2640,1216)
            a = np.asarray(image)[2*y:2*y1,2*x:2*x1,'rgb'.index(channel)]
        pairs = np.column_stack((pick(a,True),pick(a,False)))
        print(name,channel,*pairs.flatten(),sep=',',file=output)
