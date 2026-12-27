# Shizuku-Next-5G v1.7.0 · 应用内检查更新与包体积优化

> 基于 Shizuku、免 root 的双卡 5G 独立开关。无需桌面图标，在面板或控制中心磁贴里分别控制卡 1 / 卡 2 的 5G 开关。

在 v1.6.9 基础上新增「检查更新」「问题反馈」两个设置条目，并完成 R8 / 资源 / WebP 体积优化；其余功能、UI 与交互逻辑保持不变。

---

## 本版本新增

### 检查更新（应用内完成，不跳转外部网页下载）

- 设置 → 关于 → **检查更新**（副标题「当前 v1.7.0 · 从 GitHub Release 检查最新版本」），样式、图标、副标题排版与现有列表项一致。
- 点击后请求 GitHub API 读取最新 Release 的 `tag_name` 并与本地版本比较（版本对比逻辑与网络异常提示保持原样）：
  - 无新版本：绿色 toast「已是最新版 v1.7.0」；
  - 网络异常 / HTTP 异常 / 解析失败：红色 toast 给出对应中文原因；
  - 有新版本：弹出**底部「更新日志」弹窗**（不再跳浏览器）：顶部「更新日志」+「v最新 · 当前 v本地」，正文可滚动展示版本号、发布日期与 Release 更新日志，底部固定「取消」「下载并安装」。
- 点击「下载并安装」后切换为**底部「正在下载」弹窗**：标题「正在下载」、版本号、进度条（蓝色填充 + 浅灰轨道；总大小未知时循环滑动），底部「取消」「下载中」。
  - 下载源为 GitHub API 资产端点（`api.github.com/.../releases/assets/{id}` + `Accept: application/octet-stream`，302 到附件 CDN），不经过 github.com 网页；
  - 下载过程可随时「取消」：立即断开连接、删除半成品并关闭弹窗，不触发安装；
  - 下载完成后校验文件确为本应用安装包，再通过 FileProvider 交给系统安装器（自动触发安装流程）；
  - 下载失败 / 校验失败 / 无法调起安装器均有对应 toast 提示。
- 新增权限：`INTERNET`（检查更新、下载更新包）、`REQUEST_INSTALL_PACKAGES`（仅调起系统安装器，不静默安装），隐私协议已同步说明；不自动检查、不自动下载、不自动安装。

### 问题反馈

- 设置 → 关于 → **问题反馈**：点击后在后台整理诊断信息并生成 GitHub Issues 新建链接，用系统浏览器打开（仅预填，不自动提交）。
- 预置模板包含：现象、复现步骤、期望结果、实际结果，以及诊断信息（设备型号、Android 版本、Shizuku 状态、SIM 卡槽信息、App 版本）。

---

## 包体积优化

### 优化手段

- **R8 代码压缩混淆 + 资源压缩**：`isMinifyEnabled = true`、`isShrinkResources = true`，并启用 `android.r8.optimizedResourceShrinking = true`；资源裁剪生效，源码 369 条字符串全部可达，无废弃文案。
- **移除调试日志调用**：ProGuard `-assumenosideeffects class android.util.Log` 移除 `d`/`v`/`i`/`w`/`e`/`wtf`/`isLoggable` 调用（保留 `getStackTraceString`），优化后 dex 中已无 logcat 调试字符串（如 `binder exec failed`、`readMask(sub=`、`usvc connected` 等）。
- **图片转 WebP**：应用/磁贴图标共 10 个 PNG（五档密度 × 2）逐像素无损转为 WebP，源文件合计 **35,551 B → 14,032 B（-60.5%）**，转换时回读逐像素校验一致，原 PNG 已删除；APK 内已无 PNG 资源。
- **DEX 重新压缩 + 语言资源筛选**：保留 `useLegacyPackaging = true` 与 `localeFilters(zh-rCN / zh-rTW / zh-rHK)`，继续排除 `META-INF/**`、`/kotlin/**`、`DebugProbesKt.bin`。

### 体积对比（同一设备 MIX 2S 实测）

| 指标 | 优化前 v1.6.9 | 优化后 v1.7.0（含新功能） | 变化 |
| --- | --- | --- | --- |
| APK 文件 | 1,545,869 B | 1,572,051 B | +26,182 B（+1.69%） |
| `res/` 资源（压缩后） | 24,898 B（10 张 PNG） | 14,316 B（10 张 WebP + 1 个 xml） | **−10,582 B** |
| `classes.dex`（未压缩 / 压缩后） | 3,058,176 / 1,411,790 B | 3,099,468 / 1,433,801 B | +41,292 / +22,011 B（新增功能代码） |
| `resources.arsc` | 51,844 B | 55,676 B | +3,832 B（新增文案） |
| `lib/` 原生库 | 20,328 B | 20,328 B | 0 |
| 安装后应用信息「存储占用」 | 4.99 MB | 5.04 MB | +0.05 MB |

