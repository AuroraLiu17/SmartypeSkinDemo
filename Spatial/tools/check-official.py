#!/usr/bin/env python3
"""Verify the stock selection, app audio and two spatial surfaces on the chosen PICO emulator."""
import argparse
import json
import shlex
import subprocess
import time
from PIL import Image
from deploy import ROOT, APK, PACKAGE, CLI, digest, installed_digest, require, shell, target

WORK=ROOT/'app/build/official-check'
TEST=ROOT/'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
panels=['library','voices','space-library','space-voices']

def capture(dev):
    require(installed_digest(dev)==digest(APK),'Stale application')
    remote=shell(dev,'pm path '+PACKAGE+'.test')
    require(remote.startswith('package:') and remote.endswith('/base.apk'),'Missing test APK')
    require(shell(dev,'sha256sum '+shlex.quote(remote[8:])).split()[0]==digest(TEST),'Stale test APK')
    WORK.mkdir(parents=True,exist_ok=True)
    command=('am instrument -w -r -e class '+PACKAGE+'.CustomSoundDeviceTest#officialFirstSilentThenUserChoice '
             '-e soundMs 4600 '+PACKAGE+'.test/androidx.test.runner.AndroidJUnitRunner')
    proc=subprocess.Popen([CLI,'shell','--device',dev,'--command-timeout','140',command],
                          stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    screenshots={}
    time.sleep(2.8)
    try:
        pid=shell(dev,'pidof '+PACKAGE).strip()
        require(pid.isdigit(),'Missing app process')
        while proc.poll() is None and len(screenshots)<len(panels):
            log=shell(dev,'logcat -d -v raw --pid='+pid+' -s SmartypeTest:I |grep "^CUSTOM_PANEL " |tail -n 1 || true')
            name=log.removeprefix('CUSTOM_PANEL ').strip()
            if not name or name in screenshots:
                time.sleep(.18)
                continue
            require(name==panels[len(screenshots)],'Unexpected panel: '+name)
            path=WORK/(name+'.png')
            subprocess.run([CLI,'capture','screenshot','--device',dev,'--spatial','--size','1920x1080',
                            '--out',str(path),'--replace'],stdout=subprocess.DEVNULL,check=True,timeout=20)
            with Image.open(path) as image:
                image.load()
                require(image.size==(1920,1080) and image.format=='PNG','Invalid spatial FOV')
            screenshots[name]=digest(path)
            print(name,'verified PNG',flush=True)
    finally:
        stdout=proc.communicate(timeout=145)[0]
        (WORK/'official-test.log').write_text(stdout)
        print(stdout[-450:],flush=True)
    require('OK (1 test)' in stdout and list(screenshots)==panels,'Incomplete official keyboard check')
    (WORK/'panels.json').write_text(json.dumps(dict(apk=digest(APK),test=digest(TEST),device=dev,
        type='emulator',mode='spatial',size=[1920,1080],screenshots=screenshots),indent=2)+'\n')

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--device',required=True)
    capture(target(parser.parse_args().device,True))
