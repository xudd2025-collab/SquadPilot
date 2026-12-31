"""Generate local contrast probes for vertical menu labels from a calibrated reference frame.
No RGB regions or screenshot data are shipped. The calibration works on the indicated
2640 x 1216 village2.png capture. Set ROIs again for a new font or different reference image.
"""
from pathlib import Path
import sys
from PIL import Image
import numpy as np

labels = [
    ("RAID", (1862, 334, 1916, 547)),
    ("RANK", (232, 200, 290, 345)),
    ("DUEL", (724, 561, 778, 703)),
    ("TRIAL", (1340, 233, 1396, 414)),
    ("CHALLENGE", (1432, 592, 1481, 760)),
    ("WEALTH", (994, 651, 1040, 830)),
]
def features(rgb):
    # Pick the highest-contrast interior points and uniformly sample each glyph.
    light = rgb.min(axis=2) > 208
    ink = rgb.max(axis=2) < 87
    def surround(mask, radius, op):
        span = radius*2+1
        return op(np.lib.stride_tricks.sliding_window_view(
            np.pad(mask, radius, constant_values=False), (span,span)),axis=(-1,-2))
    def sample(mask, other, count):
        weights = sum(surround(mask,r,np.all)*1.0 for r in range(1,5))
        candidates = mask & surround(other,6,np.any)
        yy,xx=np.indices(mask.shape)
        chosen=[]
        density=weights+1.0
        for i in range(count):
            y,x=np.unravel_index(np.argmax(candidates*density),density.shape)
            chosen.append((int(x),int(y)))
            density *= np.minimum(1,((xx-x)**2+(yy-y)**2)/100)
        return chosen
    probes=list(zip(sample(light,ink,108),sample(ink,light,108)))
    return ','.join(str(x)+','+str(y)+','+str(a)+','+str(b) for (x,y),(a,b) in probes)

if __name__=='__main__':
    image=Image.open(sys.argv[1]).convert('RGB')
    assert image.size==(2640,1216)
    path = Path(__file__).resolve().parents[1] / 'app/src/main/assets/probes.csv'
    path.parent.mkdir(exist_ok=True)
    with path.open('w',encoding='ascii') as file:
        for name, (l,t,r,b) in labels:
            rgb=np.array(image.crop((l,t,r,b)))
            print(name,r-l,b-t,features(rgb),sep=',',file=file)
