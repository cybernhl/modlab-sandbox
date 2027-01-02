# Android 12 → 13 → 14 → 10 推進計畫

Sit 2027-01-01 定案順序：12（API 31/32）→ 13（API 33）→ 14（API 34）→ 10（API 29）。
理由：逐級往上、守衛已照 31/33/34 寫，逐代驗證可精確定位；API 29 是最大一跳（minSdk 再降、Binder/hidden API 再適配一層），放最後。
前提：Android 11（API 30）K20 Pro 實測 v1.4.0e 可運行（細部診斷待回傳）。
裝置（Sit 2027-01-01）：Android 13/14/10 真機已有，12 待找。
執行調整：靜態稽核照 12→13→14→10；真機驗證照裝置到位 13→14→10，12 找到裝置再補測。

## Android 12（API 31/32）
- [x] 靜態稽核：S 守衛 5 處（dynamic color、AttributionSource、BackgroundServiceStartNotAllowed、storage identity 相關）逐一核對 API 31/32 行為
- [x] Manifest exported 已全數標註（API 31 強制）— 已確認
- [x] 精確鬧鐘 SCHEDULE_EXACT_ALARM、藍牙 BLUETOOTH_CONNECT/SCAN 權限路徑（客體請求時 proxy 行為）
- [x] Splash screen API 31 行為（客體啟動畫面）
- [x] Binder 矩陣 API 31/32 欄位核對（docs/BINDER_API_MATRIX.md）
- [ ] 真機驗證（待 Sit 提供 Android 12 arm64 裝置）：安裝/啟動/客體登入/STORAGE_IDENTITY 診斷

## Android 13（API 33）
- [x] TIRAMISU 守衛 11 處核對（通知權限、typed parcelable、registerReceiver 旗標、TaskDescription.Builder、PackageManager flags 物件）
- [x] LocaleManagerProxy 門檻 33 啟用驗證（API 30/31/32 為 DEGRADED；靜態通過，INSTALLED 待真機）
- [x] Per-app language、photo picker（客體媒體存取路徑）：未使用 Photo Picker API，客體媒體存取走 SAF/權限路徑；READ_MEDIA_* 已宣告、LegacyStoragePermissionBridge 翻譯舊權限（有單元測試）
- [ ] 真機驗證（Sit 已有 Android 13 裝置，待以 v1.4.0i 實測，清單 docs/DEVICE_TEST_10_13_14.md）

## Android 14（API 34）
- [x] UPSIDE_DOWN_CAKE 守衛核對（overrideActivityTransition、AttributionSource pid）
- [x] 部分媒體存取 READ_MEDIA_VISUAL_USER_SELECTED、前景服務類型強制
- [ ] 真機驗證（Sit 已有 Android 14 裝置，待以 v1.4.0i 實測，清單 docs/DEVICE_TEST_10_13_14.md）

## Android 10（API 29）— 最大一跳
- [x] minSdk 30→29，native 平台隨之降至 API 29（自有 .so 由 CI 以 API 29 sysroot 連結；預編譯 LSPlant/ShadowHook 載入待真機）
- [x] Scoped storage 過渡期行為（requestLegacyExternalStorage + WRITE_EXTERNAL_STORAGE maxSdk 29、Environment 路徑語意與 API 30 不同）
- [x] Binder 簽名矩陣往下加 API 29（proxy 預設門檻降至 29、locale 維持 33）；hidden API greylist 差異待真機診斷
- [ ] Dark theme / gesture nav 客體相容（靜態無 API 30+ 專屬呼叫，待真機確認）
- [ ] 真機驗證（Sit 已有 Android 10 裝置，待以 v1.4.0i 實測，清單 docs/DEVICE_TEST_10_13_14.md）

