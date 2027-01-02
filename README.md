<h1 align="center"><img src="docs/banner.png" alt="KeepADB: Wifi-ADB, always reachable" width="100%"></h1>

[![Current Stable](https://img.shields.io/github/v/release/m00sfett/KeepADB?label=Current%20Stable&color=brightgreen)](https://github.com/m00sfett/KeepADB/releases/latest)
[![Current Pre-Release](https://img.shields.io/github/v/release/m00sfett/KeepADB?include_prereleases&filter=*-*&label=Current%20Pre-Release&color=orange)](https://github.com/m00sfett/KeepADB/releases?q=prerelease%3Atrue)
[![F-Droid](https://img.shields.io/f-droid/v/de.hohnepeople.keepadb.svg)](https://f-droid.org/packages/de.hohnepeople.keepadb/)

[![License: AGPL-3.0-or-later](https://img.shields.io/badge/License-AGPLv3%20or%20later-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-11%2B%20(API%2030%2B)-green.svg)](https://developer.android.com/about/versions/11)
![Runtime dependencies: none](https://img.shields.io/badge/Runtime--dependencies-0-orange.svg)
[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-FFDD00?logo=buymeacoffee&logoColor=black)](https://buymeacoffee.com/moosfett)

KeepADB switches **Wifi-ADB**, Android's “Wireless debugging” setting, from the app, a home-screen
widget, or a Quick Settings tile. The optional Keep-Alive service can turn it back on after a
network interruption or reboot, subject to Android, the selected network rule, and the user's most
recently saved intent. From Android 17 the system does this itself on networks you always allow;
what KeepADB adds there is listed under Keep-Alive and recovery below.

For scripts and automation, KeepADB solves the changing port in two ways: **Webhook Sync** sends
the current endpoint to your own HTTP(S) receiver whenever it changes, and the opt-in **fixed TCP
port** keeps ADB reachable on a port you choose (default 5555), so a script can connect without a
receiver or a port lookup. Both are off by default. The fixed port uses unencrypted TCP, so use it
only on networks you trust.

Tasker, MacroDroid and Automate can switch Wifi-ADB and Keep-Alive too. The
[automation guide](docs/automation.md) explains how to turn this on, the access token and the
available commands.

> [!TIP]
> **Join the conversation!** KeepADB now has a place to talk:
> [GitHub Discussions](https://github.com/m00sfett/KeepADB/discussions). Ask a question, tell us how
> KeepADB runs on your phone, show your setup, or
> [vote on the next automation feature](https://github.com/m00sfett/KeepADB/discussions/1374).
> Everyone is welcome, and short notes help as well.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="240" alt="Home screen with the KeepADB controls and overview widgets">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="240" alt="KeepADB main screen with Wifi-ADB, Keep-Alive and Webhook">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="240" alt="Quick Settings with the KeepADB tile showing the port">
</p>

- Android 11 or newer (API 30+)
- No root required
- No runtime dependencies in the shipped app
- Application ID: `de.hohnepeople.keepadb`

KeepADB controls Android's global `Settings.Global.adb_wifi_enabled` setting. Regular endpoint discovery uses Android mDNS (`_adb-tls-connect._tcp`) without scanning arbitrary network hosts. When mDNS finds nothing while Wifi-ADB is on (some devices stop announcing the port after a while), KeepADB first checks the port it last saw in this boot and, if that fails, checks local loopback ports for `adbd` at most once a minute; the optional on-device self-pairing setup uses the same loopback check. A port counts only when it answers ADB's connect message with adbd's TLS upgrade request. Android still requires its own TLS pairing before a new ADB client can connect.

## Known issues

### Manufacturer restrictions

Some Android builds block the initial `WRITE_SECURE_SETTINGS` grant in the ADB shell.
All three setup methods rely on that same grant, so switching methods may not help.

- **Xiaomi, Redmi and POCO (MIUI / HyperOS):** Users report needing the extra developer option
  **USB debugging (Security settings)**. At least one HyperOS 2 user reported that the grant
  still failed with the option enabled.
- **OnePlus and OPPO (OxygenOS / ColorOS):** Users report that some builds reject the grant with
  a `GRANT_RUNTIME_PERMISSIONS` error, even over USB ADB.

These reports are build-specific. KeepADB cannot override a restriction enforced by the system.
See [manufacturer setup restrictions](docs/oem-setup.md) for sources and details. If you run
KeepADB on one of these devices or another manufacturer ROM, share your result in
[Device & OEM compatibility reports](https://github.com/m00sfett/KeepADB/discussions/1371).

### Android 11–12L: “Always allow on this network” is forgotten on every reboot

On **Android 11, 12, and 12L (API 30–32)**, Android's `AdbDebuggingManager` fails to parse its own
trusted-network keystore (`adb_temp_keys.xml`) on boot (`Expected keyStore, but got tag=null` on
Android 11; `tag=adbKey` on Android 12/12L) and discards all saved `<wifiAP>` entries.

- **Effect:** After every reboot (including a power loss or empty battery), Android shows its
  per-network confirmation dialog again for the same access point (same BSSID), and Wifi-ADB stays
  off until you tap **Allow**.
- **Scope:** Confirmed on Google AOSP emulators for Android 11, 12, and 12L (API 30–32) and on
  physical devices (Android 11 / Fire OS 8 and Android 12).
- **Fixed in Android 13+:** Starting with Android 13 (API 33), AOSP fixed the parser bug and
  remembers “Always allow on this network” across reboots (confirmed on Android 13–17 emulators,
  API 33–37).
- **No app workaround:** No unrooted app can preserve Android's per-network approval or answer the
  system dialog automatically. Keeping always-on devices powered (avoiding battery-empty reboots)
  avoids triggering the bug.

## Highlights

- **Webhook Sync with opt-in periodic refresh:** Send verified endpoints via HTTP(S) and optionally re-send active endpoints on a configurable schedule (15 min to 24 hours, based on work by `@inaciopestana`) so external registers that expire idle entries stay current.
- **Fixed TCP port (opt-in, advanced):** Keep ADB on a fixed port of your choice (default 5555, range 1024–65535) for scripts, VPN setups and home-lab automation that cannot find the changing Wifi-ADB port and should not depend on a webhook receiver. By default it opens only in trusted Wi-Fi, uses a dedicated key in the Android Keystore, and can be part of a profile switch. **Risk:** the connection on this port is plain, unencrypted TCP instead of TLS 1.3. The paired key still stops strangers from sending commands, but anyone on the same network can read the ADB traffic, including shell output and transferred files. Use it only on networks you trust; see [fixed TCP port](docs/fixed-port.md).
- **Setup without a PC (Android 11+ self-pairing):** Grant the one-time `WRITE_SECURE_SETTINGS` permission directly on your phone — no computer and no USB cable required. KeepADB pairs locally over loopback TLS 1.3 + SPAKE2 using Android's pairing dialog code and discards its ephemeral key afterwards unless you choose to keep it for a later reset. (The opt-in [fixed TCP port](docs/fixed-port.md) uses a separate, stored key.)
- **Browser WebUSB & classic USB `adb` fallbacks:** If self-pairing cannot be used, open [`https://keepadb.roteson.de/setup`](https://keepadb.roteson.de/setup) in Chrome or Edge to grant the permission over USB right from your browser (nothing leaves the browser), or use the proven manual `adb` command (with a one-tap **Share command** action in the setup assistant).
- **Control from anywhere:** Main screen switch, Quick Settings tile, up to three **profile switch** tiles, **launcher shortcuts** (long-press the app icon for Toggle Wifi-ADB, Wi-Fi networks, and Settings), and two adaptive home-screen widgets (**KeepADB controls** and **KeepADB overview**).
- **Network Protection & Force mode:** Keep-Alive recovers Wifi-ADB only where your protection level permits (**Maximum security** by BSSID or **Balanced** by Wi-Fi name), optionally turns off on untrusted Wi-Fi, turns off on open Wi-Fi and behind captive portals (on by default for new installations), checks for security-tier downgrades on Android 12+ (on by default for new installations), and offers timed or unlimited **Force mode**.
- **Zero bloat & four privacy switches:** No runtime dependencies, no ads, no analytics, and independent switches to mask names and addresses in the app, notifications, lock screen, and widgets/tile.
- **29 languages:** English, Arabic, Bengali, Chinese (Simplified), Chinese (Traditional), Croatian, Dutch, Filipino, Finnish, French, German, Greek, Hindi, Indonesian, Italian, Japanese, Korean, Malay, Persian, Polish, Portuguese, Romanian, Russian, Spanish, Swedish, Turkish, Ukrainian, Urdu, Vietnamese.

## Screenshots

<details>
<summary>Setup, network protection and settings (7 more screenshots)</summary>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" width="200" alt="Setup assistant: five short steps">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="200" alt="Setup assistant: choose the protection level">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="200" alt="Self-pairing: enter the pairing code in the notification">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/10.png" width="200" alt="Setup complete: connect a computer">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="200" alt="Trust prompt for a new Wi-Fi network">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="200" alt="Wi-Fi networks: trusted and blocked entries">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/9.png" width="200" alt="Settings overview">
</p>

</details>

## Why KeepADB?

Several open-source apps help with Android's “Wireless debugging”. They solve different problems
and use different privileges, so the right choice depends on what you need:

| App | What it is for | Privilege it needs (per its own README) |
|---|---|---|
| **KeepADB** | Switch Wifi-ADB (TLS by default, optional fixed TCP port) and, optionally, turn it back on after reboots and network changes under network protection rules, with optional webhook sync | One-time `WRITE_SECURE_SETTINGS` grant: on the phone via self-pairing, in a computer browser over WebUSB, or with `adb`; no root, no Shizuku |
| [DevSwitch](https://github.com/retransmit/DevSwitch) (`app.devswitch`) | Manual switches for developer options, USB debugging, and “Wireless debugging”, plus a Wireless tab for mDNS discovery and PC pairing | `WRITE_SECURE_SETTINGS` via `adb`, Shizuku, or root; PC pairing and unpairing require a running Shizuku service |
| [adb-auto-enable](https://github.com/mouldybread/adb-auto-enable) (`com.tpn.adbautoenable`) | Re-enables “Wireless debugging” on boot and by default moves it to a fixed TCP port (`5555`; can be turned off), for Android 14+ / TV / headless setups, with a local web UI | On-device self-pairing through its local web UI (auto-grants `WRITE_SECURE_SETTINGS`); no root |
| [WADBS](https://github.com/Smooth-E/wireless-adb-switch) (`wireless-adb-switch`) | Quick on/off switch with home-screen widgets and a Quick Settings tile | Root or Shizuku |
| [WADB](https://github.com/RikkaApps/WADB) | Switch for ADB over network, Quick Settings tile, option to start on boot | Root |
| [LADB](https://github.com/tytydraco/LADB) | Local ADB shell on the device itself, with a bundled ADB server (not a switch) | “Wireless debugging” pairing with the app; the README notes it is incompatible with Shizuku |

What sets KeepADB apart:

- **Privilege model:** switching Wifi-ADB needs only the one-time `WRITE_SECURE_SETTINGS` grant,
  which survives reboots. KeepADB needs neither root nor a running Shizuku service; other Android
  permissions serve individual features, such as precise location for recognizing trusted networks.
- **Keep-Alive and recovery:** the optional service turns Wifi-ADB back on after a reboot or a
  network interruption, honors the user's last saved intent, and backs off when Android does not
  confirm the change.
  On Android 11, 12, and 12L the system forgets “Always allow on this network” on every reboot (an
  AOSP bug fixed in Android 13; see [known issues](#known-issues)), so after each boot Android asks
  once more and Wifi-ADB stays off until you tap Allow. No app can answer that dialog; Android 13
  and later remember the network.

  **Android 17 (API 37, “ADB Wi-Fi 2.0”):** the system no
  longer turns Wifi-ADB off when Wi-Fi drops or the phone reboots. On networks you confirmed with
  “Always allow on this network” it restarts Wifi-ADB by itself (on a new port each time); on other
  networks it asks again. Keep-Alive's recovery therefore matters mainly on Android 11–16. On
  Android 17 KeepADB still adds the webhook for the changing endpoint, the fixed port, the timer,
  “Turn off on untrusted Wi-Fi” (which also covers blocked access points) and “Turn off on open
  Wi-Fi”, Force mode, the tile, widgets and automation.
  The protection rules act only while Keep-Alive runs: a manual “on” without Keep-Alive now stays on
  across reboots and comes back on every always-allowed network. If Wifi-ADB should end when you
  leave a network, turn on Keep-Alive with its protection rules or use the timer. This behavior was
  measured on the Android 17 emulator, not yet on a physical device; physical-device observations
  are welcome in the [hardware verification thread](https://github.com/m00sfett/KeepADB/discussions/1372).
- **Network protection:** automatic recovery runs only where the selected rule allows it (trusted
  access points by default on new installations), with an optional switch-off on untrusted Wi-Fi
  and, by default on new installations, switch-off on open Wi-Fi / captive portals and
  security-tier downgrade checks on trusted access points (Android 12+).
- **Setup without a PC:** on Android 11+ the permission can be granted on the phone itself; a
  computer is only a fallback.
- **Automation through the webhook:** because Android changes the Wifi-ADB port, scripts and
  tools on other machines need the current endpoint. With Webhook Sync on (off by default),
  KeepADB sends the verified Wifi-ADB endpoint to your own HTTP(S) receiver whenever it changes,
  and optionally re-sends it on a schedule, so a CI job, a test farm or a home-lab script can
  connect with `adb connect` without looking up the port by hand. See the
  [webhook contract](docs/webhook-register.md). If you would rather not run a receiver, the
  opt-in [fixed TCP port](docs/fixed-port.md) keeps ADB on a port you choose, at the cost of
  unencrypted TCP.

The table describes each project as its own documentation does; it is not a review. If a statement
about another project is out of date, please open an issue.

## Install and first start

Install KeepADB from the [official F-Droid catalog](https://f-droid.org/packages/de.hohnepeople.keepadb/)
or download the APK from [GitHub Releases](https://github.com/m00sfett/KeepADB/releases).

Then grant `WRITE_SECURE_SETTINGS` once in the setup assistant (**Permissions › System permission**) using the recommended method or either fallback:

1. **On the phone (Android 11+, recommended, no computer needed):** start **Grant on this phone**, open Wifi-ADB's pairing dialog in developer options, and enter the six-digit pairing code in KeepADB's notification. KeepADB grants the permission to itself over loopback, discards its pairing key afterwards unless you choose to keep it for a later reset, and switches Wifi-ADB back off when it turned it on for setup.
2. **Fallback — in a computer browser (`https://keepadb.roteson.de/setup`):** if self-pairing cannot be used or fails, open the setup page in Chrome or Edge, enable USB debugging, connect the phone with a USB cable, and follow the three steps (no device data leaves the browser).
3. **Fallback — manually over USB (`adb`):** if neither on-device self-pairing nor WebUSB is an option, use the setup assistant's **Share command** button or run the proven CLI command:

~~~sh
adb shell pm grant de.hohnepeople.keepadb android.permission.WRITE_SECURE_SETTINGS
~~~

In a work profile or as a secondary user, add `--user USER_ID` after `pm grant`; the command shown in
that KeepADB already contains it. The browser page (option 2) grants to the first user only.

This Android permission applies to the installed app and survives a reboot. It must be granted
again after uninstalling and reinstalling the app. KeepADB cannot grant it silently in the
background and guides you through all three options in the setup assistant while the permission is missing.

If Android rejects the grant, see [known manufacturer restrictions](#manufacturer-restrictions).

**Resetting KeepADB and revoking access.** Settings → Diagnostics & Maintenance → Reset
App clears the networks and settings stored in KeepADB and closes the app. Android keeps `WRITE_SECURE_SETTINGS` and the battery
exemption through such a reset, and an app cannot give them up on its own. On Android 11+, Reset App
can therefore take them back over Wifi-ADB first; you choose which ones, and whether Wifi-ADB is
switched off afterwards if it was already on. When KeepADB turns Wifi-ADB on just for the reset,
it checks that it is back off before deleting app data.

- **You kept the pairing key** (tick **Keep the pairing key for a later reset** when granting on the
  phone; off by default): no pairing code needed. The key gives full ADB access to the phone, so
  KeepADB shows a warning while it is stored and lets you delete it under Settings → Computer
  pairings.
- **There is no usable key**, including after a grant over WebUSB or `adb`: KeepADB offers to pair
  once for the reset, to delete only the app data, or to cancel.

If taking access back fails, KeepADB deletes nothing and tells you what is still active. An open
[fixed TCP port](docs/fixed-port.md) is closed first; if that fails, you decide whether to delete anyway.

**Android forgets a pairing after 7 days without a connection**, including the kept key. You can keep
pairings permanently under Settings → Computer pairings, but that applies to every computer ever
paired with the phone. See [computer pairings](docs/computer-pairings.md#the-kept-key-for-reset-app-1268).

**Revoking from a computer.** This also works after an app-data-only reset. Connect the device to an
authorized computer and run `adb shell pm list users`. Find the Android user or work profile where you reset KeepADB.
The number before the first colon in `UserInfo{10:Work profile:…}` is the user ID (`10` in
this example). Replace `USER_ID` below with that number in both commands.

First check that the release app is installed in that profile:

~~~sh
adb shell pm list packages --user USER_ID de.hohnepeople.keepadb
~~~

Continue only if the output includes the exact line `package:de.hohnepeople.keepadb`
and you are sure you selected the right profile. Each profile has its own grant.

~~~sh
adb shell pm revoke --user USER_ID de.hohnepeople.keepadb android.permission.WRITE_SECURE_SETTINGS
~~~

Revoking this permission does not turn off “Wireless debugging”. Turn it off separately in
Android Developer options if you no longer need it.

## Use KeepADB

- **App:** turn Wifi-ADB on or off and view its current state.
- **Widget:** toggle the state from the home screen.
- **Quick Settings:** add the KeepADB tile to the active tiles and toggle from the Quick Settings
  panel.
- **Profile switches:** up to three extra Quick Settings tiles (Settings → Profile switches). Each
  turns Wifi-ADB on with its own set of options (Keep-Alive, timer, force mode, Webhook Sync,
  fixed TCP port) and off again with a second tap. See
  [docs/profile-switches.md](docs/profile-switches.md).
- **Wifi-ADB timer:** the "Timer" button below the home switch (15 min to 24 h, or the
  "Wifi-ADB with timer" launcher shortcut) turns Wifi-ADB on and off again when the time is up.
  While it runs, the notification counts down and offers "Off now" and "+1 h"; on the home screen
  "+1 h" and "Timer off". The timer keeps Wifi-ADB alive like Keep-Alive within the network rules,
  continues after a reboot and ends as a manual off. See [docs/timed-wifi-adb.md](docs/timed-wifi-adb.md).
- **Automation:** with Settings → Automation switched on (off by default), apps such as Tasker,
  MacroDroid or Automate can switch Wifi-ADB and Keep-Alive with broadcast intents. Switching on
  needs the access token shown there and still respects the network protection. A Tasker/Locale
  plugin action sets this up without typing intents and returns the state as variables. See
  [docs/automation.md](docs/automation.md).
- **Connect a computer:** tap the endpoint (for example “192.168.0.5:5555”) on the home screen to copy the
  `adb connect` command. The
  link “Connect a computer…” below it, and the last page of the setup for a computer, explain the one-time
  pairing Android requires for each new computer and open Android's developer options.
- **Reconnect without typing the port:** Android picks a new random Wifi-ADB port each time
  “Wireless debugging” starts. A computer that is already paired (and has connected within the
  last 7 days, see [computer pairings](docs/computer-pairings.md)) can find the phone over mDNS
  instead: `adb mdns check` shows whether discovery works, and `adb mdns services` lists the phone
  as `_adb-tls-connect._tcp` with its current address and port. Current platform-tools (checked
  with 37.0.0) connect to paired phones found this way on their own, because
  `ADB_MDNS_AUTO_CONNECT` defaults to `adb-tls-connect`; `adb devices` then lists the phone under
  its mDNS name. If your adb does not, set `ADB_MDNS_AUTO_CONNECT=adb-tls-connect` and restart the
  server with `adb kill-server`. Both devices must be on the same network, and mDNS must not be
  blocked by the router or firewall.
- **Keep-Alive:** enable it in the app if KeepADB should observe state changes and try to recover.
  Android may show its own confirmation the first time Wifi-ADB is enabled on a
  Wi-Fi network. If Android does not confirm the change, KeepADB waits instead of repeatedly trying.

The home-screen widget **KeepADB controls** grows with its size, from the main action alone to
Wifi-ADB, Keep-Alive and webhook synchronization with a status line; each placed widget
has its own main action, order and detail setting. The second widget, **KeepADB overview**, shows
the connection, Wi-Fi, Keep-Alive and webhook delivery at a glance and offers only the auto-sync
switch (see [docs/widgets.md](docs/widgets.md)).

Settings also include notification privacy, diagnostics export, and optional webhook
synchronization. Four optional privacy switches
(first page of the setup assistant, also in Settings → Privacy and on a long press of the eye) hide
Wi-Fi names and addresses in the app, in notifications, and in widgets and the Quick Settings tile,
and keep KeepADB notifications off the lock screen; they do not change the endpoint sent
by an enabled webhook. Notifications and widgets omit addresses entirely, port included. Inside
the app the masks are partial: an IPv4 address keeps its first number and the port stays visible
(for example “192.*.*.*:41234”), an IPv6 address keeps its first group (`fe80:***`), and a BSSID
keeps its first and last pair (`AA:*:*:*:*:01`); Wi-Fi names are replaced by a placeholder, and
every host name (DNS and Tailnet names, in endpoint rows, report history and the
webhook address) is masked as `***`.

On a new installation, the network rule initially allows automatic recovery only on trusted access
points. Existing installations keep their previous setting, including “In all Wi-Fi networks.” Change
the rule under **Settings → Protection**. It controls automatic actions; manually turning Wifi-ADB
on remains a separate user action.

**Turn off on open Wi-Fi** (Settings → Protection, on for new installations, off for existing ones
until you switch it on) turns Wifi-ADB off while Keep-Alive runs and keeps it off in a Wi-Fi without
secure password protection (open, Enhanced Open, WEP) or behind a captive portal, even at a trusted access point. A session you switch on
yourself in KeepADB stays on there, and Force mode overrides the rule. Android 11 cannot tell
whether a Wi-Fi has a password; there only captive portals count.

For convenience, you can enable **Force mode** under **Settings → Protection** for 1 hour, 24 hours,
7 days, 30 days, or indefinitely. Keep-Alive will then turn Wifi-ADB back on in every
Wi-Fi network, including blocked networks and networks whose identity cannot be read. A warning
appears on the home screen and in a red notification with "Off now", "End force mode" and "+1 h";
any manual switch-off ends Force mode too. The
[trusted-networks guide](docs/trusted-networks.md) explains BSSID, the legacy Wi-Fi name list,
location permissions, Force mode, background starts, and measurement limits.

## Settings backup

Under **Settings → Settings backup** you can export your settings to a file you pick and import
them again, for example after a reinstall, which otherwise loses every setting. The file holds the
protection level, trusted and blocked networks, the network rules, the privacy, notification and
webhook options, and the webhook URL unless you leave it out. KeepADB never uploads it; keep it
private, since it names your networks. An import checks the whole file first and applies it
completely or not at all. Its confirmation shows the protection level and switches the file
leaves and the webhook destination, and warns when the file would weaken your protection. It never
grants the system permission and never turns Wifi-ADB, Keep-Alive or webhook reporting on. The first page of the setup assistant offers the same import
before the steps start. The [settings backup guide](docs/settings-backup.md) lists
what is and is not included.

## Webhook

Webhook synchronization is off by default. After you configure it, KeepADB sends verified Wifi-ADB
endpoint data to the URL you entered. The sender currently allows only Wifi-ADB events to be
transmitted. `http://` is supported, but it is unencrypted. Use
HTTP only for an endpoint you operate on a trusted LAN or VPN, and heed the warning in the app.
Below Keep-Alive, Home shows the webhook switch and the latest report status even when
sync is off. Tap the text to open **Settings → Webhook**. The address stays off Home.
If there is no valid address, you can start setup here or hide the prompt. Turn the prompt
back on in **Settings → Webhook**. Saving an address always brings back the switch.
The row replaces the Webhook shortcut, so all three shortcut slots are available for other actions.

Under **Settings → Webhook & Endpoint Sync**, you can also turn on **Periodic refresh** (off by default, based on work by `@inaciopestana`): while Keep-Alive and Webhook Sync are active, KeepADB periodically re-sends the active endpoint (15 min, 30 min, 1 hour, 4 hours default on enable, 12 hours, or 24 hours) so external receivers with expiring entries stay updated. The hour-based intervals repeat one minute before the full hour (for example every 3 h 59 min for "4 hours"), so a refresh lands before an expiry window of the same length runs out.

The [webhook contract](docs/webhook-register.md) describes the exact message, deletion requests,
local opt-in rule, and the boundary between the app sender and an external receiver. While the
fixed TCP port is active, the message also carries the fixed endpoint in separate fields; the
regular Wifi-ADB endpoint stays unchanged.

## Privacy and security

KeepADB sends no analytics or crash reports. The privacy switches are off by default, so a new
installation shows network addresses in notifications; turn on “Hide in notifications” to keep
them out of every notification, or “Hide on the lock screen” to keep KeepADB notifications off the
lock screen (with a PIN, pattern or password screen lock) while the unlocked shade still shows the
details. Diagnostic history is not transmitted automatically; an export is shared only after you
select a destination in Android. The [security policy](SECURITY.md) and
[documentation index](docs/README.md) explain webhook, network-trust, and lock-screen behavior.

Android still requires its own TLS pairing before a new ADB client can connect over Wifi-ADB.
KeepADB does not replace or bypass that pairing. The opt-in fixed TCP port is the one exception
to TLS: a client still needs a paired key, but the connection on that port is unencrypted TCP.

### Endpoint shown but `adb connect` fails

Android forgets a paired computer after **7 days without a connection** (the default of
`adb_allowed_connection_time`; Wi-Fi pairings and USB “Always allow” alike). Wifi-ADB stays on
and KeepADB still shows the endpoint, but the computer only gets `failed to connect`. Pair it
again: **Connect a computer** in KeepADB shows the steps and the current timeout.

### Computer pairings without a time limit (advanced)

Off by default. **Settings → Computer pairings** shows the timeout and can turn it off, like
Android's developer option “Disable adb authorization timeout”. Then every computer that was ever
paired or allowed over USB keeps full ADB access until you revoke it under **Developer options →
Revoke USB debugging authorizations**, including lost, stolen or sold computers. KeepADB asks for
two confirmations every time, shows a warning card while it is off, and never includes it in a
backup or profile. Details: [computer pairings](docs/computer-pairings.md).

### Fixed TCP port (advanced)

Off by default. Under **Settings → Fixed TCP port (advanced)** KeepADB can open a fixed port
(default 5555) for scripts and VPNs that cannot find the changing Wifi-ADB port. In short:
classic unencrypted TCP instead of TLS 1.3, a dedicated ADB key stored in the Android Keystore
(never in backups), Android ends the pairing after 7 days without a reconnect (see
[computer pairings](docs/computer-pairings.md)), some manufacturers
block the loopback path, and Android 11–12L ask once after every reboot. While it is active, every
endpoint surface marks it “TCP (unencrypted)”. Details: [fixed TCP port](docs/fixed-port.md).

## Architecture

Every surface and automation switches Wifi-ADB through one toggle logic (`KeepADB.setEnabled`),
which writes `Settings.Global.adb_wifi_enabled` and reads it back. The diagram follows the light
or dark color scheme of your browser.

![KeepADB architecture: surfaces, Keep-Alive and automation switch Wifi-ADB through one toggle logic](docs/architecture.svg)

## How KeepADB is built

I run this project as a product lead and coordinator, not as a hands-on coder. Almost all code,
tests, documentation, translations, reviews, and even most emulator and device test runs are
carried out by AI agents following strict project rules and automated checks I maintain. I rarely
read the Java source line by line; my role is setting goals, weighing trade-offs, spot-checking
real-world behavior, and deciding what ships. Because of that, bugs or awkward code can still slip
through, so human code reviews and outside contributions are genuinely welcome.

## Contributing

Bug reports, device- and OEM-specific findings, translations, and pull requests are welcome:
open an [issue](https://github.com/m00sfett/KeepADB/issues) for reproducible bugs, join
[GitHub Discussions](https://github.com/m00sfett/KeepADB/discussions) for questions,
[device/OEM reports](https://github.com/m00sfett/KeepADB/discussions/1371),
[hardware checks](https://github.com/m00sfett/KeepADB/discussions/1372),
[translation feedback](https://github.com/m00sfett/KeepADB/discussions/1373), and polls, or open a
[pull request](https://github.com/m00sfett/KeepADB/pulls) on GitHub. Without a GitHub account, you
can send feedback through [keepadb.roteson.de/feedback](https://keepadb.roteson.de/feedback) or by
email to [feedback@roteson.de](mailto:feedback@roteson.de). The feedback dialogs in the app can open
a filled draft to this address in your email app; KeepADB sends nothing itself. Build
requirements, local verification, test dependencies, CI, and the separate release toolchain are
documented in [CONTRIBUTING.md](CONTRIBUTING.md). Please report security vulnerabilities privately;
[SECURITY.md](SECURITY.md) lists the reporting channels.

## License

KeepADB is licensed under the **GNU Affero General Public License v3.0 or, at your option, any
later version**. See [LICENSE](LICENSE). Unless a file says otherwise, the license also covers the
included application images and icons.

Forks are welcome under the license. Please publish a fork under a different app name and icon so
users can tell it apart from KeepADB; the license covers the code and images, not the right to
present a fork as KeepADB.
