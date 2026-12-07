# EAM Kotlin Multiplatform

An offline-first **Kotlin Multiplatform + Compose Multiplatform** maintenance (CMMS) client compatible with **HxGN / Infor EAM** Web Services (`/axis/services/EWSConnector`), inspired by CERN's open-source [EAM Light](https://github.com/cern-eam).

It runs on **Desktop (JVM)**, **Android**, and **iOS** from a shared codebase, storing work orders, non-conformities, and lookup lists locally so technicians can keep working offline and sync when reconnected.

> **Non-Affiliation Notice**: EAM Kotlin Multiplatform is an independent project and is **not** affiliated with, endorsed by, or sponsored by Hexagon AB, Infor, or CERN. HxGN EAM and Infor EAM are trademarks of their respective owners.

---

## Modules

| Module | Purpose |
| :--- | :--- |
| `:eam-wire` | Generated `@Serializable` `xmlutil` SOAP wire models (gitignored; see [WIRE_GENERATION.md](WIRE_GENERATION.md)). |
| `:eam-core` | Domain models, SOAP & OIDC clients, offline storage, outbox sync engine, and repositories. |
| `:ui-obd` | Compose Multiplatform OBD-II Scanner UI for Work Orders and Non-Conformities (NCRs). |
| `:desktopApp` | Desktop JVM app (`480×820` scanner window). |
| `:androidApp` | Android app wrapper. |
| `iosApp/` | Xcode / SwiftUI iOS wrapper. |

---

## Key Features

- **Offline-First Outbox Sync**: Changes made offline are queued in a local outbox and synced automatically when online.
- **Direct SOAP & OIDC Integration**: Talks directly to `<baseUrl>/axis/services/EWSConnector` and standard OpenID Connect (PKCE) with no middleware server required.
- **Work Orders & Non-Conformities (`:ui-obd`)**:
  - Retrieve and cache work orders filtered by user.
  - View and edit work order details, checklists, labor bookings, part usage (issue/return), additional costs, meter readings, watchlist, comments, and custom fields.
  - Create and manage non-conformities (NCRs), observations, comments, and corrective work orders.
  - Live **LOV** (List of Values) dropdowns and validation backed by synced server grids.

---

## Quick Start

### 1. Generate `:eam-wire` Models
`:eam-wire`'s `generated-sources/` folder is gitignored because it is built from HxGN / Infor EAM WSDLs and XSDs. Follow [WIRE_GENERATION.md](WIRE_GENERATION.md) to generate it using `jaxb2xmlutil`.

### 2. Run the App
From `eam-kmp-modular/` (use `.\gradlew.bat` on Windows, `./gradlew` on macOS/Linux):

- **Desktop (JVM)**:
  ```bash
  ./gradlew :desktopApp:run
  ```
- **Android** *(requires Android SDK)*:
  ```bash
  ./gradlew :androidApp:assembleDebug
  ```
- **iOS** *(requires macOS + Xcode)*:
  Open `iosApp/iosApp.xcodeproj` in Xcode and run.

### 3. Run Tests
```bash
./gradlew :eam-core:jvmTest :ui-obd:jvmTest
```
*(Live-server integration tests skip cleanly when no EAM server is reachable.)*

---

## Connecting to a Server

On the login screen, click **`[+] SERVER / ORG CONFIG`** to set your **Server URL** (default `http://localhost:8085`), **Organization**, and **Tenant**, then sign in with your EAM credentials.

---

## Disclaimer

> **Untested / Use at Your Own Risk**: This project is experimental and has **not** been tested against a production HxGN / Infor EAM environment. It is provided "as is", without warranty of any kind—use it at your own risk.

---

## Acknowledgments & License

Based on CERN's open-source **EAM Light** ecosystem ([github.com/cern-eam](https://github.com/cern-eam), `© CERN`, GNU GPL-3.0):
- [`eam-light-frontend`](https://github.com/cern-eam/eam-light-frontend)
- [`eam-light-backend`](https://github.com/cern-eam/eam-light-backend)
- [`eam-wshub-core`](https://github.com/cern-eam/eam-wshub-core)

Published under the **GNU General Public License v3.0 or later**. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
