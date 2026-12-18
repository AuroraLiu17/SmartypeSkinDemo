#!/usr/bin/env python3
"""Create and check single-file Smartype CN skins. Python 3.9+, Pillow for murals and previews."""
import argparse
import base64
import io
import json
import os
from pathlib import Path
import re
import struct
import sys
import tempfile
import zlib

HERE = Path(__file__).resolve().parents[1]
LAYOUT = json.loads((HERE / 'assets/layout.json').read_text(encoding='utf-8'))
IDS = tuple(k['code'] for k in LAYOUT['keys'])
MAX_SIZE = 20 * 1024 * 1024
MODES = ('off', 'steady', 'breathe', 'reactive')
ZONES = ('both', 'edge', 'legend')
SOUNDS = ('standard', 'linear', 'typewriter', 'chime', 'crystal', 'spark', 'bubble', 'wood')
MARKS = ('none', 'bolt', 'snow', 'ribbon', 'orbit')
DYNAMIC = re.compile(r'^(F[0-9]+|Shift.*|Control.*|Alt.*|Meta.*)$')
ID = re.compile(r'[A-Za-z0-9][A-Za-z0-9_.-]{0,63}')
COLOR = re.compile(r'#[0-9a-fA-F]{6}')
SEMANTICS = {k['code']: {k['label']} for k in LAYOUT['keys'] if DYNAMIC.match(k['code'])}
SEMANTICS.update(F2={'Screenshot', 'Volume', 'AI'}, ControlLeft={'Ctrl', 'Command'},
                 MetaLeft={'Win', 'Control'}, AltLeft={'Alt', 'Option'}, AltRight={'Alt', 'Option'})


def check(flag, error):
    if not flag:
        raise ValueError(error)


def read(file):
    with Path(file).open('rb') as src:
        data = src.read(MAX_SIZE + 1)
    check(0 < len(data) <= MAX_SIZE, '文件为空或超过 20 MiB')
    return data


def obj(pairs):
    check(len(pairs)<=128, '对象字段超出上限')
    data = dict(pairs)
    check(len(pairs) == len(data), 'JSON 包含重名字段')
    return data


def parse(data):
    def num(t, convert):
        check(len(t) <= 32, '数值过长')
        return convert(t)
    return json.loads(data.decode('utf-8-sig'), object_pairs_hook=obj,
                      parse_int=lambda t: num(t,int), parse_float=lambda t: num(t,float),
                      parse_constant=lambda x: check(False, '无效数值 ' + x))


def fields(v, allowed, where):
    check(isinstance(v, dict), where + ' 需要对象')
    extra = set(v) - set(allowed.split())
    check(not extra, where + ' 不支持字段 ' + ', '.join(sorted(extra))[:90])
    return v


def rgb(s):
    check(isinstance(s, str) and COLOR.fullmatch(s), '颜色必须为 #RRGGBB')
    return s


def number(n, lo, hi, title, integer=False):
    check(type(n) in ((int,) if integer else (int, float)) and lo <= n <= hi,
          f'{title} 必须在 {lo} 至 {hi} 之间' + ('，且为整数' if integer else ''))


def word(s, title, limit=48):
    check(isinstance(s, str) and s.strip() and len(s.encode('utf-16-le')) <= 2 * limit
          and not re.search(r'[\x00-\x1f\x7f-\x9f\u202a-\u202e\u2066-\u2069]', s), title + ' 无效')
    return s


def dimensions(b, kind):
    if kind == 'png':
        check(len(b)>=45 and b.startswith(b'\x89PNG\r\n\x1a\n') and b[8:16] == b'\x00\x00\x00\rIHDR', '无效 PNG')
        pos = 8
        while pos + 12 <= len(b):
            n = int.from_bytes(b[pos:pos + 4], 'big')
            chunk = b[pos + 4:pos + 8 + n]
            check(len(chunk) == n + 4 and zlib.crc32(chunk) == int.from_bytes(b[pos+8+n:pos+12+n], 'big'), 'PNG 已损坏')
            pos += n + 12
            if chunk[:4] == b'IEND':
                check(n == 0 and pos == len(b), 'PNG 尾部错误')
                return struct.unpack('>II', b[16:24])
    elif kind == 'jpeg' and b.startswith(b'\xff\xd8') and b.endswith(b'\xff\xd9'):
        i = 2
        while i + 9 < len(b) and b[i] == 255:
            tag = b[i + 1]
            if tag in (192, 193, 194):
                h, w = struct.unpack('>HH', b[i+5:i+9])
                return w, h
            size = int.from_bytes(b[i + 2:i + 4], 'big')
            if size < 2 or tag == 218:
                break
            i += size + 2
    raise ValueError('图片格式无效或文件不完整')


