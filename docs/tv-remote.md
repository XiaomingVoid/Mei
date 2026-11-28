# 电视与遥控器

电视上运行的是同一套 `app`，没有独立模块。差异集中在三处：外层布局选择、焦点可见性、按键处理。

## 设备识别

`ui/component/tv/TvMode.kt` 提供 `Context.isTelevisionDevice()` 与 `rememberIsTelevision()`，
结果通过 `LocalIsTelevision` 进入组合树。判断顺序：

1. `UiModeManager.currentModeType == UI_MODE_TYPE_TELEVISION`；
2. 否则要求同时满足「声明 `android.software.leanback`」和「没有触摸屏」，避免把带触屏的 leanback 平板算成电视。

`rememberDeviceInfo().isTablet` 在电视上强制为真：电视的 `smallestScreenWidthDp` 通常只有 540，
按尺寸判断会掉进手机分支，页面内的大屏排布需要和设备分类保持一致。`isTelevision` 也随 `DeviceInfo` 暴露。

## 外层与方向

`MeiApp` 的 `MeiAppLayout` 在电视上直接选择 `AppWindowLayout.Wide`，不再按宽度计算。
这样电视复用平板外层（`TabletApp`：底栏四个 tab、迷你播放器、搜索、平板播放器），
不会走手机竖屏底栏和侧栏。

方向沿用宽布局的规则：电视不锁定竖屏，由系统保持横屏。

## 焦点描边

`ui/component/tv/TvFocus.kt` 只有一个入口：

```kotlin
Modifier.tvFocusRing(shape: Shape = RoundedCornerShape(20.dp), ringWidth: Dp = 3.dp, enabled: Boolean = true)
```

- 非电视设备上直接返回原修饰符，不产生额外绘制；
- 电视上跟随焦点画一圈「深色外圈 + 主题色内圈」，内圈描边整体画在边界内侧，不会被列表裁剪切掉。

**顺序约束**：`onFocusChanged` 只能观察到修饰符链里位于它之后（更内层）的焦点节点。
因此给 `clickable` / `selectable` / `combinedClickable` 加描边时，必须写成：

```kotlin
Modifier.tvFocusRing(shape = shape).clickable { ... }
```

Material3 的 `IconButton`、`Button` 内部已经把 `clickable` 封装好，无法插进去，
用外层 `Box` 汇总焦点后再描边：

```kotlin
Box(Modifier.tvFocusRing(shape = CircleShape)) { IconButton(...) }
```

父节点的 `hasFocus` 包含子节点的焦点状态，这种包裹方式对 `Row`、`Column` 同样适用。

### 已接入的位置

| 位置 | 文件 |
| --- | --- |
| 底栏 tab | `ui/tablet/component/TabletNavigationTabs.kt` |
| 底栏搜索按钮 | `ui/tablet/component/TabletBottomBar.kt` |
| 迷你播放器（整条 + 播放 / 下一首） | `ui/tablet/component/TabletMiniPlayer.kt` |
| 封面卡片 | `ui/component/card/ArtworkCard.kt` |
| 歌曲行 | `ui/component/track/TrackItem.kt` |
| 公共圆形按钮 | `ui/component/IconButton.kt` |
| 播放器播放 / 上下曲 / 喜欢 / 更多 | `PlayerControls.kt`、`PlayerControlButton.kt` |
| 播放器动作栏、标题、音质标签 | `PlayerActionToolbar.kt`、`applemusic/Title.kt`、`PlayerQualityLabel.kt` |
| 进度条（线性与波浪两种样式） | `FluidProgressSlider.kt`、`PlayerProgressSlider.kt` |

「点一下切换控件」这类手势遮罩在电视上用 `focusProperties { canFocus = false }` 排除在焦点之外
（目前是 `LyricScreen` 的歌词区），避免方向键落进没有任何描边反馈的区域。

## 按键

| 按键 | 处理位置 |
| --- | --- |
| 方向键 | Compose 焦点系统；`LazyColumn` / `LazyRow` 自动滚动到聚焦项 |
| 确认键 / 回车 | `clickable`、`selectable` 自身处理 |
| 返回键 | 系统返回分发，沿用手机与平板的返回栈 |
| 播放 / 暂停 / 上下曲 / 快进快退 | `MainActivity.dispatchKeyEvent` → `handleMediaKey`，见 [外接键盘媒体控制](keyboard-media-controls.md) |
| 进度条左右键 | 播放器展开且进度条聚焦时，`PlayerProgressSlider` 拦截方向键做 ±5 秒 seek，优先于 Slider 自带的 1% 步进 |

## 焦点重新获取

页面切换后原来的焦点节点被销毁，遥控器会失去响应。`TabletApp` 在电视模式下监听当前路由，
等一帧布局完成后调用 `FocusManager.moveFocus`，把焦点重新放回第一个可聚焦控件。

播放器展开时由播放器自己请求焦点，并在根节点使用 `focusGroup`，方向键先在各控件之间移动。

## 32 位电视盒子

大量电视盒子与老电视是 `armeabi-v7a`（32 位 ARM）。正式发布工作流的 ABI 拆分已包含
`armeabi-v7a`，与 `arm64-v8a`、`x86_64` 各自产出独立 APK，见 [正式发布构建](release-build.md)。
Rust USB 模块为 32 位提供 `armv7-linux-androideabi` 目标，CMake 侧对应 `armeabi-v7a` 分支；
应用代码没有按 64 位做分支的路径。

32 位盒子通常内存也小：`MeiApp` 的 `lowRam` 判断会关掉玻璃材质，页面仍按宽布局排布。

## 装到电视上

电视盒子多数只认 32 位应用，用 `armeabi-v7a` 的包；`arm64-v8a` 的包在只支持 32 位的系统上装不上。
没有签名配置时，用 **Build Debug APK** 工作流下载免签名的 debug APK，
细节见 [正式发布构建](release-build.md) 的「免签名的 debug APK」。

Android TV 启动器只会显示带 `LEANBACK_LAUNCHER` 的应用，清单里已经加上；
应用列表里显示的是 320×180 的 `tv_banner`。

## 已知限制

- 搜索输入仍依赖电视的系统输入法，遥控器打字体验有限。
- 只有上表列出的公共组件带描边。直接使用 Material3 `Button` / `TextButton` / `Card(onClick)` 的页面仍可聚焦、
  可点击，但没有焦点描边，后续按页面逐步接入。
- 播放器是自研 sheet，和页面同处一个组合，焦点没有强制隔离；播放器展开后方向键仍可能移动到下层页面。
- 未在真实电视或 Android TV 模拟器上验证，只做了编译检查。