## Android 13 靜態稽核（2027-01-01，feat/android13-api33 + 本分支修復）
- TIRAMISU 守衛逐一核對通過：typed `getParcelableExtra`（SandboxPackageInstallModels、GuestPackageInstallInterceptor、SandboxIpcPayloadCodec 的 SharedMemory）皆 33+ 用新簽名、以下走 deprecated 舊簽名；`RECEIVER_NOT_EXPORTED`/`RECEIVER_EXPORTED`（ModLabApplication、StaticReceiverRegistrar）33+ 帶旗標、以下舊簽名；`TaskDescription.Builder`（GuestTaskDescriptionPatcher）33 以下退回 deprecated 建構子；PackageManagerCompat flags 物件 33+、以下 int 多載。
- `LocaleManagerProxy.minApiLevel = TIRAMISU`：API 30–32 為 DEGRADED 跳過安裝、33 起啟用，邊界有 ApiGatedServiceDegradationTest 覆蓋 — 靜態通過，33 真機確認 binder.services 中 locale 為 INSTALLED。
- POST_NOTIFICATIONS：稽核發現 OnboardingScreen 在 33 以下仍可能 launch 請求（系統自動拒絕、不崩潰）；已修復 — 守衛移入 `core/common` 的 `NotificationPermissionCompat` 並補單元測試（a13c765 起，CI 綠）。
- READ_MEDIA_IMAGES/VIDEO/AUDIO 已宣告於 manifest；LegacyStoragePermissionBridge 把舊客體的 READ_EXTERNAL_STORAGE 翻譯為 READ_MEDIA_*（含 VISUAL_USER_SELECTED），有單元測試 — 靜態通過。
- 未使用 Photo Picker API（無 PickVisualMedia），客體媒體存取走 SAF/權限路徑，13 真機驗證檔案選擇即可。
- 待真機（Sit 已有 Android 13 裝置）：安裝/啟動、客體登入、通知權限流程、locale proxy INSTALLED、STORAGE_IDENTITY 診斷、檔案選擇。

## Android 14 靜態稽核（2027-01-01，本分支）
- UPSIDE_DOWN_CAKE 守衛 3 處核對通過：`overrideActivityTransition`（GuestLaunchSplashActivity）34+ 用新 API、以下退回 `overridePendingTransition`；AttributionSource `pid`（TypeBasedArgRewriter、GuestContextIdentityPatcher）34+ 才讀寫、以下跳過，`deviceId` 另守衛 35+。
- 部分媒體存取：`READ_MEDIA_VISUAL_USER_SELECTED` 已宣告於 manifest；LegacyStoragePermissionBridge 翻譯含此權限，`visualUserSelectedGrantedProvider` 以 `checkSelfPermission` 查詢（34 以下權限不存在、回 denied，不崩潰）— 靜態通過，14 真機驗證部分授權路徑。
- 前景服務類型：稽核發現真問題 — `StubServiceForegroundNotifier` 無條件以 `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`（API 34 才有的 type；manifest `foregroundServiceType="specialUse"` 在 30–33 解析為無 type）呼叫三參數 `startForeground`，API 30–33 可能因 type 非宣告子集被拒，stub 未晉升前景而暴露於 FGS 啟動逾時。已修復：守衛集中至 `core/common` 的 `ForegroundServiceCompat`（有單元測試），34 以下改用兩參數 `startForeground`。
- `DETECT_SCREEN_CAPTURE` 僅 manifest 宣告，客體路徑有 Phase4BinderHardeningTest 覆蓋 SecurityException 降級。
- 待真機（Sit 已有 Android 14 裝置）：安裝/啟動、客體登入、部分媒體授權、客體前景服務（stub 晉升）、STORAGE_IDENTITY 診斷。

