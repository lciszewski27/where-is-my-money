<p align="center">
  <a href="https://keepandroidopen.org/">
    <img src="https://img.shields.io/badge/Keep_Android_Open-Google_must_not_lock_down_Android-d32f2f?style=for-the-badge&labelColor=1b1b1b" alt="Keep Android Open" />
  </a>
</p>

> [!WARNING]
> Starting in 2027, Google will require every Android developer to register centrally with Google before their apps can be installed on any device — including sideloaded, hobbyist, and open-source apps. Learn more and take action at **[keepandroidopen.org](https://keepandroidopen.org/)**.

# 💸 Where is my money?

**A private, offline-first Android app for tracking shared expenses, IOUs, and debts with friends and family.**

![Kotlin](https://img.shields.io/badge/kotlin-%230095D5.svg?style=flat-square&logo=kotlin&logoColor=white)
![Android API](https://img.shields.io/badge/API-31%2B-brightgreen.svg?style=flat-square&logo=android)
![Material Design 3](https://img.shields.io/badge/UI-Material_3_Expressive-blueviolet.svg?style=flat-square)
![License](https://img.shields.io/github/license/lciszewski27/where-is-my-money?style=flat-square)

Track who owes you, who you owe, and see the big picture — all stored locally on your device.
No accounts, no sync, no analytics.

| Dashboard | Add Debt | Details | Statistics |
| :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/lciszewski27/where-is-my-money/refs/heads/main/assets/dashboard.png" width="200"/> | <img src="https://raw.githubusercontent.com/lciszewski27/where-is-my-money/refs/heads/main/assets/add_debt.png" width="200"/> | <img src="https://raw.githubusercontent.com/lciszewski27/where-is-my-money/refs/heads/main/assets/details.png" width="200"/> | <img src="https://raw.githubusercontent.com/lciszewski27/where-is-my-money/refs/heads/main/assets/stats.png" width="200"/> |

---

## ✨ Features

*   🔒 **Privacy first:** all data lives in a local Room database. No accounts, no sync, no analytics, and **no `INTERNET` permission** — the app cannot make a network call at all. Contributor pictures and the app icon are bundled in the APK.
*   📊 **Smart dashboard:** at-a-glance receivables, payables, and net balance. Search people instantly and filter by *All*, *They Owe Me*, or *I Owe*.
*   🗂️ **Expandable bottom drawer:** drag up from the summary bar to reveal upcoming repayments (sorted by due date, overdue flagged) and chronological activity history. Closes via drag, outside tap, top-bar tap, or system back.
*   👤 **Intuitive contacts:** swipe right for *They Owe Me*, swipe left for *I Owe Them*. Deterministic color avatars per person; rename or delete people (deleting cascades to their debts).
*   💱 **Multi-currency:** 17 built-in currencies, all amounts stored as `Long` in minor units. Default currency is taken from the system locale (USD fallback). Add custom local exchange rates for cross-currency totals. Amounts in a currency with no exchange rate are **never** silently treated as 1:1 — they are excluded from converted totals and shown separately per currency until you add a rate.
*   📅 **Due dates & repayments:** optional due date per debt with overdue highlighting.
*   🏷️ **Categories:** organize debts with custom categories (name + color), manageable from Settings.
*   ✅ **Frictionless settlements:** settle individual debts, undo a settlement, or reverse a single payment from the ledger — each operation updates the debt and the payment history in one database transaction (never one without the other). *Settle All* clears a person's balance in one tap, and a **partial payoff** (slider, quick-percentage chips, or exact amount) marks the original debt settled, records the payment, and opens a linked remainder debt, so history and stats stay intact and any payment can be reversed exactly.
*   📈 **Statistics screen:** overview cards, active-vs-settled distribution, and a monthly debt trend chart.
*   🔔 **Share reminders:** compose and send an Android share intent with an outstanding-balance reminder directly to your contact.
*   🎨 **Modern UI/UX:** Material 3 Expressive (morphing buttons, wavy progress, segmented lists) with Material You dynamic colors, light/dark/system themes, an AMOLED black mode, 4 color presets, Quicksand/system font choice, and an animations toggle.
*   💾 **Local backups:** export and import full JSON backups (people, debts, categories, payments, exchange rates) via Android's Storage Access Framework (SAF). Automatic Android cloud backup / device transfer is disabled for this financial data (see Privacy) — this manual export is the only backup path.
*   📜 **About & open source:** contributor list plus a license screen generated at build time from the actual dependency graph (AboutLibraries plugin).

## 🔒 Privacy

* No accounts, no cloud sync, no analytics or crash reporting.
* Debts, people, categories, preferences, and backups never leave your device unless **you** export or share them.
* **Android automatic backups are disabled for financial data.** The manifest sets `android:allowBackup="false"`, and both rule files (`data_extraction_rules.xml` for cloud backup *and* device-to-device transfer on Android 12+, `backup_rules.xml` as the legacy counterpart) explicitly exclude the Room database, the DataStore files, and shared preferences. So your ledger is not uploaded to Google Drive backups and is not silently copied to a new phone — the only copy that can leave the device is the manual JSON export in Settings → Backup & Data, which you start yourself via the system file picker. (Note: this protects against the OS backup mechanisms; it cannot protect data once *you* export a backup file somewhere, so treat exported JSON like cash.)
* The manifest intentionally declares **no `INTERNET` permission**: the app cannot make a network call. Contributor pictures and the app icon ship as bundled drawables, so About renders fully offline.
* `READ_CONTACTS` is requested only when you tap **Import from contacts**. The system picker returns just the contacts you selected, and names are stored locally like any other person.

## 🛠 Tech Stack & Architecture

Built with modern Android development principles, focusing on a lean APK and traceable dependencies.

*   **Architecture:** Clean Architecture (`data`, `domain`, `ui`) & single-activity.
*   **Dependency injection:** manual DI via the `Application` class (`WhereIsMyMoneyApp`) — no Dagger/Hilt/Koin.
*   **UI:** Jetpack Compose (Material 3 Expressive). Images are bundled resources — no image-loading library and no network stack.
*   **Navigation:** Navigation Compose with type-safe `@Serializable` routes (`Dashboard`, `PersonDetail(personId)`, `Settings`, `Stats`). Add/edit debt is a `ModalBottomSheet` hosted by the NavHost, not a route.
*   **State:** per-screen immutable `UiState` + `StateFlow`, `UiEvent` sealed interfaces, one-shot effects via `SharedFlow`.
*   **Database:** Room (KSP) with reactive `Flow`-based DAOs. Entities: `Person`, `Debt` (FK → person, `CASCADE` on delete), `Category`, `Payment` (audit ledger, FK → debt/person `CASCADE`), `ExchangeRate`. Entities are also `@Serializable` so the same models feed the JSON backup. Explicit `Migration` objects (`1→2`, `2→3`, `3→4`) preserve existing local data across upgrades. Settlement operations (settle, partial payment, settle-all, undo, payment reversal) run as single Room transactions in the repository, so debt state and the payment ledger can never diverge mid-write.
*   **Storage & prefs:** Jetpack DataStore Preferences (`primaryCurrency`, `dynamicColor`, theme mode, AMOLED, animations, color preset, app font) & `kotlinx.serialization` (routes + backups).
*   **Licenses:** AboutLibraries Gradle plugin generates the in-app OSS license screen at build time.
*   **Build:** Gradle with Kotlin DSL & Version Catalog (`gradle/libs.versions.toml`).

| Property | Value |
|---|---|
| `applicationId` | `dev.lciszewski27.whereismymoney` |
| `minSdk` / `targetSdk` / `compileSdk` | 31 / 37 / 37.2 |
| Kotlin / JVM target | 2.4.21 / 17 (AGP 9.5.3) |
| Gradle / Compose BOM / Material 3 | 9.9.3 / 2026.12.00 / 1.5.0 (stable) |
| Key deps | Room, Navigation Compose, DataStore, kotlinx.serialization, AboutLibraries |

### Project structure

```
app/src/main/java/.../whereismymoney/
├── data/        # Room (AppDatabase, DAOs, entities), BackupService,
│                # UserPreferencesDataStore, DebtRepositoryImpl
├── domain/      # Pure-Kotlin models (Person, Debt, Category, CurrencyInfo,
│                # ExchangeRate, DashboardSummary, StatsSummary, Contributor),
│                # repository interface, use cases
└── ui/          # Compose screens: dashboard/, adddebt/ (bottom sheet),
                 # person/, stats/, settings/ (+ pages/), components/,
                 # navigation/ (type-safe routes + NavHost), theme/
```

## 🚀 Build & Run

### Prerequisites

*   A recent Android Studio version (AGP 9.x is required)
*   JDK 17
*   An Android device/emulator running API 31+

### Quick start

```bash
# 1. Clone the repository
git clone https://github.com/lciszewski27/where-is-my-money.git
cd where-is-my-money

# 2. Build the debug APK
./gradlew assembleDebug

# 3. Run on a connected device
./gradlew installDebug
```

---

## 🤝 Contributing

Issues and pull requests are welcome. Please keep the manual-DI, offline-first design: don't add DI frameworks, network permissions, or cloud features unless they're explicitly part of the proposal, and be careful changing Room entity fields — they affect both the database schema and the JSON backup format.

## 📄 License

This project is licensed under the **GNU General Public License v3.0** — see [LICENSE](./LICENSE). The app's Settings → About screen additionally lists the licenses of all open source dependencies used at build time.
