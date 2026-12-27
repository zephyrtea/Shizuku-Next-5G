# Shizuku-Next-5G v1.7.1 · 交互与体验整改

> 基于 Shizuku、免 root 的双卡 5G 独立开关。无需桌面图标，在面板或控制中心磁贴里分别控制卡 1 / 卡 2 的 5G 开关。

在 v1.7.0 基础上完成一轮交互与体验整改：合并重复的反馈入口、统一下载与日志文件目录、更新下载不续传且取消 / 失败 / 退出即清理、更新弹窗改为底部 BottomSheet 并保留边距、全应用补充操作反馈并统一白底深字 Toast、重绘应用图标（纯白底 + 深灰偏蓝黑 5G）；写入核心、磁贴逻辑与其他 UI 保持不变。状态栏快捷磁贴图标未改动。

---

## 变更明细

### 1. 页面职责评估与合并（消除重复入口）

- 评估对象：设置页「问题反馈」条目 vs「关于与反馈」页内「反馈模板」按钮。
- 结论：两者同属反馈能力、生成同一模板与目标，入口重复 → 保留单一反馈入口。
- 调整：
  - 「关于与反馈」更名为 **关于应用**（副标题「机型、版本、运行环境与隐私协议」），页面移除「反馈模板」按钮及其协程，只保留机型 / 磁贴名 / 版本 / 运行环境 / 隐私协议 / 开源许可。
  - **问题反馈**成为唯一反馈入口：有浏览器时打开 GitHub Issues 并 toast「已打开 GitHub Issues，可编辑后提交」；无可用浏览器时自动回退为复制完整反馈模板并 toast「未找到浏览器，已复制反馈模板，可粘贴到 GitHub 提交」。
  - 删除不再使用的 `feedback_template` 字符串资源。

### 2. 文件目录统一（`Download/双卡5G开关/`）

- 新增 `data/AppStorage.kt`：所有导出与更新下载经 MediaStore 写入 `Download/双卡5G开关/`（`RELATIVE_PATH = Download/双卡5G开关/`，minSdk 30 无需存储权限）。
- 日志导出、诊断报告导出、崩溃日志、筛选 / 错误码导出与更新安装包全部落在该专属子目录；不再写入私有缓存或 Download 根目录。
- 导出提示文案统一为「已导出到 Download/双卡5G开关/<文件名>」；启动时清理旧版遗留的 `cache/update` 目录。

### 3. 更新下载：禁用断点续传 + 即时清理

- 下载请求不携带 `Range`，仅接受 HTTP 200（拒绝 206 部分内容），每次均为完整全新下载。
- 下载前清理目录内旧更新包；写入使用 MediaStore `IS_PENDING=1`（系统可见为 `.pending-*`），校验通过后再取消 pending 并写入实际 `SIZE`。
- 中途取消、下载失败、退出 App 时均删除本次未完成的文件与记录：
  - 下载器 `finally` 兜底清理；
  - `MainActivity.onDestroy` 兜底调用 `cleanupPendingUpdateApks`；
  - 启动时 `cleanupOnAppStart` 清理 pending 记录与本目录残留。
- 移除 `FileProvider` 与 `res/xml/file_paths.xml`；下载完成后自行解析 APK 内 `AndroidManifest.xml`（AXML 字符串池 + 根标签 `package` 属性）校验包名，再以 `content://` URI + 读权限直接调起系统安装器。

### 4. 底部 BottomSheet 弹窗

- 更新日志与下载进度弹窗共用 `UpdateBottomSheet`：全屏遮罩 + 底部悬浮卡片（四角 24dp 圆角），左右各留 12dp、底部为 `navigationBarsPadding + 12dp`，不紧贴屏幕底边；最大高度 76% 屏高，正文可滚动，点遮罩 / 返回键 / 按钮均可取消。
- 两个弹窗共用同一按钮行（左右 20dp / 底部 18dp，「取消 + 主按钮」）；下载弹窗标题与版本号同为 20dp 横向内边距，与进度条、按钮对齐。
- 取消下载后新增提示「已取消下载，未完成的文件已清理」。

### 5. 操作反馈补全与统一白底 Toast