> 说明：本轮优化以「不破坏任何原有功能、UI 与交互」为前提。新增「检查更新 / 问题反馈 / 下载安装」功能带来的代码与文案增量（dex 未压缩 +41,292 B）大于资源与日志裁剪的收益，因此含新功能后 APK 总量略高于 v1.6.9；仅就优化项本身，图片与资源侧净减少约 10.6 KB，且未做任何风险裁剪。设备实测安装后存储占用约 5 MB（并非 14 MB 量级，现代打包下 dex 以压缩形式存储）。

### 未做风险裁剪的内容（保留并说明）

| 内容 | 保留原因 |
| --- | --- |
| Jetpack Compose / material3 / miuix / lucide 等 UI 依赖 | dex 中占比最大（约 57.5% 为 Compose 相关），但为全部界面与交互的直接实现，剔除即破坏 UI |
| `androidx.datastore` 偏好存储 | 应用设置（开关配置、主题、磁贴名等）持久化依赖，不可删 |
| `libdatastore_shared_counter.so`、`libandroidx.graphics.path.so` | datastore / Compose 自带原生库（合计 20,328 B），删除会在运行时缺符号 |
| `assets/dexopt/baseline.prof`、`baseline.profm` | Baseline Profile（约 7.2 KB），用于首启性能优化，删除无体积收益意义 |
| Shizuku `api` / `provider` 与 `moe.shizuku.server` AIDL | 跨进程调用与反射需要，已按规则 keep |
| `kotlin-stdlib`（传递依赖解析到 2.5.0）、`materialkolor`（miuix 主题传递依赖） | Gradle 版本解析结果，单独剔除会破坏编译或主题 |
| 日志文案 / 资源字符串 | 369 条全部被源码引用，无不可达文案；调试 Log 调用已通过 R8 移除 |

---

## 安装包

| 项目 | 值 |
| --- | --- |
| 文件 | `Shizuku-Next-5G-v1.7.0-release.apk` |
| 大小 | 1,572,051 字节（约 1.5 MB） |
| 架构 | arm64-v8a |
| 系统 | Android 11+（minSdk 30 / targetSdk 37） |
| 包名 | `com.tool.dualsim5g` |
| 版本 | versionCode 60 / versionName 1.7.0 |
| 签名 | v2（与 v1.6.9 同签名，可直接覆盖安装） |
| SHA-256 | `d05ee09d45b90287bdfd4366f2f81b379c703fcb6ac5baa1a4e83c8ba1f53458` |

```bash
adb install -r Shizuku-Next-5G-v1.7.0-release.apk
```

> 安装后无桌面图标：长按控制中心「5G开关」磁贴进入面板，或 `adb shell am start -n com.tool.dualsim5g/com.ysy.fivegswitch.ui.MainActivity`。

---

## 验证

- `assembleRelease` 通过，APK 1,572,051 字节，versionCode 60 / versionName 1.7.0。
- MIX 2S（Android 13 / MIUI 14，`192.168.31.79:5555`）实测：
  - 最终 v1.7.0 包：设置页「检查更新 / 问题反馈 / 关于与反馈」样式正常；点击「检查更新」返回「已是最新版 v1.7.0」绿色 toast；隐私协议新文案与 `dumpsys package` 权限（`INTERNET` 已授予、`REQUEST_INSTALL_PACKAGES` 已声明）正常；主界面、设置页其余条目回归正常。
  - 临时 1.6.8 测试包（验证有新版本场景）：点击「检查更新」弹出底部「更新日志」弹窗，展示 `v1.6.9 · 当前 v1.6.8`、版本号、日期 `1.6.9 · 2026-12-27` 与完整 Release 更新日志；「取消」可关闭；点「下载并安装」出现底部「正在下载」弹窗与实时进度条；下载完成后自动调起 MIUI 系统安装器，显示「版本：1.6.8 -> 1.6.9 / 安装来源：双卡 5G 开关」；下载途中点「取消」立即中断并停留在设置页，不触发安装。
  - 模拟域名解析失败：点击「检查更新」弹出红色提示「检查更新失败：无法连接网络，请检查网络设置后重试」。
  - 「问题反馈」：跳转 Intent 为 `github.com/zephyrtea/Shizuku-Next-5G/issues/new?title=…&body=…`，诊断信息含设备型号、Android 版本、Shizuku 状态、SIM 卡槽、App 版本 v1.7.0（60）。
  - 安装流程的最终「同意并安装」步骤由 MIUI 系统弹出的安全/账号验证界面接管（测试机需输入小米账号密码），属于系统侧限制，应用已完成下载、校验并正确调起系统安装器。
- 13 Ultra 本轮连接时设备离线（`192.168.31.11:40155` 拒绝连接），未重复执行 v1.7.0 真机回归；该机在 v1.6.9 已通过双机验证。

## 反馈

遇到问题请提交 **Issue**（设置 → 问题反馈可自动带入诊断信息），并附上机型 / Android 版本 / ROM 版本、Shizuku 版本、复现步骤与相关日志行。

## 免责声明

本项目为个人学习与技术研究项目，与 Shizuku、小米、红米、Google 等无任何关联；修改系统设置与授予 Shizuku 权限存在风险，使用后果由使用者自行承担。应用默认不联网、不收集、不上传任何个人信息；仅在你主动使用「检查更新 / 问题反馈」时访问 GitHub。完整说明见 `README.md`。