## Android 12 靜態稽核（2027-01-01，本分支）
- S 守衛逐一核對通過：dynamic color（ModLabTheme，31+ 才 dynamicDark/LightColorScheme）、AttributionSource（TypeBasedArgRewriter API 30 略過改寫、GuestContextIdentityPatcher 31+ 才 patch mAttributionSource、GuestProviderCallingIdentity 31+ 才 setCallingAttributionSource）、BackgroundServiceStartNotAllowedException 以類名字串比對（IsolatedServiceBindingSanitizer，31 以下不存在該類也不會拋）。
- 精確鬧鐘發現真問題：host manifest 未宣告 `SCHEDULE_EXACT_ALARM`，API 31+ 客體永遠無法被授權精確鬧鐘，AlarmManagerProxy 只能降級（canScheduleExactAlarms=false、setExact 的 SecurityException 被吞）。已補宣告（API 30 未知權限自動忽略）；不宣告 `USE_EXACT_ALARM`（政策受限、自動授權，不適合沙盒宿主）。授權仍需使用者在系統設定「鬧鐘與提醒」開啟（target 35 新裝預設拒絕），待真機確認客體 setExact 路徑。
- 藍牙：BLUETOOTH/BLUETOOTH_ADMIN 已 maxSdkVersion=30、BLUETOOTH_SCAN/CONNECT/ADVERTISE 已宣告，客體請求走 host 身分 runtime 權限對話框；未加 `neverForLocation`（客體可能以掃描推導位置，host 另有 ACCESS_FINE_LOCATION 宣告）。targetSdk<=30 的舊客體在 31+ 裝置查 legacy BLUETOOTH 的結果待真機確認（host 身分 maxSdk 30 已封頂，預期回 denied，屬已知降級候選，未實測不宣稱）。
- Splash：host 用 core-splashscreen 回溯（Theme.SplashScreen + postSplashScreenTheme），API 31 系統 splash 與回溯層共存；客體啟動畫面為自有 GuestLaunchSplashActivity，不依賴客體 target 的系統 splash 行為。
- Binder 矩陣 31/32：locale proxy 門檻 33，31/32 為 DEGRADED 跳過（與 30 相同）；其餘 proxy minApiLevel 30，Stub runtime 反射跟隨裝置簽名，AttributionSource 參數 31+ 起出現並由改寫層處理。矩陣文件無需新增欄位，31/32 差異即上述兩點。
- 待真機（Android 12 裝置待找）：安裝/啟動/客體登入、精確鬧鐘授權後 setExact、藍牙 runtime 權限、STORAGE_IDENTITY 診斷。

## Android 10 靜態稽核（2027-01-01，本分支）
- `minSdk 30→29`：`ProjectConfig.MIN_SDK=29`，Binder proxy 預設門檻同步降至 API 29（locale 維持 33 明確降級）；自有 native 隨 AGP 以 API 29 平台連結，預編譯 LSPlant/ShadowHook 的實際載入待真機。
- 儲存發現真問題：`Environment.isExternalStorageManager()`（API 30+）在 onboarding/settings 無守衛直呼，API 29 會 `NoSuchMethodError`；已收進 `core/common` 的 `StorageAccessCompat`（有單元測試），API 29 改查 legacy `WRITE_EXTERNAL_STORAGE` 授權，onboarding/settings 在 API 29 改發 runtime 權限請求而非全檔案存取設定頁（該設定頁 API 30 才存在）。
- Manifest：補 `WRITE_EXTERNAL_STORAGE`（maxSdk 29）與 `requestLegacyExternalStorage=true`（API 30+ target 35 時被系統忽略，不影響既有行為）；`MANAGE_EXTERNAL_STORAGE`/`QUERY_ALL_PACKAGES`/`SCHEDULE_EXACT_ALARM` 等 API 30+ 權限在 API 29 為未知權限自動忽略。
- Legacy storage bridge 改為裝置世代分流：API 29 原生 READ/WRITE 直通（先前會誤翻成不存在的 `READ_MEDIA_*` 而必被拒）、API 30–32 只橋接已移除的 WRITE→READ/全檔案存取（先前同樣誤翻 READ_MEDIA）、API 33+ 維持 READ_MEDIA 翻譯；三種模式皆有單元測試。
- 待真機（Sit 已有 Android 10 裝置）：安裝/啟動、客體登入、binder.services 逐 proxy 狀態（locale 應 DEGRADED）、legacy 儲存授權流程、STORAGE_IDENTITY 診斷、dark theme/gesture nav。

## Android 10 深挖稽核（2027-01-01，本分支）
- 發現真問題：`ActivityClient` / `IActivityClientController` 是 Android 11（API 30）世代拆出的類（AOSP 檔案版權 2020），API 29 不存在；矩陣原寫「≤29」錯誤。且 `ActivityClientProxy` 覆寫 `install()` 繞過 `minApiLevel` 檢查，API 29 會回 FAILED 而非 DEGRADED。已修復：門檻檢查抽為共用 `degradedBelowMinApiLevel()`（改用可注入的 `BinderContext.deviceSdkInt`），三個覆寫 `install()` 的 proxy（activity_client / activity_thread_h / content_provider）都先檢查，activity_client 門檻設 API 30；有單元測試（API 29 降級且不觸碰 singleton adapter）。
- API 29 降級影響：lifecycle listener 與 moveActivityTaskToBack 改寫不可用；setTaskDescription 仍由 ActivityTaskManagerProxy（API 29 存在）覆蓋。
- `permissionmgr` 服務在 API 29 是否已發布為 ServiceManager 服務仍未查證（PermissionManagerService 類別 2017 年即存在，但發布時點不明），維持待真機以診斷狀態確認，不預先改門檻。
- 新增真機清單 `docs/DEVICE_TEST_10_13_14.md`（共通 9 項 + 各版本專屬項與預期 proxy 狀態）。

