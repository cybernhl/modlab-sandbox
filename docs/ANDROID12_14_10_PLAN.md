# Android 12 → 13 → 14 → 10 推進計畫

Sit 2027-01-01 定案順序：12（API 31/32）→ 13（API 33）→ 14（API 34）→ 10（API 29）。
理由：逐級往上、守衛已照 31/33/34 寫，逐代驗證可精確定位；API 29 是最大一跳（minSdk 再降、Binder/hidden API 再適配一層），放最後。
前提：Android 11（API 30）K20 Pro 實測 v1.4.0e 可運行（細部診斷待回傳）。
裝置（Sit 2027-01-01）：Android 13/14/10 真機已有，12 待找。
執行調整：靜態稽核照 12→13→14→10；真機驗證照裝置到位 13→14→10，12 找到裝置再補測。

## Android 12（API 31/32）
- [ ] 靜態稽核：S 守衛 5 處（dynamic color、AttributionSource、BackgroundServiceStartNotAllowed、storage identity 相關）逐一核對 API 31/32 行為
- [ ] Manifest exported 已全數標註（API 31 強制）— 已確認
- [ ] 精確鬧鐘 SCHEDULE_EXACT_ALARM、藍牙 BLUETOOTH_CONNECT/SCAN 權限路徑（客體請求時 proxy 行為）
- [ ] Splash screen API 31 行為（客體啟動畫面）
- [ ] Binder 矩陣 API 31/32 欄位核對（docs/BINDER_API_MATRIX.md）
- [ ] 真機驗證（待 Sit 提供 Android 12 arm64 裝置）：安裝/啟動/客體登入/STORAGE_IDENTITY 診斷

## Android 13（API 33）
- [ ] TIRAMISU 守衛 11 處核對（通知權限、typed parcelable、registerReceiver 旗標、TaskDescription.Builder、PackageManager flags 物件）
- [ ] LocaleManagerProxy 門檻 33 啟用驗證（API 30/31/32 為 DEGRADED）
- [ ] Per-app language、photo picker（客體媒體存取路徑）
- [ ] 真機驗證（待裝置）

## Android 14（API 34）
- [ ] UPSIDE_DOWN_CAKE 守衛核對（overrideActivityTransition、AttributionSource pid）
- [ ] 部分媒體存取 READ_MEDIA_VISUAL_USER_SELECTED、前景服務類型強制
- [ ] 真機驗證（待裝置）

## Android 10（API 29）— 最大一跳
- [ ] minSdk 30→29，native 平台隨之降至 API 29（.so 符號稽核重跑）
- [ ] Scoped storage 過渡期行為（requestLegacyExternalStorage、Environment 路徑語意與 API 30 不同）
- [ ] Binder 簽名矩陣往下加 API 29 欄位；hidden API greylist 差異
- [ ] Dark theme / gesture nav 客體相容
- [ ] 真機驗證（待裝置）

## 分支策略（Sit 2027-01-01）
每代一條分支：feat/android12-api31、feat/android13-api33、feat/android14-api34、feat/android10-api29，皆自 feat/android11-api30-support 分出。靜態稽核/適配在各自分支做，驗證後再併回 android11 分支（不合併 main）。

## Android 12 靜態稽核（2027-01-01，feat/android12-api31）
- AttributionSource 路徑（TypeBasedArgRewriter、GuestContextIdentityPatcher、GuestProviderCallingIdentity）皆以 API 31 守衛，API 30 不觸發、31+ 生效 — 核對通過
- Manifest exported 全數標註 — 通過
- 待真機：dynamic color、精確鬧鐘/藍牙權限 proxy、splash 行為、STORAGE_IDENTITY（API 31 的 StorageManager 路徑與 30 略有不同，需實測確認 getPackageUid 修復同樣覆蓋）
