#!/usr/bin/env python3
"""Make one short audio index for all switches. Uses compiled KeyCue + sound files from the APK."""
from showcase_media import ROOT,APK,WORK,SHARE,RATE,FF,Note,digest,mix,master,measure_audio,encoded_audio
from pathlib import Path
from tempfile import TemporaryDirectory
import json
import os
import re
import subprocess as sp
import sys
import numpy as np

ORDER=['typewriter','chime','linear','crystal','spark','bubble','wood','standard']
TRACK='Smartype-八种键音.m4a'


def classpath():
    cache=Path(os.environ.get('GRADLE_USER_HOME',str(Path.home()/'.gradle')))/'caches/modules-2/files-2.1'
    def jar(group,artifact,vers):
        (f,)=list((cache/group/artifact/vers).glob('*/'+artifact+'-'+vers+'.jar'))
        return str(f)
    kotlin=re.search('kotlin = "([^"]+)"',(ROOT/'gradle/libs.versions.toml').read_text())[1]
    gson=re.search('com.google.code.gson:gson:([^"]+)"',(ROOT/'app/build.gradle.kts').read_text())[1]
    return os.pathsep.join([str(ROOT/'app/build/tmp/kotlin-classes/debug'),
        jar('org.jetbrains.kotlin','kotlin-stdlib',kotlin),jar('com.google.code.gson','gson',gson)])


def events(temp):
    files=[]
    for key in ORDER:
        f=temp/(key+'.skin.json')
        sp.run([sys.executable,'-B','creator/smartype-skin/scripts/skin.py','tune','examples/Stardust.skin.json',
            '--id','listen.'+key,'--sound',key,'--name','试听 '+key,'--out',str(f)],check=True,stdout=sp.DEVNULL)
        files.append(str(f))
    result=sp.check_output(['java','-cp',classpath(),'tools/VoiceScore.java',*files],text=True)
    out={k:[] for k in ORDER}
    for line in result.splitlines():
        token,title,code,down,name,left,right,speed,ms,cut=line.split()
        out[token].append((title,Note(int(ms),name,float(left),float(right),float(speed),down=='1',code,int(cut))))
    return out


def main():
    os.chdir(ROOT)
    WORK.mkdir(exist_ok=True,parents=True)
    SHARE.mkdir(exist_ok=True)
    with TemporaryDirectory(dir=WORK) as folder:
        temp=Path(folder)
        groups=events(temp)
        parts=[]
        report=[]
        meta=';FFMETADATA1\ntitle=Smartype · 八种键音\nartist=Smartype\n'
        for i,(token,rows) in enumerate(groups.items()):
            notes=[n for _,n in rows]
            title=rows[0][0]
            if token=='typewriter':
                assert len(notes)==14 and all(n.down and n.sample.startswith('tw_') for n in notes)
                assert len({n.sample for n in notes[:8]})==4
                assert notes[-1].sample=='tw_return_stop'
            else:assert len(notes)==20 and len({n.sample for n in notes})==(6 if token!='standard' else 2)
            raw=mix(notes)[:3*RATE]
            part=dict(voice=token,raw=raw,initial=measure_audio(pcm=raw))
            master(part)
            print(i*3,token,title,part['levels'],flush=True)
            parts.append(part['master'])
            meta+=f'[CHAPTER]\nTIMEBASE=1/1000\nSTART={i*3000}\nEND={i*3000+3000}\ntitle={title}\n'
            report.append(dict(voice=token,title=title,startSec=3*i,clips=len({n.sample for n in notes}),
                         gainDb=part['gain'],pcmLufs=part['levels']['lufs']))
        track=temp/TRACK
        timing=temp/'chapter.ffmeta'
        timing.write_text(meta)
        # Leave extra AAC intersample headroom for the very short arcade and stock sounds.
        headroom=-1.45
        pcm=np.concatenate(parts)*10**(headroom/20)
        # A single AAC stream. No padding or re-encoding at the eight chapter boundaries.
        sp.run([*FF,'-y','-f','f32le','-ar',str(RATE),'-ac','2','-i','pipe:0','-f','ffmetadata','-i',str(timing),
                '-map','0:a','-map_metadata','1','-map_chapters','1','-c:a','aac','-b:a','192k','-movflags','+faststart',
                str(track)],check=True,input=pcm.astype('<f4').tobytes())
        data=json.loads(sp.check_output(['ffprobe','-v','error','-show_format','-show_chapters','-of','json',str(track)]))
        assert abs(float(data['format']['duration'])-24)<.01 and len(data['chapters'])==8
        decoded=encoded_audio(track)[:len(pcm)]
        assert decoded.shape==pcm.shape
        for i,part in enumerate(parts):
            decoded_part=decoded[i*3*RATE:(i+1)*3*RATE]
            corr=float(np.corrcoef(part.flatten(),decoded_part.flatten())[0,1])
            assert corr>.96,corr
            assert data['chapters'][i]['tags']['title']==report[i]['title']
            levels=measure_audio(pcm=decoded_part)
            print(report[i]['voice'],'AAC',levels,flush=True)
            floor=-26.5 if report[i]['voice']=='typewriter' else -22.
            assert floor<levels['lufs']<-18.0 and levels['truePeakDb']<-1.,levels
            report[i].update(aac=levels,correlation=round(corr,5))
        detail=dict(name=TRACK,version='0.8.1',apk=digest(APK),sha256=digest(track),bytes=track.stat().st_size,
                    durationSec=24,outputTrimDb=headroom,score='SMARTYPE Space Enter, 10 down/up pairs (silent up on Swan), rendered from compiled KeyCue and TypewriterMechanism with the APK WAVs. Swan section uses uniform gain and no dynamics processing. Rendered offline.',
                    checks='Eight CLI skin variants opened and re-exported using the compiled Android codec.',voices=report)
        track.replace(SHARE/TRACK)
        (ROOT/'evidence/sampler.json').write_text(json.dumps(detail,ensure_ascii=False,indent=2)+'\n')
        print(TRACK,detail['bytes'],measure_audio(file=SHARE/TRACK),flush=True)


if __name__=='__main__':main()
