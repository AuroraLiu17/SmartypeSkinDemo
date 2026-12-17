#!/usr/bin/env python3
"""Verify the screen records and recover their individual media clocks and packaged audio."""
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path
import hashlib
import io
import json
import subprocess as sp
import wave
import zipfile
import numpy as np

ROOT=Path(__file__).resolve().parents[1]
WORK=ROOT/'app/build/showcase'
SHARE=ROOT/'share'
APK=ROOT/'app/build/outputs/apk/debug/app-debug.apk'
TEST=ROOT/'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk'
RATE=48000
FPS=30
W,H=1080,1350
CONTENT=864
TOP=(H-CONTENT)//2
CROP='crop=1080:864:604:1018'
DURATION=369
CHAPTER=195
CODA=225
TILE=(420,336)
FF=['ffmpeg','-hide_banner','-v','error','-nostdin','-filter_threads','2']
THEMES=['stock','folio','noel','aurora','stardust']
assert CHAPTER*len(THEMES)+CODA==FPS*40 and RATE%FPS==0
# Reference positions are expressed in the 1080-wide camera crop. Used only for quality checks.
CENTERS={**{s:(x,202) for s,x in zip('ASDFGHJKL',[249,304,358,412,467,521,576,630,683])},
         **{s:(x,154) for s,x in zip('QWERTYUIOP',[238,292,345,398,452,505,557,611,665,717])},
         'C':(389,255),'M':(610,252),'Enter':(867,204),'Space':(499,307)}


def digest(path):
    h=hashlib.sha256()
    with open(path,'rb') as f:
        for block in iter(lambda:f.read(262144),b''):h.update(block)
    return h.hexdigest()


def probe(path):
    return json.loads(sp.check_output(['ffprobe','-v','error','-show_streams','-show_format',
                                       '-of','json',str(path)]))


def timestamps(path):
    info=json.loads(sp.check_output(['ffprobe','-v','error','-select_streams','v:0',
        '-show_entries','packet=pts_time','-of','json',str(path)]))
    return np.sort([float(row['pts_time']) for row in info['packets']])


def measure_feed(path,filters=CROP):
    # Raw Y in time order, unchanged picture count even on the variable-rate source.
    raw=sp.check_output([*FF,'-threads','3','-i',str(path),'-an','-vf',
        filters+',scale=270:216:flags=area,format=gray,setpts=N/(30*TB)',
        '-fps_mode','passthrough','-enc_time_base','1:1000000','-f','rawvideo','-'])
    return np.frombuffer(raw,np.uint8).reshape(-1,216,270)


@dataclass
class Note:
    at:int
    sample:str
    left:float
    right:float
    speed:float
    down:bool
    key:str
    cut_ms:int=0


@dataclass
class Edge:
    at:int
    down:bool
    key:str


