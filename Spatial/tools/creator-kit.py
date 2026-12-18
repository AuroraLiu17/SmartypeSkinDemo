#!/usr/bin/env python3
"""Pack only the portable creation skill, ten ready-to-import skins, the model and offline tools."""
from pathlib import Path
import json
import base64
import wave
import os
import re
import subprocess
import sys
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

root=Path(__file__).resolve().parents[1]
skills=root/'creator/smartype-skin'
archive=root/'creator/Smartype-创作包.zip'
samples=sorted((root/'app/src/main/assets/skins').glob('*.skin.json'))+sorted((root/'examples').glob('*.skin.json'))
samples += [root/'creator/Factory.skin.json',root/'creator/FactoryAudio.skin.json']
assert len(samples)==len({s.name for s in samples})==10
assert [json.loads(s.read_text())['type'] for s in samples].count('3D')==8
preview=archive.parent/'Stardust.html'
audio=archive.parent/'KeySounds.html'
model=archive.parent/'Smartype-系统默认.glb'
def payload(name,source=preview):
    match=re.search(r'<script type="application/json" id="'+name+r'">(.+?)</script>',source.read_text())
    assert match,'Missing embedded '+name
    return json.loads(match[1])
assert payload('source')==json.loads((root/'examples/Stardust.skin.json').read_text())
layout=json.loads((skills/'assets/layout.json').read_text())['keys']
assert payload('layout')==[[k['code'],k['label'],*[round(v*1000,6) for v in (k['top'][0],k['top'][2],*k['size'])]]
                           for k in layout]
