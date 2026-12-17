#!/usr/bin/env python3
"""Build an original, synthetic 8+3 example. No Swan project samples are embedded."""
import base64
import json
from pathlib import Path
import subprocess
import sys
import tempfile

from bake_sounds import Transient

ROOT = Path(__file__).resolve().parents[1]
CREATOR = ROOT/'creator'
SKILL = CREATOR/'smartype-skin'
BASE = CREATOR/'Factory.skin.json'
EXAMPLE = CREATOR/'FactoryAudio.skin.json'


def sample(name, path, index):
    s = Transient('felt-'+name, 160 if name in ('Enter','Space') else 108)
    s.noise(0, .48, 1.8, 1800, 6500)
    if name == 'Space':
        s.knock(.54, 133, 1, 19, 2100)
        s.noise(.18, 1.7, 7, 300, 1850)
        s.knock(11.8, 217, .29, 8, 3300)
    elif name == 'Enter':
        s.knock(.32, 274, .9, 12, 4300)
        s.knock(20.6, 160, .8, 19, 2550)
        s.tone(1, 805, .10, 16, bend=.04)
    elif name == 'Backspace':
        s.knock(.55, 363, .81, 9.6, 4850)
        s.knock(8.1, 224, .33, 7, 3200)
    else:
        s.knock(.6, [211,225,203,219,214,199,231,207][index], .8,
                10.6 + (index%3)*.9, 2400+(index%5)*175)
        s.tone(1, 151+index*2, .19, 15, bend=.09)
        s.knock(6.5+(index%4)*.57, 304, .19, 7, 2850)
    s.write(path, .072 if name=='Enter' else .067 if name=='Space' else .060)


def build_bank():
    with tempfile.TemporaryDirectory() as scratch:
        cmd=[sys.executable,'-B',str(SKILL/'scripts/skin.py'),'tune',str(BASE),
             '--id','cn.factory.felt','--name','轻敲 · 原厂深灰','--out',str(EXAMPLE)]
        for index,name in enumerate([str(i+1) for i in range(8)]+['Space','Enter','Backspace']):
            path = Path(scratch)/(name+'.wav')
            sample(name,path,index)
            cmd.extend(['--normal',str(path)] if index<8 else ['--bind', name+'='+str(path)])
        subprocess.run(cmd,check=True)
    base=json.loads(BASE.read_text())
    result=json.loads(EXAMPLE.read_text())
    clips=result.pop('customSounds')
    assert result==dict(base,id='cn.factory.felt',name='轻敲 · 原厂深灰')
    assert len(clips['normal'])==8 and list(clips['bindings'])==['Space','Enter','Backspace']
    assert len(set(clips['normal']+list(clips['bindings'].values())))==11
    return clips


def build_page(bank):
    page=(ROOT/'tools/key-sounds.html').read_text()
    layout=json.loads((SKILL/'assets/layout.json').read_text())['keys']
    info=[[k['code'],k['label'],k['top'][0],k['top'][2],*k['size']] for k in layout]
    payload=dict(LAYOUT=info,SKIN=json.loads(BASE.read_text()),DEMO=bank)
    for k,v in payload.items():
        marker='__'+k+'__'
        assert page.count(marker)==1
        page=page.replace(marker,json.dumps(v,ensure_ascii=False,separators=(',',':')).replace('<',r'\u003c'))
    assert page.count('__BOARD__')==1
    page=page.replace('__BOARD__',base64.b64encode((ROOT/'evidence/factory.png').read_bytes()).decode())
    target=CREATOR/'KeySounds.html'
    target.write_text(page)
    print(target.name,target.stat().st_size,'bytes')


if __name__=='__main__':
    bank=build_bank()
    if '--bank-only' not in sys.argv:
        build_page(bank)
