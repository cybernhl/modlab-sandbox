# Android 11（API 30）真機測試清單（Phase 5）

用途：Sit 在 Android 11 arm64 真機上安裝里程碑 APK 後，逐項回報 PASS/FAIL
並附 logcat。未回報前，所有項目視為未驗證，不宣稱可用。

## 準備

- 裝置：Android 11（API 30）、arm64-v8a；記錄型號與系統版本號。
- APK：GitHub Release `v1.4.0c`（或更新的字母版）內的 APK（v1.4.0c 起診斷匯出含逐 proxy 狀態與 Android 版本）。
- logcat：`adb logcat -c` 清空後開始測；失敗時存
  `adb logcat -d > modlab-api30-logcat.txt` 回傳，並註明失敗步驟與時間。

## 測試項目

| # | 項目 | 預期 | 結果 |
|---|---|---|---|
| 1 | 安裝 APK | 安裝成功，無 `INSTALL_FAILED_OLDER_SDK` / native lib 錯誤 | 待測 |
| 2 | 首次啟動 + 引導流程 | 進入主畫面，無閃退；通知權限不彈系統請求（API 30 無 POST_NOTIFICATIONS） | 待測 |
| 3 | 診斷匯出 Binder proxy 狀態 | 匯出診斷 JSON 一併回傳：`androidSdkInt` 應為 30，`binder.services` 逐 proxy 狀態中 `locale` 應為 DEGRADED（33+ 門檻），其餘不應 FAILED | 待測 |
| 4 | 匯入 guest-demo 或任一 minSdk ≤30 的 APK | 匯入成功、圖示顯示 | 待測 |
| 5 | 啟動客體 app | 客體進入前台，無黑屏/閃退迴圈 | 待測 |
| 6 | IO 隔離 | 客體寫入的檔案只出現在沙盒目錄，不污染真實 `/sdcard/Android/data/<客體包名>` | 待測 |
| 7 | 多開分身 | 第二個 userId 槽位可啟動同一客體 | 待測 |
| 8 | 通知 | 客體發通知可顯示（舊系統通知流程） | 待測 |
| 9 | 檔案選擇（SAF） | 客體內開啟檔案選擇器可選檔回傳 | 待測 |
| 10 | Xposed 模組（若有） | 啟用模組後客體 Hook 生效或明確降級訊息，不閃退 | 待測 |
| 11 | 權限流程 | 相機/麥克風/定位/儲存權限請求走舊系統路徑（READ_EXTERNAL_STORAGE ≤32） | 待測 |
| 12 | 藍牙相關客體（若有） | BLUETOOTH/BLUETOOTH_ADMIN 舊權限路徑不崩潰 | 待測 |

## 回報格式

每項寫 PASS/FAIL + 一句現象；FAIL 附 logcat 檔與發生步驟。第 3 項請附匯出的診斷 JSON 檔。
結果將寫入 `docs/COMPATIBILITY_REPORT.md` 的 API 30–34 矩陣與
`docs/BINDER_API_MATRIX.md` 的待真機欄位。
