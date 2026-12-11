<h1 align="center">Artha</h1>
<p align="center"><b>A private, offline-first personal finance tracker for Android, built for Indian banking.</b></p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-059669" alt="GPL-3.0"></a>
  <img src="https://img.shields.io/badge/price-free-111111" alt="Free">
  <img src="https://img.shields.io/badge/trackers-none-111111" alt="No trackers">
  <img src="https://img.shields.io/badge/Android-8.0%2B-111111" alt="Android 8.0+">
</p>

**Free and open source.** No ads, no account, no servers, no analytics. Artha never sells data or loans,
and anyone can read the code to check that your SMS and finances never leave the phone.

Artha tracks income, expenses, credit cards, bills, loans and investments. It reads bank SMS automatically
on the device and turns your data into offline insights, budgets, tax estimates and reports.

## Download & Install

Grab the latest APK from **GitHub Actions** (`kosh-apks-v<number>` artifacts) or **GitHub Releases**
(`Kosh.apk` for signed release builds, Android 8.0+ / API 26+).

Artha isn't distributed on the Play Store, so Android may ask you to allow the install. If Play Protect
flags the APK (it flags sideloaded apps that request SMS permissions), pause scanning in
**Play Store → Play Protect → ⚙**, install, then turn scanning back on.

<p align="center"><img src="docs/screenshots/hero.png" alt="Artha app screens" width="100%"></p>

## Screens

<table>
<tr>
<td align="center"><img src="docs/screenshots/home.png" width="230"><br><sub><b>Home</b>: net worth, month, spending pace</sub></td>
<td align="center"><img src="docs/screenshots/charts.png" width="230"><br><sub><b>Charts</b>: income vs spending, daily heatmap</sub></td>
<td align="center"><img src="docs/screenshots/insights.png" width="230"><br><sub><b>Insights</b>: monthly score and advice</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/screenshots/activity.png" width="230"><br><sub><b>Activity</b>: SMS imports, filters, review</sub></td>
<td align="center"><img src="docs/screenshots/add.png" width="230"><br><sub><b>Add</b>: calculator keypad entry</sub></td>
<td align="center"><img src="docs/screenshots/goals.png" width="230"><br><sub><b>Goals</b>: monthly saving, optional loan</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/screenshots/budgets.png" width="230"><br><sub><b>Budgets</b>: pace and daily allowance</sub></td>
<td align="center"><img src="docs/screenshots/wealth.png" width="230"><br><sub><b>Wealth</b>: FD, EPF, NPS, savings interest</sub></td>
<td align="center"><img src="docs/screenshots/networth.png" width="230"><br><sub><b>Net worth</b>: how every number is calculated</sub></td>
</tr>
<tr>
<td align="center"><img src="docs/screenshots/bills.png" width="230"><br><sub><b>Card bills</b>: due dates and reminders</sub></td>
<td align="center"><img src="docs/screenshots/dark.png" width="230"><br><sub><b>Dark mode</b></sub></td>
<td align="center"><img src="docs/screenshots/settings.png" width="230"><br><sub><b>Settings</b>: app lock, privacy, backup</sub></td>
</tr>
</table>

<sub>Screens are rendered from the app's own Compose UI with sample data (see the Paparazzi tests in <code>app/src/test</code>).</sub>

## Features

- **Automatic import:**
  - **Bank SMS:** ICICI, HDFC, Kotak, DBS, SBI and Axis messages in detail; PNB, Bank of Baroda, Canara, Union Bank, IDFC FIRST, IndusInd, Yes Bank, AU Small Finance Bank and Federal Bank recognised by sender; and generic rules for other banks. UPI AutoPay, e-mandate/NACH and standing-instruction debits are marked as auto-debits. New messages are picked up live via broadcast receiver (with inbox catch-up on app open), de-duplicated by fingerprint and sorted into categories.
  - **Credit-card bills:** read from card SMS, with due-date reminders.
  - **Family members:** track their bank SMS too, without Artha on their phone. They scan an `SMSTO:` QR code once to send a link SMS, then forward their bank alerts; Artha files them under their own accounts and, if you choose, counts them in your totals.
  - **Review inbox:** confirm or fix imported transactions, hold suspiciously large amounts for review, and learn merchant-to-category rules automatically when you recategorise.
