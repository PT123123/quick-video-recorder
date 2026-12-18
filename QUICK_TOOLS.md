# Quick Video Recorder — custom FadCam build

Based on upstream FadCam v3.0.1, commit `fc66919b7b6d5055d12359751ec16f8f0f83491e`.
This fork retains the upstream GPLv3 license. It is an independent customization,
not a release by the author of Quick Video Recorder (Kimcy929).

## 使用入口

设置 → **快速录像工具 / Quick recording tools**。
录像列表中每段视频的操作菜单也有“裁剪视频”；编辑页同样可进入裁剪。
直播推流不用钻设置：主界面顶部模式切换的第四段 **FadLive** 直接把它摆在 FadCam / FadRec / FadMic 旁边。

### 预约与每天重复

1. 选择日期和时间、录像时长（1–86400 秒）、前后摄像头；可勾选每天重复。
2. 允许相机、麦克风、通知和精确闹钟权限。
3. 点击“保存预约”，只保存预约；新版安卓后台到点会通过通知提示，点击通知中的页面开始。
4. 要自动开始，先在 App 可见时点“开启自动录像待机”，保留系统的“预约录像待机中”通知。
5. 待机服务提前取得摄像头类型前台服务资格，到点才开始录像，并在实际开始后计时停止。
6. 每天重复使用手机当前时区的本地时间，处理跨天与夏令时；重启恢复预约，但需要重新开启待机。
7. 从系统通知的“退出待机”可退出自动待机；预约仍会发通知。“取消预约”同时取消待机。

当前提供一条预约，可按天重复。若另一段录像正在进行，预约会跳过并通知，不强行中断已有录像。
强行停止 App、撤销权限、系统杀进程、厂商省电限制仍会影响预约；先用一分钟后的短预约验证自己的手机。
自动模式用持续可见的系统通知实现，不隐藏系统相机、麦克风提示。

### 音量键

- 在工具页选择“正常音量”“开始停止录像”或“拍照”。正常音量为默认，不接管按键。
- App 主界面内可直接响应所选操作。
- App 外使用需要在系统无障碍设置中手动启用“音量键录像控制”。服务只处理按键，不读取窗口内容。
- 部分安卓系统对侧载 App 的无障碍设置有“受限设置”保护，需要在系统应用信息中允许受限设置。
- 硬件快捷操作使用可见的相机入口，必要时唤亮屏幕。锁屏及厂商按键拦截行为需要真机验证。
- 拍照页面内音量键直接拍照；长按只执行一次，避免按键自动重复连发。

### 独立拍照

点击“独立拍照”，可切换前后镜头，保存 JPEG，应用已选的白平衡、效果和支持的夜景模式。
录像正在进行时不抢占摄像头，会提示先停止录像。已选定的后置镜头会被沿用。
Android 10 以上照片保存到图库 `Pictures/QuickVideoRecorder`；Android 9 使用应用外部 Pictures 目录。

### 视频裁剪

- 可从录像列表的操作菜单直接打开，也可在工具页/编辑页选择外部视频。
- 有视频预览，按秒输入开始与结束时间，导出新文件，保留原视频。
- 默认使用 Media3 Transformer 按时间裁剪，输出兼容性较好的 H.264/AAC MP4；部分机型需重新编码。
- 可选“快速无损模式”：直接复制音视频，速度快，但起点可能提前到关键帧，导出时长可能比选定范围长。
- 导出以带通知的前台服务运行，可以离开页面，也可以从页面或通知取消。
- Android 10 以上新视频保存到 `Movies/QuickVideoRecorder`；Android 9 使用应用外部 Movies 目录。
- 精确导出依赖手机的解码/编码能力；失败时明确提示，可自行选择无损模式，不静默切换为不精确结果。

### 白平衡、色彩效果、夜景

工具页可按镜头查看硬件支持的白平衡预设和色彩效果；不支持的项目不显示。
夜景使用设备提供的 Camera2 夜景场景模式；不支持时显示不可用，不伪装成已支持。
这些设置对下一段录像和照片生效；高于 60fps 的录像禁用夜景场景模式。
设置由拍照与录像共用；切换到能力不同的镜头时，不支持的值不会下发。

### 麦克风录音（FadMic）

主界面顶部的模式切换里选 FadMic（原来点了只提示“即将推出”）。
录音走 `MediaRecorder` 的 AAC 编码，输出 `.m4a`，与录像功能互不影响。