WAV_PREFIX = 'data:audio/wav;base64,'
MAX_AUDIO = 4 * 1024 * 1024
MAX_WAVE = 44 + 3 * 48000 * 4


def pcm_wave(data):
    """Keep samples unmodified and drop locations, cover art and other optional RIFF chunks."""
    check(len(data) >= 44 and data[:4] == b'RIFF' and data[8:12] == b'WAVE' and
          int.from_bytes(data[4:8], 'little') == len(data)-8, '需要完整的 PCM 16 位 WAV')
    fmt, audio, pos = None, None, 12
    while pos < len(data):
        check(pos + 8 <= len(data), 'WAV 数据块不完整')
        tag, size = struct.unpack_from('<4sI', data, pos)
        pos += 8
        end = pos + size + (size & 1)
        check(end <= len(data), 'WAV 数据长度无效')
        if tag == b'fmt ':
            check(size >= 16 and fmt is None, 'WAV 编码头缺失或重复')
            fmt = data[pos:pos+16]
            pcm, channels, hz, rate, stride, bits = struct.unpack('<HHIIHH', fmt)
            check(pcm == 1 and bits == 16 and channels in (1,2) and 8000 <= hz <= 48000 and
                  stride == channels*2 and rate == stride*hz, '需要 8–48 kHz 的 PCM 16 位单声道或双声道 WAV')
        elif tag == b'data':
            check(fmt and audio is None and 0 < size <= 3*rate and size % stride == 0, 'WAV 采样无效，每段最长 3 秒')
            audio = data[pos:pos+size]
        pos = end
    check(audio is not None, '缺少 WAV 采样数据')
    return struct.pack('<4sI8sI', b'RIFF',36+len(audio),b'WAVEfmt ',16)+fmt+struct.pack('<4sI',b'data',len(audio))+audio


