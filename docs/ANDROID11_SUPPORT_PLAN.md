# Android 11（API 30）支援規劃

狀態：執行中（分支 `feat/android11-api30-support`）
目標：`minSdk 35 → 30`，即支援 Android 11–17+（API 30–37），arm64-v8a 不變。
原則：本機不跑 Gradle（127.0.0.1 權限彈窗問題），所有 build/lint/test 走 GitHub Actions，push 分支觸發、結果回報到 `ci-status/android11` 分支供遠端迭代。
分支策略（Sit 2026-12-31 指示）：本分支已設為 repo 預設分支，**不合併回 main**，直接在本分支以 GitHub Actions 產 APK。
版號策略：最新正式版 v1.4.0（versionCode 140）；本分支每個可交付 APK 里程碑依序 v1.4.0a、v1.4.0b、… v1.4.0z（versionName 同步、versionCode 141–166），打 tag `v1.4.0<字母>` 觸發 release workflow 產 APK 到 GitHub Release，CHANGELOG 同步加版本段落。

注意：降到 API 30 不是只適配 Android 11，而是 API 30、31/32、33、34 四個世代都要能跑，同時不能弄壞既有 35–37。

## 已盤點的 API >30 使用點（靜態掃描，2026-12-31）

| 引入版本 | 符號 | 檔案數 |
|---|---|---|
| API 31 | AttributionSource | 13 |
| API 31 | BLUETOOTH_CONNECT/SCAN/ADVERTISE 權限 | manifest |
| API 33 | PackageInfoFlags / ApplicationInfoFlags / ResolveInfoFlags | 10 / 3 / 1 |
| API 33 | POST_NOTIFICATIONS、READ_MEDIA_*、LocaleManager、RECEIVER_EXPORTED/NOT_EXPORTED | 3–4 各 |
| API 34 | READ_MEDIA_VISUAL_USER_SELECTED、DETECT_SCREEN_CAPTURE、FOREGROUND_SERVICE_SPECIAL_USE | 1–4 各 |
| API 35 | DETECT_SCREEN_RECORDING | 2 |

隱藏 API / AIDL 簽名面（Binder proxy 按 API 35 簽名寫成）不在上表，需逐服務核對，見 Phase 3。

## 拆分步驟

### Phase 0 — 基線與 CI（完成）
- [x] 建立分支 `feat/android11-api30-support`（不直接動 main）
- [x] CI workflow 增加本分支 push 觸發 + workflow_dispatch
- [x] CI 結果（成功/失敗 + gradle log 尾段）自動回報到 `ci-status/android11` 分支（2026-12-31 基線 CI success，run 52924985217）
- [x] 本規劃文件入庫
- 驗收：push 後 Actions 有跑、status 分支有結果、main 不受影響
- 附帶：AGENTS.md「禁止 SDK_INT<35 分支」紅線需在 Phase 1 前修訂為「API 30+，版本分支集中在 compat 層」

### Phase 1 — 建置打通（完成，2026-12-31 CI success run 52934133132，v1.4.0a）
- `ProjectConfig.MIN_SDK 35 → 30`（compileSdk 37、targetSdk 35 先不動）
- Manifest：新權限加 `android:maxSdkVersion` 或保留宣告（舊系統自動忽略未知權限，但 READ_MEDIA_* 等需對應舊權限 READ_EXTERNAL_STORAGE maxSdk 32）；foregroundServiceType 等屬性舊系統忽略但需確認 manifest merger 不報錯
- 依賴 minSdk 地板檢查：Compose BOM 2026.12、Material3 1.5、core-ktx 1.15、activity 1.10、Room 2.8、Hilt 2.61、DataStore——若某依賴要求 >30，降版或加 `tools:overrideLibrary`（後者有 runtime 風險，優先降版）
- Java 21 / Kotlin 2.3 語言特性在 API 30 的 desugaring：目前未啟用 coreLibraryDesugaring，lint 會抓出用到的新 Java API，逐項處理
- Android Lint NewApi 錯誤清單即 Phase 2 的工作清單；先讓 `assembleDebug` + lint 過（允許暫時 baseline，但 baseline 項目必須逐項銷帳，不可長期保留）
- 驗收：Actions 上 assembleDebug + verifyAll 綠（或只剩已登記的 baseline）

