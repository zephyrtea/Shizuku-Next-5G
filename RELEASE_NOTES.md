# Shizuku-Next-5G v1.8.0 · 更新缓存 / Shizuku 未安装引导 / 导出选中日志 / 恢复默认设置 / 实时监听 / 诊断保存

> 基于 Shizuku、免 root 的双卡 5G 独立开关。无需桌面图标，在面板或控制中心磁贴里分别控制卡 1 / 卡 2 的 5G 开关。

在 v1.7.5 基础上完成「建议新增功能 6 项 + UI / 交互打磨 + 代码质量清理」：检查更新增加 10 分钟内存缓存与 403 / 429 限流提示；未安装 Shizuku 时开关页与引导第 3 页提供「下载 Shizuku」；日志页新增「导出选中」（选区按条目记录，新日志到来不打断选择）；设置页新增「恢复默认设置」二次确认；新增实时状态监听（服务状态 / 显示信息变化后静默刷新）；诊断报告页新增「保存报告」，诊断报告与问题反馈在全局日志关闭时也会附带最近 20 条运行日志。同时做了引导首帧判定、触控尺寸、日志刻度条聚合、历史徽章按结果枚举判色等打磨，并把 ViewModel / 设置页 / 诊断 / 授权返回的硬编码中文提示全部资源化。写入核心与磁贴逻辑未改动；A 类生命周期问题与 E 类存储 / 缓存清理本轮未选，保持原样。

---

## v1.8.0 更新（新功能 6 项 + UI 打磨 + 代码清理）

### 1. 新增与增强

- **更新检查缓存 + 限流提示**（`data/UpdateChecker.kt`）：`checkLatest(currentVersion, force)` 增加 10 分钟内存缓存（`SystemClock.elapsedRealtime` 计时，按当前版本号区分），仅缓存「有新版本 / 已是最新」两种结果，网络与 HTTP 错误不缓存；设置页检查更新在 HTTP 403 / 429 时单独提示「GitHub 接口请求过于频繁，请稍后再试」，其余 HTTP 错误仍显示状态码。
- **Shizuku 未安装引导**：开关页写权限卡片在未安装 Shizuku 时把「打开 Shizuku」换成「下载 Shizuku」（`Lucide.ExternalLink`，主色），点击打开 `github.com/RikkaApps/Shizuku/releases` 并提示「正在打开 Shizuku 下载页」，失败提示「无法打开链接」；已安装仍为「打开 Shizuku」。引导第 3 页环境检查的「Shizuku 服务」行在未安装时点击同样打开下载页（已安装 / 未运行 → 打开 Shizuku），说明文案改为「未安装，点此去下载」。
- **日志页：导出选中 + 导出筛选**（`ui/LogsTab.kt`）：多选从「按下标」改为「按条目」（`Set<LogEntry>`），新日志到来只剔除已不存在的项、不打断选区；多选操作条在「复制选中」旁新增「导出选中」，导出 `双卡5G开关-日志-选中-yyyyMMdd-HHmmss.txt`（仅选中条目）；「导出筛选」文件名统一为 `…-日志-筛选-…`。
- **一键恢复默认设置**（`Prefs.resetAll` + 设置页「关于」分组下方新卡片）：二次确认弹窗说明「外观、磁贴名称与点击方式、写入选项、全局日志、隐藏后台将恢复默认值；运行日志与切换历史不会清空。」确认后移除 `theme / tile_label / tile_mode / force_all / align_mask / global_log / hide_bg / log_level` 键，并把 `MiuiSettings` 对齐位图开关同步回开、关闭 `LogBus`、刷新 UI 状态与磁贴，提示「已恢复默认设置」；切换历史、引导标记、双卡配置与调试注入项不受影响。
- **实时 5G 状态监听**（新建 `data/RadioStateWatcher.kt`）：Android 12+ 用 `TelephonyCallback` 同时监听 `ServiceStateListener` 与 `DisplayInfoListener`（信号强度 / 数据制式等显示信息变化），Android 11 回退 `PhoneStateListener`；无 `READ_PHONE_STATE` 时不注册。`MainActivity` 在 `onResume` / 授权回调懒注册，`onPause` 注销，`onDestroy` 清理；回调经 700ms 防抖复用既有静默刷新（不弹提示、不打断操作）。
- **诊断报告一键保存 + 反馈自动附带最近日志**：诊断报告页顶部下载按钮与结论卡均新增「保存报告」（构建中提示「报告生成中，请稍候」），导出 `双卡5G开关-诊断-yyyyMMdd-HHmmss.txt`，成功 / 失败均有提示；`buildReport` 与 `buildIssueDiagnostics` 在内存中有日志时（无论全局日志当前是否开启）都会附带最近 20 条运行日志，反馈文案标明「最近 N 条 / 共 M 条」并在全局日志关闭时追加说明，报告则保留「全局日志：已开启 / 未开启（不含切换步骤日志…）」状态行。

