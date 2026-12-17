#!/usr/bin/env python3
"""Finish Smartype emulator recordings. Requires FFmpeg, ffprobe, Pillow, numpy and macOS fonts."""
from pathlib import Path
import argparse
import json
import os
import subprocess as sp
import tempfile
import numpy as np
from showcase_media import (ROOT,WORK,SHARE,APK,TEST,DURATION,FPS,CHAPTER,CODA,THEMES,W,H,RATE,FF,
    digest,prep,master,frame_map,feed,verify_export)
from showcase_titles import LOOK,CUTS,Title,coda

CODA_AT=DURATION-CODA  # Last 7.5 seconds of all five recordings.
PART_START=3 # 0.1 s. End before the 6.76 s roll.
SAMPLES=RATE//FPS
# Start at 00 for the silent reference, retaining the four shared download paths.
FILMS={key:f'{i:02}-{LOOK[key][1]}.mp4' for i,key in enumerate(THEMES)}
FILMS['reel']='Smartype-五款对比.mp4'


def scenes(s,short=False):
    first,last=(PART_START,PART_START+CHAPTER) if short else (0,DURATION)
    layer=None
    for i,picture in enumerate(feed(s,first,last),first):
        if layer is None:layer=Title(s,picture,short)
        yield layer.draw(picture,i)


def comparison(takes):
    for s in takes:yield from scenes(s,True)
    readers=[feed(s,CODA_AT,CODA_AT+CODA,True) for s in takes]
    try:
        yield from coda(takes,readers)
    finally:
        for reader in readers:reader.close()


def reel_sound(takes):
    # Identical cuts in sound and image. In the final mosaic, only the highlighted keyboard
    # is audible. Swap sources in the gaps. The last notes stay in their original positions.
    clips=[]
    n=round(.012*RATE)
    for s in takes:
        x=s['master'][PART_START*SAMPLES:(PART_START+CHAPTER)*SAMPLES].copy()
        x[-n:]*=np.linspace(1,0,n)[:,None]
        clips.append(x)
    # Avoid AAC spreading the preceding release into the silent A tile at 32.5 s.
    # The last key has already lifted. Fade out its tail and keep two codec frames quiet.
    quiet=round(.045*RATE)
    fade=round(.020*RATE)
    clips[-1][-quiet-fade:-quiet]*=np.linspace(1,0,fade)[:,None]
    clips[-1][-quiet:]=0
    tail=np.zeros((CODA*SAMPLES,2),np.float32)
    for i,s in enumerate(takes):
        start,stop=[round(k*RATE) for k in CUTS[i:i+2]]
        x=s['master'][CODA_AT*SAMPLES+start:CODA_AT*SAMPLES+stop].copy()
        x[:n]*=np.linspace(0,1,n)[:,None]
        x[-n:]*=np.linspace(1,0,n)[:,None]
        tail[start:stop]=x
    return np.concatenate(clips+[tail])


def export(key,frames,sound,folder,skin=None):
    length=DURATION if skin else CHAPTER*len(THEMES)+CODA
    assert sound.shape==(length*SAMPLES,2)
    name=FILMS[key]
    out=folder/name
    stereo=folder/'musicless.f32le'
    silent=key=='stock'
    if not silent:sound.astype('<f4').tofile(stereo)
    audio_input=[] if silent else ['-f','f32le','-ar',str(RATE),'-ac','2','-i',str(stereo)]
    audio_map=['-an'] if silent else ['-map','1:a:0','-c:a','aac','-b:a','192k','-ar',str(RATE),'-ac','2']
    note='无附加键音。' if silent else ('A 静音，B 至 E 按触发时刻同步应用内键音。' if not skin else '按触发时刻同步应用内键音。')
    args=[*FF,'-y','-f','rawvideo','-pix_fmt','rgb24','-s',f'{W}x{H}','-r',str(FPS),'-i','pipe:0',
          *audio_input,'-map','0:v:0',*audio_map,'-vf',
          'scale=iw:ih:flags=lanczos+accurate_rnd+full_chroma_int:in_range=pc:out_range=tv:out_color_matrix=bt709,format=yuv420p',
          '-c:v','libx264','-preset','medium','-crf','15','-profile:v','high','-level:v','4.1','-threads','5',
          '-g','60','-colorspace','bt709','-color_primaries','bt709','-color_trc','bt709','-color_range','tv',
          '-movflags','+faststart',
          '-metadata','title=Smartype · '+('五款键盘，你选哪款？' if not skin else LOOK[key][1]),
          '-metadata','comment=PICO 模拟器预设试打。'+note,str(out)]
    print('Export',name,flush=True)
    encoder=sp.Popen(args,stdin=sp.PIPE)
    total=0
    try:
        for frame in frames:
            assert frame.size==(W,H) and frame.mode=='RGB'
            encoder.stdin.write(frame.tobytes())
            total+=1
        encoder.stdin.close()
        assert total==length and encoder.wait(timeout=65)==0
    finally:
        if encoder.poll() is None:
            encoder.kill()
            encoder.wait(timeout=15)
        if not encoder.stdin.closed:
            try:encoder.stdin.close()
            except BrokenPipeError:pass
    report=verify_export(out,length,sound,skin)
    if key=='reel':
        from showcase_media import encoded_audio
        decoded=encoded_audio(out)
        pivot=CHAPTER*len(THEMES)*SAMPLES
        silence=[decoded[:CHAPTER*SAMPLES],decoded[pivot:pivot+round(CUTS[1]*RATE)]]
        report['silentReferencePeaks']=[float(np.max(np.abs(span))) for span in silence]
        assert max(report['silentReferencePeaks'])==0,report['silentReferencePeaks']
    print('Verified',name,report['bytes'],report['audio'],report.get('pixels',{}).get('onsetAbsMaxMs'),
          'ms',report['aacCorrelation'],flush=True)
    return report