def check_visual(frames,seconds,notes,trace):
    # Check real keycap pixels, independently of the audio and captions.
    quiet=(seconds>.042)&(seconds<.245)
    assert quiet.any()
    base=np.median(frames[quiet],axis=0).astype(np.float32)
    # Stock has only the small mechanical travel. Include key rims and all 32 presses.
    stock=not trace
    offsets=[]
    levels=[]
    for n in notes:
        if not n.down or (not stock and n.at>9000):continue
        x,y=CENTERS[n.key]
        x,y=x//4,y//4
        wid=29 if n.key=='Space' else (10 if n.key=='Enter' else 5)
        if stock:wid=36 if n.key=='Space' else (15 if n.key=='Enter' else 6)
        r=6 if stock else 5
        box=np.s_[y-r:y+r+1,x-wid:x+wid+1]
        diff=np.abs(frames[:,box[0],box[1]]-base[box]).mean(axis=(1,2))
        dt=seconds*1000-n.at
        avg_before=np.median(diff[(dt>=-110)&(dt<-35)] if stock else diff[(dt>=-140)&(dt<-55)])
        full=np.max(diff[(dt>-4)&(dt<131)])
        limit=avg_before+.39*(full-avg_before)
        hits=np.flatnonzero((diff>limit)&(dt>-80)&(dt<112))
        assert len(hits) and full>avg_before+(.40 if stock else 1.1),(n.key,n.at,avg_before,full)
        offsets.append(round(float(dt[hits[0]]),2))
        levels.append(round(float(full-avg_before),2))
    if stock:
        assert len(offsets)==32
        use=(seconds>=0)&(seconds<12.3)
        panel=np.abs(frames[use,12:85,41:222]-base[12:85,41:222]).mean(axis=(1,2))
        pad=np.abs(frames[use,108:193,83:187]-base[108:193,83:187])
        assert panel.max()<1.1 and pad.max()<18,(panel.max(),pad.max())
        return dict(unlitPresses=len(offsets),firstVisibleDeltaMs=offsets,
                    onsetMedianMs=round(float(np.median(offsets)),2),
                    onsetAbsMaxMs=round(float(np.max(np.abs(offsets))),2),minKeyDelta=min(levels),
                    maxPadPixelChange=int(pad.max()),maxMeanPanelChange=round(float(panel.max()),3))
    assert len(offsets)==26
    pad_delta=np.abs(frames[:,108:193,83:187]-base[108:193,83:187])
    trail_count=(pad_delta>28).sum(axis=(1,2))
    peaks=[]
    for stamp in trace:
        rel=seconds*1000-stamp
        counts=trail_count[(rel>=0)&(rel<1880)]
        peaks.append(int(np.max(counts)))
    gap=int(np.max(trail_count[(seconds>7.2)&(seconds<8.9)]))
    assert min(peaks)>85 and gap<.06*min(peaks),(peaks,gap)
    # Check the all-key lighting change independently, including the breathing mode.
    all_lights=np.abs(frames[:,12:85,41:222]-base[12:85,41:222]).mean(axis=(1,2))
    whole=float(np.percentile(all_lights[(seconds>9.15)&(seconds<12.15)],80))
    assert whole>1.2,whole
    return dict(reactiveKeys=len(offsets),firstVisibleDeltaMs=offsets,
                onsetMedianMs=round(float(np.median(offsets)),2),
                onsetAbsMaxMs=round(float(np.max(np.abs(offsets))),2),minKeyDelta=min(levels),
                maxTraceChangedPixels=peaks,betweenTracesMax=gap,endingPanelDelta=round(whole,2))


def sync(path,performance,notes,trace):
    pts=timestamps(path)
    frames=measure_feed(path)
    assert len(pts)==len(frames)
    mean=frames[:,12:85,41:222].mean(axis=(1,2))
    # Two white-light slates, both outside the edit. Use all four edges, not wall time.
    changes=np.diff(mean)
    observed=[]
    for lo,hi in [(2.1,4.9),(16.25,18.9)]:
        xs=np.flatnonzero((pts[1:]>=lo)&(pts[1:]<hi))
        start=xs[changes[xs].argmax()]+1
        end=xs[changes[xs].argmin()]+1
        assert .3<pts[end]-pts[start]<.45 and min(changes[start-1],-changes[end-1])>9
        observed.extend([pts[start],pts[end]])
    expected=np.array([int(s.split()[-1]) for s in performance if s.startswith('SYNC ') or
        (s.startswith('CLEAR ') and not 0<int(s.split()[-1])<13000)])/1000.
    scale,epoch=np.polyfit(expected,observed,1)
    timing=(pts-epoch)/scale
    residual=np.array(observed)-(epoch+expected*scale)
    gap=1000*max(np.diff(pts[(timing>-.1)&(timing<12.35)]))
    assert abs(scale-1)<.004 and max(abs(residual))<.023 and gap<75,(scale,residual,gap)
    detail=check_visual(frames,timing,notes,trace)
    return dict(epochSeconds=round(float(epoch),7),clockScale=round(float(scale),8),
                observedSeconds=np.round(observed,6).tolist(),expectedSeconds=expected.tolist(),
                maxFitResidualMs=round(float(max(abs(residual))*1000),2),editMaxGapMs=round(float(gap),2),
                **detail)