### 2. UI / 交互打磨

- 新手引导判定改为 `LaunchedEffect(Unit)` 首帧读取 `Prefs.onboardDone`，读取完成前只显示空白占位与 loading 覆盖层，去掉原先 600ms `delay`，不再先闪一帧主界面。
- 触控尺寸统一放大：引导关闭按钮 44dp → 48dp；诊断报告页操作按钮 34dp → 40dp；日志筛选胶囊 30dp → 34dp；日志文本按钮 30dp → 36dp、日志操作按钮 30dp → 36dp；设置页调试注入错误码按钮 32dp → 34dp。
- 日志刻度条（`LogTimelineBar`）：日志很多、单段宽度不足 3dp 时自动按桶聚合，桶内取最严重级别（错误 > 警告 > 成功 > 命令）着色，点击按桶定位到桶内第一条日志。
- 历史徽章改由 `HistoryStore.resultKind(result)` 枚举判色（`HistoryResult`：OK / ABORTED / ABORTED_INCOMPLETE / FAILED / DISCONNECTED / BUSY），不再靠字符串包含判断；「已中止·回滚未完成」归红色，「已中止·已回滚」「被占用·未执行」归黄色。
- 主题颜色方案 `remember` 化，避免每次重组重建 `ColorScheme`；磁贴预览双开副标题资源化（「卡 1 开 · 卡 2 开」）；`diag_title` / `privacy_title` / `guide_onboarding` 补上无障碍 `contentDescription`。

### 3. 代码质量 / 硬编码 / 日志 / 资源清理

- `PanelViewModel` 内全部硬编码中文 toast 改为字符串资源（授权失败、无可用卡、状态未知、已全开 / 已全关、切换中、飞行模式、卡槽不支持、中止回滚结果、写入失败回滚结果、跳过卡提示、按实际同步、清空日志 / 历史、写权限结果等），`HistoryStore.add` 统一使用 `RESULT_*` 常量与 `resultKind`。
- 设置页页脚第二行（「Shizuku vN（已运行）/ 未运行 / 未安装 · Android x (API n) · 写入层 + 对齐位图」）、调试注入块文案与授权时间格式全部资源化；`MiuiSettings.grantNow / ensureGrant` 的返回文案改为资源；`ExportUtil` 用 `ThreadLocal<SimpleDateFormat>` 替换共享 `SimpleDateFormat`。
- 新增公共跳转函数 `openInBrowser` / `openAppDetailsPage` / `openBatteryOptimizationPage`，设置页、引导页、更新检查共用；`DiagReporter` 抽出 `USVC_KEY` / `DEGRADE_KEY` / `slotSection(slot)` 常量供正文输出与报告页解析共用。
- 删除未使用字符串（`hist_ok` 等）、恢复 `link_open_failed` 使用、清理未用 import；Debug 故障注入的 `Prefs` 订阅加 `BuildConfig.DEBUG` 门控，release 不再注册。

### 4. 验证（MIX 2S，Android 13 / MIUI 14）

