---
name: smartype-skin
description: "为 Smartype / PICO Spatial 中规 78 键实验应用制作、修改和校验 .skin.json。支持原厂深灰、跨键插画裁切、独立左右掌托、PNG 静态预览、主题贴图、彩色背光、触控板轨迹、内置键音，以及导入录音后随机播放与物理键独立绑定。适用于交付皮肤和创作提示词。"
---

# Smartype 键盘皮肤

把用户的主题做成可以实际导入的文件。基础命令只需 Python 3.9+ 和本技能目录。跨键裁切和静态预览另需 Pillow 10+，可用 python3 -m pip install "Pillow>=10" 安装。`scripts/skin.py` 会读取随附的 `assets/layout.json`，不依赖工作区或网络。

## 选择工作方式

- 新建主题时确定主键、功能键、强调键、字符、外圈、机身和掌托的颜色。字符与底色保持明显对比，优先用 Space、Enter、Esc 和少数定位键表达主题。没有指定时使用 CN 3D、圆角键、默认文字、按键点亮。
- 修改已有文件时先运行 `check`。只改键音、灯光或触控板轨迹时用 `tune`，保留原图和动态语义。其他局部改动用 JSON 解析后准确修改请求的字段，保留其余值。默认给衍生稿新 ID，并另存为目标文件。用户明确要更新原有作品时，先校验再原子替换。
- 用户仅要灵感或文生图提示词时读 [可复制的示例](references/prompts.md)。需要逐键 PNG、动态标识、亮度范围、图片预算或排查错误时读 [字段说明](references/format.md)。
- 先确定插画的位置。跨键插画用 `--mural`，左、右掌托分别用 `--left-art`、`--right-art`。仅在触控板中心要插画时使用 `--art`。保留素色触控区时省略 `--art` 并设置 `--mark none`。掌托图案不能移到空格键。无画图工具时使用内置图案或纯色并告知选择。不要在 JSON 中编造 Base64、脚本、外链或新模型。

## 跨键构图与验收

- Smartype 0.10.0 起支持掌托分区和角落印字。以 `assets/layout.json` 的物理中心、宽深为准。用一张 273.184 × 121.918 mm 等比例的透明 PNG（例如 3278 × 1463 px）画整幅键区插画，左上角为原点，不含下半掌托。只画印花，保留空白透明。不要画键框、字符、阴影和背光。
- 根据[坐标换算](references/format.md)先对齐中轴再画。眼睛、耳尖、鼻尖等细节避开键缝、圆角、左上字符区及 F/J 定位线。胡须等长线可跨键，注意键缝处的延伸方向。左右掌托各画一张 52:100 的透明 PNG，中心触控区单独控制。
- 最终文件必须先 `check`。视觉创作还要运行 `preview`、打开 PNG 看完整键盘和局部图案，检查中轴、断点、文字、左右掌托和触控区。需要时调整整图后重新裁切，直到通过。不可用自行排版的概念图替代 JSON 回读。说明离线图的近似范围，有应用原生图时优先用原生图。未运行的验证说明原因。

```bash
python3 scripts/skin.py create --id ink.cat --name '猫咪' --mural face.png --left-art left.png --right-art right.png --mark none --keys '#0B0D13' --mods '#131620' --accent '#1B202B' --deck '#191E28' --pad '#191E28' --zone edge --out Cat.skin.json
python3 scripts/skin.py check Cat.skin.json
python3 scripts/skin.py preview Cat.skin.json --out Cat.png
python3 scripts/skin.py preview Cat.skin.json --mac --f2 AI --out Cat-Mac.png
```

## 生成和验证

下列命令在本技能目录运行。将 `OUT` 指向用户工作区的绝对路径，路径含空格时保留引号。以 `keys` 输出为准，不猜物理键名。

```bash
python3 scripts/skin.py keys
OUT="$PWD/Moon.skin.json"
python3 scripts/skin.py create --id moon.ink --name '月下潮汐' \
  --keys '#13263F' --mods '#1C3456' --accent '#156173' --ink '#EFF8FF' \
  --deck '#081726' --pad '#102337' --rim '#466D87' --mark orbit \
  --set 'KeyF,KeyJ=#254E68' --mode reactive --zone both \
  --color '#48E5F1' --brightness .85 --decay 650 \
  --trail stars --trail-color follow --fade 720 --out "$OUT"
python3 scripts/skin.py check "$OUT"
```

用 `tune` 调键音、灯光或轨迹时，把输入和输出文件分开。工具保留原音色，必要时会把因 ID 改动而失去的默认音色写成 `keySound`。首次指定背光或轨迹参数时，工具会补齐该组参数的默认值。

```bash
python3 scripts/skin.py tune "$OUT" --id moon.warm --name '月下潮汐 · 暖灯' \
  --mode breathe --color '#FFB65E' --zone edge --period 4200 --brightness .55 \
  --out "$PWD/MoonWarm.skin.json"
python3 scripts/skin.py check "$PWD/MoonWarm.skin.json"
```

## 官方默认与自定义键音

Smartype 0.9.1 起，原厂深灰 `--profile factory` 保留中规 78 键的键型和印字，默认静音，不加按键配色、背光或触控板特效。只需原厂外观时运行第一条，省略 `keySound` 和 `customSounds`。用户明确要原厂键音时加 `--sound standard`。若需要把带声的原厂外观改回静音，用 `tune --sound auto` 清除指定音色和自定义录音。要给已有的 2D 或 3D 皮肤换录音，在第二条中改用该皮肤作输入。