def validate_sounds(bank):
    fields(bank, 'normal bindings', 'customSounds')
    normal, bindings = bank.get('normal'), bank.get('bindings', {})
    check(isinstance(normal, list) and 1 <= len(normal) <= 8, '普通按键音效需要 1–8 段')
    check(isinstance(bindings, dict) and all(code in IDS for code in bindings), '单键绑定包含未知物理键')
    used = 0
    for item in [*normal, *bindings.values()]:
        check(isinstance(item, str) and item.startswith(WAV_PREFIX) and
              len(item) <= len(WAV_PREFIX)+(MAX_WAVE+2)//3*4, '内嵌键音必须是短 WAV')
        raw = base64.b64decode(item[len(WAV_PREFIX):], validate=True)
        used += len(raw)
        check(used <= MAX_AUDIO, '音效总大小超过 4 MiB')
        pcm_wave(raw)


def local_sound(file):
    path = Path(file)
    check(path.is_file() and path.stat().st_size <= MAX_AUDIO, '请提供不超过 4 MiB 的本地音频文件')
    data = read(path)
    if not data.startswith(b'RIFF'):
        # Only a file explicitly selected on the command line reaches FFmpeg. Restrict the demuxers/protocols and never pass file names from a skin to a decoder.
        import shutil, subprocess
        fmt = {'.mp3':'mp3','.ogg':'ogg','.oga':'ogg','.opus':'ogg','.flac':'flac',
               '.m4a':'mov','.aac':'aac'}.get(path.suffix.lower())
        check(fmt and shutil.which('ffmpeg'), '请使用 PCM 16 位 WAV，或安装 FFmpeg 再导入压缩音频')
        with tempfile.TemporaryDirectory() as d:
            src = Path(d)/('clip'+path.suffix.lower())
            src.write_bytes(data)
            dst = Path(d)/'decoded.wav'
            try:
                job = subprocess.run(['ffmpeg','-v','error','-nostdin','-protocol_whitelist','file',
                    '-f',fmt,'-i',str(src),'-map','0:a:0','-vn','-sn','-dn','-map_metadata','-1',
                    '-ac','2','-ar','48000','-t','3.01','-c:a','pcm_s16le',str(dst)],capture_output=True,timeout=12)
            except subprocess.TimeoutExpired:
                raise ValueError('音频解码超时') from None
            check(job.returncode==0 and dst.is_file(), '无法解码音效，请换用 PCM 16 位 WAV')
            data=read(dst)
    return WAV_PREFIX+base64.b64encode(pcm_wave(data)).decode('ascii')


def configure_sounds(a, s):
    if a.sound is not None:
        check(not (a.normal or a.bind or a.unbind), '--sound 与自定义音效参数不能同时使用')
        s.pop('customSounds',None)
    if not (a.normal or a.bind or a.unbind):
        return
    bank = s.setdefault('customSounds', {})
    if a.normal:
        check(len(a.normal) <= 8, '最多 8 段普通键音')
        bank['normal'] = [local_sound(p) for p in a.normal]
    check(bank.get('normal'), '先用 --normal 提供 1–8 段普通键音')
    mapping = bank.setdefault('bindings',{})
    changed = set()
    for code in a.unbind:
        check(code in mapping, '找不到该单键绑定 '+code)
        mapping.pop(code)
        changed.add(code)
    for option in a.bind:
        code, sep, file = option.partition('=')
        check(sep and code in IDS and file and code not in changed, '检查 --bind 的键位、文件和重复项')
        changed.add(code)
        mapping[code] = local_sound(file)


def validate(s):
    fields(s, 'schema id name version author sku type keys semantic style body touchpad geometry backlight padEffect keySound customSounds', '清单')
    if 'customSounds' in s:
        validate_sounds(s['customSounds'])
    if 'keySound' in s:
        check(s['keySound'] in SOUNDS, 'keySound 只接受内置音色名')
    check(type(s.get('schema')) is int and s['schema'] == 1, '仅支持 schema 1')
    check(ID.fullmatch(word(s['id'], 'id', 64)) and s['id'] != 'stock', 'id 须为英文数字开头的 1–64 位标识，stock 保留')
    word(s['name'], 'name')
    word(s.get('version', '1.0'), 'version', 24)
    if 'author' in s:
        word(s['author'], 'author')
    check(s['sku'] in ('CN', 'US', 'UK', 'DE', 'JP','DEMO78') and s['type'] in ('2D', '3D'), '未知 SKU 或类型')
    check(s['sku']!='DEMO78' or s['type']=='2D', '旧 DEMO78 仅兼容 2D 键面')
    cn = s['sku'] in ('CN','DEMO78')
    check(isinstance(s['keys'], dict) and len(s['keys']) <= 128, 'keys 无效')
    seen, pixels = set(), 0

    def image(value, pad=False):
        nonlocal pixels
        check(isinstance(value, str) and len(value) < (4_000_000 if pad else 200_000), '图片过大或为空')
        prefix, sep, enc = value.partition(',')
        check(sep and (prefix == 'data:image/png;base64' or (pad and prefix == 'data:image/jpeg;base64')), '只接受内嵌 PNG，触控板也接受 JPEG')
        if value in seen:
            return
        data = base64.b64decode(enc, validate=True)
        w, h = dimensions(data, prefix[11:-7])
        pixels += w * h
        check(0 < min(w, h) and max(w, h) <= (2048 if pad else 512) and pixels <= 8_388_608, '超出解码预算')
        try:
            from PIL import Image
        except ImportError:
            pass
        else:
            with Image.open(io.BytesIO(data)) as im:
                im.load()
        seen.add(value)

    def images(a):
        check(isinstance(a, dict) and len(a) <= 64, '图片映射无效')
        for label, data in a.items():
            word(label, '语义', 32)
            image(data)

    geometry = s.get('geometry')
    visible = s['type']=='3D' and isinstance(geometry,dict) and geometry.get('profile')=='factory'
    for code, rule in s['keys'].items():
        check(ID.fullmatch(code) and (not cn or code in IDS), '未知键位 ' + code[:65])
        fields(rule, 'backgroundColor background full variants legend', code)
        for key, v in rule.items():
            if key == 'backgroundColor':
                rgb(v)
            elif key == 'legend':
                check(v in ('center','corner'), '未知字符位置')
            elif key == 'variants':
                images(v)
            else:
                image(v)
            visible |= (key in ('backgroundColor','background') or
                        (key == 'full' and not DYNAMIC.match(code)) or
                        (key == 'variants' and bool(set(v) & SEMANTICS.get(code,set()) if cn else v)))
    images(s['semantic'])
    check(visible or (set(s['semantic']) & set.union(*SEMANTICS.values()) if cn else s['semantic']),
          '缺少可显示的视觉资源')
    style = fields(s.get('style', {}), 'color size font rim mark', 'style')
    for k in ('color', 'rim'):
        if k in style:
            rgb(style[k])
    number(style.get('size', 16), 10, 24, 'size', True)
    check(style.get('font', 'sans') in ('sans', 'serif', 'mono') and style.get('mark', 'none') in MARKS, '未知字体或装饰')
    if s['type'] == '3D':
        rgb(fields(s['body'], 'color', 'body')['color'])
        pad = fields(s['touchpad'], 'color art leftArt rightArt', 'touchpad')
        rgb(pad['color'])
        for field in ('art','leftArt','rightArt'):
            if field in pad:
                image(pad[field], True)
        geo = fields(s['geometry'], 'shape depthMm allKeys profile', 'geometry')
        depth=0 if geo.get('profile')=='factory' else 2
        number(geo['depthMm'], depth, depth, 'depthMm', True)
        check(geo['shape'] == 'rounded' and geo.get('profile', 'soft') in ('soft', 'typewriter', 'factory'), '几何参数无效')
        a = geo['allKeys']
        check(isinstance(a, list) and 0 < len(a) <= 128 and all(isinstance(v, str) and ID.fullmatch(v) for v in a)
              and len(a) == len(set(a)) and (not cn or set(a) == set(IDS)), '几何须无重复且覆盖全部物理键')
    else:
        check(not any(k in s for k in ('body','touchpad','geometry')), '2D 仅允许修改键面')
    if 'backlight' in s:
        b = fields(s['backlight'], 'mode color brightness periodMs decayMs zone', 'backlight')
        check(b['mode'] in MODES and b.get('zone','both') in ZONES, '灯效模式或区域无效')
        rgb(b['color'])
        number(b['brightness'], 0, 1, 'brightness')
        number(b.get('periodMs', 3200), 1600, 12000, 'periodMs', True)
        number(b.get('decayMs', 400), 100, 2000, 'decayMs', True)
    if 'padEffect' in s:
        e=fields(s['padEffect'],'mode color fadeMs','padEffect')
        check(e['mode'] in ('off','silk','stars'),'轨迹模式无效')
        if 'color' in e: rgb(e['color'])
        number(e.get('fadeMs',720),150,1800,'fadeMs',True)
    return s


def voice(s):
    """Match KeySound.defaultFor, including renamed derivatives."""
    if 'keySound' in s:
        return s['keySound']
    # Factory has no implicit audio on Smartype 0.9.1+. A new ID must not opt it in.
    if s.get('geometry',{}).get('profile')=='factory': return None
    base=s['id'].removesuffix('.custom')
    mark=s.get('style',{}).get('mark')
    if base=='folio' or s.get('geometry',{}).get('profile')=='typewriter': return 'typewriter'
    if base=='noel' or mark=='snow': return 'chime'
    if base=='volt' or mark=='bolt': return 'spark'
    if base=='aurora': return 'linear'
    if base=='stardust' or base.startswith('stardust.'): return 'crystal'
    if base=='plum.trio': return 'wood'
    if base=='pastel.mint.afterglow': return 'bubble'
    if mark=='ribbon': return 'typewriter'
    if mark=='orbit': return 'linear'
    return 'standard'


def configure(a,s):
    configure_sounds(a,s)
    if a.sound=='auto': s.pop('keySound', None)
    elif a.sound is not None: s['keySound']=a.sound
    if a.trail is not None or a.trail_color is not None or a.fade is not None:
        effect=s.setdefault('padEffect',dict(mode='stars',fadeMs=720))
        if a.trail is not None: effect['mode']=a.trail
        if a.fade is not None: effect['fadeMs']=a.fade
        if a.trail_color=='follow': effect.pop('color',None)
        elif a.trail_color is not None: effect['color']=rgb(a.trail_color)
    return validate(s)


def graphics():
    # Locate the bundled helper even under python -I.
    import runpy
    try:
        return runpy.run_path(str(HERE/'scripts/proof.py'))
    except ImportError as exc:
        raise ValueError('跨键裁切和预览需要 Pillow，请运行 python3 -m pip install "Pillow>=10"') from exc


def make(a):
    palms = dict(art=a.art, leftArt=a.left_art, rightArt=a.right_art)
    if any(palms.values()):
        check(a.type=='3D' and a.profile!='factory','掌托和触控板插画需要自定义 3D 轮廓')
    if a.mural:
        check(a.profile=='soft' and a.type=='3D','跨键插画需要 3D soft 轮廓')
    if a.mural or a.left_art or a.right_art:
        a.mark = a.mark or 'none'

    if a.profile=='factory':
        check(a.type=='3D' and not a.art and not a.only and not a.set and a.mark in (None,'none')
              and a.rim is None and a.font=='sans' and a.size==16, '系统默认外观不叠加贴图、单键颜色或装饰')
        check((a.keys,a.mods,a.accent,a.ink,a.deck,a.pad)==('#18334D','#162038','#1A6172','#F4FFFF','#0D1927','#15263D'),
              '需要自定配色时请使用 soft 轮廓')
        s = dict(schema=1, id=a.id, name=a.name, version=a.version, sku='CN', type='3D',
                 keys={}, semantic={}, style=dict(color='#D4D9DF'),body=dict(color='#393F49'),
                 touchpad=dict(color='#3D444F'),geometry=dict(shape='rounded',profile='factory',depthMm=0,allKeys=list(IDS)),
                 backlight=dict(mode=a.mode or 'off',color=a.color or '#D4D9DF',zone=a.zone,brightness=a.brightness,
                                periodMs=a.period,decayMs=a.decay),padEffect=dict(mode='off',fadeMs=720))
        if a.author: s['author']=a.author
        return configure(a,s)
    mods = {'Escape','Backspace','Tab','CapsLock','Enter','Power','Fn','Backquote','Minus','Equal','BracketLeft','BracketRight','Backslash','Quote','Semicolon','Comma','Period','Slash'}
    accents = {'Escape', 'Enter', 'Space', 'ArrowUp','ArrowDown','ArrowLeft','ArrowRight'}
    keys = {}
    for code in IDS:
        color = a.accent if code in accents else a.mods if code in mods or DYNAMIC.match(code) else a.keys
        keys[code] = {'backgroundColor': color}
    for region in a.set:
        names, sep, color = region.partition('=')
        for code in names.split(','):
            check(sep and code in keys, '检查 --set 物理键位 ' + code)
            keys[code]['backgroundColor'] = rgb(color)
    if a.only:
        subset=a.only.split(',')
        check(a.type=='2D' and all(code in keys for code in subset), '--only 需要 2D 和有效物理键')
        keys={code: value for code,value in keys.items() if code in subset}
    style=dict(color=a.ink, size=a.size, font=a.font, mark=a.mark or ('none' if a.type=='2D' else 'orbit'))
    if a.rim is not None or not a.only:
        style['rim'] = a.rim if a.rim is not None else '#529AA8'
    s = dict(schema=1, id=a.id, name=a.name, version=a.version, sku='CN', type=a.type, keys=keys,
             semantic={}, style=style,
             backlight=dict(mode=a.mode or ('off' if a.only else 'reactive'), color=a.color or '#65FAEA',
                            brightness=a.brightness, periodMs=a.period, decayMs=a.decay, zone=a.zone))
    if a.type == '3D':
        s.update(body=dict(color=a.deck), touchpad=dict(color=a.pad),
                 geometry=dict(shape='rounded', depthMm=2, profile=a.profile, allKeys=list(IDS)))
        for field,file in palms.items():
            if file:
                data = read(file)
                mime = 'jpeg' if data[:2] == b'\xff\xd8' else 'png'
                s['touchpad'][field] = 'data:image/' + mime + ';base64,' + base64.b64encode(data).decode('ascii')
        if a.mural:
            graphics()['slice_mural'](read(a.mural),LAYOUT['keys'],keys,a.legend)
    else:
        check(not a.art and a.profile == 'soft', '2D 不支持触控板图片或物理轮廓')
    if a.author:
        s['author'] = a.author
    return configure(a,s)


def tune(a):
    check(a.source.resolve()!=a.out.resolve(), '请另存，保留原文件')
    s=validate(parse(read(a.source)))
    check(s['sku'] in ('CN','DEMO78'), '当前仅支持修改 CN 布局的灯效、轨迹和键音')
    previous=voice(s)
    base=s.get('backlight', dict(mode='off', color='#82EFFF', brightness=0.8, zone='both',
                                 periodMs=3200, decayMs=400))
    for arg, key in [('mode','mode'),('color','color'),('zone','zone'),('brightness','brightness'),
                     ('period','periodMs'),('decay','decayMs')]:
        if getattr(a,arg) is not None:
            base[key]=getattr(a,arg)
            s['backlight']=base
    s['name']=a.name
    check(s['id']!=a.id, '请为副本提供新 ID')
    s['id']=a.id
    if a.sound is None and previous is not None and voice(s)!=previous: s['keySound']=previous
    return configure(a,s)


def write_skin(s, path):
    payload = json.dumps(s, ensure_ascii=False, indent=2, allow_nan=False).encode('utf-8') + b'\n'
    check(len(payload) <= MAX_SIZE and path.name.endswith('.skin.json'), '需要 .skin.json 文件且不超过 20 MiB')
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as file:
        temp = Path(file.name)
        file.write(payload)
    try:
        validate(parse(read(temp)))
        temp.chmod(0o644)
        os.replace(temp, path)
    finally:
        temp.unlink(missing_ok=True)


def main():
    p = argparse.ArgumentParser(description='Smartype 中规 78 键皮肤制作工具')
    sub = p.add_subparsers(dest='cmd',required=True)
    sub.add_parser('check').add_argument('files',type=Path,nargs='+')
    sub.add_parser('keys')
    preview = sub.add_parser('preview',help='按 CN 真尺寸比例绘制静态 PNG（需要 Pillow）')
    preview.add_argument('source',type=Path)
    preview.add_argument('--out',type=Path,required=True)
    preview.add_argument('--mac',action='store_true')
    preview.add_argument('--f2',choices=('Screenshot','AI','Volume'),default='Screenshot')
    preview.add_argument('--font-file',type=Path,help='本地中文字体文件')
    c = sub.add_parser('create')
    c.add_argument('--left-art',type=Path,help='左掌托 PNG/JPEG')
    c.add_argument('--right-art',type=Path,help='右掌托 PNG/JPEG')
    c.add_argument('--mural',type=Path,help='整块键盘透明 PNG，273.184 × 121.918 mm，自动按物理键裁切')
    c.add_argument('--legend',choices=('center','corner'),default='corner',help='跨键插画上的印字位置')
    t = sub.add_parser('tune',help='保留图案和键面，调整已有皮肤的背光、轨迹或键音')
    t.add_argument('source',type=Path)
    for cmd in (c,t):
        for flag in ('id','name'):
            cmd.add_argument('--'+flag,required=True)
        cmd.add_argument('--out',type=Path,required=True)
        cmd.add_argument('--sound',choices=(*SOUNDS,'auto'),help='内置音色，auto 移除自定义录音和指定音色，factory 在 0.9.1 起默认静音')
        cmd.add_argument('--normal',type=Path,action='append',default=[],metavar='FILE',
                         help='重复 1–8 次，设置普通键随机音效。支持 PCM16 WAV，压缩格式需 FFmpeg')
        cmd.add_argument('--bind',action='append',default=[],metavar='Space=FILE',help='指定单个物理键音效，可重复')
        cmd.add_argument('--unbind',action='append',default=[],choices=IDS,metavar='CODE',help='解除绑定，恢复随机播放')
        cmd.add_argument('--trail',choices=('off','silk','stars'),help='触控板光迹')
        cmd.add_argument('--trail-color',help='轨迹 #RRGGBB，follow 跟随背光')
        cmd.add_argument('--fade',type=int,help='轨迹消退毫秒数 150–1800')
    c.add_argument('--author')
    c.add_argument('--size',type=int,default=16,help='常规字符大小 10–24')
    t.add_argument('--mode',choices=MODES)
    t.add_argument('--color')
    t.add_argument('--zone',choices=ZONES)
    t.add_argument('--brightness',type=float)
    t.add_argument('--period',type=int)
    t.add_argument('--decay',type=int)
    for flag, default in dict(keys='#18334D', mods='#162038', accent='#1A6172', ink='#F4FFFF',
                              rim=None, deck='#0D1927', pad='#15263D', color=None,version='1.0').items():
        c.add_argument('--'+flag,default=default)
    for flag, allowed, default in [('type',('2D','3D'),'3D'),('profile',('soft','typewriter','factory'),'soft'),
                                   ('mode',MODES,None),('zone',ZONES,'both'),('mark',MARKS,None),
                                   ('font',('sans','serif','mono'),'sans')]:
        c.add_argument('--'+flag,choices=allowed,default=default)
    c.add_argument('--art',type=Path,help='触控板静态 PNG 或 JPEG')
    c.add_argument('--only',metavar='Escape,Enter,Space',help='仅输出列出的 2D 键位')
    c.add_argument('--set',action='append',default=[],metavar='KeyA,KeyB=#RRGGBB')
    c.add_argument('--brightness',type=float,default=0.8)
    c.add_argument('--period',type=int,default=3200)
    c.add_argument('--decay',type=int,default=400)
    a = p.parse_args()
    if a.cmd == 'keys':
        print(' '.join(IDS))
        return
    if a.cmd == 'preview':
        skin=validate(parse(read(a.source)))
        check(skin['sku'] in ('CN','DEMO78'), '只支持 CN 模板')
        check(a.out.suffix.lower()=='.png' and a.out.resolve()!=a.source.resolve(),'预览请另存为 PNG')
        graphics()['preview'](skin,LAYOUT['keys'],a)
        print('OK  CN 78 键静态预览（字体、原厂印字和内置装饰近似，未模拟光效）',a.out)
        return
    if a.cmd in ('create','tune'):
        write_skin(tune(a) if a.cmd == 'tune' else make(a), a.out)
        a.files = [a.out]
    for path in a.files:
        s = validate(parse(read(path)))
        info = {'CN': '可在 CN 预览','DEMO78':'旧版 2D，可在 CN 预览'}.get(s['sku'],'仅入库，不适配 CN')
        sound = voice(s) or '静音（0.9.1+）'
        if 'customSounds' in s:
            bank=s['customSounds']
            sound=f"自定义 · 普通 {len(bank['normal'])} · 单键 {len(bank.get('bindings',{}))}"
        detail = '原厂 78 键' if s.get('geometry',{}).get('profile')=='factory' else f"{len(s['keys'])} 个键位规则"
        print(f"OK  {s['name']}  {s['type']}  {detail}  键音 {sound}  {info}  {path}")


if __name__ == '__main__':
    try:
        main()
    except (KeyError, TypeError, ValueError, OSError, RecursionError, struct.error, OverflowError) as exc:
        sys.exit('校验失败 · ' + str(exc)[:200])