### Phase 2 — 公開 API 相容層（主體完成：lint NewApi 零錯誤；LocaleManager/權限流程細節待真機驗證）
- 在 `core/common` 建 compat 層，版本判斷只准出現在這裡（和 engine 的簽名適配層），feature/engine 業務碼不散落 SDK_INT
- PackageManager flags：API 33+ 用 *Flags 物件，30–32 用舊 int 多載（9–10 檔）
- AttributionSource：API 31+ 現行路徑；30 用 opPackageName/attributionTag 舊路徑（13 檔，含 GuestContextIdentityPatcher）
- LocaleManager（33+）→ 30–32 用 AppCompatDelegate/Configuration 舊路徑或降級為 no-op
- registerReceiver exported flag（33+ 常量、34 target 強制）→ 30–32 用舊簽名
- 權限流程：POST_NOTIFICATIONS（33+ 才請求）、READ_MEDIA_*（33+）↔ READ_EXTERNAL_STORAGE（≤32）、BLUETOOTH_*（31+）↔ BLUETOOTH/ACCESS_FINE_LOCATION（≤30）
- SplashScreen、預測性返回等 UI 行為在舊系統降級不崩潰
- 驗收：lint NewApi 零錯誤（無 baseline）、單元測試補 compat 分支

### Phase 3 — Binder proxy / 隱藏 API 簽名適配（進行中）
- [x] API 門檻降級機制：`AbstractBinderProxy.minApiLevel`，低於門檻回 Degraded 跳過安裝（locale 33+ 為首例）；邊界邏輯抽 `isBelowMinApiLevel()` 並補 JVM 單元測試
- [x] 簽名矩陣文件 `docs/BINDER_API_MATRIX.md`：23 個 proxy 服務存在版本、minApiLevel、降級方式、待真機清單（Stub 生成為 runtime 反射，AIDL 簽名自動跟隨裝置）
- [x] 隱藏類名稽核：`SigningInfoBuilder` 補 `PackageParser$SigningDetails` 舊類名 fallback（API 30 世代巢狀類；只試現代類名會讓客體 `signingInfo` 回 null），候選順序有單元測試；真機效果待 Phase 5
- [ ] 真機逐 proxy 安裝狀態與反射欄位缺失降級驗證（併入 Phase 5，需 Sit 的 Android 11 arm64 裝置）
逐服務核對 API 30 / 31 / 33 / 35 的 AIDL 簽名與隱藏欄位，差異收斂到簽名適配層：
- ActivityManager / ActivityTaskManager、PackageManager（PackageParser→ParsingPackageUtils 在 31 的分界）、NotificationManager、JobScheduler、UriGrantsManager、AppOpsManager、StorageManager、WindowManager、InputMethodManager、Clipboard、ContentProvider transport、PermissionManager、UserManager、ShortcutManager、AlarmManager、Connectivity/Wifi、Autofill、AppWidget、LocaleManager（33 才有）
- ActivityThread / LoadedApk / ContextImpl 欄位差異（mAttributionSource 31+、mOpPackageName 等）
- StubSubclassFactory 已有 resolveApiLevel()，擴充為依 API 生成對應 Stub 子類
- 客體啟動管線（engine/sandbox bootstrap）在 API 30 的行為差異：scoped storage（30 強制）、package visibility（30）、exported 強制（31 target）、exact alarm（31）、前景服務限制（31/34）
- 驗收：每個 proxy 有簽名矩陣表（30/31/33/35）與對應單元測試；無法適配的服務在舊系統明確降級並記錄

