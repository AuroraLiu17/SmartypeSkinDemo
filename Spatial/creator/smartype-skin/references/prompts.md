# 一句话做一套 Smartype 皮肤

在装好 Skill 的 Codex 中，复制任意一个引用段。需要原样复现样例插画时，直接附上那份 `.skin.json`，用下面的改造提示词。重新生成插画会有构图差异。

## 跨键猫脸

> 用 $smartype-skin 给 Smartype 0.10.0 做「小黑猫」中规 78 键 3D 皮肤。整张透明插画依据物理键中心裁切，猫脸共用中轴，左绿眼、右蓝眼、粉鼻、双耳和胡须要能连起来。插画键保留左上角动态印字。两侧掌托各放一串小爪印，触控区和空格键素色。白色键缘仅按键响应，85% 亮度，松开 650 毫秒淡出。星尘随灯色，720 毫秒消退。用附件中的三段猫叫分别绑定普通键、空格、回车。运行 create、check、preview，放大检查后交付皮肤和回读预览图。

## 用自己的录音

> 请用 $smartype-skin 做一个 Smartype 0.9.1 的官方默认深灰键盘，保留原厂印字，不加背光、按键配色或者触控板特效。附件的 tap1.wav 到 tap8.wav 用作普通键音，所有未绑定的键随机播放。给空格、回车、退格分别绑定 space.wav、enter.wav、back.wav。校验后交付可独立导入的 .skin.json，列出普通键音数量和绑定键。

> 用 $smartype-skin 改我附上的皮肤。保留贴图、灯效、光迹和普通键音，只把回车换成附件的木槌声，解除空格的绑定。另存为新皮肤并校验。

只要安静的原厂外观时可以说「用 $smartype-skin 生成官方默认深灰，保留 78 键印字，关闭背光、轨迹和按键音效，校验后交付可直接导入的 .skin.json。」原厂轮廓默认静音需要 0.9.1 或更高版本。

如果希望保留外观、只加内置音色，可以说「用 $smartype-skin 在原厂深灰上配静轴声，不做其他改动，校验后给我文件。」声音示例中的文件名按实际附件替换。

## 从零开始

> 用 $smartype-skin 制作「月下潮汐」。中规 78 键，深蓝磨砂机身，主键海军蓝，修饰键蓝灰，Esc、回车和空格用孔雀绿。字要大而清晰，F 和 J 有定位线。掌托用简洁的行星图案。按下某个键时，只有它的字和外圈亮起青光 #48E5F1，亮度 85%，松开后 650 毫秒淡出。保留 F2 切换和 Windows / Mac 动态标识。请生成并校验 Moon.skin.json，给我可导入文件和本次参数。

## 试两种键音

> 请用 $smartype-skin 在附上的皮肤上做一次键音对比。保留每个键的颜色、触控板插画、灯效和轨迹。第一份使用低沉的静轴，第二份用玻璃质感的星晶。两份分别设置新 ID 和名称，针对 Smartype 0.8 校验，给我两个可导入的 .skin.json 和试打建议。

## 从零设计带声音的皮肤

> 用 $smartype-skin 做一套适合夜间写作的中规 78 键 3D 皮肤「深夜书桌」。用深胡桃木色机身、象牙白字、琥珀色空格和回车。选木音 wood，字母轻敲、空格低一档，按键亮起暖白色背光，松开后 480 毫秒渐暗。触控板是暖金色流光，拖尾 850 毫秒。使用 Smartype 0.8 内置音色，交付校验通过的 .skin.json。

## 只给已有皮肤加灯

> 用 $smartype-skin 读取我附上的 .skin.json，保留原作者、插图、键帽、配色、键位和语义映射。另存一份「晚灯」，用新的 ID。仅键缘按 4.2 秒一个周期呼吸，暖琥珀色 #FFB65E，峰值亮度 55%。验证除了名称、ID 和 backlight，其他字段跟原文件完全一致。给我校验通过的 .skin.json，保留原件。

## 皮卡丘 · 十万伏特

> 用 $smartype-skin 做一套皮卡丘主题 CN 3D 皮肤。主键柠檬黄 #FFE570，修饰键蜂蜜黄 #FFB92E，字色深可可 #341D15，F 和 J 珊瑚橙。空格两端是闪电，掌托中央放扁平印刷风的黄色笑脸、黑尖耳和红脸颊。图案静止，敲击时只让当前键的边缘亮起浅黄 #FFF18B，亮度 100%，松手后 520 毫秒熄灭。把静态插画嵌入文件，交付 Pikachu.skin.json 并校验。

样例由矢量路径绘制后以静态 PNG 嵌入。`--mark bolt` 控制闪电装饰。使用自己准备的图时，加 `--art 我的插画.png`。想复用样例原图，可直接附上 Pikachu.skin.json 做局部改动。

## 圣诞 · 初雪小屋

> 用 $smartype-skin 生成一套中规圣诞皮肤。云杉绿底，数字行酒红色，回车和空格石榴红，象牙色文字配细金边。空格有两枚雪花，触控板中央是剪纸风的雪松、雪坡和亮灯小屋。字面和键缘呈暖金色 #FFBC52，4.2 秒呼吸一轮，峰值 55%。把插图内嵌，生成并校验 Noel.skin.json。

本次静态插画的生成提示词如下。

