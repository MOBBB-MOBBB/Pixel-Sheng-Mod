<div align="center">

# PixelOS-Sheng Mod

**面向 PixelOS 平板的 Pixel Launcher 增强模块（LSPosed / Xposed）**

在 Pixel Launcher Enhanced 的基础上，针对平板（尤其是小米平板 6 / 7、Pixel Tablet 类的 PixelOS 系统）补充了 Dock、任务栏、通知中心等大屏上容易出问题的细节。

[下载最新版本](https://github.com/MOBBB-MOBBB/Pixel-Sheng-Mod/releases/latest) · [问题反馈](https://github.com/MOBBB-MOBBB/Pixel-Sheng-Mod/issues)

</div>

---

## 功能介绍

二十多项功能开关，分布在 **8 个设置页面**（最近任务 / 主屏幕 / 图标 / 文件夹 / 应用抽屉 / 手势 / 小组件 / 其他），界面支持 30 种语言（含简体 / 繁体中文）。

### PixelOS 增强（平板重点）

- **Dock 栏圆角**：自定义 Dock / 任务栏的圆角半径，0 为直角，最大 28。最近任务、应用内任务栏、桌面 Dock 都会跟随。
- **Dock / 任务栏图标数量**：单独控制 Dock 上显示几个图标，和桌面网格互不干扰。
- **隐藏桌面搜索栏**：去掉主屏底部的搜索框，壁纸更完整。
- **修复任务栏偏移跳动**：解决进入 / 退出应用时底部任务栏左右抖一下的问题。
- **通知中心背景透明度**：可调透明程度，还能单独关闭背景模糊，平板大屏不再糊成一片。

### 主屏幕

图标行列数与标签、页面过渡动画、无尽滚动、隐藏「一览」、速览（At a Glance）背景、锁定布局（可在弹窗里直接切换）、壁纸缩放、隐藏状态栏、去除顶部阴影、深色状态栏、隐藏 / 深色页面指示器。

### 图标

图标包支持、主题切换后自动刷新、图标尺寸与字体大小、去除快捷方式角标、主题图标（可分别应用到主屏 / 抽屉，或强制匹配主题）、主题图标背景色、自定义主题图标的前景 / 背景 / 文件夹颜色、通知圆点数量显示、对指定应用隐藏圆点、长按弹窗中的编辑 / 结束应用 / 卸载选项。

### 文件夹

文件夹行列数、点按文件夹直接打开第一个应用、封面模式、文件夹背景样式（含液态玻璃）。

### 应用抽屉

行列数与行高倍数、图标标签、长应用名、隐藏应用（可选择是否被搜索到、也可在主屏弹窗里临场切换）、抽屉背景不透明度、隐藏滚动条与拖拽手柄、滚动淡入淡出、抽屉搜索栏及其背景、快速启动（Quick Launch）、标签页（支持放到顶部或底部）、抽屉内文件夹、禁用抽屉模式（可自定义上滑动作、排列方式与自动填充）。

### 最近任务

**总是显示「清除所有」按钮**（不用把卡片滑到最左边，文案统一为「全部清除」）、右上角内存信息（可用内存 / ZRAM，可点击进入内存管理，只在概览显示）、进出概览 180 ms 淡入淡出（退场在点击空白处或按 Home 的瞬间就开始淡出）、多任务栏背景不透明度、强制停止 / 卸载 / 锁定应用选项、手势直接以自由窗口打开应用（可调触发阈值与模式）。

### 手势

双击、双指捏合、双指张开三种手势分别绑定动作，隐藏手势条、隐藏手势条占用的空间。

### 小组件

自由调整小组件尺寸、给小组件加背景、一键清除小组件背景。

### 备份与恢复

按板块独立备份，AES-GCM 加密，走系统文件选择器保存为 `.plebackup`：

| 备份项 | 内容 |
| --- | --- |
| Sheng 增强 | Dock 圆角、图标数量、搜索栏、通知中心透明度等 |
| 图标 | 图标包、主题图标、尺寸与字体、圆点 |
| 应用抽屉 | 行列数、标签、隐藏应用、搜索栏、标签页、抽屉文件夹 |
| 文件夹 | 行列数、封面模式、背景样式 |
| 最近任务 | 清除按钮、内存信息、透明度、应用菜单、自由窗口 |
| 全部内容 | 一个文件含以上五个板块 + 桌面网格等全局偏好，换机一步到位 |

恢复前会校验板块类型并二次确认，拿错了板块的备份会被直接拦下。

### 其他

- 安装后在 LSPosed 里勾选 **系统桌面（Pixel Launcher）** 即可生效。
- 关于页可直接跳转到本仓库与上游项目；首次启动会展示开源致谢弹窗。
- 模块不含应用内更新检查（不联网），新版本请到 [Releases](https://github.com/MOBBB-MOBBB/Pixel-Sheng-Mod/releases) 下载覆盖安装。
- 杂项：防止壁纸调暗导致重启、性能优先模式、开发者选项、把模块入口放进启动器设置或主屏长按弹窗。

## 安装

1. 从 [Releases](https://github.com/MOBBB-MOBBB/Pixel-Sheng-Mod/releases/latest) 下载最新的 APK。
2. 安装后打开 LSPosed，启用模块，作用域勾选 **系统桌面 / Pixel Launcher**（`com.google.android.apps.nexuslauncher`）。
3. 重启桌面（模块内「重启桌面」按钮，或重启平板）。
4. 打开桌面长按弹窗或系统设置的 Pixel Launcher 页，进入「PixelOS-Sheng Mod」配置功能。

**要求**：PixelOS / Android 15 及以上，已 Root 并安装 LSPosed，桌面为 Pixel Launcher。

## 从源码构建

```
JDK 21（Gradle 运行）+ JDK 17（`kotlin.jvmToolchain(17)`）
Gradle 9.8.x
Android SDK：compileSdk 37 / targetSdk 36 / minSdk 31
```

```bash
# local.properties 里写 sdk.dir=<你的 Android SDK 路径>
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/ShengMod v1.2-debug.apk
```

## 开源协议与致谢

本项目是 [Pixel Launcher Enhanced](https://github.com/Mahmud0808/PixelLauncherEnhanced)（作者 **DrDisagree** / Mahmud0808）的修改分支，遵循 **GNU General Public License v3.0** 发布；修改日期见本仓库提交记录，许可证全文见 [LICENSE](LICENSE) 与 APK 内 `assets/LICENSE-GPL-3.0.txt`。

- 上游项目：https://github.com/Mahmud0808/PixelLauncherEnhanced
- 上游作者：DrDisagree — https://github.com/Mahmud0808
- 本分支：https://github.com/MOBBB-MOBBB/Pixel-Sheng-Mod

按 GPL-3.0 要求，分发本软件（或修改版本）时请保留版权声明与许可证、标注修改、并提供对应源码。

## 免责声明

修改系统桌面属于有风险的操作，请自行承担刷机 / 使用风险；本模块与 PixelOS 官方、小米、Google 及上游项目均无隶属关系。