## Android 10 深挖稽核（二）（2027-01-01，本分支）
- `permissionmgr` 發布時點查證完成：AOSP sepolicy 於 2018-12-17 建立 `permissionmgr_service`（commit 訊息明言新 PermissionManagerService 接手原 PackageManagerService 路由的權限 API），`android.permission.PermissionManager` 2018 年版已以 `"permissionmgr"` 取服務並呼叫 `ActivityThread.getPermissionManager()`；兩者皆屬 Android 10（API 29）開發期。故 `android.permission.IPermissionManager` 與 `ActivityThread.sPermissionManager` 在 API 29 存在，proxy 門檻維持 29、不需降級，真機預期 INSTALLED（清單 10a 已更新預期）。one-time session 等 API 30+ 方法在 29 缺席時 interceptor 不觸發，無害。
- 預編譯 LSPlant 靜態稽核：repo 內 `lsplant-standalone 6.4-afa9007` AAR 的 arm64 `liblsplant.so` prefab abi.json 標示 api 21、ELF Android note API 21（NDK r30），DT_NEEDED 僅 liblog/libz/libm/libdl/libc，未定義符號無 API 30+ libc 函式（如 pthread_cond_clockwait）— API 29 dlopen 無符號層面障礙；實際載入與 ART hook 仍待真機。
- ShadowHook/xDL 靜態稽核（2027-01-01 補完）：自 Maven Central 取得與 `libs.versions.toml` 相同版本 AAR（`com.bytedance.android:shadowhook:2.0.1`、`io.github.hexhacking:xdl:2.4.0`）逐 ELF 檢查 arm64 產物（含 jni 與 prefab 兩份，符號集一致）：`libshadowhook.so` 與 `libxdl.so` prefab abi.json 皆標示 api 21（NDK r23）、ELF Android note API 21、LOAD 段 16KB 對齊（0x4000）；DT_NEEDED 僅 liblog/libm/libdl/libc（xDL 無 liblog）；未定義符號各 68/37 個，全為 API 21 世代既有 bionic 函式（最晚者如 `sigaddset64` 等 LP64 sigset 變體），無 API 30+ libc 函式。結論：三個預編譯 native 依賴（LSPlant/ShadowHook/xDL）在 API 29 皆無符號層面 dlopen 障礙；實際載入、ART hook 與 linker 行為仍待真機，不宣稱通過。
- 反射欄位盤點：主源碼約 80 個內部欄位名字串，唯一 API 31+ 欄位 `mAttributionSource` 已有 S 守衛；`HiddenApiReflector` 缺成員回 AppResult.Failure 而非拋例外；SDK_INT 門檻全數 `>=` 具名常數，無 off-by-one。