### Phase 4 — Native 層（靜態稽核完成 2026-12-31；真機驗證併入 Phase 5）
- [x] Native 編譯平台：CMake 未指定 `ANDROID_PLATFORM`，AGP 預設以 minSdk（30）為 native 平台，`.so` 不會連結 API >30 的 libc 符號
- [x] 動態解析符號皆有 nullptr 降級：`dl_iterate_phdr`/`dladdr`/`android_create_namespace`（24+）/`syscall` 走 dlsym + fallback；ART sigchain `AddSpecialSignalHandlerFn` 缺失時退回 `sigaction`
- [x] ARM64 PAC：`xpaclri`（`hint #7`）屬 HINT 空間指令，無 PAC 的 CPU 上為 NOP，無需額外守衛（dlopen_plt_monitor / native_crash_dump）
- [x] seccomp-bpf + SIGSYS 維持預設關閉、opt-in 才安裝（SeccompBootstrapStepTest 覆蓋）
- [x] 16KB 對齊保留（對舊系統無害）；manifest 未設 extractNativeLibs、未啟用 useLegacyPackaging，AGP 預設直接自 APK 載入 `.so`
- [ ] LSPLT PLT hook 在 API 30 linker 的實測（DT_ANDROID_RELA/APS2 解碼、dlopen 命名空間限制）
- [ ] LSPlant 6.4 / ShadowHook 2.0.1 / xDL 對 API 30 ART 的實測（上游宣稱支援舊版）
- 驗收：API 30 裝置上 libmodlab_io / libmodlab_xposed 載入成功、IO 重定向生效（待真機）

### Phase 5 — 驗證矩陣
- GitHub Actions：compile + lint + JVM 單元測試（每 push）
- Runtime 限制：Actions 的 Android emulator 是 x86_64，本專案純 arm64-v8a，native 層無法在 CI emulator 驗證；runtime 驗證需 arm64 真機/模擬器（Android 11、12/13、14、15+ 各一）
- [x] 診斷匯出補齊真機矩陣所需欄位：`androidSdkInt`/`androidRelease` + `binder.services` 逐 proxy 狀態與最後錯誤（先前只有計數，無法分辨哪個 proxy 在 API 30 降級/失敗）；有單元測試
- [x] 首台真機實測（2027-01-01，Redmi K20 Pro / raphael，Android 11 API 30，v1.4.0a）：宿主安裝/啟動 PASS、客體 com.facebook.aura 登入 PASS、BinderProxies 22/22、NativeIO LSPLT hooks=39、無 native crash；跳轉對話時客體背景執行緒崩於 `Environment.getExternalStorageDirectory()`（`ArrayIndexOutOfBoundsException: length=0`）——StorageManager proxy 降級回空 volume 陣列所致，已於 v1.4.0c 修復（`getVolumeList` 永不回空），待同機重測
- Smoke 清單：安裝啟動、guest-demo 客體啟動、IO 隔離、xposed-demo 模組 Hook、多開分身、通知、檔案選擇（SAF）；Sit 真機清單已備妥於 `docs/ANDROID11_DEVICE_TEST.md`（12 項，含 logcat 回報格式），待 Sit 以 v1.4.0c（或更新字母版）實測回報
- 驗收：矩陣表逐格 PASS/已知降級，寫入 docs/COMPATIBILITY_REPORT.md

### Phase 6 — 文件與發布（部分完成 2026-12-31）
- [x] README 支援範圍改為 Android 11–17+（含「API 30–34 真機驗證進行中」誠實註記）；AGENTS.md 紅線已於 Phase 1 修訂；CHANGELOG 已有 v1.4.0a 段落
- [x] 已知降級清單明列於 README 能力邊界（LocaleManager 33+ 跳過、Dynamic Color 31+、通知/媒體/藍牙舊權限路徑、客體 minSdk 限制）
- [ ] 真機驗證結果寫入 COMPATIBILITY_REPORT 的 API 30–34 矩陣（待 Phase 5 回報）

## 風險與取捨
- 客體 app 若 minSdk >30，在 Android 11 宿主上仍無法運行（宿主適配救不了客體本身）
- targetSdk 維持 35 時，API 30–34 裝置上部分行為以舊系統規則為準，權限/前景服務流程需逐項確認
- Phase 3 是主要工時與不確定性來源；若某服務在 API 30 無法安全適配，寧可降級並記錄，不硬湊