```bash
python3 scripts/skin.py create --profile factory --id cn.factory --name '官方默认 · 深灰' --out Factory.skin.json
python3 scripts/skin.py tune Factory.skin.json --id my.voice --name '自己的键音' \
  --normal tap1.wav --normal tap2.wav --bind Space=space.wav --bind Enter=enter.wav \
  --out MyVoice.skin.json
python3 scripts/skin.py check MyVoice.skin.json
```

- 用实际的本地素材。普通键音用 `--normal` 指定 1–8 次，未绑定的键每次按下随机选一段。每个 `--bind 物理键=文件` 只绑定一个键，优先于普通键音，例子里的空格和回车可换成其他物理键。单独解除用 `--unbind Enter`。
- 新的 `--normal` 会整组替换普通键音，保留未提及的单键绑定。选择 `--sound` 会移除自定义录音。单段最长 3 秒，整套转成 WAV 后最多 4 MiB。16 位 PCM WAV 可直接用，压缩格式需本机 FFmpeg。详见[音效规格](references/format.md)。
- 试听时确认同一字母的随机变化、绑定键的优先级和解除后的回退。用户希望使用自己的录音但未提供文件时，先交付可用的外观，说明在「自定义键音」中如何导入。不要冒用内置采样或示例音频作为用户录音。

## 选择内置键音

应用 0.8 起可选主题键音。0.8.1 起，`typewriter` 对应《窗边打字间》原版击字、空格和回车，抬键无附加声。省略 `--sound` 时，`factory` 默认静音，其他新建皮肤由主题和造型匹配音色，改稿保留原声。为新主题指定听感时，选 `typewriter` 字锤、`chime` 雪铃、`linear` 静轴、`crystal` 星晶、`spark` 电弧、`bubble` 水滴、`wood` 木音或 `standard` 原厂。用 `--sound auto` 去掉指定音色。0.7 及更早版本不识别 `keySound`。内置音色只写标识。自定义录音由工具嵌入，不能引用外部地址、脚本或麦克风权限。

```bash
python3 scripts/skin.py tune "$OUT" --id moon.chime --name '月下潮汐 · 雪铃' \
  --sound chime --out "$PWD/MoonChime.skin.json"
python3 scripts/skin.py check "$PWD/MoonChime.skin.json"
```

在共享窗口点「自定义键音」，或在 Full Space 点「皮肤库 → 键位 → 选键音」。选择音色后试打字母、空格和回车。要用录音时选「我的录音」或导入。每款皮肤单独保存键音设置，导出前确认当前音源，切换到内置音色时不会把之前的私人录音附进文件。交付时说明音色和最低应用版本。

## 调整触控板轨迹和灯色

- 0.7 支持 `--trail stars` 星尘、`--trail silk` 流光和 `--trail off` 关闭。用 `--fade 1200` 调拖尾消退时间，范围 150 至 1800 毫秒。`--trail-color follow` 跟随背光色，独立颜色用 `--trail-color '#57E7FF'`。按键灯色用 `--color '#FF75BF'`，这是一整套灯色，每个键独立响应。
- 更新已有皮肤时只调整轨迹，可用下面的命令。若用户还要在旧版应用中导入，给旧版用的文件应省略整个 `padEffect` 字段。

```bash
python3 scripts/skin.py tune "$OUT" --id moon.stars --name '月下潮汐 · 星尘' \
  --trail stars --trail-color '#57E7FF' --fade 1200 --out "$PWD/MoonStars.skin.json"
python3 scripts/skin.py check "$PWD/MoonStars.skin.json"
```

- 在 Full Space 打开「皮肤库 → 收件箱」选文件，在「背光」或「轨迹」选色块，点色号调 RGB。先用「试打」「试画」预览，再「应用皮肤」。试画按预设路线播放。跟手需要贴合真机后由本人选择「手指跟随」并确认手部权限，或在支持绝对触点时使用「触控绘制」。皮肤可带外观和声音，不能开启输入权限。
- 「手指跟随」用追踪的指尖估计触碰。「触控绘制」会暂时接管光标，按 Esc 可恢复。不得把试画、光学估计和硬件触点混为一谈。

## 检查明暗

- 首先关背光，用「空间预览 → 环境 → 原色」查看未受场景光照调制的印刷色。再切换「柔光」「受光」，比较弱光、自然、补光。暗处小字看不清时先改善键面与字色的反差。亮色印花上优先选择键缘背光。
- 机身、掌托和键面颜色、灯效、轨迹样式和可选的内置音色名或自定义键音属于皮肤文件。原色、柔光、受光、布光、沉浸度和位置微调属于应用的观察设置，不会导出。不要给皮肤 JSON 添加材质、沉浸度、物理位姿或着色器字段。
- 字符、图标和饰纹会由应用汇入一张键面图集，发光区域单独绘制。尽量用 `backgroundColor`、`style` 和动态语义，让应用绘制文字。完整键面用于文字和画面不可分离的设计。

## 交付前检查

1. 对每份最终文件运行 `check`，修复错误再交付。只报告实际跑过的测试。Python 检查和头显导入是两项验证。使用 Pillow 时会额外解码图片，设备端仍会独立校验。
2. 检查字符可读性、键位数量、3D 全覆盖和灯效时序。完整键面或自制图标没有独立字符遮罩，优先用 `edge`。检查关灯时仍能看清文字。若用户要求的效果超出当前能力，明确说明，提供最接近的可导入版本。
3. 给出实际 `.skin.json` 文件链接、简短的效果说明和复用提示词。告诉用户在 Smartype 选择「导入皮肤」，点「试打灯效」或「空间预览」，确认后点「应用皮肤」。蓝牙或 USB 键盘可在应用获得焦点并收到按键事件时试打。真机空间贴合另需受支持的官方键盘与授权。
4. 当前面向中规 78 键实验模板。虚拟灯效只发生在应用的渲染层，无法改变实体键盘灯光或其他应用的输入。
