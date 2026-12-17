#!/usr/bin/env python3
"""Measure corresponding pixels on fixed 1920 x 1080 reset-pose emulator captures."""
from pathlib import Path
from PIL import Image
from hashlib import sha256
import json

ROOT = Path(__file__).resolve().parents[1]
EVIDENCE = ROOT / 'evidence'
APK = ROOT / 'app/build/outputs/apk/debug/app-debug.apk'

REGIONS = {'W':(805,645,832,666), 'A':(783,666,809,689), 'S':(809,666,835,689),
           'D':(835,666,862,689), 'E':(832,645,856,665), 'F':(862,666,886,689),
           'Enter':(1075,666,1118,689), 'touchpad':(829,787,1039,950)}


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def measure():
    files = [EVIDENCE / name for name in ('held.png','released.png')]
    a, b = [Image.open(f).convert('RGB').getchannel('G') for f in files]
    assert a.size == b.size == (1920,1080)
    def delta(rect):
        return [x-y for x,y in zip(a.crop(rect).getdata(),b.crop(rect).getdata())]
    result={}
    for code, box in REGIONS.items():
        changes = delta(box)
        marked = sum(v>40 for v in changes)
        result[code] = dict(bounds=box, pixels_green_gain_gt_40=marked,
                            mean_green_delta=round(sum(changes)/len(changes),3))
        if code in ('W','A','S','D'):
            assert marked>80, (code,marked)
        else:
            assert marked==0, (code,marked)
    region = (655,580,1210,990)
    total = sum(v>40 for v in delta(region))
    inside = sum(result[code]['pixels_green_gain_gt_40'] for code in ('W','A','S','D'))
    assert total == inside
    return dict(sha256={p.name:digest(p) for p in files+[APK]},capture='PICO 6.3 emulator. Synthetic window key events. No physical latency measurement.',
                boardBoundsExclusive=region,greenGainGT40=total,greenGainGT40OutsideWASD=total-inside,regions=result)


if __name__=='__main__':
    print(json.dumps(measure(),indent=2))