@lru_cache(None)
def sample(name,speed=1.):
    with zipfile.ZipFile(APK) as apk:
        raw=apk.read('res/raw/'+name+'.wav')
    with wave.open(io.BytesIO(raw),'rb') as f:
        assert (f.getnchannels(),f.getsampwidth())==(1,2)
        hz=f.getframerate()
        raw=np.frombuffer(f.readframes(f.getnframes()),'<i2').astype(np.float32)/32768
        if name.startswith('tw_'):
            # Original 44.1 kHz recordings. Convert once to the delivery rate, with no pitch
            # variation beyond the native writer's .96 space bar.
            assert hz==44100 and speed==(.96 if name=='tw_space' else 1.)
            res=sp.check_output([*FF,'-f','f32le','-ar',str(round(hz*speed)),'-ac','1','-i','-',
                                 '-af','aresample=48000:filter_size=64','-f','f32le','-'],
                                 input=raw.astype('<f4').tobytes())
            return np.frombuffer(res,'<f4')
        if name in ('key_down','key_up'):
            assert hz==24000
            raw=np.interp(np.arange(0,len(raw),hz/RATE),np.arange(len(raw)),raw).astype(np.float32)
        else:assert hz==RATE
        return raw


def measure_audio(file=None,pcm=None):
    src=['-i',str(file)] if file else ['-f','f32le','-ar',str(RATE),'-ac','2','-i','-']
    result=sp.run(['ffmpeg','-nostdin','-hide_banner','-nostats','-v','info',*src,'-vn','-af',
             'loudnorm=I=-19:TP=-1.6:LRA=7:print_format=json','-f','null','-'],
             input=None if file else pcm.astype('<f4').tobytes(),capture_output=True,check=True)
    data=json.JSONDecoder().raw_decode(result.stderr.decode().rsplit('[Parsed_loudnorm',1)[1].split('\n',1)[1].lstrip())[0]
    return dict(lufs=float(data['input_i']),truePeakDb=float(data['input_tp']),rangeLu=float(data['input_lra']))


