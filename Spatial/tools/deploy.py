#!/usr/bin/env python3
"""Install the matching Smartype debug APK. No implicit emulator, downgrade or permission grant."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / 'app/build/outputs/apk/debug/app-debug.apk'
METADATA = APK.with_name('output-metadata.json')
VALIDATOR = ROOT / 'creator/smartype-skin/scripts/skin.py'
PACKAGE = 'com.smartype.skinlab'
INBOX = '/sdcard/Android/data/' + PACKAGE + '/files/inbox'
os.environ['PATH'] = os.environ.get('PATH', '') + ':/opt/homebrew/bin:/usr/local/bin'
CLI = shutil.which('pico-cli')
AUDIO = {'.wav','.mp3','.m4a','.flac','.ogg','.oga','.opus','.aac'}


def require(flag, message):
    if not flag:
        raise RuntimeError(message)


def digest(file):
    result = hashlib.sha256()
    with file.open('rb') as data:
        for chunk in iter(lambda: data.read(262144), b''):
            result.update(chunk)
    return result.hexdigest()


def cli(*args, timeout=90):
    cmd = [CLI, *map(str, args)]
    result = subprocess.run(cmd, text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout)
    require(not result.returncode, result.stderr.strip() or result.stdout.strip() or 'PICO CLI 执行失败')
    return result.stdout.strip()


def shell(device, command):
    return cli('shell', '--device', device, command)


def target(serial, emulator):
    inventory = json.loads(cli('device', 'list', '--format', 'json'))['devices']
    connected = [d for d in inventory if d['state']=='device' and (not serial or serial==d['id'])]
    eligible = []
    for item in connected:
        device = item['id']
        if item.get('type') == 'emulator' and not emulator:
            continue
        info = json.loads(cli('device', 'info', '--device', device, '--format', 'json'))
        model = ' '.join(str(info.get(k,'')) for k in ('device','product','model')).lower()
        qemu = shell(device, 'getprop ro.kernel.qemu')
        simulated = item.get('type')=='emulator' or 'emulator' in model or qemu=='1'
        if simulated != emulator:
            continue
        brand = shell(device,'getprop ro.product.brand').lower()
        if 'pico' not in brand and 'pico' not in model:
            continue
        eligible.append((device, info))
    if not eligible:
        waiting = [d['id']+' ('+d['state']+')' for d in inventory if d['state']!='device']
        detail = ' 待授权或离线设备 ' + ', '.join(waiting) if waiting else ''
        raise RuntimeError(('未找到匹配的 PICO 模拟器。' if emulator else
            '未找到已授权的 PICO 真机。请用数据线连接头显、打开 USB 调试，并在头显中允许这台电脑。模拟器已排除。')+detail)
    require(len(eligible)==1, '连接了多台目标，请加 --device 指定一台。候选设备 '+', '.join(k for k,_ in eligible))
    device, info = eligible[0]
    require(int(info.get('sdk') or shell(device,'getprop ro.build.version.sdk')) >= 35, '此实验包需要 Android API 35 或以上')
    require('arm64-v8a' in (info.get('abi') or shell(device,'getprop ro.product.cpu.abilist')), '此实验包仅含 arm64-v8a 库')
    print(('模拟器 ' if emulator else '真机 ') + device, info.get('model',''), 'API', info['sdk'], flush=True)
    return device


def installed_digest(device):
    result = shell(device, 'pm path '+PACKAGE+' || true')
    for line in result.splitlines():
        if line.startswith('package:') and line.endswith('/base.apk'):
            path = line[len('package:'):]
            checksum = shell(device, 'sha256sum '+shlex.quote(path)).split()
            require(checksum and re.fullmatch('[0-9a-f]{64}',checksum[0]), '无法验证设备上的应用文件')
            return checksum[0]
    return None


def main():
    parser = argparse.ArgumentParser(description='安装或启动 Smartype，并可选择把本地皮肤或键音发送到应用收件箱')
    parser.add_argument('--device',help='指定 PICO 设备 ID，多台真机连接时使用')
    parser.add_argument('--emulator',action='store_true',help='仅开发检查时显式选择模拟器')
    parser.add_argument('--check',action='store_true',help='只检查应用文件和设备，不安装或发送')
    parser.add_argument('files', nargs='*',type=Path,help='可选的 .skin.json 或 WAV、MP3、M4A、FLAC、OGG 短键音文件')
    args = parser.parse_args()
    require(CLI, '未在本机找到 pico-cli，请使用已配置好 PICO SDK 的开发电脑。')
    require(APK.is_file() and METADATA.is_file(), '找不到已构建的 APK，请按 README 构建 assembleDebug。')
    meta = json.loads(METADATA.read_text(encoding='utf-8'))
    require(meta['applicationId']==PACKAGE and meta['elements'][0]['outputFile']==APK.name, '应用包与工程不匹配')
    expected = digest(APK)
    for file in args.files:
        require(file.is_file(), '找不到本地文件 '+file.name)
        if file.name.endswith('.skin.json'):
            subprocess.run([sys.executable,'-B',str(VALIDATOR),'check',str(file.resolve())],check=True)
        else:
            require(file.suffix.lower() in AUDIO,'请提供 .skin.json 或 WAV、MP3、M4A、FLAC、OGG 短键音')
            require(0<file.stat().st_size<=4*1024*1024,'每段音效须非空且不超过 4 MiB，具体时长和格式由应用解码时检查')
    device = target(args.device,args.emulator)
    present = installed_digest(device)
    print('Smartype',meta['elements'][0]['versionName'], '·', '设备已有相同版本' if present==expected else '准备安装', flush=True)
    if args.check:
        return
    if present!=expected:
        print(cli('app','install',APK,'--device',device,'--replace',timeout=180), flush=True)
    require(installed_digest(device)==expected, '已安装文件与本地 APK 不一致，已停止启动')
    print('APK SHA-256 一致',expected,flush=True)
    if args.files:
        shell(device,'mkdir -p '+INBOX)
    for path in args.files:
        suffix = '.skin.json' if path.name.endswith('.skin.json') else path.suffix.lower()
        name = re.sub(r'[^A-Za-z0-9_.-]','_',path.name[:-len(suffix)])[:36].strip('_.-')
        if not name:
            name='Skin' if suffix=='.skin.json' else 'Sound'
        sha = digest(path)
        remote = f'{INBOX}/{name}-{sha[:10]}{suffix}'
        existing = shell(device, 'if [ -f '+remote+' ]; then sha256sum '+remote+'; fi')
        if existing:
            require(existing.split()[0]==sha, '收件箱已存在不同内容的同名文件，未覆盖')
        else:
            cli('files','push',path.resolve(),remote,'--device',device)
        require(shell(device,'sha256sum '+remote).split()[0]==sha,'传输校验失败')
        print('已送达收件箱',remote.rsplit('/',1)[1],flush=True)
    print(cli('app','launch',PACKAGE,'--activity','.platform.LaunchActivity','--device',device),flush=True)
    time.sleep(2)
    require(re.search(r'\d+',shell(device,'pidof '+PACKAGE+' || true')),'启动后未找到应用进程，请检查 PICO 系统兼容性')
    print('应用已启动。'+('皮肤从「收件箱」导入，音频从「自定义键音」的收件箱选取。' if args.files else '已内置官方默认和四款主题，官方默认初始静音。')+
          '先试「空间预览」，连接官方键盘后可在头显内授权贴合。')


if __name__ == '__main__':
    try:
        main()
    except (RuntimeError, OSError, KeyError, ValueError, IndexError, subprocess.SubprocessError) as e:
        sys.exit('Smartype · '+str(e))