- 可选码率 64/96/128/192/256 kbps、音源（麦克风、机身麦克风、通话、语音识别）、单声道/双声道；选项记住在手机里。
- 录音进行中隐藏这几项设置，暂停/丢弃两个按钮只在录音时出现，空闲时页面上没有灰着按不动的控件。
- 双声道起不来时自动按单声道重试一次，不静默改变已选的码率。
- 电平条用 `getMaxAmplitude()`；机型不支持时隐藏，不显示假数值。
- 录音中可暂停/继续，也可丢弃；停止后才把文件写入图库 `Music/QuickVideoRecorder`（Android 9 用应用外部 Music 目录）。
- 前台服务带持续通知，可离开页面、可锁屏，通知里有暂停、保存并停止、丢弃三个动作。
- 列表里可直接播放、重命名、删除；删除会二次确认，重命名不会。
- 录制中途进程被杀，临时文件在下一次录音开始时清理；那种文件缺索引，本来也无法播放。

### 直播推流（FadLive）

主界面顶部模式切换加了第四段 FadLive，与 FadCam / FadRec / FadMic 并列；点它，首页直接显示推流面板，不用先钻设置。
面板和“快速录像工具 → 高级直播推流”读写同一份设置（偏好文件 `quick_live_stream` 的 `destination`、`enabled`），
改一处另一处同步；录像管线也走同一个读取口。中继状态（推流运行中 / 推流空闲）写在页面最底下一行。
模式切换器原先按模式逐条写激活/停用分支，现在改成按段查表，再加模式不会漏掉切换回调。

### 首启引导

首启只剩三页：简介、语言、权限。原来那页“验证你是不是人类”（三条必须勾选的免责条款、隐私政策链接、
背景动效）整块删掉了，代码移到 `.quarantine-2026-10-27/onboarding-human/`。
权限页不再强制“不全给就不让继续”：不点也能按“开始使用”进入，App 主界面会在需要时再次询问缺失的权限。
更新日志页原先有 5 秒倒计时禁用“知道了”按钮，现在直接可点。

### 自研页面统一改版

快速录像工具、独立拍照、裁剪视频、直播推流、预约开始页、音量键快捷页这六块界面原先是在 Java 里
一件件 `new Button()` 拼出来的，既不走 App 的卡片样式，也不跟随用户选的颜色主题，看起来和主界面是两套东西。
现在六块界面全部改成 XML 布局，共用一套样式（`res/values/quick_styles.xml`）：

- 顶栏与主界面同尺寸（左右 16dp、上下 16/12dp、20sp 粗体标题），左侧返回箭头退出该页。
- 内容按功能分卡片：入口、预约、音量键、相机选项各一张卡；入口改成“图标 + 名称 + 一句说明”的行，不再是三个大按钮。
- 控件换成 Material 版本：按钮 `MaterialButton`、开关 `SwitchMaterial`、输入框 `TextInputLayout`/`TextInputEditText`，
  文字颜色一律从主题取（`?android:attr/textColorPrimary` 等），浅色主题下不会出现白字白底。
- 六个界面进 `onCreate` 第一件事都是 `QuickTheme.apply(this)`，按 `PREF_APP_THEME` 套用主界面同一套主题；
  此前它们一直停在清单文件里的默认主题上。
- 拍照页把“Take photo / 拍照（音量键）”这类中英混排的按钮文字换成图标：快门、切换镜头、右上角关闭，
  底下压在一条半透明控制条上，预览保持全屏；保存进度用一个会自动消失的胶囊提示，不再只靠系统 Toast。
- 裁剪页把“就绪/正在导出/已保存”这类读数放到界面最底部的状态行，保存在哪个目录也写在那一行。
- 所有面向用户的文字搬进 `quick_tools.xml`（英文）与 `values-zh-rCN/quick_tools.xml`（中文）各 129 条，
  代码里不再有中英混排的字符串；预约状态、待机开/关、推流运行/空闲也走资源。
  相机选项的白平衡、色彩效果标签改用字符串数组按硬件模式号取值，不再硬编码。

功能行为、偏好设置键名（`schedule_*`、`volume_action`、`white_balance`、`effect`、`night`）、
旋转时保存的实例状态键、录像/拍照/裁剪/推流的调用链都没改动；`RecordingService` 与 `TrimService`
里原本中英混排的通知文案也一并换成资源。

## 构建

需要 JDK 17、Android SDK 36。构建使用 Gradle 8.13。
上游项目还需要定制 Media3，已下载在桌面的同级 `media3-patched` 文件夹。

