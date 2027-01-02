# Changelog

All notable changes to **ModLab Sandbox** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [1.4.0p] - 2027-01-02

### Application 屬性客體繼承稽核：largeHeap
- 發現真問題：`<application>` 屬性由真實 host 套件決定，客體自己的宣告只出現在虛擬 ApplicationInfo。host 未宣告 `android:largeHeap`，slot 程序的 heap growth limit 在 bind 時被 clamp 到標準 memory class，宣告 `largeHeap=true` 的客體（遊戲、編輯器、影音 app）在沙盒內比正常安裝更早 OOM。
- 修復：host `<application>` 補 `android:largeHeap="true"`（僅提高上限、不預先配置）。同輪稽核記錄已知缺口於 `docs/ANDROID12_14_10_PLAN.md`：predictive back opt-in 與舊客體 `KEYCODE_BACK` 的取捨（需 stub 分組路由，未直接補宣告）、`attributionTags`、`directBootAware`、`networkSecurityConfig`、pointer tagging/memtag、`localeConfig`、`zygotePreloadName`/`appComponentFactory`。
- 修正版號同步：v1.4.0o 的 `ModLabVersion.VERSION_CODE` 漏同步（停在 154），本版三處同步為 156。
- 待 Sit 真機驗證：宣告 largeHeap 的客體 `Runtime.maxMemory()` 接近 large memory class（清單共通項 18），並依 `docs/DEVICE_TEST_10_13_14.md` 回傳 10/13/14 診斷；Android 12 裝置待找。未驗證前不宣稱各版本客體可用。

---

## [1.4.0o] - 2027-01-02

### Stub/host 宣告完整性：客體檔案分享授權、折疊機 uses-library、grammaticalGender
- 發現真問題：客體 URI 編碼在 stub authority 之下，系統核准客體 `FLAG_GRANT_READ/WRITE_URI_PERMISSION` 分享前查的是真實 stub provider 宣告；stub provider 未宣告 `grantUriPermissions`，客體以 FileProvider 分享檔案給外部 app 會被 UriGrantsManager 拒絕，外部 app 讀不到內容（虛擬 ProviderInfo 雖正確回報客體旗標）。
- 修復：全部 stub provider 補 `android:grantUriPermissions="true"`（維持 `exported=false`，僅 host uid 主動授權的特定 URI 可被外部讀寫）；host manifest 補 optional `<uses-library>` `androidx.window.extensions`/`androidx.window.sidecar`，客體 Jetpack WindowManager 在折疊機可載入 OEM 折疊擴充（`required=false`，無擴充裝置安裝不受影響）；stub activity `configChanges` 補 API 34 `grammaticalGender`，避免文法性別變更 recreate 客體。
- 待 Sit 真機驗證：客體分享相片/檔案給外部 app 可開啟（清單共通項 17），並依 `docs/DEVICE_TEST_10_13_14.md` 回傳 10/13/14 診斷；Android 12 裝置待找。未驗證前不宣稱各版本客體可用。

---

## [1.4.0n] - 2027-01-02

### Health Connect 權限宣告：補齊 android.permission.health.* 全組
- 發現真問題：客體以 host 身分請求 Health Connect 權限（API 34+ 平台模組、API ≤33 為 Health Connect APK），host 先前整組未宣告 `android.permission.health.*`，健身/健康客體所有資料型別在授權畫面直接自動拒絕、無授權路徑。
- 修復：依官方 Health Connect data types 表補齊全部 40 種資料型別 READ/WRITE 宣告（含 `EXERCISE_ROUTE`）與背景/歷史讀取 `READ_HEALTH_DATA_IN_BACKGROUND`/`READ_HEALTH_DATA_HISTORY`，共 82 個；另補 rationale activity alias（API 34+ `VIEW_PERMISSION_USAGE`+`HEALTH_PERMISSIONS`、API ≤33 `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE`，暫指向宿主主畫面）。宣告不等於授權，使用者仍在 Health Connect 逐型別以 host 身分核准，授權由客體共享。
- 待 Sit 真機驗證：Android 14 健身客體請求 Health Connect 出現授權畫面、核准後可讀寫、隱私政策連結可開啟宿主（清單 15c），並依 `docs/DEVICE_TEST_10_13_14.md` 回傳 10/13/14 診斷；Android 12 裝置待找。未驗證前不宣稱各版本客體可用。

---

## [1.4.0m] - 2027-01-02

### 客體 PiP / 多視窗：stub activity 補宣告
- 發現真問題：系統 ActivityRecord 帶的是 stub activity 的 ActivityInfo，stub 未宣告 `supportsPictureInPicture`，客體（影音/通話 app）呼叫 `enterPictureInPictureMode()` 會被系統拒絕，不論客體自己 manifest 是否宣告 PiP；API 31+ auto-enter 同樣以該旗標為前提。
- 修復：全部 stub activity（含 lane、landscape、translucent）補 `android:supportsPictureInPicture="true"` 與 `android:resizeableActivity="true"`；共用 `configChanges` 已含 `screenSize|smallestScreenSize|screenLayout|orientation`，PiP/分割畫面轉換不 recreate 客體。PiP 仍受 host 身分 per-app AppOps 開關管制。
- 待 Sit 真機驗證：支援 PiP 的客體播放中按 Home 進入子母畫面、還原不 recreate；分割畫面可 resize（清單共通項 16），並依 `docs/DEVICE_TEST_10_13_14.md` 回傳 10/13/14 診斷；Android 12 裝置待找。未驗證前不宣稱各版本客體可用。

---

## [1.4.0l] - 2027-01-02

### 客體常用權限宣告深挖稽核：補電話/SMS/生物辨識等漏宣告
- 發現真問題：權限檢查改寫為 host 身分後交真系統回答，host 未宣告的權限對所有客體直接自動拒絕。逐一核對 dangerous 與客體常用 normal 權限，整組漏宣告：電話/SMS/帳號（`READ_PHONE_NUMBERS`、`CALL_PHONE`、`ANSWER_PHONE_CALLS`、`READ_CALL_LOG`、`WRITE_CALL_LOG`、`USE_SIP`、`com.android.voicemail.permission.ADD_VOICEMAIL`、`SEND_SMS`/`RECEIVE_SMS`/`READ_SMS`/`RECEIVE_WAP_PUSH`/`RECEIVE_MMS`、`GET_ACCOUNTS`）與生物辨識/NFC 等 normal 權限（`USE_BIOMETRIC`/`USE_FINGERPRINT`、`NFC`、`CHANGE_WIFI_MULTICAST_STATE`、`ACCESS_NOTIFICATION_POLICY`、companion device、`RUN_USER_INITIATED_JOBS`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、`com.android.alarm.permission.SET_ALARM` 等）。宣告不等於授權，dangerous 權限仍由使用者在 runtime 對話框以 host 身分核准。
- 修復：host manifest 補齊上述宣告；lint ProtectedPermissions 查證 `READ_VOICEMAIL`/`WRITE_VOICEMAIL`、`HIDE_NON_SYSTEM_OVERLAY_WINDOWS`、`REQUEST_COMPANION_SELF_MANAGED` 為 system-only，不宣告。刻意不宣告 `REQUEST_INSTALL_PACKAGES`/`REQUEST_DELETE_PACKAGES`（繞過虛擬安裝）、`PACKAGE_USAGE_STATS`、`USE_EXACT_ALARM`、`HIGH_SAMPLING_RATE_SENSORS` 等，理由寫入 manifest 註解與規劃文件。
- 已知缺口：`RECEIVE_BOOT_COMPLETED` 無開機派發機制、API 34 `android.permission.health.*` 待稽核、客體 VPN/無障礙等特殊 service 需專用 stub，皆記錄於 `docs/ANDROID12_14_10_PLAN.md`。
- 待 Sit 真機驗證：客體請求 `READ_SMS`/`CALL_PHONE` 出現授權對話框、客體生物辨識可喚起（清單共通項 15），並依 `docs/DEVICE_TEST_10_13_14.md` 回傳 10/13/14 診斷；Android 12 裝置待找。未驗證前不宣稱各版本客體可用。