def mix(notes):
    stereo=np.zeros((DURATION*(RATE//FPS),2),np.float32)
    for n in notes:
        if n.sample.startswith('tw_'):
            signal=sample(n.sample,n.speed)
            if n.cut_ms:
                assert n.sample=='tw_return_slide' and n.cut_ms>=12
                end=n.cut_ms*(RATE//1000)
                signal=signal[:end].copy()
                for step in (3,2,1):
                    first=end-4*step*(RATE//1000)
                    signal[first:first+4*(RATE//1000)]*=step/4.
        else:
            original=sample(n.sample)
            signal=np.interp(np.arange(0,len(original)-1,n.speed),np.arange(len(original)),original)
        j=n.at*(RATE//1000)
        stereo[j:j+len(signal)] += signal[:,None]*[n.left,n.right]
    return stereo


def prep(ident):
    path=WORK/ident/'screen.mp4'
    card=json.loads(path.with_name('capture.json').read_text())
    assert digest(path)==card['sourceSha256']
    archived=digest(APK)!=card['apk'] or digest(TEST)!=card['test']
    if archived:
        # Match old takes to the signed-off event lists, including the original factory take.
        proof='showcase-five.json' if ident=='stock' else 'showcase.json'
        prior=json.loads((ROOT/'evidence'/proof).read_text())
        old=next(t for t in prior['takes'] if t['theme']==ident)
        assert (card['apk'],card['test'],card['sourceSha256'],card['performance'])==(
            old['recordedApk'],old['recordedTestApk'],old['takeSha256'],old['events'])
        assert card.get('sampleSha256')==old['sampleSha256']
    used={l.split()[2] for l in card['performance'] if l.startswith('NOTE ')}
    hashes=card.get('sampleSha256')
    if ident=='folio' and not hashes:
        proof=json.loads((ROOT/'evidence/typewriter-match.json').read_text())
        bank=json.loads((ROOT/'tools/typewriter-source.json').read_text())
        assert card['apk']==proof['skinLabSha256'] and bank['sha256']==proof['swanSha256']
        hashes={n:bank['files'][n+'.wav'] for n in used}
    with zipfile.ZipFile(APK) as apk:
        assert hashes=={n:hashlib.sha256(apk.read('res/raw/'+n+'.wav')).hexdigest() for n in used}
    assert not card['sourceAudio'] and card['recording']['recordingSource']=='android-screenrecord'
    assert any('down=32 up=32 externalDown=0' in s for s in card['log'])
    score=card['performance']
    title,theme,voice,lamp,kind,pad,fade,ending=score[0].split()
    assert (title,theme)==('TAKE',ident)
    notes=[]
    streams=[]
    writer=voice=='typewriter'
    stock=ident=='stock'
    if stock:
        assert (voice,kind,int(pad),ending)==('standard','OFF',0,'OFF')
        assert not any(e.startswith(('GLOW ','TRACE ')) for e in score)
        # Old film used muted NOTE timestamps. A new app take can only emit key edges.
        if used:
            legacy=json.loads((ROOT/'evidence/factory-audio.json').read_text())
            assert archived and card['apk']==legacy['apkSha256']
        assert any('down=32 up=32 externalDown=0 updates=64 updatesWithLight=0' in s for s in card['log'])
    for event in score:
        if event.startswith('EDGE '):
            _,at,down,code=event.split()
            assert (writer or (stock and not used)) and down in ['1','0']
            notes.append(Edge(int(at),down=='1',code.removeprefix('Key')))
        if event.startswith('NOTE '):
            _,at,name,left,right,rate,down,code,*cut=event.split()
            assert down in ['1','0']
            if writer:
                assert name.startswith('tw_') and down=='1' and len(cut)==1
            else:
                assert not cut
                if stock:
                    assert name==('key_down' if down=='1' else 'key_up') and float(rate)==1.
                else:
                    assert name.startswith('voice_'+voice+'_')
                notes.append(Edge(int(at),down=='1',code.removeprefix('Key')))
            streams.append(Note(int(at),name,float(left),float(right),float(rate),down=='1',
                                code.removeprefix('Key'),int(cut[0]) if cut else 0))
    assert len(notes)==64 and sum(n.down for n in notes)==32
    trace=[int(s.split()[1]) for s in score if s.startswith('TRACE ')]
    assert len(trace)==(0 if stock else 2)
    if writer:
        hits=[n for n in streams if n.sample.startswith('tw_designer_key_')]
        assert len(streams)==43 and len(hits)==25
        assert all(a.sample!=b.sample for a,b in zip(hits,hits[1:]))
        assert all(n.left==n.right==.93 and n.speed==1. for n in hits)
        assert sum(n.sample=='tw_return_stop' for n in streams)==3
        assert not any(n.sample=='tw_bell' for n in streams)
        assert all(n.left==n.right==.72 and n.speed==.96 for n in streams if n.sample=='tw_space')
        assert [n.sample for n in streams if n.sample in ('tw_return_middle','tw_return_short')]==[
            'tw_return_middle','tw_return_middle','tw_return_short']
    elif stock and not used:assert not streams
    else:assert len(streams)==64 and len({n.sample for n in streams})==(2 if stock else 6)
    receipt=path.with_name('sync.json')
    if receipt.exists() and json.loads(receipt.read_text()).get('take')==card['sourceSha256']:
        timing=json.loads(receipt.read_text())['measurements']
    else:
        timing=sync(path,score,notes,trace)
        receipt.write_text(json.dumps(dict(take=card['sourceSha256'],measurements=timing),indent=2))
    # The raw screen recording has no audio. For the reference keep only key motion;
    # the event timestamps locate the keycaps, never render a stock click into either cut.
    if stock:streams=[]
    raw=mix(streams)
    quiet=None if stock else measure_audio(pcm=raw)
    out=dict(ident=ident,voice=voice,lamp=int(lamp),kind=kind,pad=int(pad),fade=int(fade),ending=ending,
             path=path,card=card,timing=timing,notes=notes,streams=streams,trace=trace,raw=raw,initial=quiet)
    return out



def master(take):
    """Static gain and a soft ceiling only on transients. No music or substitute samples."""
    if take.get('ident')=='stock':
        assert not take['streams'] and not np.any(take['raw'])
        take.update(master=take['raw'],gain=None,levels=None)
        return
    goal=-19.5
    gain=goal-take['initial']['lufs']
    if take.get('voice')=='typewriter':
        # Preserve the approved attack, tail, and part-to-part balance. One transparent
        # gain change over the entire section. Leave headroom for AAC intersample peaks.
        gain=min(gain,-2.10-take['initial']['truePeakDb'])
        y=take['raw']*(10**(gain/20))
        levels=measure_audio(pcm=y)
        assert -25.5<levels['lufs']<-18 and levels['truePeakDb']<-1.9,levels
        take.update(master=y,gain=round(gain,2),levels=levels)
        return
    for _ in range(3):
        y=take['raw']*(10**(gain/20))
        # Linked oversampled look-ahead, with latency compensation, then return to the APK rate.
        b=sp.check_output([*FF,'-f','f32le','-ar',str(RATE),'-ac','2','-i','-','-af',
            'aresample=192000,alimiter=limit=0.735:attack=2.2:release=27:level=false:latency=true,aresample=48000',
            '-f','f32le','-'],input=y.astype('<f4').tobytes())
        y=np.frombuffer(b,dtype='<f4').copy().reshape(-1,2)
        assert y.shape==take['raw'].shape,y.shape
        levels=measure_audio(pcm=y)
        if abs(levels['lufs']-goal)<.07:break
        if _<2: gain+=goal-levels['lufs']
    assert -20.5<levels['lufs']<-18 and levels['truePeakDb']<-1.2,levels
    take['master']=y
    take['gain']=round(gain,2)
    take['levels']=levels


def frame_map(s):
    """Uniform movie clock. Quantize to nearest output frame, never change typing speed."""
    timing=s['timing']
    marks=np.array(timing['firstVisibleDeltaMs'])
    downs=np.array([n.at for n in s['notes'] if n.down and (n.at<9000 or s['ident']=='stock')])
    def cost(offset):
        delays=np.floor((downs+marks-offset)*FPS/1000.+.5)*1000./FPS-downs
        error=np.abs(delays)
        return float(np.max(error)+.65*np.mean(error)+.42*abs(np.mean(delays))+.04*abs(offset))
    offset=min(np.arange(-25.,25.1,.25),key=cost)
    real=(timestamps(s['path'])-timing['epochSeconds'])/timing['clockScale']-offset/1000.
    indices=np.searchsorted(real,(np.arange(DURATION)+.5)/FPS,side='right')-1
    assert indices[0]>=0 and indices[-1]<len(real)
    s['clockTrimMs']=float(offset)
    s['indices']=indices
    s['holds']=int((np.diff(indices)==0).sum())


def feed(s,start=0,end=DURATION,small=False):
    """Continuous take decoded by FFmpeg. Never construct a performance from screenshots."""
    seq=s['indices'][start:end]
    unique,repetitions=np.unique(seq,return_counts=True)
    def selected(ids):
        if len(ids)<=10:return '('+'+'.join('eq(n,'+str(i)+')' for i in ids)+')'
        m=len(ids)//2
        return '(if(lt(n,'+str(ids[m])+'),'+selected(ids[:m])+','+selected(ids[m:])+'))'
    selection="select='"+selected(unique)+"'"
    size=TILE if small else (W,CONTENT)
    filters=[selection,CROP,'setpts=N/(30*TB)','unsharp=5:5:0.47:3:3:0',
             'scale=%d:%d:flags=lanczos:in_color_matrix=bt709:out_range=pc'%size,'format=rgb24']
    command=[*FF,'-threads','3','-i',str(s['path']),'-an','-vf',','.join(filters),'-frames:v',str(len(unique)),
             '-fps_mode','passthrough','-enc_time_base','1:30','-f','rawvideo','-']
    import PIL.Image
    proc=sp.Popen(command,stdout=sp.PIPE)
    try:
        for count in repetitions:
            pixels=proc.stdout.read(size[0]*size[1]*3)
            if len(pixels)<size[0]*size[1]*3:raise RuntimeError('Incomplete movie decode')
            frame=PIL.Image.frombytes('RGB',size,pixels)
            for _ in range(count):yield frame
        assert proc.wait(timeout=15)==0
    finally:
        proc.stdout.close()
        if proc.poll() is None:proc.terminate()
        proc.wait(timeout=10)


def encoded_audio(path):
    b=sp.check_output([*FF,'-i',str(path),'-vn','-ar',str(RATE),'-ac','2','-f','f32le','-'])
    return np.frombuffer(b,'<f4').reshape(-1,2)


def verify_export(path,expected,original,skin=None):
    info=probe(path)
    silent=skin is not None and skin['ident']=='stock'
    assert len(info['streams'])==(1 if silent else 2)
    video=info['streams'][0]
    assert (video['codec_name'],video['pix_fmt'],video['width'],video['height'],int(video['nb_frames']))==(
           'h264','yuv420p',W,H,expected)
    assert video['avg_frame_rate']==str(FPS)+'/1' and video['color_space']=='bt709'
    assert abs(float(video['duration'])-expected/FPS)<.001
    with path.open('rb') as src:
        head=src.read(16384)
        assert 0<head.index(b'moov')<512
    report=dict(name=path.name,sha256=digest(path),bytes=path.stat().st_size,seconds=expected/FPS,frames=expected)
    if skin is not None:
        check=check_visual(measure_feed(path,'crop=1080:864:0:242'),np.arange(DURATION)/FPS,
                           skin['notes'],skin['trace'])
        assert check['onsetAbsMaxMs']<42, check
        report['pixels']=check
    if silent:
        assert not np.any(original)
        return dict(**report,audio=None,audioEvents=0,aacCorrelation=None)
    audio=info['streams'][1]
    assert (audio['codec_name'],audio['channels'],int(audio['sample_rate']))==('aac',2,RATE)
    assert abs(float(audio['duration'])-expected/FPS)<.01
    levels=measure_audio(file=path)
    floor=-25.5 if skin and skin['voice']=='typewriter' else -21.5
    assert floor<levels['lufs']<-17.0 and levels['truePeakDb']<-1.,levels
    decoded=encoded_audio(path)
    assert len(decoded)>=len(original)-48
    decoded=decoded[:len(original)]
    ref=original[:len(decoded)]
    corr=float(np.sum(ref*decoded,dtype=np.float64)/np.sqrt(np.sum(ref*ref,dtype=np.float64)*np.sum(decoded*decoded,dtype=np.float64)))
    assert corr>.965,corr
    report.update(audio=levels,aacCorrelation=round(corr,6))
    if skin is not None:
        # Compare each accepted stream's start window to the AAC decode.
        deltas=[]
        for n in skin['streams']:
            begin=n.at*(RATE//1000)
            # The Swan space-bar recording peaks 46.9 ms in. The old 24 ms window cut
            # straight through its first attack. Include the full double transient.
            stop=begin+int((.060 if n.sample=='tw_space' else .024)*RATE)
            a=ref[begin:stop].mean(axis=1);b=decoded[begin-48:stop+48].mean(axis=1)
            # Normalise each candidate lag so a late, louder edge cannot win on energy alone.
            denom=np.sqrt(np.maximum(np.dot(a,a)*np.convolve(b*b,np.ones(len(a)),'valid'),1e-24))
            match=np.correlate(b,a,'valid')/denom
            deltas.append(abs(int(np.argmax(match))-48))
        report['audioEvents']=len(deltas)
        report['maxAacShiftSamples']=max(deltas)
        assert max(deltas)<18,deltas
    return report


if __name__=='__main__':
    import sys
    for theme in sys.argv[1:] or THEMES:
        s=prep(theme)
        master(s)
        frame_map(s)
        print(theme,s['levels'],s['clockTrimMs'],s['holds'],s['gain'],flush=True)
