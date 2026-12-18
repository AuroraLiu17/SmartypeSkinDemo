"""Regenerate the CN print, preserving the supplied embedded WAVs byte for byte."""
import base64
import json
from pathlib import Path
import subprocess
import sys
import tempfile


root=Path(__file__).resolve().parents[1]
skill=root/'creator/smartype-skin'
out=root/'examples/blackcat.skin.json'
source=Path(sys.argv[1]) if len(sys.argv)>1 else out
bank=json.loads(source.read_text())['customSounds']
def run(*args):
    subprocess.run([sys.executable,'-B','scripts/skin.py',*args],check=True,cwd=skill)

with tempfile.TemporaryDirectory(dir=root/'app/build') as td:
    work=Path(td)
    subprocess.run(['node',str(Path(__file__).with_name('blackcat.cjs')),work],check=True)
    for key,uri in dict(normal=bank['normal'][0],**bank['bindings']).items():
        assert key in ('normal','Enter','Space')
        (work/(key+'.wav')).write_bytes(base64.b64decode(uri.split(',')[1]))
    staged=work/out.name
    run('create','--id','blackcat.ink','--name','小黑猫','--version','2.0','--type','3D',
        '--keys','#0B0D13','--mods','#131620','--accent','#1B202B','--deck','#191E28',
        '--pad','#191E28','--ink','#F4F6FB','--size','14','--rim','#353C4D','--mark','none',
        '--mural',work/'mural.png','--left-art',work/'left.png','--right-art',work/'right.png',
        '--mode','reactive','--color','#FFFFFF','--brightness','.85','--decay','650','--zone','edge',
        '--trail','stars','--trail-color','follow','--fade','720',
        '--normal',work/'normal.wav','--bind',f"Enter={work/'Enter.wav'}",'--bind',f"Space={work/'Space.wav'}",'--out',staged)
    assert json.loads(staged.read_text())['customSounds']==bank
    run('check',staged)
    run('preview',staged,'--out',root/'evidence/blackcat.png')
    staged.replace(out)
