# Smartype 键盘皮肤实验应用

Smartype 0.10.0 是一款基于 PICO Spatial SDK 6.2.8 的中规 78 键键盘皮肤实验应用。你可以在共享窗口试色、试听键音，也可以进入 Full Space，查看按键下沉、背光和触控板轨迹。皮肤仅在应用内生效，系统输入法和实体键盘灯光保持原状。

[App 与 Skill 使用说明](Spatial/USAGE.md) · [下载独立 Skill ZIP](https://github.com/AuroraLiu17/SmartypeSkinDemo/raw/refs/heads/main/Spatial/creator/smartype-skin.zip) · [Skill 源码](Spatial/creator/smartype-skin) · [创作提示词](Spatial/creator/smartype-skin/references/prompts.md)

## 0.10.0 新增跨键插画

[小黑猫](Spatial/examples/blackcat.skin.json) 把一幅猫脸裁到 27 个键上，将印字移到键帽左上角。左右掌托可以分别贴图，中央触控板保留纯色。用新版 Skill 可直接从皮肤文件生成 [PNG 预览](Spatial/evidence/blackcat.png)。

| 应用原生正视图 | 模拟器中的按键与星尘试画 |
| --- | --- |
| ![小黑猫和左右爪印](Spatial/evidence/blackcat-native.png) | ![按住空格并试画星尘](Spatial/evidence/blackcat-stage.png) |

## 先试一款皮肤

下载仓库后，用浏览器打开 [星尘试色台](Spatial/creator/Stardust.html) 或 [键音工作台](Spatial/creator/KeySounds.html)。这两个页面都能在本地运行。导出单个 `.skin.json` 文件，即可在应用中导入。

也可以直接试用 [星尘](Spatial/examples/Stardust.skin.json) 和 [轻敲](Spatial/creator/FactoryAudio.skin.json)。选中皮肤后点「试打」查看反馈，点「应用皮肤」保存。无需实体键盘即可进入「空间预览」。要让模型跟随实物，请连接受支持的键盘和触控板，选择「贴合真机」并授权空间数据访问。

![四款内置主题的键盘和触控板预览](Spatial/evidence/collection.png)

## 构建与测试

准备 JDK 21、Android SDK 35、Python 3.9+ 和 PICO Spatial SDK 6.2.8 的开发环境。请保留仓库目录结构，Gradle 会读取 [CN-demo](CN-demo) 的键盘模型，兼容性测试会读取根目录和 CN-demo 下的旧版皮肤。

在 Android Studio 中打开 [Spatial](Spatial)，或在仓库根目录执行以下命令。将 Android SDK 路径写入 `Spatial/local.properties` 的 `sdk.dir`，也可通过环境变量 `ANDROID_HOME` 提供。若开发环境需要额外的 Maven 镜像，可将单行镜像地址写入本机的 `Spatial/local.maven.url`。

```sh
cd Spatial
./gradlew testDebugUnitTest assembleDebug
```

生成的安装包位于 `Spatial/app/build/outputs/apk/debug/app-debug.apk`。应用面向 arm64-v8a、API 35 及以上的兼容 PICO 设备。已配置 PICO CLI 并开启 USB 调试时，可在 Spatial 目录运行 `python3 tools/deploy.py` 安装。

## 制作与校验皮肤

在仓库根目录运行以下命令，可以给星尘换上雪铃键音，保留原有配色和灯效。

```sh
cd Spatial
python3 creator/smartype-skin/scripts/skin.py tune examples/Stardust.skin.json \
  --id stardust.chime --name '星尘 · 雪铃' --sound chime --out StardustChime.skin.json
python3 creator/smartype-skin/scripts/skin.py check StardustChime.skin.json
```

- [皮肤格式](Spatial/creator/smartype-skin/references/format.md) 说明键位、灯效、轨迹与音频的字段和限制。
- [创作指南](Spatial/creator/smartype-skin/SKILL.md) 提供从零生成皮肤和调整现有皮肤的命令。
- [应用源码](Spatial/app/src/main/java/com/smartype/skinlab) 包含皮肤解析、输入、渲染与界面实现。
- [单元测试](Spatial/app/src/test) 和 [设备测试](Spatial/app/src/androidTest) 覆盖皮肤兼容性、键音和交互。