---

## [1.4.0k] - 2027-01-02

### 世代權限宣告深挖稽核：補四個漏宣告權限
- 發現真問題：逐世代核對 host manifest，`UWB_RANGING`（API 31）、`NEARBY_WIFI_DEVICES`（API 33）、`BODY_SENSORS_BACKGROUND`（API 33）、`USE_FULL_SCREEN_INTENT`（API 34 起 special app access）未宣告；客體以 host 身分請求時系統直接自動拒絕，Wi-Fi Aware/P2P、UWB 測距、背景身體感測、來電/鬧鐘全螢幕通知的授權路徑不存在。
- 修復：host manifest 補齊四個宣告（`NEARBY_WIFI_DEVICES` 不加 `neverForLocation`，比照 `BLUETOOTH_SCAN`）；舊系統未知權限自動忽略。`HIGH_SAMPLING_RATE_SENSORS` 維持不宣告，避免 health FGS 前置條件無感測授權即通過。
- 待 Sit 真機驗證：Android 13 客體請求 `NEARBY_WIFI_DEVICES` 出現授權對話框（清單 14b）；Android 14 客體全螢幕通知鎖屏接管（清單 14c），並依 `docs/DEVICE_TEST_10_13_14.md` 回傳 10/13/14 診斷；Android 12 裝置待找。未驗證前不宣稱各版本客體可用。

---

## [1.4.0j] - 2027-01-02

### Android 14 深挖稽核：客體前景服務 type
- 發現真問題：stub service 的 `foregroundServiceType` 只宣告 `specialUse`、host 只宣告 `FOREGROUND_SERVICE_SPECIAL_USE`；API 34+ manifest type 清單是 `startForeground()` 可用 type 上限且每種 type 另需對應權限，客體以 mediaPlayback/location/phoneCall 等 type 晉升前景會被拒。
- 修復：stub service 宣告全部客體可用 type（dataSync/mediaPlayback/phoneCall/location/connectedDevice/mediaProjection/camera/microphone/health/remoteMessaging/shortService/mediaProcessing/specialUse，不含 systemExempted）；host 補齊對應 `FOREGROUND_SERVICE_<TYPE>` 權限與 phoneCall 前置條件 `MANAGE_OWN_CALLS`。舊系統未知 type 名/權限自動忽略（與 specialUse 在 29–33 既有行為一致）。
- 待 Sit 真機驗證：Android 14 客體前景服務（mediaPlayback/phoneCall 等）晉升、29–33 安裝/啟動無礙，並依 `docs/DEVICE_TEST_10_13_14.md` 回傳 10/13/14 診斷；Android 12 裝置待找。未驗證前不宣稱各版本客體可用。

---

## [1.4.0i] - 2027-01-01

### Android 10 深挖稽核：activity_client 門檻修正
- 發現真問題：`ActivityClient` / `IActivityClientController` 是 Android 11（API 30）世代拆出的類，API 29 不存在（矩陣原寫「≤29」錯誤）；且 `ActivityClientProxy` 覆寫 `install()` 繞過 `minApiLevel` 檢查，API 29 會回 FAILED 而非 DEGRADED。
- 修復：門檻檢查抽為共用 `degradedBelowMinApiLevel()`（改用可注入的 `BinderContext.deviceSdkInt`），三個覆寫 `install()` 的 proxy 都先檢查，`activity_client` 門檻設 API 30；有單元測試。API 29 降級影響：lifecycle listener 與 moveActivityTaskToBack 改寫不可用，setTaskDescription 仍由 ActivityTaskManagerProxy 覆蓋。
- 新增真機清單 `docs/DEVICE_TEST_10_13_14.md`（共通 9 項 + Android 10/13/14 專屬項與預期 proxy 狀態）。
- 待 Sit 真機驗證：Android 10/13/14 以本版依清單實測並回傳診斷 JSON（特別確認 API 29 上 `activity_client`/`locale` 為 DEGRADED、`permissionmgr` 狀態）；Android 12 裝置待找。真機未驗證前不宣稱各版本客體可用。

---

## [1.4.0h] - 2027-01-01

### Android 10 靜態支援（minSdk 29）
- minSdk 30→29，支援範圍擴至 Android 10–17+（API 29–37）；Binder proxy 預設門檻同步降至 API 29，locale proxy 維持 API 33 門檻、API 29–32 明確 DEGRADED。
- 儲存路徑分代：新增 `StorageAccessCompat`——API 30+ 用全檔案存取，API 29 無此機制，改以 legacy `WRITE_EXTERNAL_STORAGE`（maxSdk 29）+ `requestLegacyExternalStorage` 授權；onboarding/settings 在 API 29 改發 runtime 權限請求，不開不存在的全檔案存取設定頁。
- `LegacyStoragePermissionBridge` 三世代分流：API 29 原生直通 READ/WRITE（不再誤翻成不存在的 `READ_MEDIA_*`）、API 30–32 只橋接已移除的 WRITE、API 33+ 維持媒體權限翻譯；皆有單元測試。
- API 30 符號守衛：exit-reason 歷史（`getHistoricalProcessExitReasons` / `ApplicationExitInfo`）與 `InstallSourceInfo` 在 API 29 直接降級，不載入不存在的類別。
- 待 Sit 真機驗證：Android 10 以本版實測（安裝/啟動、客體登入、legacy 儲存授權、診斷 `androidSdkInt`/`binder.services`/`STORAGE_IDENTITY`、dark theme / gesture nav）；Android 13/14 亦可以本版取代 v1.4.0g 補測；Android 12 裝置待找。真機未驗證前不宣稱 Android 10 客體可用。

---

## [1.4.0g] - 2027-01-01

### Android 12 靜態稽核與精確鬧鐘修復
- Android 12（API 31/32）靜態稽核完成：S 守衛（dynamic color、AttributionSource、BackgroundServiceStartNotAllowedException 以類名比對）、藍牙權限分版（legacy maxSdk 30 + SCAN/CONNECT/ADVERTISE）、core-splashscreen 回溯、Binder 矩陣 31/32（locale 仍 DEGRADED）逐一核對通過。
- 修復：host manifest 補宣告 `SCHEDULE_EXACT_ALARM`——先前未宣告，API 31+ 客體永遠無法被授權精確鬧鐘，AlarmManagerProxy 只能降級。授權需使用者在系統設定「鬧鐘與提醒」開啟。
- 待 Sit 真機驗證：Android 13/14 以本版實測（取代 v1.4.0f）；Android 12 裝置待找，屆時補測精確鬧鐘與藍牙權限。