## Android 14 深挖稽核：客體 FGS type（2027-01-02，本分支）
- 發現真問題：stub service 的 `foregroundServiceType` 只宣告 `specialUse`，host 也只宣告 `FOREGROUND_SERVICE_SPECIAL_USE`。API 34+ manifest type 清單是 `Service.startForeground()` 可用 type 的上限，且每種 type 另需對應 `FOREGROUND_SERVICE_<TYPE>` 權限；客體以 mediaPlayback/location/phoneCall 等 type 晉升前景時會被拒（InvalidForegroundServiceTypeException / SecurityException），即使 stub 已先以 specialUse 晉升、客體只是換上自己的通知與 type。
- 修復：`StubManifestGeneratorPlugin` 生成的 stub service 宣告全部客體可用 type（dataSync|mediaPlayback|phoneCall|location|connectedDevice|mediaProjection|camera|microphone|health|remoteMessaging|shortService|mediaProcessing|specialUse；不含 systemExempted，屬系統/豁免 app 專用）；host manifest 補齊對應 type 權限（normal 權限，舊版未知權限自動忽略；shortService 無需 type 權限）。舊系統不認識的 type 名（34 以下的 health/remoteMessaging/shortService/specialUse、35 以下的 mediaProcessing）解析為不存在，與先前 specialUse 在 29–33 的既有行為一致。
- 前置條件：phoneCall 在 API 34+ 另需宣告 `MANAGE_OWN_CALLS`（或 CALL_PHONE 已授權/預設撥號 app），VoIP 客體本就宣告此 normal 權限，host 補宣告；connectedDevice 前置條件由已宣告的 CHANGE_NETWORK_STATE/CHANGE_WIFI_STATE 滿足；camera/microphone/location/health 仍需對應 runtime 權限已授權（客體授權即 host 身分授權），未授權時被拒屬忠實行為。health 未加 `HIGH_SAMPLING_RATE_SENSORS` 宣告，避免無感測器授權也通過前置條件。
- 待真機：Android 14 以客體前景服務（mediaPlayback/phoneCall 等 type）驗證晉升成功；29–33 確認 stub manifest 多 type 宣告安裝/啟動無礙。未驗證前不宣稱通過。

## 世代權限宣告深挖稽核（2027-01-02，本分支）
- 逐世代核對 host manifest 權限宣告 vs 該世代新增權限，發現四個漏宣告（客體以 host 身分請求時系統直接自動拒絕，授權路徑不存在）：
  - `UWB_RANGING`（API 31，runtime，nearby devices 群組）：客體 UWB 測距。
  - `NEARBY_WIFI_DEVICES`（API 33，runtime）：客體 Wi-Fi Aware/P2P/local-only hotspot 與掃描結果；不加 `neverForLocation`（客體可能以 Wi-Fi 推導位置，host 已宣告 `ACCESS_FINE_LOCATION`，比照 `BLUETOOTH_SCAN` 既有決定）。
  - `BODY_SENSORS_BACKGROUND`（API 33，runtime）：與 `BODY_SENSORS` 分開的背景身體感測授權，先前只宣告前者。
  - `USE_FULL_SCREEN_INTENT`（API 29 起宣告制、API 34 起 special app access）：客體來電/鬧鐘全螢幕通知；未宣告時 `setFullScreenIntent()` 永遠無法接管畫面，宣告後 API 34+ 使用者可在系統設定授權（新裝預設啟用、Play 會對非通話/鬧鐘 app 撤銷預設，沙盒側載不受 Play 撤銷影響，但使用者仍可手動關閉，屬忠實行為）。
- 已核對無漏：API 29（`ACTIVITY_RECOGNITION`/`ACCESS_BACKGROUND_LOCATION`/`ACCESS_MEDIA_LOCATION`）、30（`MANAGE_EXTERNAL_STORAGE`/`QUERY_ALL_PACKAGES`）、31（藍牙三權限/`SCHEDULE_EXACT_ALARM`）、33（`POST_NOTIFICATIONS`/`READ_MEDIA_*`）、34（`READ_MEDIA_VISUAL_USER_SELECTED`/`DETECT_SCREEN_CAPTURE`/FGS type 權限）、35（`DETECT_SCREEN_RECORDING`/`FOREGROUND_SERVICE_MEDIA_PROCESSING`）皆已宣告。`HIGH_SAMPLING_RATE_SENSORS`（API 31，normal）維持不宣告：宣告即自動授權，會讓 health FGS 前置條件在無感測授權下也通過（見 Android 14 FGS 稽核）。
- 舊系統不認識的新權限自動忽略，不影響 API 29–32 安裝/啟動（與既有 `SCHEDULE_EXACT_ALARM` 等相同）。
- 待真機：Android 13 客體請求 `NEARBY_WIFI_DEVICES` 出現授權對話框；Android 14 客體來電全螢幕通知（鎖屏接管）與設定頁「全螢幕通知」開關存在。未驗證前不宣稱通過。

