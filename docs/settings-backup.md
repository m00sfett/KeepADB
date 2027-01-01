# Settings backup (#1001)

KeepADB keeps its settings in private app storage and excludes them from Android cloud backup and
device transfer (`allowBackup="false"`, `data_extraction_rules.xml`). A reinstall therefore loses
every setting. **Settings → Settings backup** lets the user export the settings to a file and
import them again. Both directions use the Android document picker (Storage Access Framework):
the user chooses the file, KeepADB needs no storage permission and never uploads anything.

## What the file contains

| Area | Keys |
|---|---|
| Protection level | `trusted_network_mode` |
| Trusted access points | `trusted_network_ids`, `trusted_network_next_id`, `trusted_network_<id>_label`, `_bssid`, `_name`, `_ssid`, `_security` |
| Legacy trusted Wi-Fi names | `trusted_ssid_ids`, `trusted_ssid_next_id`, `trusted_ssid_<id>_ssid`, `trusted_network_ssid_matching` |
| Blocked networks | `blocked_bssids`, `blocked_ssids`, `blocked_bssid_ssid_<bssid>`, `blocked_bssid_name_<bssid>` |
| Network rules | `trust_by_name`, `trusted_network_security_check`, `untrusted_shutdown_enabled`, `open_network_shutdown_enabled` |
| Privacy | `privacy_mode_enabled`, `notification_privacy_enabled`, `widget_privacy_enabled`, `lockscreen_privacy_enabled` |
| Notification and display | `hide_notification_enabled`, `keep_display_on_enabled` |
| Wifi-ADB timer | `timer_default_duration` (the preselected duration, #1000) |
| Profile switches | `profile_<1-3>_label`, `_keep_alive`, `_timer`, `_force`, `_webhook`, `_fixed_port` (#1068) |
| Webhook options | `register_webhook_periodic_enabled`, `register_webhook_periodic_interval` |
| Webhook URL (optional) | `register_webhook_url`, left out when the user picks "Without webhook URL" |

`KeepADBSettingsBackup.RULES` is the single list of these keys. The export reads only keys that
match it, never the whole preference file, so a secret such as an automation token can never end
up in the file.

## What is deliberately not included

- **The system permission** (`WRITE_SECURE_SETTINGS`): it must be granted again with
  `adb shell pm grant`; no file can grant it.
- **The Keep-Alive switch** and the **webhook's main on/off switch** (`register_webhook_enabled`):
  an import never turns Wifi-ADB, Keep-Alive or the webhook on; the user switches them on again.
  The webhook options above (periodic refresh switch and interval) are restored and take effect
  only while the main switch is on. With Keep-Alive, the webhook and a valid URL already on, the
  webhook keeps reporting as usual after an import, and the periodic refresh may start, stop or
  move to the imported interval.
- **Run-time state**: Force mode, a running Wifi-ADB timer, the active profile switch, the last on/off intent, manual exemptions, prompt and report
  histories, diagnostics, webhook bookkeeping and the setup assistant's progress.
- **Fixed-port confirmations** (#1069, #1068): neither the global risk confirmation nor a
  profile's fixed-port confirmation (`profile_<1-3>_fixed_port_confirmed`); an import also removes
  the stored profile confirmations. The fixed-port key itself never leaves the Android Keystore.
- **Android's ADB authorization timeout** (#1120): neither the system value nor the value
  KeepADB remembered (`pairing_timeout_previous`). An import never changes the timeout; turn it
  off again on the new device if you want it, after its confirmation.
- **The kept key for “Reset App”** (#1268): the key never leaves the Android Keystore, and its
  fingerprint (`reset_key_fingerprint`) is not exported either.
- **The automation interface** (#998): neither its on/off switch nor the access token. An import
  must never open the entry point for other apps, and the token never leaves the device; switch it
  on again on the new device to get a new token.
- **The app language**: Android keeps it per app.
- **The theme** (`app_theme`, #1464): it belongs to the device, like the language.
- **The Home shortcuts** (`home_shortcuts`, #1465): they belong to the device, too.
- **Widget settings**: they are keyed by widget ID, and a reinstall gives every widget a new ID,
  so they cannot be matched to the new widgets.

## File format

```json
{
  "format": "keepadb-settings",
  "version": 1,
  "exportedAt": 1795000000000,
  "appVersion": "1.17.5",
  "settings": {
    "trusted_network_mode": "allowlist",
    "blocked_ssids": ["Airport"],
    "untrusted_shutdown_enabled": true
  }
}
```

Values keep their stored type: booleans, non-negative integers, strings, and string sets as JSON
arrays. `exportedAt` and `appVersion` are informational. Before the file is handed to the picker,
the export validates it with the import's own parser, so KeepADB never writes a file it would
reject. Name fields that belong to no listed entry (leftovers an older version could leave after
lifting a block) are dropped from the export.

## Import

The import reads at most 256 KiB and validates the whole file before it writes anything:

- `format` must be `keepadb-settings` and `version` must be `1`; another version is reported as
  coming from a newer KeepADB.
- Unknown keys are ignored, so a file from a newer version with extra settings still imports.
- Every known key must have the right type and an allowed value: the protection level and the
  refresh interval must be one of their fixed values, the webhook URL must be a valid `http(s)` URL
  (the scheme in any case, stored lower-cased; host, path and query stay as written, #1232),
  blocked addresses and names must be in the blocklist's canonical form (trimmed, lower-case
  addresses; no empty or unknown-network name), and strings must be
  non-empty and at most 1024 characters. Network names may contain any character the app itself
  accepted; JSON escapes them.
- The trusted and blocked entries must be consistent: every listed entry has its address or name, no field
  belongs to an unlisted entry, and the next free ID is above every listed one and at most `999999999`.
- Deeply nested JSON (more than 8 levels of objects or arrays) is rejected as not a settings file before
  parsing.

Any violation rejects the file and nothing changes. After a confirmation that shows the number of
trusted access points and blocked networks and the protection after the import (below), the file replaces every managed key in one
`SharedPreferences` commit: keys the file does not name return to their defaults. Three exceptions:

- Without a webhook URL in the file, the stored URL and its on/off state stay as they are.
- A webhook URL that differs from the stored one replaces it only while nothing may be
  registered at the stored URL: synchronization is off and no withdrawal is outstanding
  (`KeepADBRegisterClient.hasOutstandingWithdrawal`). Synchronization then stays off until the user
  turns it on, and the URL field on the Settings screen shows the imported URL. Otherwise the
  file's URL is left out, the stored webhook stays as it is, and the import says so; changing the
  URL in the webhook settings keeps the existing withdrawal and retry rules in charge. After a
  reinstall nothing is stored, so the file's URL applies.
- When `open_network_shutdown_enabled` or `trusted_network_security_check` is absent from the file
  (for example, an export from an older KeepADB version), the device keeps its current stored value
  for that protection instead of turning it off; the confirmation dialog notes this when a file
  omits either key.

The confirmation also shows what the protection will be after the import (#1206): the protection
level, the protection switches that will be off (turn off on untrusted Wi-Fi, turn off on open
Wi-Fi, security check), and the host and port of the file's webhook URL, without path or query.
When the import would weaken the protection compared with the device, the dialog opens with a
warning. Weaker means any of: a protection switch goes from on to off; the file sets a wider
Balanced protection where the device has Maximum security, even with an empty allowlist (#1209);
the file trusts a network the device does not (the "all Wi-Fi networks" level, a new trusted access point address, a new name
under trust by name or the legacy name list); it lowers or drops the security baseline of an
access point that stays trusted; or it lifts a block. A stricter or equal file shows
no warning. When an access point is listed more than once, the security check uses the baseline of
its first entry, at runtime and in this comparison (the names of all its entries still count for
trust by name), and the dialog says how many access points the file lists twice (#1209). The comparison is `KeepADBSettingsBackup.weakensProtection` over the stored values and
`afterImport`, the values the commit would leave.

If the preference file cannot be written to storage, Android has still applied the values in
memory; KeepADB reconciles everything with them as below and then reports that they may not
survive, instead of reporting success.

The import also marks the protection level and the privacy switches as initialized, so the
one-time migrations do not rewrite the imported values. Afterwards KeepADB refreshes the
notification, widgets and warnings, masks the Settings screen and takes back a posted "new Wi-Fi"
notice with network details if a notification or lock-screen privacy switch is now on, and
re-evaluates the shutdown rules, which can only turn Wifi-ADB off. A picked file whose read is
still running when the screen is recreated (rotation) is read again by the new screen; a new pick
supersedes an earlier one: its read shows nothing and its confirmation closes and can no longer
apply. A changed refresh interval replaces a pending refresh alarm, as the interval picker does. The diagnostics journal records export and import outcomes without file contents.

## Import from the setup assistant (#1093)

The first page of the full setup assistant (not a single step) offers **Import settings** before
the steps start, for a fresh installation. It runs the same picker, validation, confirmation and
apply path as the Settings card (`KeepADBSettingsBackupController`, import half only); there is no
second format and no storage permission. The page says that only the supported settings in the
file are restored and that an import never turns on Wifi-ADB, Keep-Alive or webhook sync and never
grants the system permission. After a confirmed import the first page is built again and every
later step reads the stored values, so the imported ones are the baseline and "Next" without a
change writes nothing over them. Canceling the picker or the confirmation, or a rejected file,
changes nothing and does not mark the assistant closed.

Code evidence: `OnboardingSettingsImportTest` (handoff to the picker, intro only, imported values
kept through the steps, invalid file and cancel change nothing), `KeepADBSettingsBackupTest` (round trip, secrets absent, webhook handling,
replace-not-merge, unknown keys, foreign/old/malformed/inconsistent/oversized files, nothing
written on rejection).