---

## [1.4.0f] - 2027-01-01

### Android 13/14 靜態稽核與前景服務修復
- Android 13（API 33）靜態稽核完成：TIRAMISU 守衛逐一核對通過、LocaleManagerProxy 門檻 33 靜態通過（INSTALLED 待真機）；Onboarding 的 POST_NOTIFICATIONS 請求在 API 30–32 不再 launch，守衛移入 `NotificationPermissionCompat` 並補單元測試。
- Android 14（API 34）靜態稽核完成：UPSIDE_DOWN_CAKE 守衛（overrideActivityTransition、AttributionSource pid）與部分媒體存取路徑核對通過。
- 修復：`StubServiceForegroundNotifier` 在 API 30–33 改用兩參數 `startForeground`——specialUse 前景服務類型是 API 34 才有的 type，舊系統 manifest 解析為無 type，三參數呼叫可能被拒導致 stub 未晉升前景；守衛集中至 `ForegroundServiceCompat` 並補單元測試。
- 待 Sit 以 Android 13/14 真機驗證：安裝/啟動、客體登入、通知權限、locale proxy、部分媒體授權、客體前景服務、STORAGE_IDENTITY 診斷。

---

## [1.4.0e] - 2027-01-01

### Android 11 真機修復（第三輪，Redmi K20 Pro / API 30）
- v1.4.0d 後仍崩，`Missing UID` 還在：斷點在 `getPackageUid(opPackage)` 回 <=0（stealth 隱藏宿主包名回 -1 或 virtual delegate 查無 record）。修復：`PackageManagerProxy.interceptPackageUid` 對宿主/客體包名直接回 hostUid，排在 stealth/delegate 之前。
- 新增 `STORAGE_IDENTITY` 診斷事件：opPackage、opUid、volumes、externalDir、boundAppInfo、packagesForUid、externalState、externalFilesDir，整條身分鏈一次可見。
- 客體 Muse APK（21.0.0.30.138）51 個 .so DT_NEEDED 審計零缺失，確認崩潰與 native 無關。
- Sit 以 CI run 53022952626 產物實測可運行（細部待確認）。

---

## [1.4.0d] - 2027-01-01

### Android 11 真機修復（第二輪，Redmi K20 Pro / API 30）
- v1.4.0c 後同機重測仍崩於 `Environment.getExternalStorageDirectory()`，log 有 `StorageManager: Missing UID; no storage volumes available`：API 30 的 `StorageManager.getVolumeList()` 先以 `ActivityThread.currentOpPackageName()`（讀 LoadedApk）查 `getPackageUid`，客體包名查得 uid<=0 就直接回空陣列，根本沒走到 mount proxy，v1.4.0c 的 proxy 層修復因此未生效。
- 修復：`GuestContextIdentityPatcher` 除 ContextImpl 外，同步把 guest LoadedApk 的 `mOpPackageName` 設為宿主包名，讓 framework 身分路徑（StorageManager 等）以宿主身分查詢。
- `ModLabVersion` 常數同步至 1.4.0d/144（先前停在 1.4.0a/140，診斷報告版本因此失真）。

---

## [1.4.0c] - 2027-01-01

### Android 11 真機修復（Redmi K20 Pro / API 30 實測）
- 實測結果：宿主可安裝、啟動、登入客體 app，Binder proxy 22/22、NativeIO 正常；跳轉對話時客體背景執行緒崩潰於 `Environment.getExternalStorageDirectory()`（`ArrayIndexOutOfBoundsException: length=0`）。
- 根因：API 30 的 `getExternalStorageDirectory()` 索引 `getExternalDirs()[0]`，而 StorageManager proxy 在 `mount` 拒絕客體身分時降級回傳空 volume 陣列。
- 修復：`getVolumeList` 永遠不回空陣列——服務拒絕或回空時用上次成功快取，否則合成 primary emulated StorageVolume（`/storage/emulated/<userId>`）；附單元測試。

---

## [1.4.0b] - 2026-12-31

### Android 11 支援（第二個里程碑：Phase 3/4 靜態適配）
- Binder proxy 新增 API 門檻降級：低於 `minApiLevel` 的服務（如 LocaleManager 33+）在舊系統明確跳過並記錄 Degraded，不嘗試安裝；邊界邏輯有單元測試。
- 新增 `docs/BINDER_API_MATRIX.md`：23 個 proxy 服務的存在版本、門檻與降級方式；Stub 生成為 runtime 反射，AIDL 簽名自動跟隨裝置。
- Native 層靜態稽核完成：編譯平台跟隨 minSdk 30、動態符號皆有 nullptr 降級、ARM64 PAC 指令在無 PAC CPU 上為 NOP、seccomp 維持 opt-in。
- `SigningInfoBuilder` 補 `PackageParser$SigningDetails` 舊類名 fallback，API 30 世代客體 `signingInfo` 不再因類名差異回 null。
- 新增 Android 11 真機測試清單 `docs/ANDROID11_DEVICE_TEST.md`（12 項）。
- 注意：API 30–34 真機驗證尚未完成，Android 11 上客體運行仍未宣稱可用；待真機回報後寫入相容性矩陣。

---

## [1.4.0a] - 2026-12-31

### Android 11 支援（進行中，第一個里程碑）
- `minSdk` 由 35 降至 30，目標支援 Android 11–17+（API 30–37），arm64-v8a 不變。
- 新增 `PackageManagerCompat`：API 33+ 用旗標物件，API 30–32 用舊 int 多載。
- Dynamic color（31+）、AttributionSource（31+，pid 34+、deviceId 35+）、registerReceiver 旗標（33+）、POST_NOTIFICATIONS（33+）、TaskDescription.Builder（33+）、typed getParcelableExtra/getParcelable（33+）、overrideActivityTransition（34+）、SigningInfo 公開建構子（35+）皆加版本守衛與舊系統降級路徑。
- Manifest 補舊系統權限：READ_EXTERNAL_STORAGE（≤32）、BLUETOOTH/BLUETOOTH_ADMIN（≤30）。
- GitHub Actions 全量驗證（spotless、detekt、lint NewApi 零錯誤、單元測試、releaseVerify、16KB 對齊）通過。
- 注意：Binder proxy / 隱藏 API 的 API 30–34 簽名適配與真機驗證尚在進行，Android 11 上客體運行未宣稱可用。

---

## [1.4.0] - 2026-12-30

> [!IMPORTANT]
> **升级与排障建议**：本版本包含原生库兼容垫片、旧版存储权限桥接、间接重定位补丁与 Xposed 模块路径自动对账等多项底层修复。**如果此前某个沙盒应用在旧版本中出现过闪退、加载卡死或权限异常，强烈建议在更新后先清除该沙盒应用的数据（或在沙盒中移除后重新导入），再重新打开体验。**

