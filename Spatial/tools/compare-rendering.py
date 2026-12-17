#!/usr/bin/env python3
"""Compare a verified Smartype build in the emulator. Only compare app-owned pixels.
Requires the debug and androidTest APKs, a running PICO emulator, and Pillow.
"""
import argparse
import base64
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
import re
import subprocess
import time
from PIL import Image, ImageStat
from deploy import CLI, PACKAGE, ROOT, APK, target, shell, require, digest, installed_digest

WORK=ROOT/'app/build/comparison'
EVIDENCE=ROOT/'evidence'
# Fixed ROI in the 1920 x 1080 reset preview of the PICO 6.3 lab emulator.
KEYS=(774,629,1085,714)
VIEW=(646,447,1216,997)

def capture(dev):
    require(installed_digest(dev)==digest(APK),'Stale emulator APK')
    WORK.mkdir(parents=True,exist_ok=True)
    command=('am instrument -w -r -e class '+PACKAGE+'.SkinLabTest#compareEnvironments '
             '-e comparisonMs 5100 '+PACKAGE+'.test/androidx.test.runner.AndroidJUnitRunner')
    proc=subprocess.Popen([CLI,'shell','--device',dev,'--command-timeout','180',command],
                          stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    rows=[]
    seen=0
    time.sleep(3.2)
    try:
        pid=shell(dev,'pidof '+PACKAGE).strip()
        require(pid.isdigit(),'Missing app process')
        while proc.poll() is None and seen<15:
            log=shell(dev,'logcat -d -v brief -s SmartypeTest:I | grep COMPARE | tail -n 16')
            matches=re.findall(r'SmartypeTest\(\s*'+pid+r'\):\s+COMPARE (\d+) (\w+) (\w+) (\w+) actual=(\d+)',log)
            if not matches or int(matches[-1][0])<seen:
                time.sleep(.36)
                continue
            index,space,material,light,level=matches[-1]
            require(int(index)==seen,'Missed a comparison view. Last marker '+str(matches[-1]))
            # Keep one full-resolution scratch capture. Only the exact local test crop is archived.
            path=WORK/'frame.png'
            subprocess.run([CLI,'capture','screenshot','--device',dev,'--spatial',
                            '--size','1920x1080','--out',str(path),'--replace'],
                           stdout=subprocess.DEVNULL,check=True,timeout=15)
            with Image.open(path) as raw:
                require(raw.size==(1920,1080),'Unexpected image size')
                source=raw.convert('RGB')
                pixels=source.crop(KEYS)
                rgb=ImageStat.Stat(pixels).mean
                y=sum(c*w for c,w in zip(rgb,(.2126,.7152,.0722)))
                # Retain unfiltered 1:1 pixels, with the live labels in every crop.
                local=source.crop(VIEW)
                local.save(WORK/(index+'.png'))
                require(max(ImageStat.Stat(source.crop((760,483,1100,573))).mean)>85,'Missing toolbar')
            row=dict(frame=seen,surround=space,actual=int(level),finish=material,studio=light,
                     meanRgb=[round(c,3) for c in rgb],meanLuma=round(y,2),
                     screenshotSha256=digest(path),roiSha256=sha256(pixels.tobytes()).hexdigest())
            print(index,space,material,light,level,round(y,2),flush=True)
            rows.append(row)
            seen+=1
    finally:
        stdout=proc.communicate(timeout=160)[0]
        print(stdout[-440:],flush=True)
    require('OK (1 test)' in stdout and len(rows)==15,'Scenario did not complete')
    summary=dict(apkSha256=digest(APK),mode='PICO 6.3 simulator, volt, lights off, reset pose, 1920x1080',
        sampleRectExclusive=KEYS,units='8-bit screenshot, mean of 0.2126R + 0.7152G + 0.0722B. Not nits or lux.',
        cropRectExclusive=VIEW,rows=rows)
    (WORK/'comparison.json').write_text(json.dumps(summary,indent=2)+'\n')
    report()


def report():
    data=json.loads((WORK/'comparison.json').read_text())
    require(data['apkSha256']==digest(APK),'Stale screenshots')
    rows=data['rows']
    require(len(rows)==15 and len({(r['finish'],r['studio'],r['surround']) for r in rows})==15,'Missing views')
    require({r['actual'] for r in rows}=={0,30,60,100},'Unexpected system immersion')
    original=[r['meanLuma'] for r in rows if r['finish']=='ORIGINAL']
    require(max(original)-min(original)<1,'Unlit changed unexpectedly')
    samples=[]
    for row in rows:
        frame=Image.open(WORK/(str(row['frame'])+'.png')).convert('RGB')
        buf=BytesIO()
        frame.save(buf,'WEBP',lossless=True,method=5)
        require(Image.open(buf).convert('RGB').tobytes()==frame.tobytes(),'Changed image')
        samples.append(dict(row,image='data:image/webp;base64,'+base64.b64encode(buf.getvalue()).decode()))
    html=Path(__file__).with_name('compare.html').read_text()
    require(html.count('__SMARTYPE_JSON__')==1,'Missing report template')
    compiled=html.replace('__SMARTYPE_JSON__',json.dumps(samples,separators=(',',':')))
    (EVIDENCE/'comparison.html').write_text(compiled)
    (EVIDENCE/'comparison.json').write_text(json.dumps(data,indent=2)+'\n')

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    mode=parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--device',help='An online PICO emulator from pico-cli device list')
    mode.add_argument('--report-only',action='store_true')
    args=parser.parse_args()
    if args.report_only:
        report()
    else:
        capture(target(args.device,True))
