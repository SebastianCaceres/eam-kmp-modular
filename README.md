# EAM Kotlin Multiplatform — Offline-First CMMS Client

An independent offline-first **Kotlin Multiplatform + Compose Multiplatform** CMMS client **based on CERN's open-source [EAM Light](https://github.com/cern-eam)** project, targeting **Web Browser (Kotlin/JS SPA)**, **Desktop (JVM)**, **Android**, and **iOS** from a single shared codebase and communicating directly via standard OpenID Connect (PKCE) and HxGN / Infor EAM Web Services SOAP (`EWSConnector`).

> **Compatibility & Non-Affiliation Notice**: EAM Kotlin Multiplatform is an independent product and is **not** affiliated with, endorsed by, or sponsored by Hexagon AB, Infor, or CERN. HxGN EAM and Infor EAM are trademarks of their respective owners and are referenced solely to indicate web-services compatibility.

---

## Architecture Highlights

- **Modular Multiplatform Architecture (`:eam-wire`, `:eam-core`, `:ui-obd`)**:
  - **Web Browser (`js`)**: Compose Multiplatform SPA rendered via `ComposeViewport` (`eamobd.js`), with `ktor-client-js` and browser `localStorage` persistence (`PlatformStorage`).
  - **Desktop (`jvm` / `:desktopApp`)**: Native JVM Compose Desktop window (`1440×900`) with `ktor-client-cio` and disk persistence under `~/.eam-kmp-modular/*.dat`.
  - **Android (`android` / `:androidApp`)**: Jetpack Compose Activity (`MainActivity`) initializing `PlatformStorage.init(applicationContext)` under `filesDir/eam_kmp_modular_offline/*.dat`, bundled with `ktor-client-cio`.
  - **iOS (`iosArm64`, `iosSimulatorArm64` / `iosApp`)**: SwiftUI `UIViewControllerRepresentable` hosting `MainViewControllerKt.MainViewController()`, backed by `NSUserDefaults` (`PlatformStorage`) and `ktor-client-cio`.

- **Direct SOAP Integration (`/axis/services/EWSConnector`)**:
  - `EamApiClient` posts SOAP envelopes directly to `<baseUrl>/axis/services/EWSConnector` (default `http://localhost:8085`) with `SOAPAction`, `INFOR_USER`, and `INFOR_ORGANIZATION` headers:
    - Connectivity Ping: `MP9532_RunEmptyOp_001`
    - Enterprise Grids & LOV Dropdowns: `MP0118_GetGridHeaderData_001` (`WSJOBS`, `OSOBJA`, `OSOBJP`, `OSOBJS`, `OSOBJL`, `SSPART`, `SSLOT`, `OSNCHD`, `OSEQRV`, `LVMRCS`, `LVCLAS`, `LVTRADE`, `LVWRSTDRP`, `LVCAT`, `LVJBPR`, `LVUOM`) parsed cleanly via multiplatform XML parsing (`parseSoapGridXml`)
    - Work Orders & Watchers: `MP0024_GetWorkOrder_001`, `MP0025_SyncWorkOrder_001`, `MP0026_GetWorkOrderDefault_001`
    - Equipment, Positions, Systems, Locations & Structure: `MP0302`, `MP0303`, `MP0308`, `MP0313`, `MP0319`, `MP0324`, `MP0356_RemoveEquipmentFromStructure_001`, `MP3057_AddEquipmentStructure_001`
    - Checklists, Labor Bookings & Meter Readings: `MP7913`, `MP0038`, `MP0042`, `MP0044`
    - Non-Conformities & Observations: `MP3397_AddNonconformity_001`, `MP3442_AddNonconformityObservation_001`
    - Parts, Part Lots & Revisions: `MP6218_ImportEntityData_001`, `MP0612_AddPartsAssociated_001`, `MP0220_AddIssueReturnTransaction_001`
    - Polymorphic Comments: `MP0108_GetComments_001`, `MP0109_AddComments_001`
  - Validation and SOAP `<Fault>` errors are extracted uniformly via `parseValidationErrors()`.

- **Offline-First Storage, Sequences & Outbox Sync**:
  - `OfflineStorage` manages 11 entity stores (`workOrders`, `equipmentMap`, `positions`, `systems`, `locations`, `ncrs` with observations, `parts`, `partLots` keyed by `partCode#lotCode`, polymorphic `entityComments` for `EVNT`/`OBJ`/`PART`/`NOCF`, `equipmentRevisions`, and `equipmentStructures`) plus an offline `outbox`, `syncLogs`, and JSON snapshot export/import (`OfflineSnapshot`).
  - Collision-safe auto-increment Sequence Engine (`WO-*`, `AST-*`, `POS-*`, `SYS-*`, `LOC-*`, `PRT-*`, `LOT-*`, `NCR-*`, `REV-*`) plus `@prefix` code generation (`MP0118` grid `MAX` lookup / local auto-numbering).
  - `SyncManager` drains pending outbox mutations cleanly without polling-spam loops and automatically populates `LookupProvider` `StateFlow` options from synced LOV grids with zero hardcoded fallback data.