### 兼容性与稳定性核心修复
- **ARM64 间接函数重定位通用修复**：支持带非零偏移的 `R_AARCH64_ABS64` 间接函数重定位补丁，显著提升复杂商业 SDK 与应用的兼容性（如 TapTap 等可稳定进入首页并流畅使用）。
- **按需 16KB 无害 `libshadowhook.so` 兼容垫片**：新增独立 16KB 页对齐无害空壳垫片与 SHA-256 自校验机制，仅在沙盒应用存在 `libshadowhook.so` 依赖时按需部署，根治部分应用引发的 `UnsatisfiedLinkError` 或双份 ShadowHook `SIGTRAP` 崩溃，且对无此依赖的应用零侵入。
- **`StubService` 消息隔离与主线程回调链保护**：隔离宿主 `StubService` 生命周期消息并保留被覆盖的客体 `ActivityThread.mH` 回调链，修复第三方 ANR/生命周期拦截框架引起的主线程死循环与 200s ANR；同步修复虚拟 Intent 查询与 `activity-alias` 目标映射。
- **槽位预热与模块握手解耦防级联终止**：宿主槽位预热与 Xposed 服务握手升级为 Unstable `ContentProviderClient`，避免子槽位意外退出时误触发宿主被系统级联终止。
- **`seccomp` `SIGSYS` 栈帧瘦身**：将 `SIGSYS` 信号处理路径的栈帧占用压缩至 `< 3 KB`，防止第三方线程在 16KB 备用信号栈（`sigaltstack`）上发生栈溢出。

### 权限与 Xposed 模块体验增强
- **旧版存储权限自动桥接与按需运行时权限补齐**：新增面向旧版目标版本（`targetSdk <= 32`）沙盒应用的存储权限自动桥接，解决 Android 15–17 系统静默拒绝旧版存储权限请求的问题；同步补齐多项按需运行时权限声明。
- **本机 Xposed 模块路径实时对账与自动同步**：启动沙盒应用前自动校验本机模块最新 `apkPath` 与版本号，重装或升级本机模块后无需手动点刷新即可直接生效；新增动态包变更监听与模块页回前台静默同步。
- **模块防误删、孤儿作用域清理与 BOM 兼容**：严格区分“本机已卸载”与“瞬时扫描/解析失败”，解析异常时保留模块记录及用户的启用/兼容配置；删除模块时通过数据库事务级联清理跨用户孤儿作用域；兼容带 UTF-8 BOM 的 `module.prop` / `java_init.list` / `scope.list` 配置文件。
- **作用域一致性对齐与三态状态展示**：统一宿主与沙盒运行时的作用域匹配规则（无命中模块的应用不再携带无关模块候选）；模块卡片新增清晰的三态作用域徽章（`作用域 N` / `默认作用域 N` / `无作用域 · 未生效`）并支持直接查看解析失败原因。

### 诊断与异常退出可观测性
- **宿主侧精准异常退出归档（`GUEST_ABNORMAL_EXIT`）**：基于 Android 15+ 原生 `ApplicationExitInfo` 精准记录客体异常退出原因、信号编号与进程上下文，在崩溃日志查看页中以通俗中文直观区分静默信号终止、系统低内存回收（LMK）与后台冻结终止。
- **模块加载失败摘要透出**：在启动完成日志（`BOOTSTRAP_DONE`）与诊断报告中明确暴露模块加载失败数量及首条原因，排障更高效。

### 版本与文档同步
- 同步更新全仓版本号至 `1.4.0`（`versionCode = 140`），涵盖 `ModLabVersion`、`app` 构建配置、`com.modlab.sandbox:hook-dsl:1.4.0` 发布配置、`README.md`、`docs/MODULE_DEV_GUIDE.md` 与 `samples/module-template`。

---

## [1.3.1] - 2026-12-23

