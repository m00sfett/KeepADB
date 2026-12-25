# KeepADB documentation

## Current product and setup information

- [README](../README.md): installation, the one-time permission grant, use, and brief privacy
  guidance.
- [Manufacturer restrictions](oem-setup.md): reported Xiaomi/HyperOS and OnePlus/ColorOS checks
  that block the one-time permission grant.
- [Trusted Wi-Fi networks](trusted-networks.md): current BSSID/SSID rules, permissions,
  background starts, boot behavior, and fail-closed decisions.
- [New-installation defaults](defaults.md): audit of settings, their safe defaults, and behavior
  for existing installations.
- [Webhook contract](webhook-register.md): what the Android sender actually transmits and which
  receiver-side claims this repository does not establish.
- [Home-screen widgets](widgets.md): the control and overview widgets, their sizes and controls,
  the per-widget settings and the privacy rules.
- [Diagnostics export](diagnostics.md): local event buffer, debug journal, redaction, and manual
  sharing.
- [Wifi-ADB timer](timed-wifi-adb.md): switching Wifi-ADB on for a limited time, the end as a
  manual off, reboots and clock changes.
- [Profile switches](profile-switches.md): up to three Quick Settings tiles that turn Wifi-ADB
  on with a set of options, the off behavior and the lock-screen and network rules.
- [Settings backup](settings-backup.md): exporting and importing settings to a user-chosen file,
  what the file contains, and how the import validates it.
- [Automation interface](automation.md): the opt-in broadcast interface for Tasker, MacroDroid
  and Automate, its token, the request and reply contract and examples.
- [Fixed TCP port](fixed-port.md): the opt-in fixed port, its trade-offs (unencrypted TCP, a
  stored key, pairing expiry) and how KeepADB opens and closes it.
- [Computer pairings](computer-pairings.md): why a computer stops connecting after 7 days
  without a connection, how to pair again, the opt-in to turn Android's authorization timeout
  off with its security trade-off, and the opt-in kept key for “Reset App”.
- [Application ID](package-id.md): why `de.hohnepeople.keepadb` remains after the website move.
- [Security policy](../SECURITY.md): threat model and private vulnerability reporting.

## Code and source-file guide

- [Permissions and components](../app/src/main/AndroidManifest.xml): location access,
  foreground-service types, boot receiver, and disabled backups.
- [Network identity](../app/src/main/java/de/hohnepeople/keepadb/KeepADBNetworkIdentity.java)
  and [trust rules](../app/src/main/java/de/hohnepeople/keepadb/KeepADBTrustedNetwork.java):
  reading and comparing BSSID/SSID values and fail-closed decisions.
- [Keep-Alive service](../app/src/main/java/de/hohnepeople/keepadb/KeepADBService.java) and
  [boot receiver](../app/src/main/java/de/hohnepeople/keepadb/BootReceiver.java): runtime type,
  background fallback, and permitted boot starts.
- [Webhook payload](../app/src/main/java/de/hohnepeople/keepadb/KeepADBRegisterPayload.java)
  and [HTTP sender](../app/src/main/java/de/hohnepeople/keepadb/KeepADBRegisterClient.java):
  payload and outgoing app request.
- [Diagnostics export](../app/src/main/java/de/hohnepeople/keepadb/KeepADBDiagnostics.java):
  local buffer, journal, and export redaction.
- [Warning display state](warning-display-state.md): how home-screen warning cards are
  acknowledged, muted, and shown again (`KeepADBWarningState`, `KeepADBHomeWarnings`).
- [Settings screen](../app/src/main/java/de/hohnepeople/keepadb/SettingsActivity.java) and
  [saved preferences](../app/src/main/java/de/hohnepeople/keepadb/KeepADBPreferences.java):
  user actions and app-local options. `SettingsActivity` owns the screen and Android lifecycle,
  and delegates bounded areas to controllers:
- [KeepADBNetworkCard](../app/src/main/java/de/hohnepeople/keepadb/KeepADBNetworkCard.java):
  owns the network section of the Protection page (current connection, the Wi-Fi networks entry
  point, and background access), its actions, and dialogs. `ProtectionActivity` delegates restore,
  start/stop, refresh, state saving, destruction, and permission-result handling.
- [KeepADBDiagnosticsController](../app/src/main/java/de/hohnepeople/keepadb/KeepADBDiagnosticsController.java):
  owns diagnostics export and the issue-report dialog and draft. The activity delegates restore,
  state saving, and destruction. The controller opens the feedback page through the shared
  `openWebLink` method.
- [KeepADBResetDialog](../app/src/main/java/de/hohnepeople/keepadb/KeepADBResetDialog.java): owns the
  “Reset App” dialog (#1268): what to take back, pairing for the reset, progress and failure.
  `KeepADBResetService` runs the ADB session and is the only path that takes access back;
  `KeepADBReset` is the only place that clears the app data.
- [KeepADBSettingsBackupController](../app/src/main/java/de/hohnepeople/keepadb/KeepADBSettingsBackupController.java):
  owns the settings backup card (#1001): the export and import dialogs and the document-picker
  results; the setup assistant's first page reuses its import half (#1093). The activity delegates restore, state saving, destruction and `onActivityResult`; the
  file format and validation live in `KeepADBSettingsBackup`.
- [Build configuration](../app/build.gradle), [local gate](../bin/verify),
  [CI](../.github/workflows/ci.yml), and
  [release workflow](../.github/workflows/release.yml): versions, tools, and verification paths.

## Development and tests

- [Contributing](../CONTRIBUTING.md): JDK/SDK requirements, full local verification, test
  dependencies, CI, and the separate signing path.

## Measurement reports and historical material

Dated records under `archive/` are historical evidence, not current instructions. They were
translated into English on 2026-12-02; git history keeps the original wording. The technical
`CHANGELOG.md` is maintained in English.

- [Trusted-networks measurement summary](trusted-networks-measurement.md): specific results and
  remaining measurement limits.
- [Permission checklist measurements](permission-checklist-measurement.md): which grant commands of
  the self-pairing run work on which emulator API level (#1125).
- [Measurement archive](archive/trusted-networks-measurements-2026-09.md): earlier notes and
  follow-ups. Historical findings are not additional product rules.
- [Fresh Wi-Fi on the P60 hotspot](archive/fresh-wifi-device-test.md): one historical device test,
  not a general guarantee for other manufacturers.
- [Design note on multiple webhook transports](archive/issue-539-multi-transport-register-contract.md):
  historical contract draft; the webhook contract linked above is authoritative for the current
  app sender.
- [Language and hard-code check dated 2026-09-20](archive/issue-523-language-hardcode-gate-2026-09-20.md):
  dated audit report, not current release instructions.
- [Screenshots of version 1.4.4](archive/screenshots-v1.4.4/): outdated UI, kept for history.
