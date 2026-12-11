# PixelBox 隐私沙盒（类 GrapheneOS 应用级隐私）

本分支（`develop`）在 BlackBox / PixelBox 容器层实现了一整套**按虚拟应用生效**的隐私控制。所有开关都位于：

- **应用管理器 → 长按应用 → 隐私沙盒**
- **设置 → 应用锁与伪装**（整个 App 的密码锁、胁迫密码、计算器/日历伪装）

配置保存在引擎私有目录，不在被沙盒应用自己的数据目录里；虚拟应用无法读取或篡改策略。

## 已实现

| # | 功能 | 实现位置 | 说明 |
|---|---|---|---|
| 1 | 存储作用域 | `IOCore`、`SystemProviderStub`、`ProviderScopeFilter` | `/sdcard`、`/storage/emulated/0`、`/storage/self/primary`、`/mnt/sdcard` 重定向到该应用独立空目录；MediaStore 查询只返回用户映射进作用域的行；`openFile/openAssetFile/openTypedAssetFile` 只允许已查询到并被放行的媒体 ID。 |
| 2 | 联系人作用域 | `ContentProviderStub`、`ProviderScopeFilter` | 联系人/Phone/Email 查询按 `_id`/`contact_id` 过滤；未勾选返回空 `MatrixCursor`；联系人头像的 `openFile` 也按白名单拦截。 |
| 3 | 剪贴板隔离与审计 | `IClipboardProxy`、`VirtualClipboard` | 每个虚拟应用独立虚拟剪贴板（隔离 / 始终空 / 直通），读写记录到审计日志。 |
| 4 | 权限伪装与空白数据 | `IPackageManagerProxy`、`IAppOpsManagerProxy`、Provider 过滤 | 敏感权限可显示为 GRANTED；通话记录、短信/彩信、日历查询返回空；定位可返回空或指定经纬度；宿主缺少权限时返回空数据而不是崩溃。 |
| 5 | 传感器开关 | `SensorScope` | 清空应用与 Activity 的 `SensorManager` 传感器列表，`getSensorList()`/`getDefaultSensor()` 为空。 |
| 6 | 每应用设备指纹 | `PrivacyRuntime`、`FingerprintGenerator`、`SettingsSpoof`、`ITelephonyManagerProxy`、`IWifiManagerProxy` | Android ID、OAID/AAID、IMEI/MEID/IMSI、Wi-Fi MAC/SSID/BSSID、蓝牙地址（`BluetoothAdapter` 静态字段 + Settings 键）、Build 机型/指纹、`/proc/cpuinfo`。可一键重置。 |
| 7 | 麦克风静音 | `PrivacyAudio.cpp` | Hook `android::AudioRecord::read()`（arm64/armv7 两套符号），所有 Java 读取路径返回全 0 PCM。 |
| 8 | 单应用断网 | `NetworkScope.cpp` | Hook libc `connect`/`sendto`，返回 `EACCES`；本机回环放行。 |
| 9 | 分应用代理 / 防局域网 / 追踪器 | `NetworkScope.cpp`、`TrackerDomains` | SOCKS5（含用户名密码）与 HTTP CONNECT；拦截 10/8、172.16/12、192.168/16、169.254/16、100.64/10、IPv6 ULA/链路本地；DNS 阶段拦截内置广告/分析域名。 |
| 10 | 严格应用列表隐藏 | `BPackageManager`、`IPackageManagerProxy` | 过滤 `getInstalledPackages`、`getInstalledApplications`、`queryIntentActivities`、`resolveIntent/Service`、`getPackagesForUid`；可配置放行应用。 |
| 11 | 跨应用 Intent 隔离 | `IActivityManagerProxy` | 拦截 `startActivity*`、`startService*`、`bindService`、广播，阻断未放行包。 |
| 12 | 胁迫密码 / 一键自毁 | `AppLockManager`、`LockActivity`、`PrivacyWiper` | 输入胁迫密码后静默销毁全部虚拟空间（含引擎服务进程），不进入真实空间。 |
| 13 | 阅后即焚 | `EphemeralSession`、`PrivacyWiper`、`LaunchLoadingActivity` | 应用退到后台 8 秒后销毁数据、缓存、Cookie 并重新随机化指纹；每次启动前也会清理一次，防止系统杀进程导致残留。 |
| 14 | 防截屏 | `IWindowSessionProxy` | 给沙盒窗口强制 `FLAG_SECURE`，最近任务快照为空白。 |
| 15 | 应用锁与伪装 | `AppLockManager`、`LockActivity`、launcher alias | 密码锁；计算器伪装（输入密码后按 `=` 解锁）、日历伪装（连续点标题 3 次后输入密码）；图标与名称随伪装切换。 |

## 已知限制 / 未实现

以下功能在**无 root、纯用户态容器**里无法可靠实现，本分支没有放占位开关：

1. **摄像头虚拟黑帧/指定图片**：需要替换 Camera2/Camera1 的采集管线（native camera provider/GL 回调），用户态 Hook 无法稳定做到；强行拦截 `CameraService` 会导致大量应用直接崩溃。**未实现**。
2. **DRM Widevine ID**：`MediaDrm` 的设备唯一 ID 由 native mediadrm 服务提供，Java/Binder 层无法伪造。**未实现**。
3. **DoH（加密 DNS）**：当前只做了 `getaddrinfo` 域名拦截，没有内置 DoH 客户端；应用仍可能使用自身 DoH/DoT 绕过。**未实现**。
4. **NetworkInterface 查询隐藏**：已阻断局域网连接/扫描，但 `NetworkInterface.getNetworkInterfaces()` 仍能看到接口列表。**未实现**。
5. **/data/app、/data/data 目录遍历隐藏**：包管理器 API 已隐藏，精确路径的 stat/open 未做全量重定向；目录列表仍可能看到条目。**部分实现**。
6. **最近任务真正模糊**：使用 `FLAG_SECURE` 让最近任务快照变空白（比模糊更强），没有做“模糊”渲染。**部分实现**。
7. **原生传感器直读**：只处理了 Java `SensorManager`；直接调用 NDK `ASensorManager` 的应用可绕过。**部分实现**。
8. **剪贴板读取弹窗提示**：实现了隔离 + 审计日志 + 一键空返回，没有实时弹窗。**部分实现**。
9. **胁迫密码的“空壳空间”分支**：实现了销毁分支；没有实现“进入无敏感数据的伪装空间”。**部分实现**（二选一）。
10. **分应用代理的 UDP/QUIC**：TCP 代理已实现；UDP 未代理，QUIC 可能绕过代理（仍受断网/局域网开关约束）。**部分实现**。

## 构建

GitHub Actions 的 `Build APKs` 工作流在 `develop` 分支上执行：

```bash
./gradlew assembleDebug assembleRelease :Bcore:assembleDebug :Bcore:assembleRelease
```

产物在 `app/build/outputs/apk/`。