## 客體常用權限宣告深挖稽核（2027-01-02，本分支）
- 前提確認：`PermissionManagerProxy` 把客體權限檢查改寫為 host 身分後交真系統回答，所以 host 未宣告的權限對所有客體都是直接自動拒絕、無授權路徑（與世代權限稽核同一機制）。逐一核對全部 dangerous 權限與客體常用 normal 權限，發現整組漏宣告：
  - 電話/SMS/帳號（dangerous，runtime 授權）：`READ_PHONE_NUMBERS`、`CALL_PHONE`、`ANSWER_PHONE_CALLS`、`READ_CALL_LOG`、`WRITE_CALL_LOG`、`USE_SIP`、`com.android.voicemail.permission.ADD_VOICEMAIL`（注意非 `android.permission.*`；`READ_VOICEMAIL`/`WRITE_VOICEMAIL` 經 lint ProtectedPermissions 查證為 system-only，不宣告）、`SEND_SMS`/`RECEIVE_SMS`/`READ_SMS`/`RECEIVE_WAP_PUSH`/`RECEIVE_MMS`、`GET_ACCOUNTS`。宣告不等於授權，使用者仍在 runtime 對話框以 host 身分核准（同 CAMERA 既有模式）。
  - 生物辨識/NFC 等 normal 權限：`USE_BIOMETRIC`/`USE_FINGERPRINT`（未宣告時客體 BiometricPrompt/FingerprintManager 直接不可用）、`NFC`/`NFC_TRANSACTION_EVENT`、`CHANGE_WIFI_MULTICAST_STATE`（mDNS multicast lock）、`ACCESS_NOTIFICATION_POLICY`（勿擾）、`ACCEPT_HANDOVER`、`MANAGE_ONGOING_CALLS`（API 31）、`HIDE_OVERLAY_WINDOWS`（API 31；`HIDE_NON_SYSTEM_OVERLAY_WINDOWS` 經 lint 查證為 system-only，不宣告）、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（客體設定意圖改寫已存在，但未宣告時系統不受理）、`RUN_USER_INITIATED_JOBS`（API 34）、companion device 四權限（背景運行/數據/前景服務/presence；`REQUEST_COMPANION_SELF_MANAGED` 經 lint 查證為 system-only，不宣告）、`SET_WALLPAPER`/`SET_WALLPAPER_HINTS`、`EXPAND_STATUS_BAR`、`KILL_BACKGROUND_PROCESSES`、`BROADCAST_STICKY`、`DISABLE_KEYGUARD`、`FLASHLIGHT`、`TRANSMIT_IR`、`SET_TIME_ZONE`、`GET_PACKAGE_SIZE`、sync 三權限、`MANAGE_ACCOUNTS`、user dictionary 讀寫、`com.android.alarm.permission.SET_ALARM`（鬧鐘意圖）。
- 刻意不宣告（已寫入 manifest 註解）：`REQUEST_INSTALL_PACKAGES`/`REQUEST_DELETE_PACKAGES`（客體可安裝/移除真實套件、繞過虛擬安裝）、`PACKAGE_USAGE_STATS`（host 身分讀全裝置使用紀錄）、`USE_EXACT_ALARM`（政策受限）、`HIGH_SAMPLING_RATE_SENSORS`（見 FGS health 前置條件）、`WRITE_SMS`/`READ_BLOCKED_NUMBERS`（signature|appop，僅預設 app 角色）、`PROCESS_OUTGOING_CALLS`（API 29 已棄用，支援範圍內無作用）。
- 已知缺口（未修，待設計）：`RECEIVE_BOOT_COMPLETED` 未宣告且無開機派發機制，客體開機廣播不會觸發，單補宣告無作用；API 34 `android.permission.health.*`（Health Connect）整組權限待另行稽核；客體 VPN/無障礙/autofill/通知監聽等特殊 service 需專用 stub service（`BIND_VPN_SERVICE` 等）與系統設定啟用，不屬 manifest 權限宣告可解。
- 待真機：任一版本客體請求 `READ_SMS`/`CALL_PHONE` 出現授權對話框而非直接拒絕；客體生物辨識解鎖（BiometricPrompt）可喚起；清單共通項 15。未驗證前不宣稱通過。

