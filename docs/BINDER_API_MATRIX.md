# Binder Proxy API 矩陣（Phase 3）

目的：逐服務記錄 API 29 / 30 / 31 / 33 / 35 的可用性與降級方式，配合
`docs/ANDROID11_SUPPORT_PLAN.md` Phase 3。狀態欄只寫已驗證事實；未在真機
驗證者標「待真機」，不假裝通過。

## 適配機制（已在碼內）

- **Stub 子類生成是 runtime 反射**：`StubSubclassFactory.buildSpec()` 以
  `HiddenApiBypassAccessor.getDeclaredMethods()` 列舉裝置上實際的 AIDL
  介面方法再生成 DEX，因此 AIDL 方法增減（30→35）自動跟隨裝置簽名，
  不需要逐版本 Stub 類。風險不在簽名表，而在 interceptor 參照的方法名/
  參數型別與反射欄位名在舊版是否存在。
- **API 門檻降級**：`AbstractBinderProxy.minApiLevel`（預設 API 29）；
  裝置低於門檻時 `install()` 直接回 `Degraded` 並記錄診斷，不嘗試安裝。
  覆寫 `install()` 的 proxy（activity_client / activity_thread_h /
  content_provider）先呼叫共用 `degradedBelowMinApiLevel()`，避免繞過門檻
  把「服務不存在」變成 FAILED（2027-01-01 修復，activity_client 門檻 30）。
  邊界邏輯 `isBelowMinApiLevel()` 有 JVM 單元測試
  （`ApiGatedServiceDegradationTest`）。
- **參數改寫按型別**：`TypeBasedArgRewriter` 以參數型別/語義匹配，
  `AttributionSource`（API 31+）在 API 30 自動略過（見 Phase 2）。

## 服務清單

| service | Stub | 服務存在自 | minApiLevel | 備註 |
|---|---|---|---|---|
| activity | IActivityManager | ≤29 | 29 | 待真機 |
| activity_task | IActivityTaskManager | 29 起 | 29 | 待真機 |
| activity_client | IActivityClientController | **30** | **30** | `ActivityClient` 於 Android 11 世代拆出，API 29 明確降級跳過（lifecycle listener / moveActivityTaskToBack 改寫不可用；setTaskDescription 仍由 activity_task 覆蓋）；待真機確認 DEGRADED |
| package | IPackageManager | ≤29 | 29 | `ActivityThread.sPackageManager` 反射更新；flags 物件 API 33+ 已由 compat 層處理 |
| package_installer | （經 package 取得） | ≤29 | 29 | 待真機 |
| permissionmgr | IPermissionManager | 29（靜態查證 2027-01-01：sepolicy 於 2018-12 建立 `permissionmgr_service`、PermissionManager.java 2018 年版已以 `"permissionmgr"` 取服務並呼叫 `ActivityThread.getPermissionManager()`，皆屬 Android 10 開發期） | 29 | `android.permission.IPermissionManager` 與 `ActivityThread.sPermissionManager` 在 API 29 存在，門檻 29 正確、不需降級；真機只需確認 INSTALLED。one-time session 等 API 30+ 方法在 29 不存在，interceptor 為名稱對照表、缺方法不觸發，無害 |
| appops | IAppOpsService | ≤29 | 29 | AttributionSource 參數 API 31+，29/30 走舊路徑 |
| mount | IStorageManager | ≤29 | 29 | 待真機 |
| content | IContentService | ≤29 | 29 | 待真機 |
| notification | INotificationManager | ≤29 | 29 | POST_NOTIFICATIONS 為 API 33+ 權限，權限流程已分版 |
| window | IWindowManager | ≤29 | 29 | 待真機 |
| jobscheduler | IJobScheduler | ≤29 | 29 | 待真機 |
| user | IUserManager | ≤29 | 29 | 待真機 |
| connectivity | IConnectivityManager | ≤29 | 29 | 待真機 |
| uri_grants | IUriGrantsManager | ≤29 | 29 | 待真機 |
| shortcut | IShortcutService | ≤29 | 29 | 待真機 |
| wifi | IWifiManager | ≤29 | 29 | BLUETOOTH_* 權限 API 31+ 已分版 |
| appwidget | IAppWidgetService | ≤29 | 29 | 待真機 |
| autofill | IAutoFillManager | 26 起 | 29 | 待真機 |
| input_method | IInputMethodManager | ≤29 | 29 | 待真機 |
| alarm | IAlarmManager | ≤29 | 29 | exact alarm 限制 API 31+（target 導向），待真機 |
| locale | ILocaleManager | **33** | **33** | API 29–32 明確降級跳過（per-app locales 不存在） |
| content_provider | （非 ServiceManager 服務） | ≤29 | 29 | 待真機 |
| activity_thread_h | （Handler 攔截，非 Binder 服務） | ≤29 | 29 | 待真機 |

次要服務由 `ServiceManagerFallbackHook` 在首次查詢時以
`GenericPackageRewriteProxy` 自動包裝；Stub 類不存在時不包裝（原 binder
直通），因此 API 門檻服務在舊系統自然略過。

## 待真機驗證（Phase 5 輸入）

1. API 29/30 裝置上逐 proxy 安裝狀態（Installed / Degraded / Failed）與診斷碼。
2. 反射欄位缺失是否都走降級而非崩潰（`sPermissionManager` 靜態查證
   API 29 存在；`mAttributionSource` 為 31+ 且已有 S 守衛）。
3. 客體啟動管線：scoped storage（30 強制）、package visibility（30）、
   exported 強制（31 target）、前景服務限制（31/34）。
