# Smartype 实验皮肤格式

`schema = 1`。单文件 UTF-8 JSON，扩展名 `.skin.json`，不超过 20 MiB。内容只包含数据，图片和自定义键音内嵌。应用自行管理渲染、语义替换、音效和按压反馈。原 CN 网页能读取基础字段。触控板插画、圆键轮廓、字体、虚拟背光和触控板轨迹属于 Spatial 实验扩展。

根对象支持 `schema`、`id`、`name`、`version`、`author`、`sku`、`type`、`keys`、`semantic`、`style`、`body`、`touchpad`、`geometry`、`backlight`、`padEffect`、`keySound` 和 `customSounds`。`factory` 轮廓和 `customSounds` 需要 Smartype 0.9 或更高版本。

## 分区贴图与跨键裁切（Smartype 0.10.0）

- 3D 的 `touchpad.leftArt`、`touchpad.rightArt` 和 `touchpad.art` 均可单独省略，分别对应 `--left-art`、`--right-art` 和 `--art`。三处共用下文的触控板格式和全包解码预算。掌托图等比居中、不镜像、按透明度叠加，左右各有 52 × 100 mm 可绘制范围，中心距离触控区中线 92 mm。只替代该侧内置装饰。中央触控区独立，纯色时用 `--mark none`，省略 `--art`。
- 键位规则新增可选 `legend`，值为 `center`（默认）或 `corner`（左上角加描边）。对由应用绘制字符的普通圆角键生效。原厂印字、圆形打字机、图标和完整键面保留原布局。动态键仍按当前语义切换。旧客户端不认识新增字段，兼容时删除两个侧图字段和逐键 legend。
- `create --mural` 只用于 3D soft。输入透明 PNG 整图，宽高比容差 0.5%，最多 2000 万像素，文件不超过 20 MiB。以毫米计，中心坐标为 `(1000*top[0]+136.592, 1000*top[2]+127.110)`，半宽和半高分别为 `500*size[0]` 和 `500*size[1]`。再分别乘以图片宽/273.184 和高/121.918。跳过全透明键，输出逐键 `background`，默认带 `legend: corner`，可传 `--legend center` 保持居中。常规印字大小 `--size` 范围 10 至 24。原图不打包。
- `preview INPUT.skin.json --out proof.png [--mac] [--f2 Screenshot|AI|Volume] [--font-file 字体路径]` 按实际 CN 模板、应用掌托尺寸和语义优先级回读，输出 1536 像素宽的静态正视图。推荐使用含中文字符的字体。字体、原厂复合印字、内置装饰与边框近似，灯效、动态轨迹和空间光照须在应用内验证。跨键裁切和离线预览需要 Pillow 10+。

## 最小可导入示例

```json
{
  "schema": 1,
  "id": "night.space",
  "name": "午夜空格",
  "version": "1.0",
  "sku": "CN",
  "type": "2D",
  "keys": { "Space": { "backgroundColor": "#203454" } },
  "semantic": {},
  "style": { "color": "#ECFAFF", "size": 16 },
  "backlight": {
    "mode": "reactive",
    "color": "#36E4FF",
    "brightness": 0.85,
    "zone": "both",
    "decayMs": 650
  }
}
```

此处只改空格的底色，灯效参数全键盘共用。按键模式按物理键单独点亮。

## 命令与参数

`python3 scripts/skin.py create --help`、`tune --help` 和 `keys` 可查看完整选项。所有颜色用带引号的 `'#RRGGBB'`。

| 目的 | 参数及取值 |
|---|---|
| 生成 | `create --id demo.night --name '夜色' --out Night.skin.json`，可选 `--author` 和 `--version` |
| 基本配色 | `--keys` 主键，`--mods` 修饰与符号，`--accent` Esc、回车、空格和方向键，`--ink` 字色，`--rim` 外圈 |
| 逐键调整 | 可多次指定 `--set 'KeyF,KeyJ=#3F6A72'`，后写的颜色优先 |
| 局部皮肤 | `--type 2D --only Escape,Space,Enter --mark none --mode off`，用 `--accent` 改这三个键 |
| 整机 | `--type 3D`，`--deck` 机身，`--pad` 掌托，`--art` 本地 PNG 或 JPEG，`--profile soft` 或 `typewriter` |
| 原厂外观 | `create --profile factory` 输出中规深灰、印字和原厂轮廓，默认关闭背光和轨迹，无逐键覆盖色，0.9.1 起默认静音 |
| 自定义录音 | 每段普通键音用 `--normal tap.wav`，单键用 `--bind Space=space.wav`，解除用 `--unbind Space` |
| 字体与装饰 | `--font sans / serif / mono`，`--mark none / bolt / snow / ribbon / orbit`。装饰出现在空格、掌托等模板位置 |
| 改灯 | `tune 原.skin.json --id demo.lit --name '新版本' --mode reactive --out 新.skin.json`，保留原有非灯效资源 |
| 校验 | `python3 scripts/skin.py check 文件1.skin.json 文件2.skin.json`。失败返回非零状态 |
| 查询模板 | `python3 scripts/skin.py keys`，输出当前模板接受的 78 个物理键名 |

