# 拾帧 2.1 界面

页面参考 [apple-design-skill](https://github.com/dickwu/apple-design-skill) 的字号层级、分组列表、标签栏、深色模式与触控规范。Android 使用系统中文字体、窗口安全区、系统返回和分享菜单。

- 三页共用 34 sp 大标题与 41 sp 行高。输入、设置项和主要操作使用 17 sp，辅助文字使用 13 sp。链接面板、下载记录和设置分组使用实色底。系统字号增大时，画质和保存位置纵向排列，平台分成两行，设置值可换行。
- 首页先显示输入区与下载按钮。点「粘贴」才读取剪贴板，点击右上角帮助可以填入示例。常用五个平台在首屏，完整列表可按名称或域名搜索。
- 设置、下载采用分组布局。分隔线按物理像素绘制。前景主色为浅色模式 #005FC9 和深色模式 #70B7FF。浅色分组背景 #F2F2F7，深色分组背景 #000000，分组内容底分别为 #FFFFFF 和 #1C1C1E。

## 原版组件

[Kyant0/AndroidLiquidGlass 2.0.2](https://github.com/Kyant0/AndroidLiquidGlass/tree/e09a0cb02de6d566c9de0070fcd3329d759ea005/app/src/commonMain/kotlin/com/kyant/backdrop/catalog) 的五个组件和四个手势、动画辅助文件位于 `app/src/main/java/com/kyant/backdrop/catalog`。运行 `python3 tools/verify_glass.py` 可用 `docs/glass.json` 中对应版本的 Git 文件哈希逐一核对。Apache 2.0 许可证随 APK 放在 `assets/licenses/AndroidLiquidGlass.txt`。

- `ui/Liquid.kt` 直接调用 LiquidBottomTabs 和 LiquidBottomTab。页面在标签栏后方滚动，选中层从背景和第二层标签文字取样。底栏高度、镜片、高光、拖动形变和回弹由上游负责，左右留白参照仓库的 BottomTabsContent。应用提供图标、中文标题、无障碍状态和页面切换回调。
- 主要按钮使用 LiquidButton。设置开关使用 LiquidToggle。视频预览位置使用 LiquidSlider，停止拖动后刷新帧。减少透明度时底栏改用不透明的取样底层。
- 原始示例是 Kotlin 多平台项目。Android 单平台工程另有 AndroidFrame.kt 适配帧时钟，直接调用 kotlinx.coroutines.android.awaitFrame。底层 Maven 依赖采用 backdrop 2.0.0 与 shapes 1.2.0，以兼容本项目的 Compose 1.11。实际光学效果随 Android 版本与渲染能力变化。
