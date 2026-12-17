#!/usr/bin/env python3
"""Independent check of the delivered audio against the approved Swan APK, with no mixer import."""
from pathlib import Path
from zipfile import ZipFile
import hashlib
import json
import subprocess as sp
import sys
import numpy as np

ROOT=Path(__file__).resolve().parents[1]
APP=ROOT/'app/build/outputs/apk/debug/app-debug.apk'
SHARE=ROOT/'share'
ORIGINAL=json.loads((ROOT/'tools/typewriter-source.json').read_text())
VISUAL=json.loads((ROOT/'evidence/showcase-five.json').read_text())
SAMPLER=json.loads((ROOT/'evidence/sampler.json').read_text())
SAMPLES=['tw_designer_key_'+k for k in 'abcd']+['tw_space']


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def decode(f=None,wav=None,rate=44100):
    base=['ffmpeg','-v','error','-nostdin']
    src=['-i',str(f)] if f else ['-f','wav','-i','pipe:0','-af','asetrate='+str(rate)]
    encoded=sp.check_output([*base,*src,'-map','0:a:0','-vn','-ar','48000','-ac','1','-f','f32le','-'],input=wav)
    return np.frombuffer(encoded,dtype='<f4').astype(float)


def check(track,at,expected,reference):
    result=[]
    for code,ref in reference.items():
        # Use a 90-ms window to include both the attack and decay, and allow 1 ms of codec drift.
        original=ref[:4320]
        start=at*48
        region=track[start-48:start+len(original)+48]
        power=np.correlate(region*region,np.ones(len(original)),'valid')
        score=np.correlate(region,original,'valid')/np.sqrt(np.maximum(power*np.dot(original,original),1e-16))
        result.append((float(score.max()),code,int(score.argmax())-48))
    corr,label,shift=max(result)
    assert (expected is None or label==expected) and corr>.96 and abs(shift)<=3,(at,expected,corr,label,shift)
    return dict(ms=at,sample=label,correlation=round(corr,6),shiftSamples=shift)


def main():
    apk=Path(sys.argv[1]) if len(sys.argv)>1 else ROOT.parents[2]/'KeyboardGame/typewriter/swan/app/build/outputs/apk/debug/app-debug.apk'
    assert sha(apk)==ORIGINAL['sha256']
    original_build=sha(APP)==VISUAL['apkSha256']
    if not original_build:
        # Compare the verified current app with the same original recordings without rewriting the film's evidence.
        current=json.loads((ROOT/'evidence/official-default.json').read_text())
        assert current['verified'] and sha(APP)==current['apkSha256']
    first=next(t for t in VISUAL['takes'] if t['theme']=='folio')
    assert SAMPLER['apk']==json.loads((ROOT/'evidence/showcase.json').read_text())['apkSha256']
    with ZipFile(apk) as ref,ZipFile(APP) as ours:
        for name,stamp in ORIGINAL['files'].items():
            f='res/raw/'+name
            assert ref.read(f)==ours.read(f)
            assert hashlib.sha256(ref.read(f)).hexdigest()==stamp
        assert not any('voice_typewriter_' in n for n in ours.namelist())
        reference={k:decode(wav=ref.read('res/raw/'+k+'.wav'),rate=42336 if k=='tw_space' else 44100)
                   for k in SAMPLES}
    hits=[(int(line.split()[1]),line.split()[2]) for line in first['events']
          if line.startswith('NOTE ') and line.split()[2] in SAMPLES]
    assert len(hits)==29
    report={'swanSha256':sha(apk),'skinLabSha256':sha(APP),'matchedWavCount':len(ORIGINAL['files']),
            'method':'Compare decoded mono AAC against a separately decoded original WAV from the Swan APK. Match the first 90 ms of each isolated letter or space by normalized waveform correlation. The paper carriage is layered, so it is checked as playback events and files, not individual waveform matches.',
            'tracks':[]}
    # Derive times from both cuts, including the Swan segment in the five-way mosaic.
    edit=VISUAL['reelFrames']
    frame_ms=1000/30
    shift=round(edit['sourceFirst']*frame_ms)
    end=shift+round(edit['each']*frame_ms)
    panel=round(len(VISUAL['takes'])*edit['each']*frame_ms)
    start=round(edit['codaStart']*frame_ms)
    index=VISUAL['takes'].index(first)
    offset=round(index*edit['each']*frame_ms)
    left,right=[start+round(1000*s) for s in edit['focusBoundariesSeconds'][index:index+2]]
    reel=[(offset+ms-shift,key) for ms,key in hits if shift<=ms<end]
    reel+=[(panel+ms-start,key) for ms,key in hits if left<=ms<right]
    for out,events in [
        (VISUAL['exports'][index],hits),
        (VISUAL['exports'][-1],reel),
        (SAMPLER,[(ms,None) for ms in [140,437,680,905,1065,1265,1480,1665]]+[(1955,'tw_space')])]:
        path=SHARE/out['name']
        assert sha(path)==out['sha256']
        decoded=decode(f=path)
        matches=[check(decoded,at,expected,reference) for at,expected in events]
        assert {r['sample'] for r in matches}==set(SAMPLES)
        minscore=min(m['correlation'] for m in matches)
        report['tracks'].append(dict(name=path.name,sha256=out['sha256'],checks=len(matches),lowestCorrelation=minscore,
            maxShiftSamples=max(abs(m['shiftSamples']) for m in matches),hits=matches))
        print(path.name,len(matches),'matches, minimum correlation',minscore)
    if original_build:
        (ROOT/'evidence/typewriter-match-five.json').write_text(json.dumps(report,indent=2,ensure_ascii=False)+'\n')
    else:
        print('Verified current app against',report['matchedWavCount'],'original WAVs. Existing film evidence unchanged.')


if __name__=='__main__':main()