依赖源码：<https://github.com/anonfaded/media3-patched>
本次固定提交：`71d3c63cc11fefb1f86c06841ac75ced7d3eaee4`。

新电脑上先克隆该依赖并检出上述提交，在 `local.properties` 配置：

```properties
sdk.dir=C:/your/Android/Sdk
media3.patched.path=C:/your/media3-patched
```

```powershell
.\gradlew.bat assembleDefaultDebug
.\tools\quick-tests\run.ps1
```

APK：`app/build/outputs/apk/default/debug/app-default-universal-debug.apk`。
自定义调试版包名 `com.fadcam.beta`，版本 `3.0.1-quick1`，显示名 Quick Video Recorder。
可以与官方 FadCam (`com.fadcam`) 并行安装。此包用本机调试证书签名，适合自行开发和测试。
长期使用或对外分发时应配置自己的稳定签名，并遵守 GPLv3 对对应源码与声明的要求。

## 验证范围

自动逻辑检查涵盖每天预约、跨年、夏令时、取消/替换预约、旧停止闹钟与新会话隔离、裁剪范围有效性。
无损裁剪命令已在电脑上分别用有声和无声测试视频验证，导出可解码；这不替代安卓 FFmpegKit 的真机测试。
FadMic 与首启引导本轮只做到编译通过并从打包产物核对：APK 里有 `com.fadcam.audio.AudioRecorderService`
（`foregroundServiceType=microphone`）和 `FadMicHomeFragment`，39 条 `fadmic_*` 文案打进资源，
`onboarding_human_*` 文案与 `OnboardingHumanFragment` 类已从包里消失（同一次核对里 `app_name`、
`OnboardingPermissionsFragment` 作为对照仍在）。录音、暂停恢复、锁屏持续、通知动作、播放与删除
都还没上真机跑过。
FadMic 页面的改版只是按 App 现有页面的写法对齐（顶栏内边距与 20sp 标题、绿描边卡片、列表卡片化、
空闲时收起次要控件与选项、保存路径与计数沉到底栏），核对方式是打包产物里的布局结构：新 id
`rowSecondaryActions/options_block/cardList/footer_bar` 都在，`MaterialCardView`/`SwitchMaterial` 各 1 处、
普通 CardView 与 CheckBox 为 0；这是结构证据，不是截图证据，实际观感仍要在手机上确认。
六块自研界面这轮同样只到编译与打包核对：`assembleDefaultDebug` 通过；从 APK 资源表里逐个回读，
31 个新 id（`btnShutter`、`etDuration`、`swLossless`、`screenRoot` 等）、8 份新布局
（`activity_photo/quick_tools/trim/live_stream/scheduled_start/hardware_action` 与两份行布局）、
`quick_*` 文案、`quick_wb_labels` 数组、`QuickCard`/`QuickShutter` 样式、`quick_scrim` 颜色全部存在，
不存在的对照 id 与对照布局各回读为 0；`id/micList`（上一轮已上线的控件）作正向对照。
用 `aapt2 dump xmltree` 单独读出打包后的 `activity_photo.xml` 节点数=10、Material/视频/纹理控件 3 处，
确认样式确实编进布局而不是只在源码里。中英文案条目数对齐：`values` 与 `values-zh-rCN` 各 129 条，
互不多不少；`com/fadcam/quick` 与 `TrimService` 里已无中文字面量残留。
仍然是结构证据：卡片间距、深色/浅色主题下的对比度、拍照页控制条在刘海屏上的实际避让，都要在手机上确认。
当前没有连接的安卓设备，也没有可运行的本地模拟器镜像。因此手机安装、锁屏录像、硬件相机效果及
Media3 精确导出的设备兼容性仍需在实际手机验收，不能据编译通过宣称这些已经全部真机通过。

## Advanced live publishing
Two entries: the fourth segment **FadLive** of the mode switcher on the home screen (next to FadCam / FadRec / FadMic,
which shows the relay panel inline) and Quick recording tools → Advanced live stream. Both read and write the same
stored settings, so a change in one place shows up in the other. Save an RTMP/RTMPS ingest URL and opt in for the next
camera recording. It relays the existing fragmented MP4 H.264/AAC packets through FFmpegKit into FLV without video
re-encoding. The setting is off by default; use RTMPS where supported and keep the stream key private. Verify with your
own ingest server before relying on it.