- 真机验证通过：检查更新二次点击走缓存立即出「已是最新版 v1.8.0」；日志页长按多选 →「导出选中」生成 `-选中-` 文件且只含选中条目、「导出筛选」生成 `-筛选-` 文件含全部 2 条，刷新新增日志后仍保持「已选 1 条」；「恢复默认设置」确认弹窗居中覆盖底栏，确认后主题回到跟随系统、点击方式回到按配置、尝试全部写入层关、对齐位图开、全局日志关、隐藏后台开并提示「已恢复默认设置」；诊断报告页「保存报告」生成 `双卡5G开关-诊断-*.txt`；关闭全局日志后报告仍显示「最近运行日志（最多 20 条）」4 条并注明「全局日志：未开启」；引导第 3 页环境检查、实时监听（`dumpsys telephony.registry`：前台注册 events=[1, 21]、按 Home 注销、回前台重新注册）；问题反馈入口正常弹出未开启全局日志提示并打开 GitHub Issues。
- 调试中发现并修复：设置页「恢复默认设置」确认弹窗最初直接放在设置页滚动内容里，会被底栏遮挡且随内容滚动；改为与「全局日志未开启」提示一致的独立 `Dialog` 窗口后复测正常。
- 未安装 Shizuku 场景的下载按钮文案与 403 / 429 限流分支在已装 Shizuku、网络正常的真机上无法直接复现，仅做编译与代码核对。
- 最终 APK：1,583,003 字节，versionCode 66 / versionName 1.8.0，SHA-256 `f5b96c930c6c337289b653aa4b04985ca38e60f5fbaf00e85db0ead62a12be21`。

---

## v1.7.5 更新（修复弹窗滑动亮度异常）

### 1. 问题根因

- 「更新日志」BottomSheet 的遮罩（点空白关闭）与卡片（阻止点击穿透）原先使用 `miuixClickable(radius = 0.dp)`：它带有 `SoftIndication` 按压指示（浅色主题 8% 黑色蒙层）。
- 手指按下日志区域准备上下滑动时，卡片父级的 `clickable` 收到 `PressInteraction.Press`，整张白色卡片立即叠一层黑色蒙层（实测纯白 `255` → `235`）；滑动被内层 `verticalScroll` 消费后触发 `Cancel`，蒙层又弹回 `255`。反复上下滑动即表现为弹窗亮度忽明忽暗。
- 同样的按压拦截写法也存在于「确认弹窗」「网络隐私协议弹窗」「改磁贴名弹窗」「全局日志提示弹窗」，这些弹窗的可滚动正文（如隐私协议）也有同类闪烁。

### 2. 修复

- 在 `ui/Components.kt` 新增 `Modifier.tapSink(onClick)`：使用 `clickable(interactionSource, indication = null)` 仅消费点击、不绘制任何按压指示。
- 所有弹窗的遮罩与卡片拦截层统一改为 `tapSink()`：更新日志 / 下载进度 BottomSheet、确认弹窗、网络隐私协议弹窗、改磁贴名弹窗、全局日志未开启提示弹窗；弹窗内的按钮仍保留原有 `miuixClickable` 按压反馈，交互与关闭行为不变。

### 3. 验证（MIX 2S，Android 13 / MIUI 14）

- 在更新日志弹窗内按下 / 拖动 / 连续上下滑动：卡片白色区域采样始终为 `(255, 255, 255)`，遮罩始终为 `(58, 58, 59)`（修复前按下即变为 `(235, 235, 235)`）；日志滚动正常，点「取消」与点遮罩关闭正常。
- 在「关于应用 → 隐私协议」弹窗内按住并滚动正文：卡片同样保持 `(255, 255, 255)`，点遮罩关闭正常。
- 最终 APK：1,577,295 字节，versionCode 65 / versionName 1.7.5，SHA-256 `7ff275333b901777529890c49d1aba41e4c9d0cb1ce54051009089793962be18`。

---
## v1.7.4 更新（全屏新手引导 + 问题反馈诊断增强）

### 1. 诊断信息对「5G 切换不生效」的依赖评估

- **不依赖全局日志**：最近切换记录（`HistoryStore`，独立持久化，始终记录）、逐卡当前状态（MIUI 5G 开关、AOSP 位图 `mask`、NR(bit19) / LTE(bit12) / LTE_CA(bit18)、`nrState`、数据制式、源头键 `fiveg_user_enable` 与写权限、一致性判定）——这些在全局日志关闭时同样可采集。
- **依赖全局日志**：写入通道 / 后端细节、写入步骤与失败原因、重试与回读校验过程（`LogBus`，仅「全局日志」开启时记录，默认关闭）。
- 结论：诊断报告与问题反馈均改为**两层都带**——静态状态与最近切换记录始终附带；全局日志未开启时给出明确说明与一键开启入口。

### 2. 问题反馈诊断增强（`DiagReporter.buildIssueDiagnostics` + `Feedback.issueBody`）

