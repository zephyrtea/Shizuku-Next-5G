# Shizuku-Next-5G v1.8.3 · 「按配置」磁贴不再偶发全开 + 电池优化白名单直达

> 基于 Shizuku、免 root 的双卡 5G 独立开关。无需桌面图标，在面板或控制中心磁贴里分别控制卡 1 / 卡 2 的 5G 开关。

## 本次更新

### 修复
- 修复磁贴「按配置」模式下偶发把原本关闭的卡一并打开的问题（如开关页设为「卡 1 关 / 卡 2 开」，磁贴关闭后再点开却把卡 1 也打开）。
- 原因：点击磁贴时若某张卡瞬时读不到状态，旧逻辑会把它从判断中丢弃，只看到剩余卡均为关且配置全关，于是走「全部开启」兜底，把未知的那张卡也一起打开。
- 现在读取状态遇到未知卡会间隔 350ms 重试，最多 2 次；重试后仍有可用卡状态未知时，本次点击直接放弃并提示「状态读取失败，本次未执行」，绝不猜测写入。
- 磁贴日志补全未连接 / 未授权 / 超时等失败原因，状态未知时记录逐卡读取结果，便于排查。

### 新增
- 「电池优化」跳转升级：新手引导第 3 页「环境检查」与设置页「电池优化」条目共用同一跳转逻辑，点击直达本应用的省电策略 / 电量详情页。
- 小米 / 红米 / POCO：优先显式启动 `com.miui.powerkeeper` 的电量详情 / 省电策略页（`AppDetailActivity` → `HiddenAppsConfigActivity` → `HiddenAppsContainerManagementActivity`，自动携带包名与应用名 extra）；全部不可用时改用系统标准「请求忽略电池优化」Intent（`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` + `package:` URI），由系统路由到安全中心「电量详情」页（本应用耗电 + 省电策略四档）；再不可用依次回退系统「应用的电池使用情况」页与原系统电池优化列表。非小米设备保持原有跳转逻辑。
- 清单新增 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 权限与 `com.miui.powerkeeper` 的 `<queries>` 声明；设置页与引导页电池条目返回后照常刷新豁免状态。

## 安装包信息
- 文件：`Shizuku-Next-5G-v1.8.3-release.apk`
- 大小：1,583,083 字节（约 1.51 MB）
- SHA-256：`345f194cde4b462fad648311049251191bfb4f7b6332eda36ea49a523fa5b795`
- 版本：1.8.3（versionCode 69）· 包名 `com.tool.dualsim5g`
- 系统要求：Android 11+（arm64-v8a），需安装并授权 Shizuku
