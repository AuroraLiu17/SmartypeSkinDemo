#!/usr/bin/env python3
"""Read Smartype's current diagnostic counters. No install, launch, grants or input injection."""
import argparse
from contextlib import redirect_stdout
from io import StringIO
import json
import re
import subprocess
import sys

from deploy import APK, CLI, METADATA, PACKAGE, digest, installed_digest, require, shell, target


def stages(lines):
    """Allow only aggregate fields emitted by the app. Do not sum cumulative snapshots."""
    result = []
    current = {}
    interval_sources = set()
    for line in lines:
        preset = re.match(r'Stage preset=(MIXED|LIGHT|STUDIO|FULL) actualImmersion=(\d+)', line)
        ready = re.match(r'Ready 78 caps .* tracking=(true|false) ', line)
        look = re.match(r'Finish=(ORIGINAL|SOFT|PBR) studio=(DIM|ROOM|BRIGHT) ', line)
        anchor = re.match(r'Anchor active .* touchpad=(true|false) dock=keyboard liftMm=(\d+) gapMm=(\d+)', line)
        rim = re.match(r'Rim deckMm=(\d+) padMm=(\d+) deckWidthMm=([\d.]+) padWidthMm=([\d.]+)',line)
        changed = re.match(r'Stage skin switched count=(\d+) tracking=(true|false) shape=(soft|typewriter) keys=(\d+)',line)
        trail = re.match(r'Trail source=(demo|hand|touchpad) kind=(STARS|SILK) fadeMs=(\d+)',line)
        idle = re.match(r'Trail idle source=(demo|hand|touchpad) samples=(\d+) writes=(\d+) deferred=(\d+)',line)
        if rim:
            current.update(rimMm=[int(rim[1]),int(rim[2])],shellWidthsMm=[round(float(v),3) for v in rim.groups()[2:]])
        elif changed:
            current.update(appearanceChanges=int(changed[1]),lastProfile=changed[3],keyCount=int(changed[4]))
        elif trail:
            interval_sources.add(trail[1])
            current.update(lastTrailSource=trail[1],lastTrailKind=trail[2],lastFadeMs=int(trail[3]))
        elif idle:
            # Counters are cumulative until the last point fades, even across source changes.
            # A capture starting after the source marker cannot prove a single input source.
            source=('unknown' if not interval_sources else
                    idle[1] if interval_sources=={idle[1]} else 'mixed')
            interval_sources.clear()
            totals=current.setdefault('trailTotals',{}).setdefault(source,dict(samples=0,writes=0,deferred=0))
            for key,value in zip(('samples','writes','deferred'),idle.groups()[1:]): totals[key]+=int(value)
        elif line.startswith(('Hand provider unavailable','Pad overlay unavailable')):
            current['trailError']=True
        elif preset:
            current.update(preset=preset[1], lastImmersion=int(preset[2]))
        elif ready:
            current['requestedTracking'] = ready[1]=='true'
        elif look:
            current.update(lastFinish=look[1], lastLighting=look[2])
        elif anchor:
            current.update(sawKeyboard=True, lastAnchor='tracked',
                           lastTouchpad=anchor[1]=='true', dockLiftMm=int(anchor[2]), dockGapMm=int(anchor[3]))
            if anchor[1]=='true':
                current['sawTouchpad'] = True
        elif line.startswith('Anchor lost'):
            current.update(lastAnchor='lost', lastTouchpad=False)
        elif line.startswith('Stage input totals '):
            keys = ('down','up','externalDown','updates','updatesWithLight','sumToEcsMs','maxToEcsMs')
            values = dict(re.findall(r'(\w+)=(\d+)', line))
            if all(k in values for k in keys):
                counts = {k:int(values[k]) for k in keys}
                if counts['updates']:
                    counts['meanToEcsMs'] = round(counts['sumToEcsMs']/counts['updates'],2)
                current['lastInputTotals'] = counts
        elif line.startswith('Batch writes '):
            keys = ('body','mask','movedInstances','idleFrames','deferred')
            current['writes'] = {k:int(v) for k,v in re.findall(r'(\w+)=(\d+)', line) if k in keys}
        elif line.startswith(('Scene not ready','HMD unavailable','Keyboard tracking unavailable')):
            current['setupError'] = True
        elif line.startswith('Stage closed'):
            if current:
                result.append(dict(current, closed=True))
            current = {}
            interval_sources.clear()
    if current:
        result.append(current)
    return result


def check(device, emulator):
    sha = digest(APK)
    require(sha==installed_digest(device),'设备上的应用与本地 APK 不一致，无法归属这次结果。')
    record = dict(target='emulator' if emulator else 'real-device',
                  model=shell(device,'getprop ro.product.model'),
                  recordedLocal=shell(device,'date "+%F %T %z"'), package=PACKAGE,
                  version=json.loads(METADATA.read_text())['elements'][0]['versionName'],
                  installedSha256=sha)
    pid = shell(device,'pidof '+PACKAGE+' || true')
    record['running'] = bool(pid)
    grant = shell(device,'dumpsys package '+PACKAGE+' | grep -m1 "SPATIAL_DATA: granted=" || true')
    record['spatialDataGranted'] = ('granted=true' in grant) if grant else None
    hand = shell(device,'dumpsys package '+PACKAGE+' | grep -m1 "HAND_TRACKING: granted=" || true')
    record['handTrackingGranted'] = ('granted=true' in hand) if hand else None
    if pid:
        require(pid.isdigit(),'应用进程不唯一，无法归属日志。')
        lines = shell(device,'logcat -d -v raw --pid='+pid+' -s Smartype:I | '
                      'grep -E "^(Rim |Stage skin switched |Trail |Hand provider unavailable|Pad overlay unavailable|Stage preset=|Ready 78 caps |Finish=|Anchor |Stage input totals |Batch writes |Stage closed|Scene not ready|HMD unavailable|Keyboard tracking unavailable)" | tail -n 200 || true')
        require(shell(device,'pidof '+PACKAGE+' || true')==pid,'应用刚刚切换，请重新取样。')
        record['recentStages'] = stages(lines.splitlines())
    record['limits'] = ('Recent retained app logs only. Missing fields are unknown. Window-to-ECS timing '
                        'batches edges per update. External input does not identify a particular keyboard. '
                        'Trail counts are per completed interval. Mixed or missing source markers '
                        'are grouped separately. Samples count frames, not gestures. Physical alignment '
                        'and event-to-photon latency require separate measurement.')
    return record


if __name__=='__main__':
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--device',help='选择已在 pico-cli 中确认过的目标')
    args.add_argument('--emulator',action='store_true',help='仅在开发模拟器检查，标记结果来源')
    opts=args.parse_args()
    try:
        require(CLI,'未在本机找到 pico-cli。')
        with redirect_stdout(StringIO()):
            selected=target(opts.device,opts.emulator)
        print(json.dumps(check(selected,opts.emulator),indent=2,ensure_ascii=False))
    except (RuntimeError,OSError,KeyError,ValueError,IndexError,subprocess.SubprocessError) as exc:
        sys.exit('Smartype · '+str(exc))