- 反馈正文的诊断信息在设备型号 / Android / Shizuku 状态 / SIM 卡槽 / App 版本之后追加：
  - 写入通道；源头键 `fiveg_user_enable`（raw → 值（来源）· 写权限 直写 / shell）；对齐 AOSP 位图与写入层；
  - 在用车（`AospBridge.listSubs`）；一致性（`BothSlots.consistency`）；
  - 逐卡：subId / slot、MIUI 5G 开关、AOSP 位图 describe → 状态、5G/4G 位（NR(5G bit19) / LTE(4G bit12) / LTE_CA(bit18)）、数据制式（`AospBridge.typeName`）+ `nrState`、最终判定 + 来源；
  - 最近切换记录（最多 8 条）；
  - 全局日志：已开启时附最近 10 条摘要；未开启时注明「不含切换步骤 / 写入失败细节，在设置页开启后复现一次切换再提交更易定位」。
- 诊断报告页（`buildReport`）同步增强：每卡新增「5G/4G 位」行；新增「全局日志: 已开启（当前 N 条）/ 未开启…」行，已开启时附「最近运行日志（最多 20 条）」。

### 3. 全局日志未开启时点「问题反馈」弹出提示

- 新增居中提示弹窗（独立 `Dialog` 窗口，覆盖底栏）：标题「全局日志未开启」，说明诊断已含 5G/4G 状态与最近切换记录，但定位「5G 切换不生效」所需的写入步骤日志只记录在全局日志中，建议开启后复现一次切换再反馈。
- 按钮：「仍然反馈」（浅灰底，直接反馈）与「开启并反馈」（蓝底 `#4980F7`）：点击后先开启全局日志，再复制含最新日志的诊断并打开 Issues；全局日志已开启时点「问题反馈」不再弹窗，直接进入反馈流程。
- 修复 `setGlobalLog` 的竞态：先同步 `LogBus` 使能位与 UI 状态，再异步落盘 DataStore，确保「开启并反馈」生成的诊断立即显示「全局日志：已开启」。

### 4. 全屏新手引导（`ui/OnboardingGuide.kt`，替换原 `OnboardingOverlay.kt` + `data/OnboardingState.kt`）

- 仅首次打开自动进入（延迟 600ms 读取 `onboard_done`）；返回键逐页回退，第 1 页返回 / 右上角 × 关闭并记住不再自动弹出；设置页「新手引导」可随时重放（Toast「已打开新手引导」）；「完成」退出并 Toast「引导已完成，开始使用吧」。
- 样式对齐参考截图（背景 `#F7F7F7`，白色卡片圆角 16dp）：顶部栏 52dp（右上 × 关闭；第 2/3 页左上显示应用名）；底部等宽「上一步 / 下一步（完成）」高 50dp、圆角 16dp、左右 24dp、间距 12dp、底边 18dp，主按钮 `#4980F7` 白字、次按钮 `#F0F0F0` 深字，禁用态浅灰。
- **第 1 页 软件介绍**：居中 ToggleLeft 图标 104dp + 标题 28sp + 说明；「上一步」禁用。
- **第 2 页 隐私与声明**：ShieldCheck 图标 58dp + 标题 + 说明；紧凑白色声明卡片（高度随内容、上限 220dp、内部独立滚动，内边距 18 / 14dp）显示「最后更新」与隐私正文；下方 56dp 白色同意条（22dp 圆形勾选，选中蓝底白勾）+「我已阅读并同意上述条款」；未勾选点「下一步」Toast「请先勾选「我已阅读并同意上述条款」」。
- **第 3 页 环境检查**：Settings 图标 56dp + 标题 + 说明；5 张权限卡片（电话权限 / Shizuku 服务 / Shizuku 授权 / 写权限（直写） / 电池优化），已获取显示蓝色勾、未获取显示红色叉并带说明（未授权，点此去授权 / 未安装，点此查看 / 未运行，点此去启动 / 未获取，点此申请 / 未豁免，点此去设置）；点击条目按状态跳转：已授权→应用详情、否则申请电话权限；Shizuku 服务→打开 Shizuku；Shizuku 授权未授予→发起授权、已授予→打开 Shizuku；写权限未获取→立即申请、已获取→应用详情；电池优化→系统电池优化页（MIUI 为「应用智能省电」）；列表下方「重新检测」浅灰按钮高 50dp，调用状态刷新（自带「正在刷新 → 刷新成功 / 失败」提示条，引导页提示条抬升至按钮上方）。
- 清理：删除 `OnboardingOverlay.kt`、`OnboardingState.kt` 与 `Prefs` 的 `onboard_step` / `onboardStep()` / `setOnboardStep()`；`PanelViewModel` 删除 `onboardingDismissed` / `pauseOnboarding` / `replayOnboarding` / `isOnboardingDismissed`；删除旧引导字符串（`step1_desc`、`step1_line_*`、`step2_*`、`step3_*`、`finish_setup`、`guide_progress_fmt`、`step_prev_toast`、`step_next_fmt` 等）并新增全屏引导文案。

