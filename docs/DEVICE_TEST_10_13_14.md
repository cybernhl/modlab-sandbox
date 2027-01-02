# Android 10 / 13 / 14 真機測試清單（Phase 5）

用途：Sit 在 Android 10（API 29）、13（API 33）、14（API 34）arm64 真機上
安裝里程碑 APK 後，逐項回報 PASS/FAIL 並附 logcat 與診斷匯出。
未回報前，所有項目視為未驗證，不宣稱可用。Android 11 清單見
`docs/ANDROID11_DEVICE_TEST.md`；Android 12 裝置待找，找到後比照本清單補測
（精確鬧鐘授權、藍牙 runtime 權限）。

## 準備

- 裝置：記錄型號、Android 版本與 API level，確認 arm64-v8a。
- APK：GitHub Release 最新字母版（v1.4.0i 起含 `activity_client` API 29
  明確降級；更早版本在 API 29 該 proxy 會是 FAILED 而非 DEGRADED）。
- logcat：`adb logcat -c` 清空後開始測；失敗時存
  `adb logcat -d > modlab-api<level>-logcat.txt` 回傳，並註明失敗步驟與時間。
- 每台裝置都匯出診斷 JSON 一併回傳（`androidSdkInt`、`binder.services`
  逐 proxy 狀態、`STORAGE_IDENTITY` 事件）。

## 共通項目（每台都測）

| # | 項目 | 預期 | 結果 |
|---|---|---|---|
| 1 | 安裝 APK | 安裝成功，無 `INSTALL_FAILED_OLDER_SDK` / native lib 錯誤 | 待測 |
| 2 | 首次啟動 + 引導流程 | 進入主畫面，無閃退 | 待測 |
| 3 | 診斷匯出 Binder proxy 狀態 | `androidSdkInt` 與裝置相符；逐 proxy 狀態符合下方各版本預期，無非預期 FAILED | 待測 |
| 4 | 匯入客體 APK（minSdk ≤ 裝置 API） | 匯入成功、圖示顯示 | 待測 |
| 5 | 啟動客體並登入/操作 | 客體進入前台可操作，無黑屏/閃退迴圈；跳轉頁面不崩於外部儲存路徑 | 待測 |
| 6 | IO 隔離 | 客體檔案只出現在沙盒目錄 | 待測 |
| 7 | 多開分身 | 第二個 userId 槽位可啟動同一客體 | 待測 |
| 8 | 通知 | 客體通知可顯示 | 待測 |
| 9 | 檔案選擇（SAF） | 客體內檔案選擇器可選檔回傳 | 待測 |
| 15 | 客體常用權限宣告 | 客體請求 `READ_SMS`/`CALL_PHONE` 等出現授權對話框而非直接拒絕；客體生物辨識（BiometricPrompt）可喚起 | 待測 |
| 16 | 客體 PiP / 多視窗 | 支援 PiP 的客體播放中按 Home 進入子母畫面、點按還原不 recreate；分割畫面可 resize 客體 | 待測 |
| 17 | 客體檔案分享授權 | 客體以 FileProvider 分享檔案/相片給外部 app（FLAG_GRANT_READ_URI_PERMISSION），外部 app 可開啟內容、不出現 Permission Denial；折疊機另測客體 WindowManager 取得 folding feature（非折疊機略過） | 待測 |
| 18 | 客體 largeHeap | 宣告 `largeHeap=true` 的客體（遊戲/編輯器類）啟動後 `Runtime.maxMemory()` 接近裝置 large memory class（明顯大於標準 class），大量配置記憶體不比正常安裝更早 OOM | 待測 |

## Android 10（API 29）專屬

| # | 項目 | 預期 | 結果 |
|---|---|---|---|
| 10a | Binder 降級 | `locale` 與 `activity_client` 應為 DEGRADED（門檻 33 / 30），其餘應為 INSTALLED、不應 FAILED；`permissionmgr` 靜態查證為 API 29 起存在，預期 INSTALLED（若 FAILED 請附診斷） | 待測 |
| 11a | Legacy 儲存授權 | 引導/設定走 `WRITE_EXTERNAL_STORAGE` runtime 請求，不開全檔案存取設定頁（API 29 無此頁）；授權後客體外部儲存路徑可用 | 待測 |
| 12a | 深色主題 / 手勢導覽 | 系統切深色主題、手勢導覽下宿主與客體顯示正常 | 待測 |
| 13a | 預編譯 native 載入 | LSPlant/ShadowHook 在 API 29 載入不崩（客體啟動即涵蓋；有 Xposed 模組時加測 Hook） | 待測 |

## Android 13（API 33）專屬

| # | 項目 | 預期 | 結果 |
|---|---|---|---|
| 10b | Binder 狀態 | `locale` 應為 INSTALLED（33 門檻啟用），其餘不應 FAILED | 待測 |
| 11b | 通知權限 | 引導流程請求 POST_NOTIFICATIONS；拒絕後宿主與客體通知行為明確降級、不崩 | 待測 |
| 12b | 媒體存取 | 客體讀相片/影片走 READ_MEDIA_* 路徑；舊客體 READ_EXTERNAL_STORAGE 被翻譯授權 | 待測 |
| 13b | Per-app language | 客體切換應用語言不影響宿主語言、不拋 SecurityException | 待測 |
| 14b | 世代權限宣告 | 客體請求 `NEARBY_WIFI_DEVICES`（Wi-Fi 掃描/Aware）與 `BODY_SENSORS_BACKGROUND` 時出現授權對話框而非直接拒絕 | 待測 |

## Android 14（API 34）專屬

| # | 項目 | 預期 | 結果 |
|---|---|---|---|
| 10c | Binder 狀態 | `locale` INSTALLED，其餘不應 FAILED | 待測 |
| 11c | 部分媒體授權 | 客體請求媒體時選「部分存取」後可讀所選相片、不崩 | 待測 |
| 12c | 客體前景服務 | 客體啟動前景服務（stub 晉升）成功，無 FGS 啟動逾時/被拒 | 待測 |
| 13c | 精確鬧鐘 | 系統設定開啟「鬧鐘與提醒」後客體 setExact 可用；未開啟時明確降級 | 待測 |
| 14c | 全螢幕通知 | 客體來電/鬧鐘全螢幕通知在鎖屏可接管畫面；系統設定「全螢幕通知」有 ModLab 開關 | 待測 |
| 15c | Health Connect | 健身客體請求 Health Connect 權限出現授權畫面而非直接拒絕；核准步數/心率後客體可讀寫；授權畫面隱私政策連結可開啟宿主主畫面 | 待測 |

## 回報格式

每台裝置分開回報：型號 + API level + APK 版號，逐項 PASS/FAIL + 一句現象；
FAIL 附 logcat 檔與發生步驟；第 3 項附診斷 JSON。
結果將寫入 `docs/COMPATIBILITY_REPORT.md` 矩陣與 `docs/BINDER_API_MATRIX.md`。