- **Full Screen & Workflow Parity (`22` `AppScreen` Routes) & Offline Field Rules**:
  - `AccessGuard` (passkey + `?passkey=` / `?access=` URL parameter support, dark mode toggle, cache reset), `GlobalSearchPage` (`ISFIND` multi-grid search), `MyWorkOrdersGridPage` (`WSJOBS`), `WorkorderPage` (Activities, Checklists types `01`–`04`, Follow-Up WO creation, Watchlist dialog, Part Usage `ISSUE`/`RETURN` single-activity default + `LVISSUEBIN`/`LVRETURNBIN`/`LVIRLOT`/`LVLOT` lot filtering & local inventory adjustment, Additional Costs, Labor Booking, Meter Readings, Comments, Custom Fields), `EquipmentGridPage` (`OSOBJA`), `EquipmentDetailPage` (BOM Parts Associated, Child Attach/Detach, Revisions dialog `OSEQRV`), `PositionPages` (`OSOBJP`), `SystemPages` (`OSOBJS`), `LocationPages` (`OSOBJL`), `NcrPages` (`OSNCHD` + `OSNCHD_OBS` Observations), `PartsGridPage` (`SSPART`), `PartDetailPage`, `LotPages` (`SSLOT`), Operational pages (`MeterReadingPage`, `ReplaceEquipmentPage` with `Standard`/`Swapping` modes & `OCSTRU` detachable children, `InstallEquipmentPage`), Screen Permissions (`BSFUNC`/`BSUCOD_HDR`/`BSMESP_HDR` + `normalizeEamXpath`), Dynamic `EquipmentTreePanel` with `TreeSearch`, `OutboxScreen`, and `ReleaseNotesPage`.

---

## Project Structure

```text
eam-kmp-modular/
├── eam-wire/                    # Generated @Serializable xmlutil wire models (generated-sources/ is gitignored)
├── eam-core/src/
│   ├── commonMain/kotlin/.../   # Shared models, EamApiClient, OfflineStorage, SyncManager, repositories
│   ├── jsMain/                  # Browser localStorage PlatformStorage
│   ├── jvmMain/                 # Desktop JVM file-backed PlatformStorage
│   ├── androidMain/             # Android PlatformStorage backed by app filesDir
│   ├── iosMain/                 # iOS NSUserDefaults PlatformStorage
│   ├── commonTest/              # Multiplatform OfflineSyncIntegrationTest, EamKmpE2ETest, TestDataFixtures
│   └── jvmTest/                 # JvmLiveServerE2ETest (disk persistence + EWSConnector sync check)
├── ui-obd/                      # OBD-II Scanner Compose Multiplatform UI & live integration tests
├── desktopApp/                  # Compose for Desktop JVM entry point (:desktopApp)
├── androidApp/                  # Android application wrapper (:androidApp)
├── iosApp/                      # Xcode / SwiftUI iOS wrapper (iosApp.xcodeproj)
├── config/                      # Auth settings & environment templates (auth-settings.template.json, auth.env.example)
└── gradle/libs.versions.toml    # Kotlin, Compose, AGP, Ktor, xmlutil versions
```

---

## Running & Building

Use `.\gradlew.bat` on Windows or `./gradlew` on macOS/Linux from `eam-kmp-modular/`:

- **Desktop App (JVM)**:
  ```bash
  ./gradlew :desktopApp:run
  ```
- **Compile Core & Wire JS Targets**:
  ```bash
  ./gradlew :eam-core:compileKotlinJs :eam-core:compileTestKotlinJs
  ```
- **Run JVM Test Suites (live-backend checks on `localhost:8085` skip cleanly when offline)**:
  ```bash
  ./gradlew :eam-core:jvmTest :ui-obd:jvmTest
  ```

### Generating Wire Models (`:eam-wire`)

`:eam-wire`'s `generated-sources/` directory is gitignored. See [WIRE_GENERATION.md](WIRE_GENERATION.md) for step-by-step instructions on generating the `@Serializable` `xmlutil` Kotlin models from HxGN / Infor EAM WSDLs and XSDs using `jaxb2xmlutil`.
- **Android Build** *(requires Android SDK configured via `ANDROID_HOME` or `local.properties` `sdk.dir`)*:
  ```bash
  ./gradlew :androidApp:assembleDebug
  ```
- **iOS App** *(requires macOS + Xcode)*:
  Open `iosApp/iosApp.xcodeproj` in Xcode and build/run against an iOS Simulator or device.

---

## Server Configuration

In offline mode, all reads and mutations persist locally and queue in the **Sync Outbox**. To synchronize directly with an Infor EAM instance or compatible `EWSConnector` SOAP gateway (default `http://localhost:8085`), open **Sync Outbox** in the app and configure **EAM Server URL**, then toggle **ONLINE** or click **Sync Now**.

## Acknowledgments & Attribution

**EAM Kotlin Multiplatform** is based on CERN's open-source **EAM Light** ecosystem ([github.com/cern-eam](https://github.com/cern-eam), `© CERN`, licensed under GNU GPL-3.0):

- [`eam-light-frontend`](https://github.com/cern-eam/eam-light-frontend)
- [`eam-light-backend`](https://github.com/cern-eam/eam-light-backend)
- [`eam-wshub-core`](https://github.com/cern-eam/eam-wshub-core)

EAM Kotlin Multiplatform rewrites the EAM Light CMMS experience in Kotlin Multiplatform + Compose Multiplatform for offline-first Web, Desktop, Android, and iOS with direct SOAP/OIDC integration and original artwork. It is an independent project and is **not** affiliated with, endorsed by, or sponsored by CERN, Hexagon AB, or Infor.

## License

Published under the GNU General Public License v3.0 or later. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for full license terms and third-party acknowledgments.