### 5. 验证（MIX 2S，Android 13 / MIUI 14，清数据后首启）

- 首启自动进入第 1 页；三页样式与参考图对照（卡片左右 24dp、隐私卡约 220dp 高且内部可滚动、同意条 56dp、按钮高 50dp / 底部 18dp、环境检查 5 项勾叉与说明）；未勾选同意点「下一步」Toast 正常；勾选后进入环境检查。
- 环境检查页实测：点「Shizuku 授权」→ 系统授权弹窗 → 允许后条目变蓝勾；点「写权限（直写）」→ 申请成功后条目变蓝勾；点「电池优化」→ 跳转 MIUI「应用智能省电」；点「重新检测」→ Toast「状态刷新成功」；上一步 / 返回键逐页回退；第 1 页返回关闭 → 主面板 + Toast「已关闭引导，可在设置页「新手引导」重新打开」；重启不再自动进入；设置页「新手引导」可重放。
- 问题反馈：全局日志关闭时点「问题反馈」弹出居中弹窗「全局日志未开启」；「仍然反馈」→ 复制并打开浏览器，剪贴板含「全局日志：未开启…」；「开启并反馈」→ 全局日志开关开启，剪贴板含「全局日志：已开启（当前 7 条），最近 7 条：…」及新增逐项诊断（从 Via 地址栏粘贴核对完整内容）；全局日志开启时点「问题反馈」直接跳转；诊断报告页显示「5G/4G 位: NR(5G bit19)=… · LTE(4G bit12)=… · LTE_CA(bit18)=…」。
- 测试说明：MIX 2S 无 SIM 卡（诊断中卡 1 / 卡 2 显示无卡）；测试期间授予了 Shizuku 授权与直写权限；测试结束已 `pm clear` 还原本机为全新安装状态。
- 最终 APK：1,577,295 字节，versionCode 64 / versionName 1.7.4，SHA-256 `21fb3db4f5cd93c7b043fa814786eb3701db03ed62f77b6ffc4921cc9e7305a4`。

---

## v1.7.3 更新（问题反馈复制诊断信息）

- **点「问题反馈」即复制完整反馈内容到剪贴板**：复制内容为「标题：… + 预置模板 + 诊断信息（设备型号 / Android 版本 / Shizuku 状态 / SIM 卡槽 / App 版本）」，部分 GitHub 客户端（如 GitHub Android App 选择「问题类型」后）可能不带入 URL 里的正文，此时长按正文粘贴即可补齐。
- **提示文案**：有浏览器时 Toast「已打开 GitHub Issues；诊断信息已复制到剪贴板，若正文未自动带入可长按粘贴」；无浏览器时 Toast「未找到浏览器，已复制反馈内容与诊断信息，可粘贴到 GitHub 提交」。
- **设置页副标题**更新为「前往 GitHub Issues 提交，自动带入并复制诊断信息」。
- 仅改动 `ui/SettingsTab.kt` 与 `strings.xml` 文案，其余 UI 与业务逻辑不变。
- 真机（MIX 2S）验证：点「问题反馈」后系统剪贴板读取弹窗中可见剪贴板内容以「标题：[问题反馈] MIX 2S Emerald Edition · Android 13…」开头；临时停用浏览器时应用内弹出白底深字 Toast（红色感叹号）「未找到浏览器，已复制反馈内容与诊断信息，可粘贴到 GitHub 提交」。
- 最终 APK：1,575,271 字节，versionCode 63 / versionName 1.7.3，SHA-256 `44b175d06040786798dd287e03fc7513289af5365eb11b9edee7da91e3003084`。

---

## v1.7.2 更新（弹窗样式对齐参考截图）