- **Accounts and cards:** balances reconciled with bank SMS reports, card outstanding and utilisation, and "mark paid" recording the transfer from your bank account.
- **Investments that update themselves:**
  - **FD:** interest accrues daily with quarterly (or configured) compounding. Payout FDs compute every interest credit (monthly, quarterly, half-yearly or yearly; monthly at the bank's discounted rate), show the next credit date and amount, and match credits against your bank SMS.
  - **EPF:** monthly contributions plus EPFO-style annual 31 March interest projection.
  - **NPS:** simple projection mode or scheme-level holdings valued from live NAVs.
  - **Net worth:** daily snapshots tracked over time.
- **Savings interest:** estimated daily on each account's closing balance using built-in or user-overridden rates, with tiered slabs (e.g. DBS).
- **Recurring & subscriptions:** repeating payments detected from past spending (subscriptions, EMIs, UPI AutoPay / NACH mandates), upcoming 30-day schedule, price-change alerts, and scheduled entries (rent, SIPs) that record themselves on their dates.
- **Loans & EMIs:** amortisation schedule, remaining principal (counted in net worth), and a prepayment impact calculator (reduce tenure or EMI). Home-loan interest and principal feed into the tax planner under 24(b) and 80C.
- **Tags, splits and IOUs:** tag transactions (`#goa-trip`), split one transaction across multiple categories, and track money lent to or borrowed from people.
- **Receipts and warranties:** attach bill photos or PDFs to transactions, encrypted in app storage, with reminders before warranties expire.
- **Reports:** monthly and yearly PDF reports, year-in-review, and a calendar of daily spending and upcoming payments.
- **Bank statement import:** CSV statements from net banking (HDFC, ICICI, SBI, Axis, Kotak and others), skipping rows already imported from SMS.
- **Planning:**
  - **Safe to spend:** daily spending allowance until payday (salary-cycle and Indian holiday aware), after card bills and repeating payments due before payday.
  - Monthly budgets following your salary cycle, with pace projection, optional rollover of unspent budget, and an envelope (zero-based) mode.
  - Goals with required monthly saving, optional purchase loan (EMI and total interest), and a **success probability** from a Monte Carlo simulation, plus the monthly saving needed for 80% confidence.
- **India tax planner:** old vs new regime comparison (FY 2026–27 slabs), auto-populated from your data where available (80C, 80CCD(1B) NPS, 80D, 80TTA/80TTB savings/deposit interest, HRA and home-loan section 24(b) / FD interest).
- **Export:** CSV (including Excel-compatible CRLF), Beancount and Ledger.
- **Everyday tools:** home-screen widgets (this month, quick add), a Quick Settings quick-add tile, and an optional daily digest notification.
- **Household sync (beta):** pair two phones with a QR code and share marked household transactions, budgets and goals over local Wi-Fi (mDNS + TCP), end-to-end encrypted with ephemeral ECDH (P-256) and AES-256-GCM, with no cloud. See [docs/SYNC_PROTOCOL.md](docs/SYNC_PROTOCOL.md).
- **Insights:** 23 offline rules covering budget pace, category spikes, savings rate, goals, emergency-fund cover, idle cash, card utilisation, due bills, FD maturity, subscriptions, weekend/small/large spends, cash-flow forecast and more.
- **Privacy and security:**
  - **Encrypted database:** SQLCipher (AES-256), with the key wrapped in the Android Keystore.
  - **Biometric & PIN lock, privacy mode and screenshot blocking (`FLAG_SECURE`).**
  - **Decoy PIN:** switches to an in-memory sandboxed profile with sample data and no SMS access.
  - **Local-only data:** excluded from Android's cloud backup (`allowBackup="false"`).
  - **Encrypted backups:** AES-256-GCM with a password-derived key (PBKDF2, 600k iterations), including encrypted receipt attachments.
  - **Automatic backups:** scheduled daily or weekly encrypted backups to a user-selected folder via Storage Access Framework, keeping the newest few.
- **Languages:** English and Hindi (हिन्दी).

## Architecture

| Module | Contents |
| :-- | :-- |
| `core:model` | `Paise` minor-unit math, Indian currency formatting, shared enums (`Bank`, `TxnType`, `TxnChannel`, etc.) |
| `core:sms` | Bank SMS parsers, sender detection, merchant normalisation, category guessing, family forward unwrapping, CSV statement parser |
| `core:finance` | FD/EPF/NPS valuation, NAV client, loan amortisation, savings interest, payday cycles, budgets, Monte Carlo goal simulation, tax calculator, insight engine |
| `core:designsystem` | Compose Material 3 theme, charts, calculator keypad, components, logo |
| `app` | Encrypted Room database (SQLCipher, schema v10), DataStore prefs, repositories, SMS importer, WorkManager jobs, household Wi-Fi sync, widgets, PDF reports, UI screens |

Built with Kotlin (`2.0.21`), Jetpack Compose with Material 3, Room (`2.6.1`) + SQLCipher (`4.6.1`), WorkManager, DataStore, AndroidX Biometric, and ZXing (QR codes). No Google Play Services. The core engine modules are plain Kotlin/JVM with unit tests.

*(Note: the user-facing app name is **Artha**, while the Android `applicationId` (`com.amitjha.kosh`), package namespace, and internal resource paths remain `kosh` for backward-compatible upgrades and data preservation.)*

## Building & Updating Without Uninstalling

```bash
./gradlew test                  # unit tests for every module
./gradlew :app:assembleRelease  # release APK (signed if keystore/kosh-release.jks is present)
./gradlew :app:assembleDebug    # debug APK (requires debug.keystore in the repository root)
```

If building `:app:assembleDebug` locally for the first time without a `debug.keystore` at the repository root, generate one matching [app/build.gradle.kts](app/build.gradle.kts):

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
```

### Automatic APK builds on GitHub push

Every `git push` triggers [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml):
- If `KOSH_KEYSTORE_BASE64` is configured in repository secrets, it builds a signed release APK (`:app:assembleRelease` → `dist/Kosh.apk`) and also publishes a GitHub Release when pushing a `v*` tag.
- Otherwise, it generates a `debug.keystore` and builds a debug fallback APK (`:app:assembleDebug` → `dist/Kosh-debug.apk`).
- Artifacts are uploaded under **Actions → latest run → Artifacts** as `kosh-apks-v<versionCode>`.

### How to update the app without uninstalling

Android allows installing a new APK over an existing app (preserving all data and settings) only when **all three** match:

1. **Same signing key (keystore):** Every build must be signed with the exact same `.jks` keystore.
2. **Higher or equal `versionCode`:** The workflow automatically passes `-PKOSH_VERSION_CODE=$((34 + RUN_NUMBER))` so every push increments `versionCode`.
3. **Same `applicationId`:** `com.amitjha.kosh`.

#### One-time signing setup (for GitHub Actions)

1. **Generate your own release keystore** (keep this file safe and never commit it to git):
   ```bash
   keytool -genkeypair -v -keystore kosh-release.jks -alias kosh -keyalg RSA -keysize 2048 -validity 10000
   ```
2. **Convert the keystore to Base64** (PowerShell on Windows):
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("kosh-release.jks")) | Set-Clipboard
   ```
   *(On macOS/Linux: `base64 -w 0 kosh-release.jks`)*
3. **Add GitHub Repository Secrets** in **Settings → Secrets and variables → Actions → New repository secret**:
   - `KOSH_KEYSTORE_BASE64`: the Base64 string from step 2
   - `KOSH_STORE_PASSWORD`: your keystore password
   - `KOSH_KEY_PASSWORD`: your key password
   - `KOSH_KEY_ALIAS`: `kosh` (or the alias you chose)
4. **Push to GitHub** and download `kosh-apks-v<number>` from the **Actions** tab, then install `Kosh.apk` directly over your existing app.

> **First-time switch note:** If your phone currently has an APK signed by a different key (e.g., an upstream release or a debug build), Android will block the first install from your new keystore due to the signature change. Create an encrypted backup in **More → Back up**, uninstall once, install your new signed APK, and restore your backup. Every future push after that will update in-place without uninstalling.

## Contributing

Contributions are welcome, especially **bank SMS formats** and **merchant categories**. The merchant rules
live in an open dataset, [`core/sms/src/main/resources/kosh/merchants.json`](core/sms/src/main/resources/kosh/merchants.json)
(format in [docs/DATASET.md](docs/DATASET.md)). See [CONTRIBUTING.md](CONTRIBUTING.md), and always mask
account numbers before sharing an SMS. Security issues: see [SECURITY.md](SECURITY.md).

## License

This project is free software under the [GNU General Public License v3.0 or later](LICENSE).