## 客體 PiP / 多視窗 stub 宣告稽核（2027-01-02，本分支）
- 發現真問題：系統 ActivityRecord 帶的是 stub activity 的 ActivityInfo，而 `StubManifestGeneratorPlugin` 生成的 stub activity 未宣告 `supportsPictureInPicture`，客體（影音/通話 app）呼叫 `enterPictureInPictureMode()` 會被系統拒絕，不論客體自己 manifest 是否宣告 PiP；程式碼中也無任何 PiP 處理。API 31+ 的 auto-enter（`setAutoEnterEnabled`）同樣以 manifest 旗標為前提。
- 修復：全部 stub activity（含 lane、landscape、translucent）補 `android:supportsPictureInPicture="true"` 與 `android:resizeableActivity="true"`（分割畫面/多視窗；targetSdk 35 原本預設可 resize，明確宣告避免 stub 層不確定性）。共用 `configChanges` 已含 `screenSize|smallestScreenSize|screenLayout|orientation`，PiP/多視窗轉換不會 recreate 客體 activity。
- 邊界：PiP 仍受 host 身分的 per-app AppOps 開關（系統設定「子母畫面」）管制，使用者可關閉；客體未宣告 PiP 卻主動呼叫 API 屬客體自身行為，沙盒不代為攔截。未宣告 PiP 的客體不會被系統自動縮小（auto-enter 需客體自行設定 params）。
- 待真機：任一版本以支援 PiP 的客體（影音播放）按 Home 驗證進入子母畫面、點按還原不 recreate；分割畫面拖放客體可 resize。清單共通項 16。未驗證前不宣稱通過。

## Health Connect 權限宣告稽核（2027-01-02，本分支）
- 前提同前：客體以 host 身分請求 `android.permission.health.*`（API 34+ 為平台模組、API ≤33 為 Health Connect APK），host 未宣告的資料型別在 Health Connect 授權畫面直接自動拒絕、無授權路徑。先前整組未宣告，健身/健康客體完全無法取得 Health Connect 授權。
- 修復：依官方 Health Connect data types 表補齊全部 40 種資料型別的 READ/WRITE 宣告（`ACTIVE_CALORIES_BURNED` 至 `WHEELCHAIR_PUSHES`，含 `EXERCISE_ROUTE`），另加背景/歷史讀取 `READ_HEALTH_DATA_IN_BACKGROUND`、`READ_HEALTH_DATA_HISTORY`，共 82 個宣告。宣告不等於授權：使用者仍在 Health Connect 設定逐型別以 host 身分核准，授權由客體共享（同其他 host 身分 runtime 權限模式）。
- Rationale 入口：Health Connect 授權畫面的隱私政策連結需要 host 宣告 rationale activity。補兩個 alias 指向 MainActivity：API 34+ 的 `VIEW_PERMISSION_USAGE` + `HEALTH_PERMISSIONS`（`START_VIEW_PERMISSION_USAGE` 守衛）與 API ≤33 的 `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE`。目前開啟宿主主畫面，專用隱私政策頁為後續工作。
- 邊界：feature-gated 型別（`ACTIVITY_INTENSITY`/`MINDFULNESS`/`PLANNED_EXERCISE`/`SKIN_TEMPERATURE` 等）在舊版 Health Connect 不存在，宣告自動忽略；API ≤33 舊版 SDK 的 `androidx.health.permission.*` 自訂格式（health_permissions.xml）屬客體 SDK 世代差異，未查證，不宣稱相容。`QUERY_ALL_PACKAGES` 已宣告，Health Connect 套件可見性不需另加 `<queries>`。
- 待真機：Android 14 客體請求 Health Connect 權限出現授權畫面、核准後可讀寫步數/心率、隱私政策連結可開啟宿主；清單 15c。未驗證前不宣稱通過。

## Stub/host 宣告完整性稽核（2027-01-02，本分支）
- 發現真問題：客體 URI 經 `StubProviderUriCodec` 編碼在 stub authority 之下，系統在核准客體的 `FLAG_GRANT_READ/WRITE_URI_PERMISSION` 分享與 `grantUriPermission()` 前，查的是真實 stub provider 的宣告；`StubManifestGeneratorPlugin` 生成的 stub provider 未宣告 `grantUriPermissions`，客體以 FileProvider 分享檔案給外部 app（客體 manifest 明明宣告 `grantUriPermissions=true`，虛擬 ProviderInfo 也正確回報）會被 UriGrantsManager 拒絕，外部 app 讀不到內容。
- 修復：全部 stub provider 補 `android:grantUriPermissions="true"`（維持 `exported=false`，僅 host uid 主動授權的特定 URI 可被外部讀寫）。邊界：所有 slot 共用 host uid，跨 slot 授權系統層無法區分，屬既有 uid 共享限制。
- 同輪補齊：host manifest 補 optional `<uses-library>` `androidx.window.extensions` 與 `androidx.window.sidecar`——客體 Jetpack WindowManager 經 host classloader 載入 OEM 折疊擴充，未宣告時折疊機上客體也拿不到 folding feature；`required=false`，無 OEM 擴充的裝置安裝不受影響。stub activity `configChanges` 補 API 34 的 `grammaticalGender`（舊版未知 bit 解析為不存在，比照 FGS type 名），避免文法性別變更時 stub 連同客體被 recreate。
- 待真機：任一版本客體分享相片/檔案給外部 app 可開啟（清單共通項 17）；折疊機客體取得 folding feature。未驗證前不宣稱通過。