- **更新日志 BottomSheet**：白色悬浮卡片四角 32dp 大圆角、左右与底边各留 12dp 不贴边、最高约半屏；顶部居中标题「更新日志」（20sp SemiBold 纯黑）+ 居中副标题「v最新 · 当前 v本地」（15sp #333），间距 10dp；正文区左右 24dp：版本号大标题（20sp）→ 12dp → 分割线（1dp #D9D9D9）→ 14dp → 日期（13sp #666）→ 16dp → 更新日志正文（14sp / 行高 17.5sp #666，块间距 17dp，`###` 标题 SemiBold）。
- **下载中 BottomSheet**：同款卡片与边距；顶部 24dp、居中标题「正在下载」（20sp SemiBold 纯黑）→ 10dp → 居中版本号（15sp #333）→ 12dp → 进度条（高 6dp 全圆角，轨道 #F0F0F0、填充 #4980F7，左右 24dp）→ 按钮行。
- **底部按钮行**：左右 24dp、上 18dp、下 24dp，两按钮等宽、间距 12dp、高 49dp、圆角 16dp、16sp Medium；「取消」浅灰底 `#F0F0F0` + 深字 `#303030`；「下载并安装」蓝底 `#4980F7` + 白字；「下载中」禁用态为同色 30% 透明淡蓝底 + 白字。
- 深色模式沿用主题卡片 / 文字色，按钮与进度条强调色保持一致；仅涉及 `ui/UpdateSheets.kt`，其余 UI 与业务逻辑未改。
- 真机（MIX 2S，1080×2160 @2.75x）实测：下载弹窗卡片高 523px ≈ 190dp（参考图 664px @3.5x ≈ 190dp）、左右与底边距 33px = 12dp、按钮高 135px ≈ 49dp、进度条→按钮 51px ≈ 18.5dp；更新日志弹窗卡片高约 392dp（半屏上限），标题 / 副标题 / 版本号 / 分割线 / 日期 / 正文位置与参考图比例一致。
- 最终 APK：1,575,071 字节，versionCode 62 / versionName 1.7.2，SHA-256 `495cf81417e9c2d747439ace2fb5d50098dae5d947efd8506b39f383801bd08f`。

---

## v1.7.1 变更明细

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

### 4. 底部 BottomSheet 弹窗（v1.7.2 已按参考截图进一步对齐，详见上方）

- 更新日志与下载进度弹窗共用 `UpdateBottomSheet`：全屏遮罩 + 底部悬浮白色卡片，左右与底边均留 12dp，不紧贴屏幕底边；正文可滚动，点遮罩 / 返回键 / 按钮均可取消。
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
| 文件 | `Shizuku-Next-5G-v1.7.5-release.apk`（另附 `双卡5G开关-v1.7.5-release.apk` 同内容） |
| 大小 | 1,577,295 字节（约 1.5 MB） |
| SHA-256 | `7ff275333b901777529890c49d1aba41e4c9d0cb1ce54051009089793962be18` |
| 架构 | arm64-v8a |
| 版本 | versionCode 65 / versionName 1.7.5 |
| 包名 | `com.tool.dualsim5g`（与 v1.7.0 同签名，可直接覆盖安装） |
| 最低 / 目标 | minSdk 30（Android 11）/ targetSdk 37 |

```bash
adb install -r Shizuku-Next-5G-v1.7.5-release.apk
```

升级前若已授权 Shizuku / 已开启「安装未知应用」，覆盖安装后偏好与授权保留。

---

## 验证

- v1.7.5：见上方「v1.7.5 更新」第 3 节（更新日志与隐私协议弹窗按下 / 拖动 / 上下滑动亮度恒定，滚动与关闭正常）。
- v1.7.4：见上方「v1.7.4 更新」第 5 节（全屏三页引导、环境检查 5 项勾叉与跳转、反馈提示弹窗与剪贴板诊断全文核对均已通过）。
- v1.7.3：点「问题反馈」后剪贴板已写入「标题 + 模板 + 诊断信息」（系统剪贴板读取弹窗可见内容）；停用浏览器时应用内 Toast「未找到浏览器，已复制反馈内容与诊断信息，可粘贴到 GitHub 提交」正常显示。
- `assembleRelease` 通过，APK 1,575,071 字节，versionCode 61 / versionName 1.7.1，SHA-256 `495cf81417e9c2d747439ace2fb5d50098dae5d947efd8506b39f383801bd08f`。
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