- Toast 统一为**白底圆角悬浮条 + 深色文字 `#1F2329`**（轻阴影 + 细描边），成功 / 失败仅用左侧小图标颜色区分（绿 / 红）；深色主题下同样清晰可读。
- 补充缺少反馈的操作：Shizuku 授权成功 / 被拒绝、正在打开 Shizuku、已授予电话权限、电池优化跳转（成功 / 失败）、关闭新手引导、问题反馈打开 / 复制兜底、更新下载完成 / 取消 / 安装包校验失败 / 无法调起安装器等。

### 6. 应用图标重绘（磁贴图标不变）

- 重绘 `drawable-*/ic_app_icon.webp` 五档应用图标：背景由黑底改为纯白 `#FFFFFF`，保留「5G」字形与居中排版，文字改为深灰偏蓝黑 `#1F2937`；逐像素沿用原 alpha，圆角轮廓不变。
- 状态栏快捷磁贴图标 `ic_tile_5g.webp` 保持原样，未改动（sha256 校验一致）。

---

## 版本信息

| 项目 | 值 |
| --- | --- |
| 文件 | `Shizuku-Next-5G-v1.7.1-release.apk`（另附 `双卡5G开关-v1.7.1-release.apk` 同内容） |
| 大小 | 1,575,071 字节（约 1.5 MB） |
| SHA-256 | `2a0cf8fd0ff7c46f7ae8c551ce7c0a13d10a2597874cefb7c44cae433f104f84` |
| 架构 | arm64-v8a |
| 版本 | versionCode 61 / versionName 1.7.1 |
| 包名 | `com.tool.dualsim5g`（与 v1.7.0 同签名，可直接覆盖安装） |
| 最低 / 目标 | minSdk 30（Android 11）/ targetSdk 37 |

```bash
adb install -r Shizuku-Next-5G-v1.7.1-release.apk
```

升级前若已授权 Shizuku / 已开启「安装未知应用」，覆盖安装后偏好与授权保留。

---

## 验证

- `assembleRelease` 通过，APK 1,575,071 字节，versionCode 61 / versionName 1.7.1，SHA-256 `2a0cf8fd0ff7c46f7ae8c551ce7c0a13d10a2597874cefb7c44cae433f104f84`。
- MIX 2S（Android 13 / MIUI 14）实测：
  - 设置页「关于」分组为 检查更新 / 问题反馈 / 关于应用；「关于应用」页无「反馈模板」按钮；检查更新提示白底深字「已是最新版 v1.7.1」。
  - 日志导出 / 诊断报告导出写入 `/storage/emulated/0/Download/双卡5G开关/`，toast 文案为「已导出到 Download/双卡5G开关/…」；崩溃日志经同一 `exportText` 落盘。
  - 问题反馈跳转 GitHub Issues 并显示「已打开 GitHub Issues，可编辑后提交」。
  - 临时 1.6.8 测试包：检查更新弹出底部 BottomSheet「更新日志」（实测卡片白色区域 x=33..1046 / 1080，底边距 34px ≈ 12dp）；「正在下载」BottomSheet 同样式同边距；下载完成生成 `Download/双卡5G开关/Shizuku-Next-5G-v1.6.9-release.apk`（1,545,869 字节）并自动调起 MIUI 系统安装器；下载途中点「取消」后目录内无任何 `.apk` / `.pending-*` 残留，停留设置页。
  - 重装后系统「应用信息」页显示白底深灰蓝黑「5G」新图标；`ic_tile_5g.webp` sha256 未变。
- 说明：MIUI 系统安装器最后一步需小米账号密码（系统侧限制），自动化无法完成最终安装；应用侧下载 → 校验 → 调起安装器已验证。13 Ultra 本轮离线（`192.168.31.11:40155` 拒绝连接），未重复回归。

---

## 历史版本要点

- **v1.7.0**（versionCode 60）：设置页新增「检查更新」「问题反馈」；应用内更新日志 / 下载弹窗；包体积优化（R8 + 资源裁剪 + WebP）。
- **v1.6.9**（versionCode 59）：首个公开版本，基于 Shizuku 的双卡 5G 独立开关、快捷磁贴与诊断工具集。
