# New-installation defaults (defaults audit, #765)

This document records the starting values of a **newly installed** KeepADB app, why they are
used, and what happens to existing installations. It is the result of the audit in #765 (part of
#758) and applies from the first stable release that contains it, 1.11.0 (the audit landed in the
internal candidate 1.9.30).

## Principles

- **Only a new installation gets the safe defaults.** An existing installation keeps every saved
  value: nothing is silently tightened or relaxed.
- **“New” means that nothing has been saved.** “Reset” in Settings clears all app data
  (`clearApplicationUserData`) and therefore returns to exactly these values.
- A default is read, not written back. The only exception is the network-protection mode (#760),
  which is persisted on its first read so a later default change cannot shift an installation.

## Audit results

Every setting with a security impact already has its safest value on a new installation. The
network default was the only exception (“In all Wi-Fi networks”, `all_wifi`); #760 changed it to
“Only trusted access points.” The finding in issue #765 that the current default is
`MODE_ALL_WIFI` describes the state before #760 and is no longer accurate. No default therefore
changes here; #765 documents them and protects them against unnoticed changes (see “Evidence”).

**Exception since #904:** connection details in notifications were hidden by default (#592) and
are shown by default now, because the four privacy switches are uniformly opt-in (user decision of
2026-11-07). That is the one deliberate step away from the safest value; see “Privacy switches”
below for what existing installations keep.

### Settings with a security impact

| Setting | Key | Default | Effect | Assessment |
|---|---|---|---|---|
| Keep-Alive | `keep_alive_enabled` | off | The service does not re-enable Wifi-ADB on its own; boot and update receivers do not start anything | Safe; decision (F2 from #758): also preselected as “Off” in the assistant (#761) |
| Network rule | `trusted_network_mode` | `allowlist` | Automatic enabling is allowed only on trusted access points (BSSID); recovery pauses when identity cannot be read | Safe (#760); only the exact value `all_wifi` means the previous “In all Wi-Fi networks” setting; every other value means `allowlist` |
| Also trust by Wi-Fi name | `trust_by_name` | off | An access point with a matching name is not considered trusted | Safe (the stored value behind the level “Balanced”, chosen under Settings → Protection since #959; no switch of its own) |
| Name matching (legacy) | `trusted_network_ssid_matching` | off | The legacy SSID list has no effect | Safe; kept only as the previous setting (“Wi-Fi name list”), shown on the Protection page while active |
| Check Wi-Fi security of trusted access points | `trusted_network_security_check` | on for a new installation, off for an existing one | On Android 12 and later, Keep-Alive compares the connection's security tier with the one recorded when the access point was trusted and blocks automatic enabling after a downgrade or when the tier cannot be read | On for new installations by decision (#1139): `WPA2-PSK` and `WPA3-SAE` share the same tier (`TIER_PERSONAL`), so transition-mode routers do not cause false positives, and new installations already record the baseline when trusting an access point. Stored once at the first start (`KeepADBPreferencesMigrations.migrateTrustedNetworkSecurityCheck`, right after `migrateOpenNetworkShutdown` and before `migratePrivacySplit`): nothing stored yet means a new installation and gets it on, any other stored key means an existing installation and gets it off, so an update never tightens silently |
| Turn off on untrusted Wi-Fi | `untrusted_shutdown_enabled` | off | Wifi-ADB that is already on stays on in an untrusted network; KeepADB only notifies, as before | Off by user decision (#864): an opt-in hardening that must not change any installation silently; turning it on adds protection |
| Turn off on open Wi-Fi | `open_network_shutdown_enabled` | on for a new installation, off for an existing one | While Keep-Alive runs, Wifi-ADB is turned off and not recovered in a Wi-Fi without secure password protection (open, Enhanced Open, WEP) or behind a captive portal, trusted access points included; Force mode overrides it | On for new installations by decision (#997): a protection default that costs nothing on protected networks. Stored once at the first start of a version with this setting (1.16.0 as the first stable release, developed and beta-tested as 1.15.x; `KeepADBPreferencesMigrations.migrateOpenNetworkShutdown`, before anything else writes): nothing stored yet means a new installation and gets it on, any stored setting means an existing installation and gets it off, so an update never tightens silently |
| Automation interface | `automation_enabled` | off, no token | No app can control KeepADB through the exported automation receiver; every request is ignored. The token (`automation_token`) is generated on the first enable and kept when the interface is switched off | Safe (#998): an exported entry point stays closed until the user opts in with a risk dialog; switching on also needs the token and never bypasses the network protection. Neither the switch nor the token is in the settings backup |
| Fixed TCP port | `fixed_port_enabled`, `fixed_port_port` | off, port 5555 | adbd keeps only Android's encrypted TLS port with its changing number; no persistent ADB key exists | Safe (#1069): an unencrypted port is opened only after a risk confirmation with three required boxes (`fixed_port_risk_confirmed`; "All Wi-Fi networks" needs `fixed_port_all_wifi_confirmed` on top), a one-time pairing of a Keystore key and a user action; after a reboot it stays closed until activated again. None of the fixed-port keys is in the settings backup |
| Webhook | `register_webhook_enabled`, `register_webhook_url` | off, no URL | No outgoing traffic; there is no built-in destination URL (issue #64) | Safe |
| Periodic webhook refresh | `register_webhook_periodic_enabled` | off | Scheduled endpoint re-sends do not run unless turned on (#976) | Safe; opt-in so existing and new webhook setups never emit unexpected background requests |
| Wi-Fi and access-point observation | `wifi_aps_feature_enabled` | off | No recording; since #769 there is no UI or new recording, and since #788 no code reads or writes the key. An earlier saved value remains unchanged. The old observation history (`bssid_history_*`) is discarded once during update since #778 (marker `observation_history_discarded`, bookkeeping only, not a setting) | Safe (#507, #769) |

Lists that inform a decision start empty: there are no trusted access points, name matches or blocks.

### Display and convenience

These values do not control automatic enabling or data transfer. They remain unchanged, with the
reason for each documented here.

| Setting | Key | Default | Reason |
|---|---|---|---|
| Privacy: in the app | `privacy_mode_enabled` | off | User decision (#758, #904): the former single privacy mode, key and meaning unchanged. Masks Wi-Fi names, BSSIDs, IP addresses and the webhook host on every screen and dialog; a “Show” lifts it for one screen until it is left. It hides display text only and does not protect an action |
| Privacy: in notifications | `notification_privacy_enabled` | off | User decision (#904, 2026-11-07): replaces the opt-in “Notification details” (`notification_details_enabled`, #592) with the opposite polarity. Off means port, IP address, Wi-Fi name and BSSID appear in notifications, and the notice about a new Wi-Fi has its two buttons. This is a deliberate weakening of #592 for new installations; the safe choice is one switch away, also on the first page of the setup assistant. Existing installations keep their behavior (see “Privacy switches” below) |
| Privacy: hide on the lock screen | `lockscreen_privacy_enabled` | off | User decision (#920, 2026-11-08): a sub-option of the notification switch. On marks every KeepADB notification, the self-pairing ones included (#993), `VISIBILITY_SECRET`, so none appears on the lock screen, whatever Android's “sensitive content” setting is; unlocked, the shade shows them as the notification switch decides. A new key, so existing installations keep what they had. A notification channel the user set to hide on the lock screen stays hidden either way. Android applies it only with a secure screen lock (PIN, pattern or password). Since #941 it is in the eye's long-press menu with the other switches, and all of them live in Settings → Privacy |
| Privacy: in widgets and the tile | `widget_privacy_enabled` | off | User decision (#904): the widget and the Quick Settings tile show the state only, without the port or the host. Off means they show them. It takes precedence over any per-widget “hide details” option |
| Widget: main action, order, hide details | none in `keepadb_prefs` | main action Wifi-ADB, order Wifi-ADB, Keep-Alive, Auto-sync, details visible | #912: stored per widget id in its own file `keepadb_widget_config`, never in the app preferences; a widget without an entry (every widget placed before) reads these defaults. Removed with the widget. The overview widget (#913) uses the same store for its only option, hide details (default visible). The widget privacy switch above takes precedence over the per-widget hide option |
| Hide notification | `hide_notification_enabled` | off | The visible ongoing notification shows that the service is running; hiding it is a deliberate choice. A running Force mode or Wifi-ADB timer keeps it visible (#763, #1000) |
| Notification channels | none (Android stores them) | status `keepadb_status` default importance, Force mode `keepadb_force_active` high, timer `keepadb_timer` default; all silent | #1000: user decision 2026-11-18 to place KeepADB's notifications as high as possible. The former low-importance channel `keepadb_endpoint` is deleted; Android does not allow raising a channel's importance, so changes a user made to the old channel do not carry over. The notification has no "Copy" action since #1000 |
| Keep display on | `keep_display_on_enabled` | off | Convenience with battery cost; turning it on adds no protection |
| Timer shortcut duration | `timer_default_duration` | `1h` | #1000: the duration the launcher shortcut "Wifi-ADB with timer" starts (15 min, 30 min, 1 h, 2 h, 4 h, 8 h or 24 h); the home screen's "Timer" button always asks (#1032). No timer runs unless the user starts one; a running timer only limits how long Wifi-ADB stays on and ends as a manual off. The running timer itself (`timer_state`, `timer_expired_notice_pending`, `timer_expired_reason`) and its outstanding switch-off (`timer_shutdown_pending`, with its retry counter `timer_shutdown_retry_count`) are runtime state, not settings, and are not exported |
| Profile switches | `profile_<1-3>_label`, `_keep_alive`, `_timer`, `_force`, `_webhook`, `_fixed_port`, `_fixed_port_confirmed`; `profile_fixed_port_consent_generation` | none set up | #1068: a tile that is not set up only opens its setup screen. A set-up profile acts only on a tap; enabling from the lock screen needs an unlock, its force mode needs the force dialog every time, and it never changes the protection settings. The fixed-port option `_fixed_port` is exported; its confirmation `_fixed_port_confirmed` is never exported or imported, and `profile_fixed_port_consent_generation` counts the settings imports that invalidate those confirmations (not in the backup). Which profile was activated last (`profile_active`) is runtime state and not exported |
| Theme | `app_theme` | `system` (follows Android) | #1464: `system`, `light` or `dark`, stored at the first start. An update from a version without the setting stores `dark`, the look the app always had. No security impact |
| Home shortcuts | `home_shortcuts` | Timer, Protection, Pair a PC | #1465: up to three actions in the chosen order. An emptied list is stored as empty and stays empty; only a list that was never stored reads as the default. No security impact: a shortcut follows the same rules as the control it stands for |
| Home webhook setup hint | `home_webhook_setup_dismissed` | false (shown) | Shown when no valid webhook URL is saved. Hide it on Home and restore it in Webhook settings. This choice is local to the installation and has no effect on a configured webhook or delivery. |
| App language | `app_language` | empty (system language) | No security impact |
| Periodic webhook interval | `register_webhook_periodic_interval` | `4h` (labelled 4 hours, runs every 3 h 59 min) | Preset duration used once Periodic refresh is turned on (#976); hour-based intervals repeat one minute before the full hour so a refresh lands before a same-length expiry window, and the labels show whole hours (#1035); does not arm any alarm while `register_webhook_periodic_enabled` is off |
| Webhook retries | none | fixed: 4 retries after 5, 15, 30, 60 s | Only used while webhook sync is on and a report failed; bounded, no polling (#866). Not a setting since #960. After a given-up series, one single re-attempt at most every 15 minutes while the failure lasts (#881) |

Removed in 1.14.1 (#956; developed as 1.13.0, never published on its own): the USB-ADB area (USB notification, host profiles, handover mode). The
application deletes its stored keys on the first start after the update (`usb_notification_enabled`,
`usb_profile_notification_enabled`, `usb_wlan_handover_mode` and every `usb_profile_*` key, which
includes the host names and IP addresses of the profiles) together with its notification channel.
An installation that used the automatic handover loses it; Keep-Alive is the way to have Wifi-ADB switched on again unattended.

Removed in 1.14.1 (#960; developed as 1.13.0): the two webhook retry selectors. `register_webhook_retry_profile` and
`register_webhook_retry_count` are deleted on the first start after the update, and the series is
fixed at 4 retries after 5, 15, 30 and 60 seconds, which is what an installation that never touched
the selectors already did. An installation set to “Fast” or “Gentle”, or to fewer retries, changes
to that series.

Removed in 1.14.1 (#958; developed as 1.13.0): the general security and network advice left the home screen for the
intro page of the setup assistant, where it is always shown without a dismiss button. The stored
dismiss flag `advice_banner_visible` (“Do not show again”, #225; default visible) is deleted on the
first start after the update, whether the card had been dismissed or not, together with the
Settings switch “Show Security & Network Advice”. The flags of the other home cards
(`notification_permission_panel_visible`, `battery_optimization_panel_visible`,
`network_onboarding_panel_visible`, `background_location_panel_visible`) were removed in #764 and
are cleared on first start. The advice stays readable under Settings → Setup assistant.

### Not a setting

| Key | Default | Reason |
|---|---|---|
| `last_desired_on` | on | Stores the last explicit on/off intent; it is not a switch. On a new installation it does not trigger anything on its own: the service and boot receivers first require `keep_alive_enabled`, and enabling Keep-Alive writes the “on” intent. An “off” default would instead affect existing installations that enabled Keep-Alive before this key existed and would silently disable their recovery |

`trusted_network_<id>_security` (#860) is absent until the access point of that trust entry is trusted while the phone is connected to it on Android 12 or later; it records the security tier seen then, is replaced when the access point is trusted again and removed with the entry. Bookkeeping, not a setting.

`untrusted_shutdown_manual_bssid` and `untrusted_shutdown_manual_at` (#864) are absent until Wifi-ADB is switched on manually in KeepADB; they record that access point (or, since #997, `?` when it could not be read, which exempts the session from the open-network rule only) and the time of the manual session so the optional untrusted-Wi-Fi shutdown leaves it alone there, and are cleared when Wi-Fi is lost, Wifi-ADB goes off, another access point is seen or the Keep-Alive service restarts. Bookkeeping, not settings.

`last_adb_port` and `last_adb_port_boot` (#1030) are absent until an endpoint was found; they hold that port and the boot counter, so a later search can check the port with one ADB handshake when adbd no longer announces it over mDNS. A different or unreadable boot counter drops them. Bookkeeping, not a setting.

`restart_on_pending_at` and `restart_on_pending_boot` (#1027) are absent unless Home's "Restart Wifi-ADB" switched Wifi-ADB off and its "on" one second later is still owed; they hold the elapsed realtime and the boot counter of that off so a process death during the pause can be finished at the next process start (within 60 seconds, same boot only; an unreadable boot counter drops it). `restart_on_pending_bssid` (#1177), written with them, holds the access point the restart started on, read before its off (empty when unknown); the "on", in process or resumed (#1254), is dropped when Wi-Fi is gone or the device is now on another access point, and with an empty value it runs only on a trusted network. Any manual decision clears all three. Bookkeeping, not a setting: never exported or imported, and resetting the app deletes them with all other app data.

`session_end_reason` (#1446) names what switched a running Wifi-ADB off last: the user in KeepADB (`manual`), the timer, an automation or the network protection. It is absent while that is not known, for example after an update from 1.18 or when Android did not let KeepADB read the result. It feeds the line on the home screen (not for a manual off) and the overview widget, decides nothing, and is dropped by every “on” that KeepADB sees take effect. `timer_shutdown_owner`, stored only while a switch-off is still outstanding, names who asked for it. Bookkeeping, not settings: never exported or imported.

The webhook warning has no wording switch any more (#893): it always names when the disruption
started and when a report last got through. A stored `register_webhook_freshness_warning` from an
older version is ignored. The report history (#892) lives in its own app-private file
`keepadb_report_history` (key `entries`): the last 24 hours, at most 300 entries, never the webhook
URL. It is record data, not a setting, and is empty on a new installation.

### Privacy switches (#904)

The single privacy mode is four independent opt-in switches: app, notifications, lock screen and
widgets. A new installation has all four off. Two of them (notifications and widgets) are derived
once for installations that already exist, so nothing is loosened; the lock-screen switch (#920,
`lockscreen_privacy_enabled`, a sub-option of the notification switch) is off everywhere and never
derived:

| Stored before the update | App (`privacy_mode_enabled`) | Notifications (`notification_privacy_enabled`) | Widgets (`widget_privacy_enabled`) |
|---|---|---|---|
| Nothing (new installation) | off | off | off |
| Existing, `notification_details_enabled` absent or `false` (the old default: details hidden) | unchanged | **on** | on if the old privacy mode was on, else off |
| Existing, `notification_details_enabled` = `true` | unchanged | off | on if the old privacy mode was on, else off |

The derivation follows the pattern of #760: `KeepADBApplication` calls
`KeepADBPreferencesMigrations.migratePrivacySplit` before any component of the process writes a preference
(that is the only moment “nothing stored” identifies a new installation), persists the result and
the marker `privacy_split_initialized` once, and never touches the keys again. The marker is
bookkeeping, not a setting. On a new installation only the marker is written, no setting key. The
retired key `notification_details_enabled` stays in place, unread after the migration, so an older
app that is installed again still finds it. The four switches write at once when changed, in the
Settings and on the first page of the setup assistant; they are not part of “Next” or “Later”.

Force mode (#763) is off on a new installation. `force_state` is not saved without explicit
confirmation in the Force dialog; it contains the duration and expiry for that decision.
`force_expired_notice_pending` is `false` when there is no expiry and tracks only a pending
expiry notification. `force_expired_reason` is absent unless Force mode ended early for safety; it
holds only the reason (`safety`, #773) until the notice is delivered. All three keys are runtime
data, not alternate defaults.

The setup assistant (#761, #828) creates three keys, all bookkeeping rather than settings (the
privacy marker of #904 and the first-start protection defaults of #997 and #1139 are excluded from
the check that decides “existing installation”):
`onboarding_completed_version` is absent until the assistant is closed with “Later” or “Done”
(then it contains the assistant version); `onboarding_existing_install` records once whether
settings were already saved at first launch. `upgrade_notice_1_10_shown` is absent on new installations and is set once when the
upgrade notice is shown to an existing installation without a completed assistant. The notice
explains the documented changes from #827/#848; it does not appear again after a reboot or another
update and changes no settings. Since #1467 the full assistant asks for a purpose first. Its
answers go into `setup_draft` only, so leaving keeps them; the settings change on “Apply” after the
preview, and only the differences that stayed switched on there. “Only switch on Wifi-ADB” has no
preview and writes no setting. `setup_shortcut_offer` holds the purpose whose shortcuts Home offers
once after the user confirmed that the computer is paired; KeepADB cannot see a pairing. After the
answer, or a setup with a computer that is paired already, it holds `done`, so no later setup repeats
the offer. Both keys are bookkeeping and absent by default; the draft is removed when it is applied
or discarded. A single step writes a value only if the user changes it; “Done”
without input leaves every key unchanged, so a new installation keeps the same safe defaults. This also applies to the “Permissions” and “Trusted Wi-Fi” steps (#767): their actions
(requesting a permission, trusting or blocking a network) take effect immediately and are explicit
actions; “Next” and “Skip” write nothing. Like the buttons on the home screen and Wi-Fi networks list,
the marker that records whether a permission was requested before—used to distinguish “denied”
from “permanently denied”—is stored in Activity preferences, not `keepadb_prefs`.

Granting the system permission on the phone itself (#962) keeps a short-lived claim in its own
preference file `keepadb_selfpair`: `claim_run`, `claim_elapsed` and `claim_boot`. It is absent on a
new installation and is written only after the app has paired with the phone, right before the
grant command can be sent. It records which run may switch Wifi-ADB off again once the permission
is there, and nothing secret (a random run id and two clock values). It is removed when that
cleanup is confirmed, when Keep-Alive is on, when the user changes Wifi-ADB or Keep-Alive in the
app, after three minutes, and after a reboot. Bookkeeping, not a setting.

The same file holds `found_off_elapsed` and `found_off_boot` (#982): when a run started, Wifi-ADB
was off, so the user switched it on for this setup. A run that finds Wifi-ADB already on records no
claim and leaves it on after the grant, unless such a note from the same boot is younger than 30
minutes (a cancelled or killed first try), or an earlier run's claim is still pending. Only a run
that actually found Wifi-ADB off writes the note; a retry that inherits it does not renew it. The
note is removed once the permission is there, when the user changes Wifi-ADB or Keep-Alive in the
app, and it is ignored after a reboot. `found_off_restore` (#1133) marks a note recorded or
inherited by a run that began with the permission already granted: for such a note the permission
proves nothing, so it stays until that setup made a claim, the user decides, or the window ends.

“Reset App” (#1268) uses the same claim while it has Wifi-ADB switched on for its commands. Next to it,
`reset_intent_before` holds the last on/off choice from before the reset, so a failed, cancelled or
killed reset can put it back. It is removed then, and when the user or the timer decides anew.
The separate `reset_claim_owner` (#1326) identifies the reset that owns the temporary switch.
It is absent on a fresh install and only counts while it matches a valid cleanup claim.
A timer expiry can discard the prior choice without losing the outstanding switch-off.

### Permissions and system state

Android permissions are not app settings and are all ungranted on a new installation: precise
location, “Allow all the time,” notifications, and exemption from battery optimization.
`WRITE_SECURE_SETTINGS` is granted only through the one-time `adb shell pm grant`. The
self-pairing run can additionally grant precise location, background location and the battery
exemption, but only items the user ticks in that run; all are unticked by default
([SECURITY.md](../SECURITY.md#opt-in-permission-checklist-1123)). `allowBackup`
is off and `data_extraction_rules.xml` excludes every domain, so neither defaults nor existing
data are transferred through backup or when changing devices. The only way settings leave the
device is a file the user exports under Settings → Settings backup (#1001,
[settings backup](settings-backup.md)); importing it restores settings but no permission and does
not turn Wifi-ADB, Keep-Alive or webhook reporting on.

Android's ADB authorization timeout (`Settings.Global.adb_allowed_connection_time`) is a system
setting, not a KeepADB one: KeepADB leaves it at whatever the system holds (AOSP default 7 days)
and changes it only through Settings → Computer pairings after a confirmed dialog (#1120,
[computer pairings](computer-pairings.md)). Its bookkeeping keys `pairing_timeout_previous` and
`pairing_hint_dismissed` are absent on a new installation and never exported.

The self-pairing key is discarded after the grant unless the user ticks “Keep the pairing key for
a later reset” in that run; the box is unticked by default (#1268,
[computer pairings](computer-pairings.md#the-kept-key-for-reset-app-1268)). A kept key is only in
the Android Keystore; `reset_key_fingerprint` holds its public fingerprint for display, or an empty
mark while an attempt may have created a key that is not confirmed yet. It is absent on a new
installation and never exported.

## New installation and existing data

| State | Behavior |
|---|---|
| Nothing saved (new installation or reset) | Defaults above |
| A value is saved and is more permissive than the default (for example, Keep-Alive on, `all_wifi`, webhook on) | Preserved; nothing is tightened |
| A value is saved and is stricter than a convenience default (for example, card hidden, last intent off) | Preserved; nothing is relaxed |
| A value explicitly saved as the default | Remains saved |
| Corrupt value (`trusted_network_mode`) | Read as a safe value (`allowlist`) |

Changing a default later can therefore never be just a replacement of the fallback constant in a
getter: that would also shift every installation that has never saved the key. A new default must
be persisted once, following the pattern in #760 (`KeepADBTrustedNetwork.ensureModeInitialized`),
and recorded in the changelog.

## Evidence

`KeepADBDefaultsAuditTest` is the executable version of this table:

- Each setting reads its default when no value is saved; reading writes nothing except the
  one-time network-mode flag (and the one-time first-start keys of #904, #997 and #1139, which the
  application writes at its first start).
- The table is complete for the `KEY_*` constants of the main sources, plus three permission-request
  flags: a new constant that is neither a `SETTINGS` row nor in the `RECORD_KEYS` list of
  `KeepADBDefaultsAuditTest` fails that test, as does a row whose constant was removed. Keys built
  at run time, such as the profile keys (`profile_<n>_…`, from the `FIELD_*` names), are outside
  that scan and are listed in this document by hand. Every `SETTINGS` key must appear here in
  backticks.
- The relevant paths behave safely with defaults (network decisions, boot and update receivers),
  each with a counter-check using saved opt-in.
- Saved values remain in both directions (more permissive and stricter than the default), alone
  and in combination; a default value saved explicitly also remains. The test writes literal key
  strings rather than using setters, so a renamed key—which would reset every installation to its
  default—is detected.

The network rule is also covered in `KeepADBTrustMigrationTest` (the decision matches the internal
candidate 1.9.28, the last one before the unified trust model, for every saved state) and `KeepADBTrustPrecedenceTest`; see
[Trusted Wi-Fi networks](trusted-networks.md).