## 背光

| JSON 字段 | 命令 | 规则 |
|---|---|---|
| `mode` | `--mode` | `off` 关闭，`steady` 常亮，`breathe` 呼吸，`reactive` 按住保持、松开衰减 |
| `color` | `--color` | 灯色，独立于键帽颜色与字色 |
| `brightness` | `--brightness` | 0 到 1，含两端。低于 1 可减轻高亮字面的过曝 |
| `zone` | `--zone` | `legend` 字面、`edge` 键缘、`both` 两者。默认两者 |
| `periodMs` | `--period` | 呼吸周期 1600 至 12000 毫秒，整数，默认 3200 |
| `decayMs` | `--decay` | 释放衰减 100 至 2000 毫秒，整数。应用省略时默认 400 |

没有 `backlight` 时默认关闭。包含该对象时必填模式、颜色、亮度。按键模式从按下到松手保持设定亮度，释放后按 `亮度 × (1 − 已过时间 / 衰减时长)²` 淡出，到时归零。呼吸模式在峰值的 16% 和 100% 之间平滑变化。失焦、失追或换肤清空按键状态。全图键面和自制图标没有独立字形，设为字面时回退到内圈。无自定义脚本、着色器或设备灯控。

## 按键音效

0.8 起，2D 和 3D 可在根对象添加字符串 `"keySound": "chime"`。也可在 `create` 或 `tune` 时使用 `--sound chime`。只支持下列小写标识。`keySound` 中不能写 `auto`、URL、路径、音频、音量或脚本。

| 标识 | 键音 | 示例 |
|---|---|---|
| `standard` | 原厂按下与松开 | 用户明确需要原厂键音时指定 |
| `typewriter` | 《窗边打字间》原版击字、走格、分段纸车和行末铃 | 复古打字机 |
| `chime` | 轻敲与雪铃余音 | 圣诞小屋 |
| `linear` | 低沉短促的静轴 | 极光 |
| `crystal` | 清亮的玻璃敲击声 | 星尘 |
| `spark` | 短促电弧 | 十万伏特 |
| `bubble` | 水滴弹跳 | 薄荷余辉 |
| `wood` | 木块轻敲 | 紫夜三键 |

0.8.1 中的 `typewriter` 直接使用《窗边打字间》Swan 1.10.18 正式版的机械录音。四条击字录音相邻不重复，松手无附加声音，空格独立走格。按下回车时按已走格数安排拨杆、送纸、滑轨和止挡。默认 44 格，第 37 格有行末铃。轨迹、背光、输入映射不受音色选择影响。

0.9.1 起，`factory` 轮廓在 `keySound` 和 `customSounds` 都省略时静音，指定 `standard` 会启用原厂键音。其他轮廓省略音色时按主题 ID、键帽形状和装饰选择。原始七个样例保持兼容。应用会分别记住每款皮肤的键音开关和所选音色。`tune` 改 ID 时会保留旧音色，必要时补写 `keySound`。需兼容 0.7 时，用 `--sound auto` 省略该字段。0.6 另须移除 `padEffect`。

### 用户导入的键音

0.9 新增可选的根对象 `customSounds`，适用于 2D 和 3D。省略时使用 `keySound` 或主题默认声。两者同时存在时，先用自定义音效，恢复内置后才用原有的音色和松键逻辑。

| 字段 | 类型与行为 |
|---|---|
| `customSounds.normal` | 必填数组，1–8 段。每次新的按下事件从数组等概率选一段，允许连续抽到同一段。仅一段时固定播放 |
| `customSounds.bindings` | 可选对象，键为 `keys` 命令列出的物理 ID，每键一段，例如 `Space`、`Enter`、`Backspace`、`KeyX`。绑定优先，删除该项即回退到普通音效 |