## Application 屬性客體繼承稽核（2027-01-02，本分支）
- 前提確認：`<application>` 屬性由真實 host 套件決定，客體自己的宣告只出現在虛擬 ApplicationInfo，不會套用到 slot 程序。逐項核對：`supportsRtl`/`usesCleartextTraffic`/`requestLegacyExternalStorage` 已宣告；`allowBackup=false` 維持（客體 Auto Backup 以 host 身分執行會備份宿主資料，不開放屬刻意決定）。
- 發現真問題：host 未宣告 `android:largeHeap`。slot 程序的 heap growth limit 在 bind 時依 host 套件的 `FLAG_LARGE_HEAP` 決定（無旗標時 ActivityThread 把 growth limit clamp 到標準 memory class），程式碼中也無 VMRuntime heap 處理。宣告 `largeHeap=true` 的客體（遊戲、編輯器、影音 app）實際只拿到標準 memory class，正常安裝不會 OOM 的場景在沙盒內會 OOM。已修復：host `<application>` 補 `android:largeHeap="true"`（僅提高上限、不預先配置，宿主 UI 程序實務上不受影響）。
- 已知缺口（未修，待設計/取捨）：
  - Predictive back：host targetSdk 35 未宣告 `enableOnBackInvokedCallback`，API 33+ 客體的 `OnBackInvokedCallback`/`PredictiveBackHandler` 不會被呼叫（androidx `OnBackPressedCallback` 仍走 KEYCODE_BACK 退路、功能可用但無預測動畫）。不直接補宣告的原因：opt-in 後系統停止派發 `KEYCODE_BACK`/`onBackPressed()`，只靠舊路徑的客體（舊 Flutter、遊戲、WebView 按鍵處理）會退步。正確解法是 stub activity 分兩組（opt-in / legacy）依客體 manifest 旗標與 targetSdk 路由，待設計。
  - `android:attributionTags`（API 31）：客體以未在 host manifest 宣告的 tag 呼叫 `createAttributionContext()` 會拋 SecurityException；tag 為客體自訂字串、無法預先宣告，待攔截層設計。
  - `android:directBootAware`：客體 device-encrypted 元件在使用者解鎖前無法運行；host 改宣告 true 會讓 slot 程序在 DE context 啟動、CE 儲存不可用，風險高，待設計。
  - `android:networkSecurityConfig`：客體自訂 NSC（憑證 pinning、user CA 信任）不生效，host 無 NSC 走系統預設（cleartext 已放行）；動態合併客體 NSC 待設計。
  - `android:allowNativeHeapPointerTagging`（API 30）/`android:memtagMode`（API 34）：宣告 false 的客體（native 程式碼不相容 tagged pointer/MTE）在支援裝置上仍以 host 預設運行，可能崩潰；host 全域關閉會犧牲其他客體，待取捨。
  - `android:localeConfig`（API 33）：客體 per-app language 不出現在系統語言選擇器（host 未宣告 localeConfig，宣告了也只列宿主語言）。
  - `android:zygotePreloadName`（API 29）與 `android:appComponentFactory`：客體 preload class / 自訂 ComponentFactory 不會被呼叫（androidx CoreComponentFactory 缺席多數情況無害，自訂 factory 的客體受影響）。
- 待真機：任一版本以宣告 largeHeap 的客體（或診斷讀 `Runtime.maxMemory()`）確認接近 large memory class 而非標準 class（清單共通項 18）。未驗證前不宣稱通過。