def take_evidence(s):
    meta=s['card']
    return dict(theme=s['ident'],voice=s['voice'],deliveryVoice=s['voice'] if s['streams'] else 'silent',recordedApk=meta['apk'],recordedTestApk=meta['test'],
                sampleSha256=meta.get('sampleSha256'),takeSha256=meta['sourceSha256'],sourceStream=meta['video'],
                sourceAudio=meta['sourceAudio'],recorder=meta['recording']['recordingSource'],
                events=meta['performance'],log=meta['log'],rawTiming=s['timing'],clockTrimMs=s['clockTrimMs'],
                repeatedFrames=s['holds'],gainDb=s['gain'],mixBeforeAAC=s['levels'])


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('films',nargs='*',help='stock folio noel aurora stardust reel. No arguments for all.')
    keys=parser.parse_args().films or list(FILMS)
    assert len(set(keys))==len(keys) and set(keys).issubset(FILMS)
    SHARE.mkdir(exist_ok=True)
    takes={}
    for key in THEMES:
        if key in keys or 'reel' in keys:
            s=prep(key)
            master(s)
            frame_map(s)
            takes[key]=s
    ordered=list(takes.values())
    if 'reel' in keys:
        ref=[n for n in ordered[0]['notes'] if n.down]
        for take in ordered:
            downs=[n for n in take['notes'] if n.down]
            assert [n.key for n in downs]==[n.key for n in ref]
            assert max(abs(a.at-b.at) for a,b in zip(downs,ref))<40
    # Hold every replacement until both the encodes and the audio/pixel checks pass.
    with tempfile.TemporaryDirectory(dir=WORK) as temp:
        folder=Path(temp)
        exports=[]
        for key in keys:
            if key=='reel':
                exports.append(export(key,comparison(ordered),reel_sound(ordered),folder))
            else:
                s=takes[key]
                exports.append(export(key,scenes(s),s['master'],folder,s))
        if set(keys)==set(FILMS):
            version=json.loads(APK.with_name('output-metadata.json').read_text())['elements'][0]['versionName']
            report=dict(version=version,apkSha256=digest(APK),testSha256=digest(TEST),
                    source='PICO 6.3 emulator only, real Full Space with scripted key edges and built-in trial paths on B-E. A: stock dark gray, no lights or trail',
                    audio='No audio stream in raw screenrecord. Used the WAVs in the installed APK and its accepted playback timings, rate, L/R gain. Uniform gain only on the Swan section. Preserved original mixes for C-E. A has no audio track in its own film and no soundtrack in either of its comparison segments. Stock cues are used for picture timing only. No microphone or music.',
                    picture='1080x1350 H.264 High, 30 fps, 4:5, BT.709, cropped from 2160x2158. Continuous recorded views, external titles. No simulated light or trail in post.',
                    sound='Standalone A: no audio. Other videos: AAC-LC stereo, 48000 Hz, 192 kb/s requested',sourceCrop='1080x864 at 604,1018',
                    reelFrames=dict(each=CHAPTER,sourceFirst=PART_START,coda=CODA,codaStart=CODA_AT,
                                    focusBoundariesSeconds=CUTS),
                    checks='Positions inside the original keyboard crop at 270x216. Compare 26 press onsets while reactive. B-E finish with six presses under steady or breathing lights. Stock: check all 32 mechanical movements plus absence of light and trace. 43 Swan and 64 per other audible theme audio start windows checked against decoded AAC. This measures edit alignment only.',
                    takes=[take_evidence(s) for s in ordered],exports=exports)
            (folder/'showcase-five.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
        for item in exports:
            staged=folder/item['name']
            if staged.is_file():os.replace(staged,SHARE/item['name'])
        if (folder/'showcase-five.json').is_file():os.replace(folder/'showcase-five.json',ROOT/'evidence/showcase-five.json')


if __name__=='__main__':main()