- 每段是以 `data:audio/wav;base64,` 开头的字符串，后接完整 PCM 16 位小端 RIFF/WAVE。单声道或双声道，8–48 kHz，最长 3 秒。以实际采样数和声道数校验。整套 WAV 字节数合计最多 4 MiB，多处引用同一段按出现次数计入。播放时按内容去重并预加载。最终 JSON 仍受 20 MiB 限制。
- 文件选择器可从本地 WAV、MP3、M4A、OGG、FLAC 等短音频导入，单个输入文件不超过 4 MiB。压缩格式取决于系统解码器。命令行转换压缩格式需要 FFmpeg。打包后只带标准 WAV，不保存外部路径、原始标签和封面。
- 只在按下时播放一次，按住自动重复和松开不追加音效。操作系统拦截的物理键可能收不到事件。切换 Windows / Mac 显示不会移动绑定。静音偏好优先。
- `tune` 省略键音参数时保留录音。传入 `--normal` 时替换整个普通列表，未提及的单键不变。每个键只写一次 `--bind` 或 `--unbind`。用 `--sound standard` 切回原厂内置声，用 `--sound auto` 清除录音和指定的内置音色，原厂外观在 0.9.1 及以上会恢复静音。不能与自定义录音参数混用。

## 触控板轨迹

0.7 起可在根对象添加 `padEffect`。该字段与 `backlight` 同级，2D 和 3D 都能用。2D 仍不能修改 `touchpad` 静态底图。0.6 的严格校验器会拒绝带有新字段的文件。给旧版使用时需移除整个 `padEffect`，仅将模式改为 `off` 不足以兼容。

```json
{
  "mode": "stars",
  "color": "#57E7FF",
  "fadeMs": 1200
}
```

| 字段 | 命令 | 规则 |
|---|---|---|
| `mode` | `--trail` | 对象内必填。`stars` 带闪星，`silk` 柔和光带，`off` 关闭 |
| `color` | `--trail-color` | 可选，独立的 `#RRGGBB`。省略时跟随背光色，亮度和启停各自独立。命令行 `follow` 会移除该字段 |
| `fadeMs` | `--fade` | 每段轨迹从最后一次触及到消失的时间，整数 150 至 1800 毫秒，默认 720 |

省略整个对象时，原厂 `factory` 轮廓关闭轨迹，其他轮廓默认提供跟随灯色的星尘试画，720 毫秒渐隐。背光只需一套颜色，按下状态和释放时刻按键区分。在 Full Space 的「背光」「轨迹」可点色号调 RGB，「应用皮肤」保存选择。按键灯色与轨迹参数都可随皮肤导出。文件不会启用手部追踪或接管光标，不保存手势、按键记录或空间位置。

## 数据约束

- `id` 用 1 至 64 位 ASCII 字母、数字、点、下划线或连字符，首位为字母或数字，`stock` 保留。`name` 最多 48 个 UTF-16 单元，可选 `author` 同限，`version` 为最长 24 的字符串。不同作品使用不同 ID。
- 新建时使用 `CN`。`US / UK / DE / JP` 可通过格式检查入库，不能在 CN 模板上应用。旧实验 `DEMO78` 的 2D 键位与 CN 一致，应用会逐键校验并在导出时转为 CN。
- `keys` 与 `semantic` 必填且为对象。除 `factory` 轮廓可直接使用原厂外观外，至少有一条可显示的规则。`style` 可含 `color`、整数 `size` 10 至 24、`font`、`rim`、`mark`。2D 禁止 `body`、`touchpad`、`geometry`。3D 需要 `body.color`、`touchpad.color`、`geometry.shape = rounded`、`allKeys` 完整覆盖模板且不重复。`geometry.profile` 为 `soft` 或 `typewriter` 时 `depthMm = 2`，为 `factory` 时 `depthMm = 0`，保留原生键高。交给 `create` 自动补齐。
- 普通键可设 `backgroundColor`、`background` 和完整贴图 `full`。功能键和修饰键优先取 `keys[物理键].variants[当前语义]`，再取 `semantic[当前语义]`，缺少时使用当前文字。动态键的静态 `full` 会被忽略。例子有 `ControlLeft → Ctrl / Command`、`MetaLeft → Win / Control`、`AltLeft → Alt / Option`、`F2 → Screenshot / AI / Volume`。只改显示，不定义快捷键。
- 键面只接受 `data:image/png;base64,`，单边最多 512 像素，单项完整字符串少于 200000 字符。`touchpad.art` 同时接受 `data:image/jpeg;base64,`，单边最多 2048 像素，少于 4000000 字符。全包去重后最多 8388608 个像素。透明 PNG 会与不透明底色合成。
- 校验会拒绝重名字段、未知字段、脚本、外链、路径引用、无效颜色和超预算资源。生成器不会访问网络。