### Changed
- **Permanent Unified Release Signing (v2/v3) & Seamless In-Place Upgrades**:
  - Enabled permanent RSA-4096 PKCS12 release signing (`CN=ModLab Sandbox`) for GitHub Releases (`modlab-sandbox-v1.3.1-arm64-v8a-release.apk`) and unified local `debug` / `releaseVerify` / `release` build signing when `local.properties` signing credentials are configured (preserving zero-config `debug` fallback for external contributors and PR CI).
  - Updated `.github/workflows/release.yml` to publish a single formally signed `-release.apk` (and clean up stale `-releaseVerify.apk` assets when updating an existing release) once signing secrets are configured.
  - Note for users upgrading from earlier `v1.2.x` / `v1.3.0` ephemeral debug-signed builds: because this release switches to the permanent release signing certificate, a one-time clean reinstall is required (use ModLab's built-in backup/restore to preserve sandbox app data); all subsequent releases (`v1.3.1+`) will upgrade in-place seamlessly.
- **Bumped Release Metadata**: Updated `ModLabVersion` (`1.3.1` / `versionCode = 131`), `app` `versionName`, `sdk:hook-dsl` Maven publication (`com.modlab.sandbox:hook-dsl:1.3.1`), `samples/module-template`, `README.md`, and `docs/MODULE_DEV_GUIDE.md`.

### Fixed
- **Updater Asset Selection Priority**: Updated `GitHubReleaseUpdateChecker` to strictly prefer formally signed `*-release.apk` assets over `*releaseVerify.apk` / `*debug.apk` regardless of GitHub API asset ordering.

---

## [1.3.0] - 2026-12-23

### Added
- **Pixel Android 17 Material 3 Expressive Four-Tab UI Overhaul & Unified Terminology**:
  - Upgraded all four tabs (`Apps`, `Modules`, `Diagnostics`, `Settings`) to Material 3 Expressive (`surfaceContainer` canvas + `surfaceContainerLowest` grouped rounded cards, `MediumTopAppBar` collapsing headers, auto-shrinking `ExtendedFloatingActionButton`, `PullToRefreshBox`, `PrimaryTabRow` + `HorizontalPager`, `ModLabExpressiveSwitch`, `ModLabSingleChoiceSegmentedRow`, and `ModLabTonalIconBadge`).
  - Standardized plain-language user copy across the entire app (沙盒应用 / 本机 / 隐身与防检测 / 沙盒角标 / 公共文件夹共享 / 运行进程) and added structured `?` explanation dialogs (`作用说明 / 使用建议 / 生效与影响 / 技术细节`) for advanced stealth, engine, and module compatibility options.
  - Restructured Settings into 5 progressive-disclosure groups (Appearance + real-time icon badge preview, Storage & Public Folder Sharing sheet, Stealth & Anti-Detection sheet, Engine & collapsible Developer Debug options, Diagnostics & About).
- **Global Unified Motion System (`ModLabMotion`) & Formal UI/Motion Specification**:
  - Added `core/designsystem/motion/ModLabMotion.kt` built strictly on `MaterialTheme.motionScheme` Spatial/Effects specs (zero hardcoded millisecond `tween` curves), powering directional `NavHost` tab transitions, list/grid swaps, collapsible section animations, `animateItem` list choreography, and automatic `ANIMATOR_DURATION_SCALE == 0f` reduced-motion degradation.
  - Documented the complete Pixel Android 17 M3 Expressive & `ModLabMotion` guidelines in `docs/UI_AND_MOTION_SPEC.md`, `AGENTS.md`, and `docs/CODING_STANDARDS.md`.
- **Two-Step First-Run Onboarding & Recommended Defaults**:
  - Added two-step M3 Expressive onboarding (`OnboardingScreen`): Step 1 Terms & Privacy Disclaimer (checkbox-gated, shared with Settings → `用户条款与隐私说明`) and Step 2 optional permission cards (`POST_NOTIFICATIONS` & `MANAGE_EXTERNAL_STORAGE`, skippable; granting storage auto-enables Download/DCIM/Pictures/Documents sharing). Preserved onboarding/terms flags across `resetToDefaults()`.
  - Enabled recommended `StealthPolicy.enabled = true` by default (4 stable stealth mitigations + `lazyLoadXposedRuntime = true`; keeping `StealthPolicy.DISABLED` for hosted module managers and `interceptRawSyscall = false`).
- **GitHub Releases Update Checker & Repository Link**:
  - Added zero-dependency GitHub Releases updater (`SemVer` + `AppUpdateChecker` using `HttpURLConnection` & `kotlinx.serialization.json`) preferring `arm64-v8a` APK assets, integrated into Settings alongside clickable/copyable GitHub repository link (`https://github.com/laoxinH/modlab-sandbox`) and M3 update dialog.
- **Multi-Instance Update Support (Manual Import & In-Sandbox Self-Update)**:
  - Upgraded `listHostInstalledApps`, SAF APK import, and `ManualUpdateSheet` to inspect all `userId` clones (including `u1`-only), letting users selectively or collectively update clones while preserving each instance's isolated private data.
  - Upgraded `SandboxPackageInstallActivity` to display target instance badges (`主应用 (u0)` / `分身 N (uN)`) and an opt-in checkbox to sync sibling clones atomically in the same update flow.
- **On-Demand Host Runtime Permissions & Generic System Settings Intent Rewriting**:
  - Declared 17 standard runtime permissions (`CAMERA`, `RECORD_AUDIO`, location, `READ_MEDIA_*`, contacts, calendar, Bluetooth, phone state, overlay) with `<uses-feature ... android:required="false" />` in host `AndroidManifest.xml` (requested only on-demand by guests, never during onboarding).
  - Added `GuestSystemSettingsIntentRewriter` in `GuestSlotProcessRouter` to rewrite external system Settings Intents (`ACTION_APPLICATION_DETAILS_SETTINGS`, `ACTION_MANAGE_OVERLAY_PERMISSION`, `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`, `ACTION_MANAGE_WRITE_SETTINGS`, `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `ACTION_APP_NOTIFICATION_SETTINGS`, `ACTION_CHANNEL_NOTIFICATION_SETTINGS`, `ACTION_APP_LOCALE_SETTINGS`) from `<guestPkg>` to `<hostPkg>` strictly when targeting the active guest itself, leaving third-party packages untouched.

### Fixed
- **AOSP `LoadedApk` `sharedLibraryInfos` Propagation (`org.apache.http.legacy`)**: Added `SharedLibraryInfoAccessor` in `GuestEnvironmentBuilder` to merge host `ApplicationInfo.sharedLibraryInfos` into guest `ApplicationInfo`, resolving `NoClassDefFoundError` (e.g., `org.apache.http.params.BasicHttpParams` in QQ `v9.3.25`) on Android 15–17 AOSP `LoadedApk` classloader creation.
- **Guest `ActivityInfo` `StealthPolicy` Propagation**: Forwarded active `GuestBootstrapReport.stealthPolicy` into `GuestSlotRuntimeCoordinator.resolveTargetActivityInfo` so `SandboxVirtualPackageDelegate` consistently reflects each process's effective stealth configuration.

### Changed
- Bumped `ModLabVersion` (`1.3.0` / `versionCode = 130`), `app` `versionName`, `sdk:hook-dsl` Maven publication (`com.modlab.sandbox:hook-dsl:1.3.0`), `samples/module-template`, `README.md`, and `docs/MODULE_DEV_GUIDE.md`.

---

## [1.2.1] - 2026-12-22

### Fixed
- **Prevent `START_STICKY` Zombie `StubService` WebView Lock Crashes (`crbug.com/558377`)**:
  - Clamped `VirtualActiveServices.onStartCommand` return value to `Service.START_NOT_STICKY` for pooled `StubService$PN` slots (after invoking guest `onStartCommand` normally) so Android `AMS` never silently auto-resurrects killed/stopped/reassigned slots as orphan processes holding WebView/SQLite locks (such as Coolapk `XGVipPushService` holding `webview_data.lock`).
  - Explicitly called `context.stopService(StubService$PN)` before `Process.killProcess` in `AndroidGuestProcessLauncher.terminateSlotProcess` to clear active/pending `ServiceRecord` entries cleanly.
  - Added short process-exit polling (≤ 300 ms) in `GuestLaunchOrchestrator.terminateStaleCachedSlotIfNeeded` before prewarming the same slot, eliminating false `DEAD_SLOT` retry races.
  - Added `ProcessSlotPool.adoptOrMarkRunning` so heartbeats from surviving slots after a host restart are adopted into `RUNNING` state instead of allocating a conflicting duplicate slot.
- **Reused-Slot Self-Healing Recovery & Splash Timeout (`ENG_PROC_TIMEOUT`)**:
  - Added `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK` (stripping `FLAG_ACTIVITY_SINGLE_TOP` / `FLAG_ACTIVITY_REORDER_TO_FRONT`) in `StubActivityRecoveryHelper` so re-seated `mH.mCallback` retries never collapse into a no-op `START_TASK_TO_FRONT` on OEM ROMs (e.g. HyperOS / Android 16).
  - Reset `firstFrameNotified` in `GuestTaskDescriptionPatcher` when all guest activities destroy and re-seated `mH.mCallback` in `GuestSlotRuntimeCoordinator.onStubActivityFinished`.

### Changed
- Bumped `ModLabVersion` (`1.2.1` / `versionCode = 121`), `app` `versionName`, `sdk:hook-dsl` Maven publication (`com.modlab.sandbox:hook-dsl:1.2.1`), `samples/module-template`, `README.md`, and `docs/MODULE_DEV_GUIDE.md`.

---

## [1.2.0] - 2026-12-22

### Added
- **Native `RegisterNatives(BinderProxy.transactNative)` + Dynamic `IXxx$Stub` Loopback Engine**: Eliminates JDK dynamic proxies on `ServiceManager.sCache` / `sServiceManager` while preserving authentic `BinderProxy` instances, dynamically discovering system Java AIDL services via `ServiceManager.listServices()`, precompiling stubs into a single read-only cached DEX loaded via `PathClassLoader` (zero `InMemoryDexClassLoader`), and keeping full `engine:binder` rewrite logic and Xposed `XposedInternalBypass` recursion safety.
- **Genuine Kernel `android:isolatedProcess="true"` Stub Service Slots (`StubIsolatedService$I0..I3`)**: Auto-generates 4 real isolated service processes (`:iso0`..`:iso3`) running under authentic kernel `isolated_app` SELinux domain and `99000+` UID with minimal Hidden API exemption and transparent fallback to `isolated_deny_policy` for SAF-imported packages without world-readable host APK paths.
- **Unified Visible Code Paths & Non-Owned `SIGSYS` Handoff**: Added `StealthVirtualCodePath.resolveVisiblePaths` so `PackageManager`, `LoadedApk`, `/proc/self/maps`, `readlink`, and Native IO share a single canonical path view across real-install and synthetic layouts (preserving `realNativeLibDirSafe` guards); added `IsOwnedTrapSyscall` handoff in `seccomp_syscall_hook.cpp` so non-ModLab syscalls forward cleanly to guest `SIGSYS` handlers.
- **Per-Module Same-UID Sandbox Hosting, `PROP_CAP_SYSTEM` Compat & Static Local Routing**:
  - Added Room `MIGRATION_5_6` persisting per-module `hostingMode` (`HOST_DIRECT` default / `SANDBOX_SAME_UID` opt-in), `advertiseSystemCapCompat` (default `false`), and static Manifest `hasCustomContentProvider` detection.
  - Decoupled host-installed Xposed module managers from ordinary sandbox guests (default zero sandbox clone, transparent host `ContentProvider`/Broadcast/Activity pass-through, excluded from homepage/import picker/scope editor) while allowing opt-in single-module same-UID hosting with automatic sandbox copy cleanup upon reverting to `HOST_DIRECT` and zero impact on target guest `StealthPolicy`.
  - Added `ModuleCompatBottomSheet` M3 Expressive UI, Manifest-based static routing for `LOCAL_IMPORTED` modules, and stale uninstalled host-module pruning in `refreshHostModules()`.

### Fixed
- **Guest `ModLabXposedInterface.getFrameworkProperties()` Parity & Android 15–17 Freezer Keep-Alive**: Aligned guest-side `getFrameworkProperties()` with `ModLabXposedServiceHandler` (`PROP_CAP_REMOTE` default, per-module `PROP_CAP_SYSTEM` opt-in), filtered non-sandbox system packages (`android`/`system`) in `requestScope`, and retained an active `ContentProviderClient` to `SandboxIpcProvider` inside sandboxed module manager processes to prevent Android 15–17 Cached Apps Freezer `BR_FROZEN_REPLY` / `DeadObjectException` on `RemotePreferences` commits.
- **In-Sandbox App Update Hardening**: Added version/size/split verification (`matchesRealInstall`) so upgraded in-sandbox APKs are never shadowed by older host APKs; propagated `resolvedType` and `content://` MIME inspection in `GuestPackageInstallInterceptor`; implemented local `IBinder` interface recovery for `PackageInstallerProxy` virtual sessions; invalidated launch snapshots after upgrades.
- **Lock-Free `/proc` Virtualization & Stealth Hardening**: Extracted unified lock-free `proc_vfd_table` retaining `(fd, kind, tid)` across PLT and `seccomp`, normalized truncated anonymous ART reservation labels in `maps`/`smaps` without creating page holes, rewrote host `user_de` paths, masked `mounts` / `map_files/*`, preserved caller `errno`, aligned `stat`/`mountinfo` identities, hid host main process from guest `getRunningAppProcesses`, and replaced native Xposed unhook with crash-free logical detachment.
- **Background Service & Native Library Safety**: Gracefully degraded `BackgroundServiceStartNotAllowedException` in `ActivityManagerProxy.startService`, enforced strict exclusion of conflicting guest `libshadowhook*.so` in `NativeLibExtractor`, and preserved zero-LSPlant lazy loading when no modules target a guest app.

### Changed
- Bumped `ModLabVersion` (`1.2.0` / `versionCode = 120`), `app` `versionName`, `sdk:hook-dsl` Maven publication (`com.modlab.sandbox:hook-dsl:1.2.0`), `samples/module-template`, `README.md`, and `docs/MODULE_DEV_GUIDE.md`.

---

## [1.1.0] - 2026-12-13

### Added
- **Read-Only `android.os.SharedMemory` Large IPC Transport (`SandboxIpcPayloadCodec`)**: Transparently switches `SandboxIpcProvider` / `AndroidGuestIpcClient` responses above 128 KB from inline Binder strings to `PROT_READ`-locked `SharedMemory` file descriptors with bounded server-side reaper and strict client `unmap`/`close`, plus positive and 10 s negative-TTL caching on `fetchVirtualPackage`, eliminating Binder `DeadObjectException` on large multi-component apps (> 500 KB manifests such as WeChat, Coolapk, and Arknights).
- **`JobScheduler` / `WorkManager` Virtualization (`StubJobService$P0..P15`)**: Added `StubJobService` (`BIND_JOB_SERVICE`) manifest generation, Parcel-cloned `GuestJobInfoRewriter` (reversible 31-bit per-slot `jobId` bijection, non-persisted virtual jobs, `unwrapPendingJob`), `VirtualJobDispatcher` forwarding `onStartJob`/`onStopJob` to guest `JobService` instances, and `JobSchedulerProxy` integration.
- **Standard Android Framework Shared Library Support**: Declared optional `<uses-library android:name="org.apache.http.legacy" android:required="false" />` in host `AndroidManifest.xml` and appended available framework compatibility JARs (`/system/framework/org.apache.http.legacy.jar`) to guest `ApplicationInfo.sharedLibraryFiles` and `PathClassLoader` `dexPath` in `DefaultGuestEnvironmentBuilder`, resolving `NoClassDefFoundError` for legacy HTTP clients (such as Meituan).
- **Linux `PR_SET_DUMPABLE` Alignment for Debuggable Guests & `/proc` Thread Consistency**: Synchronized `prctl(PR_SET_DUMPABLE, 1)` during `DefaultNativeIoBootstrapStep` strictly when a guest APK's own manifest declares `ApplicationInfo.FLAG_DEBUGGABLE` (matching Android Zygote `/proc/self/mem` permissions without affecting release apps); unified `/proc/thread-self/*` and `/proc/{self,<pid>}/task/<tid>/*` filtering across PLT and `seccomp`, bridged cross-layer virtual FD masking in `readlink`, and added relative `dirfd` resolution to `seccomp` `readlinkat`.

### Fixed
- **Cold-Start First-Screen Exit (`START_TASK_TO_FRONT` / Splash→Main Transitions)**: Assigned per-target outer `action` (`buildActivityFilterAction`) for `StubComponentType.ACTIVITY`, stripped `FLAG_ACTIVITY_NEW_TASK` on outer stub intents for in-slot Activity-to-Activity launches without `CLEAR_TASK`/`MULTIPLE_TASK` (preserving original guest `EXTRA_TARGET_FLAGS`), and debounced `GuestTaskDescriptionPatcher.onLastActivityFinished` by 500 ms with generation checks, resolving cold-start first-screen exits on Quark Browser and Splash→Main router apps.
- **Android 15–17 Legacy Read-Only `Settings` Degradation**: Quietly returns an empty `Bundle()` in `ContentProviderProxy` when Android 15–17 rejects restricted legacy `GET_secure`/`GET_global`/`GET_system` keys on `settings` provider calls.
- **Host Package Hiding Exemption for Framework Provider Loader**: Exempted `ActivityThread.installProvider`/`installContentProviders` call frames in `SandboxStealthPackageHelper` so `StubContentProvider$PN` loads cleanly with zero `Unable to get context for package` warnings when package hiding is enabled.

### Changed
- Bumped `ModLabVersion` (`1.1.0` / `versionCode = 110`), `app` `versionName`, `sdk:hook-dsl` Maven publication (`com.modlab.sandbox:hook-dsl:1.1.0`), `samples/module-template`, `README.md`, `docs/MODULE_DEV_GUIDE.md`, and `docs/COMPATIBILITY_REPORT.md`.

---

## [1.0.1] - 2026-12-13

### Added
- **Dual-Layer Generic Guest Screen-Orientation Support**:
  - Generated frame-0 landscape stubs (`StubLandscapeActivity$P0..P15`, `android:screenOrientation="sensorLandscape"`, `android:hardwareAccelerated="true"`, `colorMode` in `configChanges`, and `windowLayoutInDisplayCutoutMode=shortEdges`) in `StubManifestGeneratorPlugin` and `engine:sandbox`.
  - Updated `StubIntentRewriter`, `GuestLaunchOrchestrator`, and `GuestSlotProcessRouter` to route guest Activities by priority (`translucent > landscape > standard`), eliminating portrait startup flashes and Unity/UE surface recreations.
  - Added `GuestActivityOrientationPatcher` (`onActivityPreCreated`) to synchronize exact Manifest `screenOrientation` values at runtime (skipping `UNSPECIFIED`, catching API 26–37 translucent `IllegalStateException`, and leaving guest `setRequestedOrientation()` unobstructed).
- **Explicit `Android/obb/<pkg>` Redirection**: Wired `guestExternalObbDir` through `SandboxPathLayout`, `SandboxIoRuleBuilder`, and `StealthProcRuleBuilder` reverse-`readlink` mappings for large-asset games.

### Fixed
- **POSIX `remove()` PLT Hook (`SharedPreferences` Persistence under Virtual `dataDir`)**: Added `HookRemove` (`"remove"`, expanding core POSIX hooks from 33 to 34) in `engine:native-io` (`posix_io_callbacks.cpp`). Previously, `java.io.File.delete()` / `Os.remove()` called libc `remove()` directly when `SharedPreferencesImpl.writeToFile()` cleaned up `*.xml.bak`, leaving stale backups that rolled back saved preferences (such as accepted privacy agreements in Coolapk) on every cold launch.
- **Concurrent `dlopen` RELRO TOCTOU `SIGSEGV` in `ElfGotPatcher`**: Lazily snapshots `/proc/self/maps` inside `OnLoadedElf` while `dl_iterate_phdr` holds `linker64`'s `g_dl_mutex` and confirms page writeability via `mprotect` in `WriteSlotWithExactProtRestore` before atomic GOT writes, eliminating write-permission faults during parallel native library loading.

### Changed
- Bumped `ModLabVersion` (`1.0.1` / `versionCode = 101`), `app` `versionName`, `sdk:hook-dsl` Maven version (`com.modlab.sandbox:hook-dsl:1.0.1`), and updated `docs/COMPATIBILITY_REPORT.md` with Arknights `v2.8.01` auto-landscape verification and Coolapk persistence regression results.

---

## [1.0.0] - 2026-12-13

### Added
- **Android `DT_ANDROID_RELA` (`APS2` SLEB128) + `R_AARCH64_ABS64` GOT Decoder**: Decodes packed Android relocations in `ElfGotPatcher` (`elf_android_rela.{h,cpp}`), covering `/system/lib64/libsqlite.so`'s `.data.rel.ro` (`aSyscall[]`) function-pointer table and eliminating `SQLITE_IOERR_FSTAT (1802)` under virtual `dataDir`.
- **Opt-In PLT `dl_iterate_phdr` & `dladdr` Path Virtualization**: Added `dl_stealth_hooks.{h,cpp}` (gated behind `ProcVirtualizer::IsEnabled()`, default OFF, scoped strictly to non-system guest `.so` libraries) with a process-lifetime stable string intern pool and native ARM64 C++20 unit test (`dl_stealth_hooks_test.cpp`).
- **Self-Healing `ActivityThread.mH.mCallback` Protection**: Automatically re-seats `ActivityThreadHandlerProxy` when guest SDKs overwrite `mH.mCallback` during `Application.onCreate()`, with fallback recovery in `StubActivityRecoveryHelper`.
- **Generic `dlopen` / `android_dlopen_ext` Virtual Path Redirection**: Routes absolute virtual paths through `PathRedirector` in `dlopen_plt_monitor.cpp` before forwarding to `linker64`, fixing `System.load()` / Facebook `SoLoader` (`lib-main/*.so`) under virtual `dataDir`.
- **Async-Signal-Safe Relative `dirfd` Resolution in `seccomp-bpf`**: Resolves non-`AT_FDCWD` relative paths via `/proc/self/fd/<dirfd>` in `seccomp_syscall_hook.cpp` and normalizes `Seccomp_filters:\t1` in `/proc/self/status`.

### Fixed
- **Cleartext HTTP Support for Guest Apps**: Added `android:usesCleartextTraffic="true"` to host `AndroidManifest.xml` so guest apps relying on cleartext HTTP image/media CDNs or local HTTP streams are not blocked by Android 15–17 default host policy.
- **Runtime `Process.setArgV0` / `sProcessName` Alignment**: Synchronizes `android.os.Process.setArgV0` and `sProcessName` alongside `mBoundApplication.processName` in `ActivityThreadStateBinder`, fixing Android 13–17 `Process.myProcessName()` returning the host stub slot name.
- **Local In-Process `ContentProviderHolder` Fast Path**: Skips remote cold-start polling in `ContentProviderColdStartHelper` when Android returns a local in-process holder (`provider == null`, `connection == null`, `noReleaseNeeded == true`), eliminating 5s `ENG_BINDER_PROVIDER_TIMEOUT` stalls.
- **Virtual `PathClassLoader` `dexPath`, Virtual `dataDir` & `HookRealpath` Bounds**: Passes canonical virtual `sourceDir`/`splitSourceDirs` to `PathClassLoader` and virtual `dataDir` when `spoofProcessAndCodePath` is active (opt-in); bounded `HookRealpath` reverse-rewriting when `resolved_path == nullptr` to prevent heap overflow; wired Settings `Native IO 调试日志` toggle into `SandboxHostIpcBridge`.

### Changed
- Finalized `ModLabVersion` (`1.0.0` / `versionCode = 100`), `app` `versionName`, `sdk:hook-dsl` Maven publication (`com.modlab.sandbox:hook-dsl:1.0.0`), `samples/module-template`, and release documentation for general availability.

---

## [1.0.0-rc1] - 2026-12-13

### Added
- **Unified Version & Framework Identity (`ModLabVersion`)**: Single source of truth (`1.0.0-rc1` / `versionCode = 100`) synchronized across `app`, `sdk:hook-dsl`, `ModLabXposedInterface`, `XposedServiceHostRegistry`, diagnostic JSON exports (`frameworkName` / `frameworkVersion` / `frameworkVersionCode`), and `samples/module-template`.
- **Settings About & Open-Source Attribution Section**: Added `AboutModLabSection` in `feature:settings` displaying release version, core engine stack (`LSPLT` / `LSPlant` / `ShadowHook` / `libxposed API 102`), third-party license acknowledgments, and non-root capability boundaries.
- **Open-Source Release Standard Files**: Added `LICENSE` (Apache-2.0), `NOTICE` (including LGPL-3.0 dynamic-linking compliance disclosure for `LSPlant`), `CHANGELOG.md`, `CONTRIBUTING.md`, and GitHub issue templates (`.github/ISSUE_TEMPLATE/bug_report.yml`, `app_compatibility.yml`).

### Fixed
- Guarded freshly allocated process slots against stale cached Linux processes (`GuestLaunchOrchestrator.terminateStaleCachedSlotIfNeeded`) and rejected cross-package prewarm/bootstrap inside occupied slots (`GuestSlotRuntimeCoordinator`), eliminating multi-app slot contamination (`Shared library already opened by ClassLoader`).
- Synchronized `feature:settings` engine health summary with the 3-state standby model (`引擎待命中 · 活跃进程槽 0/16`).

### Changed
- Refactored `feature:diagnostics` `ProcessSlotsTabContent.kt` by extracting `ProcessSlotRows.kt` so UI files adhere strictly to the 300-line soft target.
- Verified Clean Install (`adb uninstall` -> fresh Room v5 schema creation) end-to-end regression on Pixel 10 Pro XL (Android 17 / SDK 37) with `releaseVerify` R8 APK and 100% 16KB ELF alignment.

---

## [0.9.0-phase7b] - 2026-12-13

### Added
- **Opt-In Per-App ARM64 `seccomp-bpf + SIGSYS` Raw Syscall Interceptor**: Strictly disabled by default; when explicitly enabled per-app (`StealthPolicy.interceptRawSyscall`), installs a 56-instruction ARM64 BPF filter with fixed-PC trampoline and `libc.so` / `linker64` / `[vdso]` allowlist to intercept bare `svc #0` path & `/proc` syscalls (`openat`, `faccessat`, `faccessat2`, `newfstatat`, `readlinkat`, `statx`) via a 100% async-signal-safe handler and lock-free telemetry ring buffer.
- **Route C `sdk:hook-dsl` Maven Publishing & External Module Template**: Configured `maven-publish` (`com.modlab.sandbox:hook-dsl` with `sourcesJar` & POM) and added `samples/module-template` showcasing `libxposed API 102` + `libxposed-service` + `HookChainDsl` + `RemotePreferencesDsl`.

### Fixed
- Added `/data/data/` kernel `d_path()` bind-mount aliases in `StealthProcRuleBuilder` so guest APK and `.so` mappings in `/proc/self/maps` are rewritten cleanly rather than dropped by `hideTokens`.
- Zeroed stale trailing bytes on shortened `readlink` / `readlinkat` rewrites in `seccomp_proc_filter.cpp` and `proc_virtualizer.cpp`.
- Normalized `NoNewPrivs:\t0` in virtualized `/proc/self/status`.

---

## [0.8.0-phase7a] - 2026-12-13

### Added
- **Per-App Stealth Policy**: Room `MIGRATION_4_5` (`app_stealth_policies` table) + `AppStealthPolicySheet` allowing each `(packageName, userId)` instance to inherit global stealth settings or apply independent overrides.
- **Live Process Slot Manager**: Real-time 16-slot (`:p0..:p15`) snapshot stream in `feature:diagnostics` with per-slot PID/status display, single-slot termination, and one-tap stop-all.

### Fixed
- Aligned `VirtualComponentResolver`, `ActivityThreadStateBinder`, and `DefaultGuestApplicationLauncher` with AOSP component `enabled` filtering and `WrapperApplication` deferred `ContentProvider` installation semantics.

---

## [0.7.1-beta2] - 2026-12-13

### Fixed
- Bound guest `ClassLoader` onto `Intent` extras before inspection in `VirtualBroadcastReceiverWrapper`, `NewIntentTransactionUnwrapper`, `ActivityThreadHandlerProxy`, and `VirtualActiveServices` (preventing `BadParcelableException`).
- Hardened extracted/cached guest & module `.so` files as read-only for Android 17–18+ compliance (`Attempt to load writable file` eliminated).
- Rewrote `ActivityManagerProxy.getRunningAppProcesses()`, ensured `RECEIVER_EXPORTED` compatibility for `targetSdk < 34`, and added `IdempotentFinishGuard` in `GuestLaunchSplashActivity`.

---

## [0.7.0-beta1] - 2026-12-13

### Added
- SAF diagnostic JSON export & share (`DiagnosticsExportFormatter`), `RemotePreferencesDsl` in `sdk:hook-dsl`, `docs/MODULE_DEV_GUIDE.md`, root `README.md`, safe Release signing configuration, and GitHub Actions CI workflow.
- Mainstream Android 17 compatibility verified across WeChat, QQ, AlipayHK, Bilibili, Telegram, Clash Meta, MT Manager, and ZArchiver Pro.

### Fixed
- Added `NewIntentTransactionUnwrapper` for `singleTop` Activity `onNewIntent()` delivery and cross-activity `FLAG_ACTIVITY_SINGLE_TOP` stripping when sharing `StubActivity$PN`.
- Added `AppComponentFactory.instantiateClassLoader` support and pre-reinstall active slot termination.

---

## [0.6.0-phase6a] - 2026-12-12

### Added
- Per-instance sandbox storage statistics (`dataBytes` / `cacheBytes`), cache cleanup, and data reset in `feature:apps`.
- Hardened `NotificationManagerProxy` (`PendingIntent` rewriting + bitmap icon sanitization) and cross-container SAF picker / browser routing.
- Upgraded `samples/xposed-demo-module` with `XposedProvider` settings UI for full `libxposed-service` E2E regression.

---

## [0.5.0-phase5] - 2026-12-12

### Added
- Full `libxposed-service` (`IXposedService` API 102) automatic handshake inside sandboxed module processes, shared atomic `ModuleRemotePreferences` (inode + mtime + size reload), and one-tap host module import into sandbox.
- Two-phase `libxposed 102` lifecycle (`onModuleLoaded` -> `onPackageLoaded` -> `Application` bind -> `onPackageReady` -> `Application.onCreate`).
- Virtual broadcast custom-permission stripping, Android 14+ `getSentFromPackage()` fidelity, and static `<receiver>` cross-slot delivery.

---

## [0.4.0-phase3] - 2026-12-12

### Added
- R8 Release shrinking (`releaseVerify` build type), `ModLabIcons` replacement for `material-icons-extended`, offline real app icon caching with customizable sandbox badges, independent per-slot Recents cards (`taskAffinity`) with swipe-to-kill, and two-stage prewarmed launch (`METHOD_PREWARM_GUEST`).
- Multi-process guest isolation (up to 4 slots per app instance), cross-slot `ContentProvider` routing, and real-time Xposed module log streaming.

---

## [0.3.0-phase2b] - 2026-12-12

### Added
- Static C++20 `LSPLT` backend (`elf_got_patcher` + `dlopen_plt_monitor` + ARM64 `xpaclri` PAC support) as default `PltHookBackend`, removing `libbytehook.so` from default APKs.
- Pluggable `engine:stealth` module (`/proc` virtualization, original APK signature caching, package visibility filtering, virtual `/data/app` code path, and lazy Xposed runtime loading).

---

## [0.2.0-phase2a] - 2026-12-12

### Added
- Per-directory public storage sharing (`exemptPrefixes`), multi-instance app cloning (`userId > 0`, Room `MIGRATION_1_2`), and Zip-Slip-safe SAF sandbox data backup & restore (`SandboxDataBackupManager`).

---

## [0.1.0-phase1] - 2026-12-11

### Added
- Clean-room Android 15–17+ (`minSdk = 35`, `arm64-v8a`, 16KB Page Size) virtual container and Xposed engine baseline: 16-slot process pool, 23 type-based Binder proxies + `ServiceManagerFallbackHook`, `LSPlant` + `ShadowHook` + `.gnu_debugdata` ELF symbol resolver, `VirtualActiveServices`, `StubTranslucentActivity`, and Jetpack Compose Material 3 Expressive (`1.5.0+`) UI.