assert payload('skin',audio)==json.loads(samples[-2].read_text())
assert payload('demo',audio)==json.loads(samples[-1].read_text())['customSounds']
assert payload('layout',audio)==[[k['code'],k['label'],k['top'][0],k['top'][2],*k['size']] for k in layout]
assert base64.b64encode((root/'evidence/factory.png').read_bytes()).decode() in audio.read_text()
assert model.read_bytes()[:4]==b'glTF'
guide='''# Smartype 0.10.0 键盘皮肤创作包

先解压。想试自己的录音，打开 KeySounds.html。想先看颜色和灯效，打开 Stardust.html。两个页面都可离线运行，导出的 .skin.json 可在 Smartype 中直接导入。

## 先试小黑猫

导入 skins/blackcat.skin.json，普通键、空格、回车分别使用三段合成猫叫。左右掌托印有小爪印，触控板静态底色保持素色。blackcat-native.png 是应用原生正视图，blackcat-stage.png 是模拟器按住空格和试画时的截图。此皮肤需要 Smartype 0.10.0 或更高版本。

跨键插画用 create --mural，左右掌托用 --left-art 和 --right-art。请查看 smartype-skin/SKILL.md 中的坐标和示例。裁切和离线预览需要 Pillow 10+。在解压目录运行以下命令即可从实际文件生成静态预览。

    python3 smartype-skin/scripts/skin.py preview skins/blackcat.skin.json --out cat.png

## 保留原厂外观

- skins/Factory.skin.json 对应深灰色展开态，默认静音，无按键覆盖色、背光和触控板特效。原厂外观显式指定 --sound standard 才会带上原厂键音。Smartype-系统默认.glb 可在 3D 查看器中单独查看，应用只导入 .skin.json。
- skins/FactoryAudio.skin.json 在同一外观下带 8 段合成轻敲声，另给空格、回车、退格各配一段声音。
- 用浏览器打开 KeySounds.html，可先点「载入轻敲示例」连按字母，再听空格和回车。要换自己的录音，清空示例后拖入 1–8 段普通键音，再把一段音频拖到任意键帽上。点「导出皮肤」。键帽上的小圆点和外框只用于编辑。
- 皮肤库首位是「官方默认」。共享窗口点「自定义键音」，Full Space 点「皮肤库 → 键位 → 选键音」，可试打 8 种内置音色，也能随时静音。每款皮肤的设置分别保存。
- 在应用中直接制作时，选中任意皮肤，点「自定义键音 → 从文件添加」，再选键帽并「从文件绑定」。试听后点「应用并返回」。也可在 Full Space 的「皮肤库 → 键位 → 自定义键音」从收件箱逐段添加。每次按下时，已绑定的键固定播放自己的声音，其他键随机播放一段。解除绑定即恢复随机。
- 短音频建议用 16 位 PCM WAV，也可用解码器支持的 MP3、M4A、OGG、FLAC。每段最多 3 秒，每个原文件和整套解码后的 WAV 各限 4 MiB。导出时会内嵌声音，分享前请确认可分享这些录音。
- 原版打字机沿用《窗边打字间》的击字、走格和纸车声。可用「恢复皮肤原声」回到初始设置，官方默认会静音。自定义录音只在按下时播放，不混入原音色的松键、铃声或纸车声。

## 导入和预览

1. 用 Smartype 0.10.0 的「导入皮肤」打开 skins 下任一 .skin.json。也可放入 /sdcard/Android/data/com.smartype.skinlab/files/inbox/，在 Full Space 的「皮肤库 → 收件箱」选择。导出回到共享窗口。
2. 想看灯效，选 Stardust.skin.json。「背光」的试打会逐键亮起玫粉色。「轨迹」的试画会在触控板留下冰蓝星尘，1200 毫秒渐隐。可点色块选色，点色号调 RGB。点「应用皮肤」保存。
3. 贴合真机后，可选「手指跟随」并在头显确认手部追踪。光学追踪会受遮挡影响。「触控绘制」依赖系统提供绝对触点，会暂时接管光标，按 Esc 退出。试画使用示范路径。导入文件不会开启手部权限。
4. 「环境」可调材质、布光和沉浸度。先关闭背光看「原色」，再切换「受光」比较弱光和自然光。观察设置不随皮肤导出。

## 用 Codex 或命令行创作

把 smartype-skin 目录放入 Codex 的技能目录，例如 ~/.codex/skills/。已有同名技能时先确认来源。新会话可复制 smartype-skin/references/prompts.md 的任一提示词。也可用 Python 3.9+ 在解压目录运行下面的命令。文件名按本地素材替换，命令行导入压缩音频需 FFmpeg。

    python3 smartype-skin/scripts/skin.py tune skins/Factory.skin.json --id mine.keys --name '我的键音' --normal tap1.wav --normal tap2.wav --bind Space=space.wav --bind Enter=enter.wav --out Mine.skin.json
    python3 smartype-skin/scripts/skin.py check Mine.skin.json
    python3 smartype-skin/scripts/skin.py create --id midnight --name '午夜' --mode reactive --color '#FF75BF' --decay 620 --trail stars --trail-color '#57E7FF' --fade 1200 --sound crystal --out Midnight.skin.json
    python3 smartype-skin/scripts/skin.py check Midnight.skin.json

共 10 份可导入样例，8 份 3D 和 2 份 2D。factory-model.png 是原厂外观模型，collection.png 为四款主题，backlight.png 对比按住与释放，stage-trail.png 和 stage-lights.png 是模拟器里用「极光」调色的效果。适用 CN 78 键实验模板。皮卡丘主题供静态演示参考。灯效只在应用中显示。应用请用单独提供的 APK。
'''
subprocess.run([sys.executable,str(skills/'scripts/skin.py'),'check',*map(str,samples)],check=True)
allowed=[skills/n for n in ('SKILL.md','agents/openai.yaml','assets/layout.json','scripts/skin.py','scripts/proof.py','references/format.md','references/prompts.md')]
with tempfile.TemporaryDirectory(dir=archive.parent) as scratch:
    temp=Path(scratch)/archive.name
    with ZipFile(temp,'w',compression=ZIP_DEFLATED,compresslevel=8) as z:
        z.writestr('START.md',guide)
        for page in [preview,audio,model]: z.write(page,page.name)
        for f in allowed:
            z.write(f,f.relative_to(skills.parent))
        for f in samples:
            z.write(f,'skins/'+f.name)
        for f in ['blackcat-native.png','blackcat-stage.png','factory-model.png','collection.png','backlight.png','stage-trail.png','stage-lights.png']:
            z.write(root/'evidence'/f,f)
    with ZipFile(temp) as z:
        assert z.testzip() is None
        for page in [preview,audio,model]: assert z.read(page.name)==page.read_bytes()
        for f in samples:
            assert z.read('skins/'+f.name)==f.read_bytes()
        z.extractall(scratch)
    tool=Path(scratch)/'smartype-skin/scripts/skin.py'
    checkfile=Path(scratch)/'Try.skin.json'
    subprocess.run([sys.executable,str(tool),'create','--id','midnight','--name','午夜','--mode','reactive',
                    '--color','#FF75BF','--decay','620','--trail','stars','--trail-color','#57E7FF',
                    '--fade','1200','--sound','chime','--out',str(checkfile)],check=True)
    result=json.loads(checkfile.read_text())
    assert len(result['keys'])==78 and result['backlight']['decayMs']==620
    assert result['backlight']['color']=='#FF75BF' and result['keySound']=='chime'
    assert result['padEffect']==dict(mode='stars',color='#57E7FF',fadeMs=1200)
    changed=Path(scratch)/'New.skin.json'
    def retune(source):
        subprocess.run([sys.executable,str(tool),'tune',str(source),'--id','midnight.silk','--name','流萤',
                        '--trail','silk','--trail-color','follow','--fade','450','--out',str(changed)],check=True)
        assert json.loads(changed.read_text())==dict(json.loads(source.read_text()),id='midnight.silk',name='流萤',
                                                       padEffect=dict(mode='silk',fadeMs=450))
    retune(checkfile)
    del result['backlight']
    checkfile.write_text(json.dumps(result))
    retune(checkfile)
    for invalid in (dict(fadeMs=149),dict(fadeMs=1801),dict(fadeMs=1000.5),dict(color='follow'),
                    dict(mode='other'),dict(script='unsupported'),dict(mode=None)):
        bad=dict(result,padEffect=dict(result['padEffect'],**invalid))
        checkfile.write_text(json.dumps(bad))
        status=subprocess.run([sys.executable,str(tool),'check',str(checkfile)],capture_output=True)
        assert status.returncode!=0 and '校验失败' in status.stderr.decode(),invalid
    for invalid in (None,False,1,[],{},'CHIME','auto','voice.wav','file:///tmp/tone','https://example.invalid/sound'):
        checkfile.write_text(json.dumps(dict(result,keySound=invalid)))
        status=subprocess.run([sys.executable,str(tool),'check',str(checkfile)],capture_output=True)
        assert status.returncode!=0 and '校验失败' in status.stderr.decode(),invalid
    for token in ('linear','typewriter','chime','crystal','spark','bubble','wood','standard','auto'):
        source=root/'examples/Stardust.skin.json'
        subprocess.run([sys.executable,str(tool),'tune',str(source),'--id','night.echo','--name','回声',
                        '--sound',token,'--out',str(changed)],check=True,capture_output=True)
        expected=dict(json.loads(source.read_text()),id='night.echo',name='回声')
        if token!='auto':expected['keySound']=token
        assert json.loads(changed.read_text())==expected
    # Keeping a tone across a change of ID should not change art or lighting.
    for source,voice in [('Stardust','crystal'),('PlumTrio','wood'),('MintAfterglow','bubble')]:
        f=root/'examples'/(source+'.skin.json')
        subprocess.run([sys.executable,str(tool),'tune',str(f),'--id','copy','--name','副本',
                        '--out',str(changed)],check=True,capture_output=True)
        assert json.loads(changed.read_text())==dict(json.loads(f.read_text()),keySound=voice,id='copy',name='副本')
    # Exercise the standalone skill as a creator would, with actual WAV inputs.
    factory=Path(scratch)/'skins/Factory.skin.json'
    demo=Path(scratch)/'skins/FactoryAudio.skin.json'
    original=json.loads(factory.read_text())
    soundset=json.loads(demo.read_text())['customSounds']
    def call(*args,ok=True):
        status=subprocess.run([sys.executable,'-B',str(tool),*map(str,args)],capture_output=True)
        assert (status.returncode==0)==ok,(args,status.stderr.decode()[:300])
        if not ok:assert '校验失败' in status.stderr.decode()
    # Verify the actual extracted tool, with no source-tree imports.
    from PIL import Image, ImageDraw
    cat=Path(scratch)/'skins/blackcat.skin.json'
    catdoc=json.loads(cat.read_text())
    assert set(catdoc['touchpad'])=={'color','leftArt','rightArt'}
    assert not catdoc['keys']['Space'].get('background')
    assert all(catdoc['keys'][code].get('legend')=='corner' for code in ['KeyT','KeyI','KeyH'])
    art=Path(scratch)/'mural.png'
    tile=Image.new('RGBA',(1639,732))
    x,y=next((k['top'][0]*1000,k['top'][2]*1000) for k in layout if k['code']=='KeyT')
    x,y=round((x+136.592)*6),round((y+127.110)*6)
    ImageDraw.Draw(tile).rectangle((x-8,y-8,x+8,y+8),'red')
    tile.save(art)
    left=Path(scratch)/'left.png'
    left.write_bytes(base64.b64decode(catdoc['touchpad']['leftArt'].split(',')[1]))
    make=['create','--id','test.print','--name','裁切','--out',changed]
    call(*make,'--mural',art,'--left-art',left)
    split=json.loads(changed.read_text())
    assert [k for k,r in split['keys'].items() if 'background' in r]==['KeyT']
    assert split['keys']['KeyT']['legend']=='corner'
    assert set(split['touchpad'])=={'color','leftArt'}
    call(*make,'--type','2D','--left-art',left,ok=False)
    call(*make,'--mural',left,ok=False)
    call(*make,'--profile','factory','--right-art',left,ok=False)
    for field in ('leftArt','rightArt'):
        checkfile.write_text(json.dumps(dict(catdoc,touchpad=dict(catdoc['touchpad'],**{field:'https://invalid'}))))
        call('check',checkfile,ok=False)
    split['keys']['KeyT']['legend']='hidden'
    checkfile.write_text(json.dumps(split))
    call('check',checkfile,ok=False)
    proof=Path(scratch)/'proof.png'
    call('preview',cat,'--mac','--f2','AI','--out',proof)
    with Image.open(proof) as im:
        assert im.size==(1536,1424) and im.format=='PNG'
        im.verify()
    call('tune',cat,'--id','test.cat','--name','回读','--out',changed)
    tuned=json.loads(changed.read_text())
    for field in ('touchpad','keys','customSounds'):
        assert tuned[field]==catdoc[field]
    print('PASS side artwork, mural crop, negative tests, mac preview and tune preservation')
    call('create','--profile','factory','--id',original['id'],'--name',original['name'],'--out',changed)
    assert json.loads(changed.read_text())==original
    assert not original['keys'] and original['backlight']['mode']==original['padEffect']['mode']=='off'
    assert original['geometry']['depthMm']==0 and len(original['geometry']['allKeys'])==78
    def extract(uri):
        return base64.b64decode(uri.split(',',1)[1],validate=True)
    tap=Path(scratch)/'tap.wav'
    tap.write_bytes(extract(soundset['normal'][0]))
    enter=Path(scratch)/'enter.wav'
    enter.write_bytes(extract(soundset['bindings']['Enter']))
    def command(src):
        return ['tune',src,'--id','copy','--name','录音','--out',changed]
    call(*command(factory),'--normal',tap,'--bind','Enter='+str(enter))
    one=json.loads(changed.read_text())
    assert one['customSounds']==dict(normal=[soundset['normal'][0]],bindings=dict(Enter=soundset['bindings']['Enter']))
    call(*command(demo),'--unbind','Space','--bind','KeyX='+str(tap))
    updated=json.loads(changed.read_text())['customSounds']
    assert updated['normal']==soundset['normal'] and set(updated['bindings'])=={'Enter','Backspace','KeyX'}
    call(*command(demo),'--normal',tap)
    assert json.loads(changed.read_text())['customSounds']==dict(soundset,normal=[soundset['normal'][0]])
    call(*command(demo),'--sound','auto')
    assert json.loads(changed.read_text())==dict(original,name='录音',id='copy')
    call(*command(factory),*(['--normal',tap]*8))
    assert len(json.loads(changed.read_text())['customSounds']['normal'])==8
    last=changed.read_bytes()
    for flags in (['--normal',tap]*9,['--bind','Space='+str(tap)],['--normal',tap,'--sound','chime'],
                  ['--normal',tap,'--bind','Return='+str(tap)],['--normal',tap,'--bind','KeyX='+str(tap),'--bind','KeyX='+str(enter)]):
        call(*command(factory),*flags,ok=False)
        assert changed.read_bytes()==last
    for bad in ({},{'normal':[]},{'normal':soundset['normal']*2},{'normal':['https://invalid.test/tap.wav']},
                {'normal':['data:audio/wav;base64,AAAA']},dict(soundset,bindings={'Return':soundset['normal'][0]})):
        checkfile.write_text(json.dumps(dict(original,customSounds=bad)))
        call('check',checkfile,ok=False)
    checkfile.write_text(json.dumps(dict(original,geometry=dict(original['geometry'],depthMm=2))))
    call('check',checkfile,ok=False)
    for frames in [144000,144001]:
        with wave.open(str(tap),'wb') as wav:
            wav.setparams((2,2,48000,frames,'NONE','PCM'))
            wav.writeframes(bytes(4*frames))
        call(*command(factory),'--normal',tap,ok=frames==144000)
        if frames==144000:call(*command(factory),*(['--normal',tap]*8),ok=False)
    print('PASS factory defaults, 1–8 clips, rebind, unbind, revert, invalid fields, duration and size limits')
    # A standalone Agent download, with no APK, artwork samples or local configuration.
    agent=archive.parent/'smartype-skin.zip'
    staged=Path(scratch)/agent.name
    with ZipFile(staged,'w',compression=ZIP_DEFLATED,compresslevel=8) as z:
        for f in allowed:
            z.write(f,f.relative_to(skills.parent))
    isolated=Path(scratch)/'isolated'
    with ZipFile(staged) as z:
        assert z.testzip() is None
        assert set(z.namelist())=={str(f.relative_to(skills.parent)) for f in allowed}
        z.extractall(isolated)
    tool=isolated/'smartype-skin/scripts/skin.py'
    def agent_call(*args):
        return subprocess.run([sys.executable,'-I','-B',str(tool),*args],cwd=isolated,
                              check=True,capture_output=True,text=True).stdout
    # Compare the portable rendering and Android's proof on the key design landmarks.
    call('preview',cat,'--out',proof)
    for path in (proof,root/'evidence/blackcat-native.png'):
        with Image.open(path) as image:
            assert image.size==(1536,1424)
            def midpoint(box,match):
                x,y,r,b=box
                points=[i for i in range(x,r) for j in range(y,b) if match(*image.getpixel((i,j))[:3])]
                assert points,box
                return (min(points)+max(points))/2
            green=midpoint((570,264,664,340),lambda r,g,b:g>r+65 and g>b+15)
            blue=midpoint((884,264,976,340),lambda r,g,b:b>r+65 and b>g+15)
            nose=midpoint((745,367,800,398),lambda r,g,b:r>g+40)
            assert abs((green+blue)/2-nose)<=1
            assert image.crop((446,816,1095,1284)).getcolors(1)
            print('PASS',path.name,'eye midpoint', (green+blue)/2,'nose',nose,'solid pad')
    assert len(agent_call('keys').split())==78
    assert '静音' in agent_call('create','--profile','factory','--name','默认静音','--id','test.gray','--out','gray.skin.json')
    assert '静音' in agent_call('tune','gray.skin.json','--id','folio','--name','灰色','--out','quiet.skin.json')
    assert 'standard' in agent_call('tune','gray.skin.json','--id','test.on','--name','原厂声',
                                '--sound','standard','--out','audible.skin.json')
    assert '静音' in agent_call('tune','audible.skin.json','--id','test.off','--name','静音',
                                '--sound','auto','--out','muted.skin.json')
    assert 'chime' in agent_call('create','--name','清铃','--id','test.chime','--mode','reactive',
                                 '--color','#43CDD6','--trail','stars','--sound','chime','--out','chime.skin.json')
    assert '自定义' in agent_call('check',str(demo))
    assert '静音' in agent_call('check','muted.skin.json')
    print('PASS portable Agent ZIP, isolated factory mute, standard, revert, colours and voice')
    os.replace(staged,agent)
    os.replace(temp,archive)
print(archive,archive.stat().st_size,'bytes')