> Single wide landscape 3:2 horizontal decorative illustration for a high-end Christmas stationery collection. Vintage hand screen printed Christmas postcard in a very limited palette of deep spruce green, ivory snow, garnet red, and warm honey gold ink. An oversize elegant single evergreen Christmas tree in the foreground with a gold star at its tip and red ornaments in the middle, little red cabin with softly glowing windows on a slope, curved snowdrift, white stars and falling snow against a dark evergreen sky, tiny distant firs cut out in layers. Exquisite French mid-century cut-paper graphic style, thoughtful negative space, fine subtle linocut textures, bold clean forms, simple enough to read in miniature. Full bleed edge to edge. No greeting, no letters, no text of any kind, no border, no watermark, no mockup, no devices. Flat printed illustration only.

## 复古打字机 · 墨绿黄铜

> 用 $smartype-skin 制作 1930 年代的机械打字机皮肤。使用 typewriter 圆键轮廓、serif 衬线字体和 ribbon 装饰。使用应用 0.8.1 的 typewriter 键音，沿用《窗边打字间》的击字、走格和纸车回位声。深墨绿键面、细黄铜双圈、奶油字、酒红回车和方向键。掌托是正面的古董打字机铜版画，键帽上保留易读的当前字符。只让字面以 #FFA94C、28% 亮度常亮。交付带插图、通过校验的 Folio.skin.json。

本次静态插画的生成提示词如下。

> Landscape 3:2 composition. One refined vintage typewriter illustration in a 1930s art deco stationery design, a handsome deep petrol green black mechanical typewriter with circular ivory keys viewed from slightly above the front, a single curved blank ivory sheet at the platen and two tiny red and black ribbon spools. Centered engraving in thin muted brass and ivory ink on an almost black teal background, generous negative space to both sides with elegant, horizontal geometric wing-like gold speed lines and tiny red diamonds. Rich machine details and beautiful crisp line work, an antique enamel badge feel, two-color screenprint. The machine should fit entirely with a little air above and below, fill the central 65 percent. Flat graphic print, no lighting on the paper. No typography, no letters or readable key labels, no words, no text of any kind, no watermark, no outer frame, no tabletop, no surrounding product mockup. Full-bleed art only.

## 极光 · 键下微光

> 用 $smartype-skin 生成一套名字叫「极光」的 CN 3D 皮肤。深夜蓝机身、深靛色功能键、浅蓝等宽字符和轨道星环装饰，W、A、S、D 用青灰底。背光使用 reactive，只亮按下的键，颜色 #36E4FF，字面和键缘一起亮，按住保持，松手后 760 毫秒衰减到黑。检查熄灯时文字也可读。交付 Aurora.skin.json 并校验。

## 星尘 · 流星雨

> 用 $smartype-skin 生成 Stardust.skin.json，CN 3D，深紫蓝机身，等宽浅紫文字，轨道星环掌托，F 和 J 用蓝灰色。按到哪个键，就让它的字和键缘亮起玫粉色 #FF75BF，亮度 92%，松开后 620 毫秒渐暗。触控板用独立冰蓝色 #57E7FF 的星尘，指尖有亮点，划过后闪烁的轨迹在 1200 毫秒内消退。用 --trail stars --trail-color '#57E7FF' --fade 1200，检查导入参数，交付 .skin.json 和试画方法。

## 保留现有皮肤，只改光迹

> 用 $smartype-skin 把附带皮肤另存为「流萤」。使用新 ID，保持原有插画、键位、动态字符和背光参数不变。改成不带闪星的柔和流光，颜色跟随当前灯色，划过后 450 毫秒消失。用 tune 的 --trail silk --trail-color follow --fade 450，确认除 id、name 和 padEffect 外其余字段与原稿一致。给我通过校验的 .skin.json。

## 只改三个键

> 用 $smartype-skin 做一套 2D 局部皮肤。仅 Space、Escape、Enter 有深紫色底和浅色文字，其他键不加底色规则，保持默认。关掉灯效，不改机身与触控板。请用 --only Space,Escape,Enter，再运行 check，交付 Violet.skin.json。

## 自填模板

> 用 $smartype-skin 设计「【主题】」，适用中规 78 键。主键【颜色】，修饰键【颜色】，强调【几个键和颜色】，字符【字体和颜色】，键帽【柔和方键或复古圆键】，触控板【插画或纯色】。背光【关闭、常亮、呼吸或按键】，只亮【字面、键缘或两者】，灯色【十六进制】，亮度【百分比】，呼吸周期或松开衰减【毫秒】。触控板轨迹【星尘、流光、关闭】，轨迹颜色【跟随灯色或十六进制】，渐隐【150 至 1800 毫秒】。请交付可直接导入的 .skin.json 和校验结果。

用自有插画时建议 **5∶4 横图**，主体放在中央，四周留出约一成安全空间。应用把整图等比放入圆角区域。图片里无需画键盘外框、字符、发光光晕或文字说明。

## 检查暗处和亮处的可读性

> 用 $smartype-skin 设计「海盐与松针」。CN 78 键，奶白主键、深绿修饰键、金橙回车，浅底用深字，深底用浅字。主键使用颜色和系统字符，保留动态语义，给 Esc 和空格各一处装饰。背光只亮当前键的键缘，青绿色 #2FE5C3，峰值 70%，松开 600 毫秒淡出。交付可导入的 SeaSalt.skin.json 与校验结果。请给一份关灯可读性对照步骤，覆盖原色、受光、弱光和自然布光。仅说明已经做过的实测。

0.7 版的「环境」允许切换显示方式。切换沉浸度时会重开空间。观察条件留在应用里，不写进皮肤。优先在实景透视下检查贴合，再用相同姿势对比 30%、60% 和 100% 沉浸。
