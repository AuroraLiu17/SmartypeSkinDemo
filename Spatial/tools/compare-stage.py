#!/usr/bin/env python3
"""PICO emulator only. Full Space library, RGB palette and spatial trail proof."""
from deploy import CLI, PACKAGE, ROOT, APK, target, shell, require, digest, installed_digest
from PIL import Image, ImageChops
import argparse, subprocess, time, json
WORK=ROOT/'app/build/stage'
OUT=ROOT/'evidence'
VIEW=(644,435,1214,1003)
PAD=(801,765,1058,952)
SCREEN_NAMES=['skins','lights','rgb','before','trail','after']
def review():
    labels=['before','trail','after']
    images={label:Image.open(WORK/(label+'.png')).convert('RGB') for label in labels}
    for shot in images.values():require(shot.size==(1920,1080),'Screen size changed')
    def diff(label):
        delta=ImageChops.difference(images['before'],images[label])
        def changed(box):return sum(max(rgb)>24 for rgb in delta.crop(box).getdata())
        return dict(pad=changed(PAD),keys=changed((743,622,1117,715)),board=changed((652,581,1205,987)))
    result=dict(apkSha256=digest(APK),target='PICO 6.3 emulator; trial path, no physical input',
        theme='Aurora',color='#57E7FF',mode='stars',fadeMs=1200,pad=PAD,view=VIEW,
        units='Pixels with an absolute change above 24 in any RGB channel compared with the same frame before drawing.',
        drawing=diff('trail'),faded=diff('after'))
    print(json.dumps(result,indent=2))
    require(result['drawing']['pad']>50 and result['drawing']['keys']==0 and result['drawing']['pad']==result['drawing']['board'],'No localized trail')
    require(result['faded']['board']==0,'Unexpected remaining light')
    require(json.loads((WORK/'run.json').read_text())['apk']==digest(APK),'Build mismatch')
    for name in SCREEN_NAMES:
        img=Image.open(WORK/(name+'.png'))
        view=VIEW if name not in ('before','after') else PAD
        img.crop(view).save(OUT/('stage-'+name+'.png'))
    result['proof']={k:digest(OUT/('stage-'+k+'.png')) for k in SCREEN_NAMES}
    (OUT/'stage-trail.json').write_text(json.dumps(result,indent=2)+'\n')

def capture(dev):
    require(installed_digest(dev)==digest(APK),'Stale application')
    WORK.mkdir(parents=True,exist_ok=True)
    command=('am instrument -w -r -e class '+PACKAGE+'.SkinLabTest#fullSpaceSkinSwitchAndTrail '
             '-e panelMs 4100 '+PACKAGE+'.test/androidx.test.runner.AndroidJUnitRunner')
    proc=subprocess.Popen([CLI,'shell','--device',dev,'--command-timeout','120',command],
                          stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    time.sleep(2.7)
    seen=[]
    try:
        pid=shell(dev,'pidof '+PACKAGE).strip()
        require(pid.isdigit(),'Missing app process')
        while proc.poll() is None and len(seen)<len(SCREEN_NAMES):
            log=shell(dev,'logcat -d -v raw --pid='+pid+' -s SmartypeTest:I |grep "^SHELF " |tail -n 1 || true')
            if not log.startswith('SHELF ') or log[6:] in seen:
                time.sleep(.15)
                continue
            label=log[6:].strip()
            require(label==SCREEN_NAMES[len(seen)],'Missed marker, current '+label)
            path=WORK/(label+'.png')
            subprocess.run([CLI,'capture','screenshot','--device',dev,'--spatial',
                            '--size','1920x1080','--out',str(path),'--replace'],
                           stdout=subprocess.DEVNULL,check=True,timeout=15)
            print(label,'captured',flush=True)
            seen.append(label)
    finally:
        stdout=proc.communicate(timeout=120)[0]
        print(stdout[-390:],flush=True)
    require('OK (1 test)' in stdout and seen==SCREEN_NAMES,'Scenario incomplete')
    (WORK/'run.json').write_text(json.dumps(dict(apk=digest(APK),files={k:digest(WORK/(k+'.png')) for k in seen})))
    review()

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--device',required=True)
    capture(target(p.parse_args().device,True))
