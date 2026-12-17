#!/usr/bin/env python3
"""One continuous PICO emulator recording per skin, plus that take's accepted sound cues."""
from pathlib import Path
import argparse
import hashlib
import zipfile
import json
import subprocess
import time
import tempfile
from deploy import ROOT, APK, PACKAGE, CLI, digest, installed_digest, require, shell, target

WORK=ROOT/'app/build/showcase'
TEST=ROOT/'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
THEMES=['folio','noel','aurora','stardust','stock']


def max_gap(out):
    info=json.loads(subprocess.check_output(['ffprobe','-v','error','-select_streams','v:0',
        '-show_entries','packet=pts_time','-of','json',str(out)]))
    pts=sorted(float(row['pts_time']) for row in info['packets'])
    return round(max(b-a for a,b in zip(pts,pts[1:]) if 3.4<a<18.4)*1000,2)


def record(dev,theme):
    work=WORK/theme
    work.mkdir(exist_ok=True,parents=True)
    with tempfile.TemporaryDirectory(dir=work) as folder:
        batch=Path(folder)
        got=take(dev,theme,batch)
        result=work/'capture.json'
        if result.exists():
            last=json.loads(result.read_text())
            old=work/'screen.mp4'
            if (last['apk']==got['apk'] and last['test']==got['test'] and old.is_file()
                    and digest(old)==last['sourceSha256'] and max_gap(old)<got['maxFrameGapMs']):
                print(theme,'keeping smoother earlier take',max_gap(old),'vs',got['maxFrameGapMs'],'ms',flush=True)
                return
        got['recording']['outPath']='screen.mp4'
        (batch/'capture.json').write_text(json.dumps(got,indent=2))
        for name in ('screen.mp4','instrument.txt','capture.json'):
            (batch/name).replace(work/name)
        print(theme,'accepted, maximum frame interval',got['maxFrameGapMs'],'ms',flush=True)


def take(dev,theme,work):
    require(installed_digest(dev)==digest(APK),'The selected emulator has another version')
    test_path=shell(dev,'pm path '+PACKAGE+'.test')
    require(test_path.startswith('package:') and test_path.endswith('/base.apk'),'Test APK missing')
    import shlex
    require(shell(dev,'sha256sum '+shlex.quote(test_path[8:])).split()[0]==digest(TEST),'Test APK changed')
    out=work/'screen.mp4'
    command=('am instrument -w -r -e class '+PACKAGE+'.ShareTake#record -e theme '+theme+' '+
             PACKAGE+'.test/androidx.test.runner.AndroidJUnitRunner')
    start=time.monotonic()
    proc=subprocess.Popen([CLI,'shell','--device',dev,'--command-timeout','100',command],
                          stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    try:
        time.sleep(2.8)
        pid=''
        while proc.poll() is None and time.monotonic()-start<31:
            pid=shell(dev,'pidof '+PACKAGE+' || true')
            if pid.isdigit():
                marker=shell(dev,'logcat -d -v raw --pid='+pid+' -s SmartypeTest:I | grep "^TAKE_READY " |tail -n1 || true')
                if marker=='TAKE_READY '+theme:break
            time.sleep(.22)
        else: raise RuntimeError('Missing take marker')
        setup=time.monotonic()-start
        print(theme,'ready in',round(setup,2),'s',flush=True)
        # A held camera and a continuous stream. Markers are outside the delivered edit.
        cap=subprocess.run([CLI,'capture','record','--device',dev,'--out',str(out),'--replace',
                            '--time','19','--format','json'],text=True,stdout=subprocess.PIPE,
                           stderr=subprocess.PIPE,timeout=95)
        require(cap.returncode==0,(cap.stdout+cap.stderr)[-950:])
        raw=json.loads(cap.stdout)
        info=raw['data']
        print(theme,'recorded',info['actualDurationSec'],'s at',info['effectiveFrameRate'],'fps',flush=True)
        require(info['success'] and info['actualDurationSec']>16 and info['effectiveFrameRate']>22 and
                info['videoFrameCount']>340,'Recording too short or slow')
    finally:
        result=proc.communicate(timeout=105)[0]
        if 'OK (1 test)' not in result or 'END_TAKE' not in result:
            print(result[-2300:])
        (work/'instrument.txt').write_text(result)
    require('OK (1 test)' in result and 'END_TAKE' in result,'Instrumentation did not finish')
    score=result.split('performance=',1)[1].split('END_TAKE',1)[0].strip().splitlines()
    expected={'stock':0,'folio':43}.get(theme,64)
    if theme=='folio':
        require(sum(l.startswith('EDGE ') for l in score)==64 and
                sum(' tw_designer_key_' in l for l in score)==25 and
                sum(' tw_return_stop ' in l for l in score)==3 and
                all('voice_typewriter_' not in l for l in score),'Missing original Swan sound cues')
    require(score[0].split()[:2]==['TAKE',theme] and sum(l.startswith('NOTE ') for l in score)==expected,
            'Required audio events were not accepted')
    logs=shell(dev,'logcat -d -v raw --pid='+pid+' -s Smartype:I |grep -E "^Trail |^Stage input totals |^Ready 78 |^Stage preset=|^Batch writes |^Scene not ready|^Stage closed" | tail -n22 || true')
    require('tracking=false' in logs and 'down=32 up=32 externalDown=0' in logs,'Missing scripted Stage performance')
    if theme=='stock':
        require(score[0].split()[2]=='standard' and score[0].endswith(' OFF') and
                'skin=stock ' in logs and 'Trail source=demo' not in logs and 'updatesWithLight=0 ' in logs and
                sum(e.startswith('EDGE ') and e.split()[2]=='1' for e in score)==32 and
                sum(e.startswith('EDGE ') and e.split()[2]=='0' for e in score)==32 and
                not any(e.startswith(('TRACE ','GLOW ')) for e in score),'Unexpected effects or voice on factory model')
    else:
        require(logs.count('Trail idle source=demo')==2,'Missing trial evidence')
    probe=json.loads(subprocess.check_output(['ffprobe','-v','error','-show_entries',
        'stream=codec_name,codec_type,width,height,avg_frame_rate,nb_frames,duration','-of','json',str(out)]))
    video=next(s for s in probe['streams'] if s['codec_type']=='video')
    require(video['width']>=1280 and int(video['nb_frames'])>340,'Low resolution or missing frames')
    verified=dict(apk=digest(APK),test=digest(TEST),sourceSha256=digest(out),recording=info,
                  video=video,setupSec=round(setup,3),totalSec=round(time.monotonic()-start,3),
                  sourceAudio=any(s['codec_type']=='audio' for s in probe['streams']),
                  log=logs.splitlines(),performance=score)
    with zipfile.ZipFile(APK) as archive:
        names=sorted({e.split()[2] for e in score if e.startswith('NOTE ')})
        verified['sampleSha256']={k:hashlib.sha256(archive.read('res/raw/'+k+'.wav')).hexdigest() for k in names}
    verified['maxFrameGapMs']=max_gap(out)
    print(theme,'complete',score[0],video,flush=True)
    return verified


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--device',required=True)
    parser.add_argument('themes',nargs='+',choices=THEMES)
    args=parser.parse_args()
    chosen=target(args.device,True)
    for theme in args.themes: record(chosen,theme)
