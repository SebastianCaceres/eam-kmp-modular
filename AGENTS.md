# AGENTS.md — EAM Kotlin Multiplatform Contributor & Coding Agent Guide

## 1. Overview & Repository Map

**EAM Kotlin Multiplatform** (`eam-kmp-modular`) is an offline-first **Kotlin Multiplatform + Compose Multiplatform** CMMS client based on CERN's open-source **EAM Light** (`https://github.com/cern-eam`), targeting Desktop (JVM), Android, iOS, and Kotlin/JS under the GNU General Public License v3.0 or later (`LICENSE`, `NOTICE`).

### Gradle Modules
- `:eam-wire` — Generated `@Serializable` `xmlutil` wire models (`jvm`, `js`, `android`, `ios`) for Infor EAM / Datastream SOAP messages.
  - `eam-wire/src/commonMain/kotlin/com/example/kotlin_cern_light_offline_rewrite/network/generated-sources/` (gitignored; generated separately via `jaxb2xmlutil`).
- `:eam-core` — Shared domain models, SOAP & OIDC clients, offline storage, sync engine, and repositories:
  - `eam-core/src/commonMain/kotlin/com/example/kotlin_cern_light_offline_rewrite/`
    - `auth/` — `AuthConfig.kt`, `AuthModels.kt`, `OfflineAuthService.kt`, `OidcProviderClient.kt`, `PasswordHasher.kt`, `SecureCredentialStore.kt`
    - `model/` — `AppScreen.kt`, `WorkOrder.kt`, `Equipment.kt`, `Part.kt`, `HierarchyEntities.kt`, `EamDocument.kt`, `ElementHierarchy.kt`, `OutboxItem.kt`
    - `network/` — `EamApiClient.kt`, `network/core/` (`EamOidcAuthClient.kt`, `EamSessionManager.kt`, `EamSoapTransport.kt`), `network/services/` (`WorkOrderClient.kt`, `EquipmentClient.kt`, `ActivityLaborClient.kt`, `ChecklistClient.kt`, `DocumentClient.kt`, `GridEngineClient.kt`, `MaterialClient.kt`, `NonconformityClient.kt`), `network/adapters/`, `network/xml/`
    - `platform/` — `PlatformFile.kt` and platform expect/actual storage helpers (`jsMain`, `jvmMain`, `androidMain`, `iosMain`)
    - `repository/` — `WorkOrderRepository.kt`, `OfflinePrecacheManager.kt`, `SyncManager.kt`
    - `storage/` — `OfflineStorage.kt` (entity stores, sequences, outbox, snapshot JSON), `LookupProvider.kt` (LOV `StateFlow` feeds)
  - `eam-core/src/commonTest/` & `eam-core/src/jvmTest/` — Multiplatform and JVM test suites
- `:basic-ui` — Basic Compose Multiplatform UI (`BasicEamApp.kt`, `BasicLoginScreen.kt`, `BasicRetrieveWorkOrdersScreen.kt`, `BasicCreateWorkOrderScreen.kt`, `BasicCreateDefectScreen.kt`) and live integration tests (`basic-ui/src/jvmTest/`).
- `:desktopApp` — Compose Desktop JVM entry point (`main.kt`)
- `:androidApp` — Android application wrapper (`MainActivity`, manifest, launcher icons)
- `iosApp/` — Xcode / SwiftUI wrapper (`iOSApp.swift`, `ContentView.swift`)

---

## 2. Non-Negotiable Engineering Guardrails

1. **Zero Hardcoded LOV or Mock Data Fallbacks**:
   - All dropdown / LOV lists (`LookupProvider`) must be populated organically from synced `MP0118_GetGridHeaderData_001` grids or imported `OfflineSnapshot` data. Never hardcode fake static fallback dropdown lists in production UI or repositories.
2. **Direct Standard Authentication & SOAP Transport Only**:
   - Communicate directly with `<baseUrl>/axis/services/EWSConnector` via `EamApiClient` and standard OpenID Connect Authorization Code + PKCE (`OidcProviderClient`). Do not introduce brokered backend SSO login proxies or embedded secrets.
3. **Attribution, Licensing & Brand Independence**:
   - Preserve GPLv3 licensing (`LICENSE`), third-party CERN EAM Light attribution (`NOTICE`, `README.md`), and compatibility/non-affiliation notices.
   - Never add third-party logos, copyrighted artwork, or personal user names/emails/credentials to source code, tests, or fixtures.
4. **Cross-Platform Common Tests**:
   - Use `kotlinx.coroutines.test.runTest` in `commonTest` instead of JVM-only `runBlocking` so Kotlin/JS test compilation (`:eam-core:compileTestKotlinJs`) remains green.
   - Any live-backend E2E test against `http://localhost:8085` (or emulator on `8095`) must check reachability first and exit cleanly with a console log when unreachable so CI and offline contributors stay green.

---

## 3. Build & Verification Commands

Run from `eam-kmp-modular/` (`./gradlew` on macOS/Linux, `.\gradlew.bat` on Windows):

- **Full multiplatform check & test suite**:
  ```bash
  ./gradlew :eam-core:jvmTest :basic-ui:jvmTest :eam-core:compileKotlinJvm :eam-core:compileKotlinJs :eam-core:compileTestKotlinJs :desktopApp:compileKotlin :androidApp:assembleDebug
  ```
- **Run Desktop app locally**:
  ```bash
  ./gradlew :desktopApp:run
  ```

---

## 4. Extending EAM Kotlin Multiplatform Cleanly

- **Adding a SOAP Operation**:
  1. Model strongly typed XML envelopes/payloads using `:eam-wire` generated types and `network/adapters/` + `kotlinx.serialization` + `xmlutil` annotations (matching canonical Datastream/Infor `MP_functions`, `MP_entities`, and `MP_fields` namespaces).
  2. Implement the service call in the matching client under `network/services/` and expose it via `EamApiClient`.
  3. Verify serialization and contract conformance with a unit test in `eam-core/src/commonTest` or `eam-core/src/jvmTest`.
- **Adding Synced LOVs or Offline Fields**:
  1. Update domain data classes (`model/`), `OfflineStorage`, and `LookupProvider`.
  2. Register grid fetches in `OfflinePrecacheManager` and queue offline mutations through `SyncManager` outbox handlers.
  3. Re-run `:eam-core:jvmTest` and `:basic-ui:jvmTest`.
