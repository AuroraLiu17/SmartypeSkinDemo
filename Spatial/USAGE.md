# Smartype 0.10.0 使用说明

想在头显试用，可以直接导入一份皮肤。想自己创作，只需下载独立 Skill，在电脑上生成并检查文件。需要从源码安装 App 时，请先看[构建与测试](../README.md#构建与测试)。

## 在头显试用小黑猫

1. 下载 [blackcat.skin.json](https://github.com/AuroraLiu17/SmartypeSkinDemo/raw/refs/heads/main/Spatial/examples/blackcat.skin.json)，保留完整文件名，放到头显的下载目录。小黑猫需要 Smartype 0.10.0 或更新版本。
2. 在共享窗口点「导入皮肤」，选择这个文件。点「试打」，听字母、空格和回车的三种猫叫。猫脸横跨键帽，两侧爪印位于掌托，中央触控区保留纯色。
3. 点「空间预览 → 轨迹 → 试画」，查看星尘沿示范路径逐渐消退。试画不需要实体键盘。要让键盘跟随实物，请连接受支持的键盘和触控板，选「贴合真机」并授权空间数据。
4. 点「应用皮肤」保存。想回到上次的选择，点「撤销预览」。想回到深灰静音外观，点「恢复默认」，已导入的文件会留在皮肤库。

![模拟器中按住小黑猫空格键并试画星尘](evidence/blackcat-stage.png)

**找不到文件选择器时**，可把文件放入头显的 `/sdcard/Android/data/com.smartype.skinlab/files/inbox/`，从「皮肤库 → 收件箱」选择。若已构建 APK、配置 PICO CLI 并授权 USB 调试，可在仓库根目录运行以下命令安装应用并发送样例。

```sh
python3 Spatial/tools/deploy.py Spatial/examples/blackcat.skin.json
```

## 安装 Skill 并让 Codex 制作皮肤

1. [下载 smartype-skin.zip](https://github.com/AuroraLiu17/SmartypeSkinDemo/raw/refs/heads/main/Spatial/creator/smartype-skin.zip)，解压后将整个 `smartype-skin` 目录放进 `~/.codex/skills/`。从源码安装时，使用 [creator/smartype-skin](creator/smartype-skin) 同一目录即可。检查路径应为 `~/.codex/skills/smartype-skin/SKILL.md`。
2. 准备 Python 3.9 或更高版本。跨键裁切和 PNG 预览还需 Pillow 10 或更高版本，可在所用 Python 环境里运行 `python3 -m pip install "Pillow>=10"`。处理 MP3、M4A 等压缩音频时还需 FFmpeg。
3. 新开一个 Codex 会话，复制以下提示词，或从[提示词示例](creator/smartype-skin/references/prompts.md)选择主题。

> 请用 $smartype-skin 制作一套中规 78 键 3D 皮肤「月下潮汐」。深蓝机身，青色键缘按下时点亮，触控板留下星尘。请交付 Moon.skin.json，运行 check，生成 PNG 预览并检查印字是否清晰。

## 在命令行生成第一份皮肤

在解压后能看到 `smartype-skin` 文件夹的目录运行以下命令。使用仓库源码时，先进入 `Spatial/creator`。前两条只需 Python，最后一条需要 Pillow。

```sh
python3 smartype-skin/scripts/skin.py create --id moon.ink --name '月下潮汐' \
  --mode reactive --color '#48E5F1' --zone edge --trail stars --out Moon.skin.json
python3 smartype-skin/scripts/skin.py check Moon.skin.json
python3 smartype-skin/scripts/skin.py preview Moon.skin.json --out Moon.png
```

导入头显时选择 `Moon.skin.json`。PNG 用于核对构图、印字和键缝。字体和边框可能与 App 略有差异，灯效、键音和动态轨迹请在应用里体验。

## 让插画跨过多个按键

以小黑猫为例，眼睛分别落在 T 和 I 键上，鼻子落在 H 键上。先在整张透明画布上安排细节，让关键位置避开键缝和左上角文字。裁切时 Skill 会按 78 键的实际位置切图。

| 部位 | 参数 | 准备素材 |
| --- | --- | --- |
| 键帽 | `--mural face.png` | 透明 PNG，例如 3278 × 1463 像素，只画插画，不含键框、文字和掌托 |
| 左右掌托 | `--left-art left.png` 和 `--right-art right.png` | 分别准备宽高比 52∶100 的透明 PNG，可只提供一侧 |
| 中央触控板 | `--art pad.png` | 如需纯色，省略此图并指定 `--mark none` |

准备好上述前三张图片后，在同一目录运行以下命令。

```sh
python3 smartype-skin/scripts/skin.py create --id ink.cat --name '猫咪' \
  --mural face.png --left-art left.png --right-art right.png --mark none --out Cat.skin.json
python3 smartype-skin/scripts/skin.py check Cat.skin.json
python3 smartype-skin/scripts/skin.py preview Cat.skin.json --mac --f2 AI --out Cat-Mac.png
```

[小黑猫离线预览](evidence/blackcat.png) · [应用原生正视图](evidence/blackcat-native.png) · [画布坐标与格式限制](creator/smartype-skin/references/format.md)

## 调整灯效、轨迹和键音

- **背光与轨迹**　在 Full Space 点「背光」，点色块或色号调 RGB。在「轨迹」切换星尘、流光或关闭。试画走固定路径，手指跟随需贴合真机并授权手部追踪，触控绘制依赖设备提供绝对触点。按 Esc 可退出触控绘制。
- **自定义声音**　在共享窗口点「自定义键音 → 从文件添加」，加入 1 到 8 段普通键音。选中空格或回车，点「从文件绑定」指定独立声音。试听后点「应用并返回」。单段音频最长 3 秒。
- **分享皮肤**　在共享窗口点「导出皮肤」。选择「我的录音」时，导出的文件包含录音。只想分享外观时，先切换到内置音色。
- **离线编辑**　下载仓库后，在浏览器中打开[星尘试色台](creator/Stardust.html)或[键音工作台](creator/KeySounds.html)。试色台基于星尘模板。要修改现有皮肤并保留原图，请参考 [Skill 的 tune 命令](creator/smartype-skin/SKILL.md)。

## 从源码生成完整创作包

在仓库根目录运行 `python3 -B Spatial/tools/creator-kit.py`。脚本校验 10 份样例，检查独立 Skill 和预览图，再生成 `Spatial/creator/Smartype-创作包.zip` 和 `Spatial/creator/smartype-skin.zip`。完整创作包内的 `START.md` 列出了样例、离线工具和模型的用法。
