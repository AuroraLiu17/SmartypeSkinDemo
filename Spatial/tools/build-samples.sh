#!/bin/bash
# Run from the Spatial directory. Art is embedded, so regeneration needs no network.
set -euo pipefail
tool=creator/smartype-skin/scripts/skin.py
samples=app/src/main/assets/skins
mkdir -p "$samples" app/build/skin-art
python3 - <<'PY'
from pathlib import Path
import json, base64
for name,key in [('Pikachu','volt.png'),('Noel','noel.jpg'),('Folio','folio.jpg')]:
    dst=Path('app/build/skin-art')/key
    if not dst.exists():
        data=json.loads(Path('app/src/main/assets/skins',name+'.skin.json').read_text())
        dst.write_bytes(base64.b64decode(data['touchpad']['art'].split(',')[1]))
PY
python3 "$tool" create --name '皮卡丘 · 十万伏特' --id volt --mark bolt \
  --art app/build/skin-art/volt.png \
  --keys '#FFE570' --mods '#FFB92E' --accent '#FF7640' --ink '#341D15' --rim '#D68A20' \
  --deck '#58321D' --pad '#FFD334' --mode reactive --zone edge --brightness 1 --color '#FFF18B' --decay 520 \
  --set 'Space,Tab,CapsLock,ShiftLeft,ShiftRight=#FFCC2D' --set 'KeyF,KeyJ=#FF8862' \
  --set 'F1,F12,Power,Fn,ControlLeft,ControlRight,AltLeft,AltRight,MetaLeft=#FFEDAC' \
  --out "$samples/Pikachu.skin.json"
python3 "$tool" create --name '圣诞 · 初雪小屋' --id noel --mark snow --art app/build/skin-art/noel.jpg \
  --keys '#1F5547' --mods '#123B34' --accent '#AD2831' --ink '#FFF0C8' --rim '#B7904C' \
  --deck '#092D29' --pad '#133A31' --mode breathe --brightness .55 --period 4200 --zone both --color '#FFBC52' \
  --set 'Digit1,Digit2,Digit3,Digit4,Digit5,Digit6,Digit7,Digit8,Digit9,Digit0=#793032' \
  --set 'F2,F5,F8,F11,KeyF,KeyJ=#38695B' --out "$samples/Noel.skin.json"
python3 "$tool" create --name '复古打字机 · 墨绿黄铜' --id folio --mark ribbon --art app/build/skin-art/folio.jpg \
  --keys '#173737' --mods '#142728' --accent '#872F2C' --ink '#FFE8B6' --rim '#D7AF68' \
  --deck '#102D2A' --pad '#072326' --profile typewriter --font serif \
  --mode steady --zone legend --color '#FFA94C' --brightness .28 --set 'Space=#3B372E' \
  --out "$samples/Folio.skin.json"
python3 "$tool" create --name '极光 · 键下微光' --id aurora --mark orbit --font mono \
  --keys '#15233D' --mods '#1F2140' --accent '#344581' --ink '#B6D5FE' --rim '#334163' \
  --deck '#091128' --pad '#121935' --mode reactive --brightness 1 --period 3200 --decay 760 --zone both --color '#36E4FF' \
  --set 'KeyW,KeyA,KeyS,KeyD=#20516B' --out "$samples/Aurora.skin.json"
python3 "$tool" create --name '紫夜三键' --id plum.trio --type 2D --only Escape,Space,Enter \
  --accent '#3B1B5E' --ink '#F4FFFF' --mode off --out examples/PlumTrio.skin.json
python3 "$tool" tune ../CN-demo/Pastel.skin.json --name '薄荷余辉' --id pastel.mint.afterglow \
  --color '#35DDF5' --mode reactive --zone edge --brightness .78 --decay 680 --out examples/MintAfterglow.skin.json
python3 "$tool" create --id stardust --name '星尘 · 流星雨' --mark orbit --font mono \
  --keys '#201B40' --mods '#252652' --accent '#633272' --ink '#F8EAFF' --rim '#8270AA' \
  --deck '#0F102F' --pad '#100E2D' --mode reactive --brightness .92 --zone both --color '#FF75BF' --decay 620 \
  --trail stars --trail-color '#57E7FF' --fade 1200 --set 'KeyF,KeyJ=#2B4663' --out examples/Stardust.skin.json
python3 "$tool" check "$samples"/*.skin.json examples/*.skin.json ../CN-demo/*.skin.json ../*.skin.json
