# Security policy

## Threat model

KeepADB is intended to keep Wifi-ADB (Android's “Wireless debugging”) available. This lets `adbd` listen on a
dynamic port on the local network. The opt-in [fixed TCP port](docs/fixed-port.md) (off by
default) additionally opens a fixed, unencrypted classic ADB port; it is described separately. That is the app's purpose and its central security trade-off:
KeepADB primarily limits **when automatic recovery happens**. It neither bypasses Android's TLS
pairing nor approves pairing requests for you.

KeepADB does not protect against a device that is already compromised, a user who approves an
unexpected pairing prompt, or an attacker on a Wi-Fi network explicitly trusted by the user.

## Automatic recovery and network trust

A new installation starts in allowlist mode: automatic re-enabling occurs only when KeepADB can
read the current Wi-Fi identity and match it to an allowed BSSID. An unknown or system-masked
identity remains blocked. Existing installations retain their previous setting unchanged,
including “In all Wi-Fi networks”; **Settings → Protection** still shows that setting until the user chooses one of the two
protection levels (“Maximum security” or “Balanced”).

The data model also supports blocks for individual BSSIDs and Wi-Fi names. Outside Force mode (below), a block
takes precedence over trust, does not prompt the user, and never enables Wifi-ADB
automatically. Only an explicit unblock action removes it; adding trust does not. Blocking occurs
through the unknown-network notice and the “Trust this network?” dialog; the Wi-Fi networks list provides
the interface for unblocking. Precedence, migration, and recovery behavior are documented in the
[trusted-networks guide](docs/trusted-networks.md).

Optional **Force mode** (Settings → Protection) deliberately overrides this protection. For a chosen
duration (1 hour, 24 hours, 7 days, 30 days, or indefinitely), Keep-Alive re-enables Wifi-ADB
on every Wi-Fi network and overrides blocks and trust rules. It requires confirmation
with staged warnings, remains visible on the home screen and in a red notification, and can be ended
there with one tap; since #1000 every manual "off" of Wifi-ADB ends it too, and the notification's
"Off now" ends it and switches Wifi-ADB off at once. "+1 h" on that notification extends a running
time-limited mode by one hour per tap, up to 30 days remaining; it needs an unlocked device, never
starts the mode and never turns it into an unlimited one. When it expires, the exact saved setting
applies again. The duration survives
reboots, app updates, and clock or time-zone changes (a changed clock can shorten it or extend it
only within the short windows described in the guide). A one-time notice reports its end. Force
mode is never a default and cannot be enabled by an assistant, update, or import without the
dialog. Details and limits are in the [trusted-networks guide](docs/trusted-networks.md#force-mode).

The setup assistant (#1467) asks for a purpose and changes settings in one place only: on “Apply”
(the privacy switches on its first page act at once), after a preview that lists every difference, says whether Wifi-ADB starts now and lets the user
leave out each one. If the device changed in the meantime, the new preview is shown first. Trusting
the current access point is always a question without a preselected answer; an answer given for one
access point never counts for another. A less strict protection level is named as such with its
effect. A start the setup makes is checked against the live network protection once more at the moment
of the write, after the other changes: if trusting the access point failed or the Wi-Fi changed,
Wifi-ADB stays off. A start together with Keep-Alive is not an exemption from “Turn off on untrusted
Wi-Fi”. Wifi-ADB the user switched off stays off unless a start is part of the applied changes, also
when the setup switches Keep-Alive on. The preview says when applying would switch a running Wifi-ADB
off. “Only switch on Wifi-ADB” has no preview: it is one tap, needs the system permission, respects
a block by the network protection and never switches Keep-Alive on. Answers that were not applied are
stored on the device until they are applied or discarded; they can include the name and access
point of the Wi-Fi asked about. Continuing or discarding them never starts Wifi-ADB.

Network identity is used only to recognize the Wi-Fi network; KeepADB does not determine or store
device location. Android requires precise location access for this. KeepADB does not request the
optional “Allow all the time” permission through a runtime prompt: the app opens Android's app
settings so the user can grant it there. The self-pairing run can also grant it on request, as an
unchecked opt-in (see [opt-in permission checklist](#opt-in-permission-checklist-1123)). Without a
readable identity, access remains fail-closed. Observed platform cases and
their remaining limits are documented in the
[trusted-networks guide](docs/trusted-networks.md) and
[measurement summary](docs/trusted-networks-measurement.md).

The protection level **Balanced** (trust by Wi-Fi name; there has been no separate switch since 1.14.1, the first public release with this change) is a
disabled-by-default extension of the default level “Maximum security”. Because unrelated access
points can advertise the same user-chosen name, this rule is weaker than trusting an individual
BSSID. KeepADB shows this warning next to the level.

### What a network identity can and cannot prove

Both identifiers KeepADB matches can be imitated. An SSID is a name anyone can broadcast. A BSSID
is the access point's MAC address: it lets KeepADB *recognize* an access point, but it is not a
cryptographic identity and does not *authenticate* it. Someone can configure their own access point
with a copied BSSID.

A copied BSSID alone does not defeat WPA2/WPA3 authentication, and it does not make Android join a
rogue access point by itself. Whether the phone connects depends on the saved Wi-Fi configuration,
the credentials (for example, someone who knows the shared WPA2/WPA3-Personal password can run an
access point that the phone cannot tell apart from the legitimate one) and platform behavior.
Android's own pairing is a separate layer: it authenticates paired hosts and encrypts the ADB
connection with TLS, so imitating an access point identifier does not by itself grant an ADB shell.

Network trust gates **automatic** enabling and recovery only. When Wifi-ADB is already
on and the phone moves to a network that is not trusted, KeepADB shows a notice; by default it does
not switch Wifi-ADB off. The opt-in setting "Turn off on untrusted Wi-Fi" (#864) does, while
Keep-Alive runs: it is a best-effort reaction to network callbacks and the one-minute heartbeat, not
an instantaneous guarantee, and a failed write is reported rather than hidden.
The setting "Turn off on open Wi-Fi" (#997; on for new installations since 1.16.0, beta-tested as
1.15.x; off for existing ones until switched on) turns Wifi-ADB off, and keeps Keep-Alive from turning it back on,
in a Wi-Fi without secure password protection (open, Enhanced Open, WEP) or behind a captive portal, trusted access
points included. It reacts on the same best-effort basis while Keep-Alive runs; Force mode and a
session switched on manually in KeepADB override it. Android 11 cannot report whether a Wi-Fi has a
password, so there only captive portals are detected, and an unreadable security type is not
treated as open.
On Android 17 (API 37) the system no longer resets `adb_wifi_enabled` on Wi-Fi loss or reboot, and
it restarts Wifi-ADB by itself on networks the user confirmed with "Always allow on this network"
(#1193, measured on the Android 17 emulator). The switch-off rules above still apply, but only while
Keep-Alive runs, and the trust rule and blocked access points switch off only with "Turn off on
untrusted Wi-Fi" on. Without Keep-Alive, a manual "on" stays on across reboots and comes back on every
always-allowed network, where Android 11–16 turned it off. A recovery pulse that is interrupted after
its "off" does not switch Wifi-ADB on again on a Wi-Fi that allows no automatic recovery, also with
"Turn off on untrusted Wi-Fi" off (#1458). Use Keep-Alive's protection rules or the
timer if Wifi-ADB should end when the phone leaves a network.
The setting "Check Wi-Fi security of trusted access points" (#860, Android 12 and later; on for new
installations since 1.17.0, beta-tested as 1.16.x; off for existing ones until switched on, #1139) compares the
connection's security tier with the one recorded when the access point was trusted and blocks
automatic enabling after a downgrade (for example from WPA2/WPA3-Personal to an open network) or
when the tier cannot be read. It does not prove that an access point is genuine: a lookalike with
the same BSSID and security tier passes.

Network trust controls automatic recovery. The tile and other manual controls do not approve a new
network identity. A locked device must be unlocked before enabling Wifi-ADB through the
Quick Settings tile; turning it off through the tile remains possible from the
lock screen. Approving a network through a notification also requires an unlocked device. While the
notification privacy switch is on, the notice has no action buttons; tapping it opens KeepADB's
“Trust this network?” dialog, where the user can see the network name to make an informed
decision. While the app privacy switch is on, the dialog masks the name and address until the user
chooses “Show” in it; the reveal lasts only until the dialog is left. It never shows the name on a
locked display: the dialog appears only after unlocking and checks the screen lock itself.
Dismissing the notice does not make a decision; the same network is not prompted again for at
least 24 hours.

### Endpoint discovery trust boundary

KeepADB reports the Wifi-ADB endpoint (home screen, notification, widget, webhook, automation
variables) from two sources, and neither proves that `adbd` is behind the port:

- **mDNS:** an `_adb-tls-connect._tcp` announcement on the device's own Wi-Fi address whose port
  accepts a TCP connection. Any app with network access can register such a service through
  `NsdManager`.
- **Fallback without mDNS (#1030):** when mDNS finds nothing while Wifi-ADB is on, the port
  remembered in this boot, or the only loopback port in 30000-65535, that answers ADB's `CNXN`
  message with `STLS` and is also reachable on the Wi-Fi address. An app with network access can
  listen on a free port and send those 24 bytes.

A malicious app on the device can therefore make KeepADB show and report a wrong port. A computer
that connects there may fail, or, if the app implements ADB over TLS, talk to that app instead of
`adbd`: the AOSP `adb` host does not verify the server certificate, so it could send the app its
commands and accept the app's answers (for example files from `adb pull`). This gives the app no
access to the device itself; pairing still protects genuine `adbd`. KeepADB has no way to
authenticate `adbd`. The fallback keeps the trust level of the mDNS path; accepting this boundary
is a documented decision of the maintainer (2026-11-20, #1030).

## Security-relevant interaction rules

KeepADB requires the one-time `WRITE_SECURE_SETTINGS` permission. Users can grant it directly on
the device via an authenticated self-pairing session with the device's own `adbd` (KeepADB connects
only to the loopback address; Android 11+: the user intentionally opens Android's pairing-code
dialog and enters the 6-digit code in KeepADB's notification; KeepADB drops its references to the
in-memory pairing key afterwards. By default the key is never persisted, but the JVM does not
guarantee that its bytes are erased from memory; the one exception is the
[key kept for “Reset App”](#kept-key-and-revoking-access-on-reset-1268), which the user must choose). Cleanup is conditional and best-effort: KeepADB turns Wifi-ADB back
off only if it was off when the run started (or when an earlier, cancelled run of the same boot found it off, whose
cleanup the new run takes over) and the grant succeeded; it stays on if Keep-Alive is enabled, the
claim expired, or switching off fails, in which case the user switches it off manually. The pairing entry stays
in Android's list of paired devices until the user removes it; without the discarded key it cannot
be used. KeepADB does not check network trust for this run: the user switches Wifi-ADB on
themselves, as with any manual control.

### Opt-in permission checklist (#1123)

The self-pairing run executes a fixed list of constant commands, never free-form input. The first
and only required one is `pm grant --user <own user> <own package> android.permission.WRITE_SECURE_SETTINGS`
(the Android user or work profile KeepADB runs in, #1292); its
result alone decides whether the run succeeded. Before starting, the user can tick optional items;
each is off by default, is offered again on every run (no stored choice), and runs only after the
required grant succeeded, in the same connection, as its own shell command:

| Item | Commands (own package only) |
|---|---|
| Precise location | `pm grant … android.permission.ACCESS_COARSE_LOCATION`, `pm grant … android.permission.ACCESS_FINE_LOCATION` |
| Location in the background (“Allow all the time”) | `pm grant … android.permission.ACCESS_BACKGROUND_LOCATION`; ticking it also ticks precise location |
| Exemption from battery optimization | `cmd deviceidle whitelist +<own package>` |

Rules:
- The package name is KeepADB's own and is checked before any command is built; no item can target
  another app, and no command text comes from the user, the network or a file.
- A failed optional item does not fail or cancel the run. Background location is best effort:
  Android may refuse it (for example as a restricted permission), in which case KeepADB shows the
  manual way instead.
- After the run, each ticked item shows the real system state read back from Android
  (`checkSelfPermission`, `isIgnoringBatteryOptimizations`), not the command's output. A missing
  item offers the existing manual path (app settings, or Android's battery dialog).
- Everything stays revocable in Android's app settings, and KeepADB says so after the run. Android
  itself may later remind the user of background location and offer to revoke it.
- The key is discarded after the run unless the user ticked “Keep the pairing key for a later
  reset” in that run (#1268, below). There is no automatic re-grant in either case (evaluated
  separately in #1127).
- Granting “Allow all the time” this way skips Android's own settings step. That step is the reason
  it is never pre-ticked: the user must choose it explicitly in the run.
- Once the permission is there, the permissions page of the setup assistant (also reached on its
  own from the missing-location and battery warnings) offers the same run again, folded, while an
  optional item is missing (#1133). Same commands, same unticked items, start only with at least
  one item ticked (including “Keep the pairing key for a later reset” while none is stored, #1268),
  no stored choice and no automatic start. Because the required grant was already
  in place, such a run counts as successful only after an attempt actually paired with the phone.
- The fixed-port path, the WebUSB page and manual `adb` are not affected.

The commands were measured on emulators with API 30, 33, 34 and 36; the results and their limits
are in the [permission checklist measurements](docs/permission-checklist-measurement.md).

### Kept key and revoking access on reset (#1268)

An app cannot revoke its own `WRITE_SECURE_SETTINGS` or battery exemption, and both survive clearing
the app data. “Reset App” can take them back over an ADB connection to the phone's own `adbd`
(loopback only). User guide:
[computer pairings](docs/computer-pairings.md#the-kept-key-for-reset-app-1268).

**The kept key.** The box “Keep the pairing key for a later reset” is unticked by default and never
remembered. With it, the run uses a separate RSA-2048 key in the Android Keystore (alias
`keepadb-selfpair`, not exportable, paired as “KeepADB-reset”) instead of the in-memory one.

- It is persistent shell access: whoever can run code as KeepADB can use the key while Android
  accepts it. That is why it is opt-in, raises a “less secure” warning (`reset_key_stored`;
  closable and mutable like the other reasons on that card), and can be deleted under
  Settings → Computer pairings. Code running as KeepADB can already turn on Wifi-ADB, but could not
  authenticate to it without such a key.
- It is not shared with the fixed-port key and is used by no other feature. It is deleted again if
  the grant run that created it does not finish cleanly, at the next start if the process died in
  between. It is never part of the settings backup or
  of Android's backup and device transfer, and it goes with the app data.
- Android forgets it after `adb_allowed_connection_time` without a connection (7 days by default).
  KeepADB never changes that value for the key's sake: it only points to the existing opt-in with
  its two acknowledgments, which affects all computers ever paired (#1120).
- Deleting the key does not remove the entry in Android's list of paired devices, which an app cannot
  edit. Without the key the entry cannot be used.

**The commands.** Fixed and constant, and only for KeepADB's own package. Only the first is limited to
its own Android user; the exemption applies to the package on the whole phone, and Wifi-ADB is one
switch for the phone:

| Item | Command |
|---|---|
| System permission | `pm revoke --user <own user> <own package> android.permission.WRITE_SECURE_SETTINGS` |
| Exemption from battery optimization | `cmd deviceidle whitelist -<own package>` |
| Switch Wifi-ADB off afterwards (always last) | `settings put global adb_wifi_enabled 0` |

**The order is fail-safe.** KeepADB reads the real system state after the commands, and again right
before deletion. Every selected item must be gone and Wifi-ADB must be off if the reset
turned it on, including on retry while the cleanup claim is valid. An unknown state counts
as active. A cancel, also with Back, takes effect at once: nothing is deleted
after it. A command already sent may still work; KeepADB waits briefly and, if anything was taken back,
shows what is left. On a refused or expired key, a failed connection or a refused command it deletes
nothing, shows what is still active, and offers to pair, to delete only the app data, or to cancel. It
never falls back to an app-data-only reset by itself, because that would leave the access in place
without the app's screens to show it.

**Wifi-ADB during a reset.** With a kept key KeepADB turns Wifi-ADB on by itself if it is off, after the
user confirmed the reset; like the setup run, this does not check network trust. If the reset fails or
is cancelled, KeepADB undoes that and restores the user's last on/off choice, unless the user decided
anew meanwhile; then it does not delete the data either. If the process dies, the next start puts both
back, Wifi-ADB only within three minutes of the same boot. The cleanup does not reverse a ticked
switch-off that already took effect, but Keep-Alive may switch Wifi-ADB on again later if it is
enabled. Once the system permission is gone, KeepADB can no longer switch Wifi-ADB off itself: the
dialog then lists it as still active. If switching Wifi-ADB off is the only ticked item and the
permission is there, no ADB connection is used.

Without a kept key the user opens Android's pairing dialog, and the pairing key of that run is in
memory only. Wifi-ADB that the user switched on in Android for this pairing stays on if the reset is
cancelled or fails, as after a cancelled setup.

**Limits.** Users who granted access over WebUSB or `adb` have no key on the phone (it is the
computer's); they can pair once for the reset or revoke from a computer over USB at
`https://keepadb.roteson.de/setup` or with the USB ADB commands shown in the dialog (#1308). The
dialog also surfaces those USB ADB commands and the WebUSB pointer after a failed or cancelled
on-device reset attempt. The exemption from battery
optimization is not separated by Android user. A reset does not remove other paired computers.
A [fixed TCP port](docs/fixed-port.md) that may be open outlives `adb_wifi_enabled=0` and the app
data, so every reset closes it first, after taking access back and right before the deletion (#1293).
If that fails, the data and the `keepadb-fixed-port` key stay, the dialog names the port and the
restart that closes it, and only another tap deletes the data nevertheless.

Alternatively, users can grant or revoke access from Chrome or Edge over WebUSB at
`https://keepadb.roteson.de/setup`, or manually from a computer over USB ADB. Both need USB debugging
on the phone and the user's confirmation of the computer's key on the phone. While connected, that
computer holds an ADB authorization; if the user chose "Always allow", Android keeps the key after
disconnecting until it is revoked (Developer options → Revoke USB debugging authorizations). The
setup page runs only fixed, allowlisted commands: `pm grant` for `WRITE_SECURE_SETTINGS` (after
checking with `pm list packages --user` that KeepADB is installed there, and with a lookup via
`pm list users` only when the user asks for it to target a secondary user or work profile,
`roteson-de#94`), and a separate Revoke action (`roteson-de#92`)
that runs `pm revoke` for `WRITE_SECURE_SETTINGS`, optionally removes the battery exemption via
`cmd deviceidle whitelist -<own package>`, and verifies the resulting state by reading it back. It
runs entirely client-side in the browser, serves its WebADB library from the same site (not from a
third party), and uploads zero device data or command output.
Automatic recovery requires a Wi-Fi
connection, Keep-Alive, and the user's most recently saved explicit intent. Android may also
require its own confirmation; if the state is not confirmed, KeepADB waits instead of repeatedly
trying to enable it.

A locked device must be unlocked before enabling Wifi-ADB through the Quick Settings
tile or the launcher shortcut, and before turning Keep-Alive on through the status
notification action (#1183). Turning Wifi-ADB or Keep-Alive off through the tile or
notification remains possible from the lock
screen. The widgets have no lock check of their own and declare only the home-screen category, so
whether a launcher or Android version shows them on the lock screen is not guaranteed. Approving an unknown network through a notice also requires unlocking and shows the access
point name in KeepADB when the notification privacy switch is on.

### Android's ADB authorization timeout (#1119, #1120)

Android forgets every computer that was paired over Wi-Fi or allowed over USB with "Always allow"
once it has not connected for `Settings.Global.adb_allowed_connection_time` (AOSP default 7 days;
`0` = never). This expiry is a protection: a computer that is lost or no longer used loses access
by itself. KeepADB explains it in "Connect a computer" and, once, below "Pair a PC" on the home
screen, because the phone shows nothing while a computer is rejected.

KeepADB can turn the timeout off (Settings → Computer pairings, "Keep pairings without a time
limit"), which writes `0`, the same as Android's developer option "Disable adb authorization
timeout". The trade-off: every computer that was ever paired or allowed keeps full ADB access
(installing apps, reading app data, recording the screen) until the user revokes all of them under
Developer options → Revoke USB debugging authorizations. That covers lost, stolen, sold or shared
computers, over USB and Wi-Fi alike, and not only KeepADB's own use. Combined with Keep-Alive,
Force mode or the fixed TCP port, the access window stays open indefinitely.

Rules:
- Off by default; never turned on by an update, a restore, a reboot, a profile, a backup import or
  any other entry point. Only an explicit tap in the app's Settings page writes it, after a dialog
  with two required acknowledgments that is shown every time (no stored confirmation).
- Turning it off restores the value KeepADB replaced, or the AOSP default when there is none.
- The system value is authoritative. An outside change is followed without writing; KeepADB only
  drops the value it remembered.
- While the value is `0`, whoever set it, the "less secure" warning card names it
  (`pairing_timeout_off`; closable and mutable like the other reasons on that card).
- Neither the value nor KeepADB's bookkeeping is exported in the settings backup. Diagnostics record
  on, off and outside changes without keys or host names.

Details: [computer pairings](docs/computer-pairings.md).

### Fixed TCP port and other apps on the phone (#1171)

Classic ADB over plain TCP does not authenticate the server. Any app with the `INTERNET`
permission can listen on a free port from 1024 upward, including the fixed port, and pass on
`adbd`'s login challenge. Whoever signs that challenge with a paired key gives the app an ADB
session as the `shell` user. KeepADB therefore never signs a challenge to verify an activation:

- `tcpip:<port>` goes out only over Wifi-ADB's TLS connection, which checks the paired key, and only
  if nothing listens on the port beforehand. A busy port is reported as not verified.
- Afterwards KeepADB only checks that the port answers with an `adbd` login challenge. It does
  not answer it and holds no key on that connection. A peer that skips authentication does not
  count.
- `usb:` goes out over the TLS connection whenever Wifi-ADB is on. Only if no TLS port can be
  reached, for example after Wifi-ADB went off, KeepADB signs the challenge on the fixed port
  itself, because nothing else can close it then. While `adbd` holds that port, no other app can
  listen on it.

Residual risk: an app that takes the port during the moment in which `adbd` restarts can make
KeepADB report the port as active. It gets no signature from KeepADB, but a computer that then
connects to the port reaches that app, and the computer's own ADB client signs whatever challenge
the app passes on. This is a weakness of classic ADB over TCP itself; install only apps you trust
while the fixed port is in use. Wifi-ADB over TLS is not affected.

## Automation interface

Since 1.16.0 (developed and beta-tested as 1.15.x) KeepADB has an opt-in automation interface (#998): automation apps such as Tasker,
MacroDroid or Automate send explicit broadcasts to `KeepADBAutomationReceiver`, an exported
receiver of the app. The contract is documented in [Automation interface](docs/automation.md).

**Threat:** any installed app can send a broadcast to an exported receiver; Android names no
reliable sender below API 34. The interface is therefore built so that the broadcast itself
authorizes nothing:

- It is **off by default**. While it is off, every request is ignored: no reply, no change, only
  a local diagnostics line.
- **Everything that can switch something on** (Wifi-ADB on, toggle, Keep-Alive on) needs a secret
  token: 32 random bytes from `SecureRandom`, Base64url, generated by KeepADB when the interface is
  first enabled, compared in constant time. A new token invalidates the old one at once. Without a
  valid token, a rejection is counted and shown in Settings; there is no lockout, which would not
  help against a 256-bit token but would hide misconfiguration.
- **Turning off and reading the on/off state need no token.** An app without the token can
  therefore switch Wifi-ADB off (a denial of a debugging session, never an exposure) and learn
  whether it is on. The endpoint (address and port) is only in a reply to a request with a valid
  token.
- A Wifi-ADB "on" **never bypasses the network protection**: it is refused unless Wi-Fi is
  connected and the current network allows an automatic enable, re-checked inside the toggle lock
  immediately before the write. It applies the Protection settings exactly as Keep-Alive does: by
  default no untrusted, blocked, open or sign-in Wi-Fi, but a running Force mode allows every
  network, open and sign-in Wi-Fi are refused only while "Turn off on open Wi-Fi" is on, and the
  previous "All Wi-Fi networks" setting allows every unblocked network. Unlike a manual tap, it never
  exempts the current network from "Turn off on untrusted Wi-Fi".
- It does **not need an unlocked device**: the token is the authorization. Whoever holds the token
  can switch Wifi-ADB on while the phone is locked, on a network the user allowed.
- Replies go only to the package named in the request (`setPackage`), never as an implicit
  broadcast. Any app can name any package, so a reply is information, never an authorization; an
  optional `request_id` is echoed unchanged (never logged) so a client can match replies to its
  own requests.
- **Floods:** any app can send requests in a loop. Requests without a valid token write at most
  one diagnostics line per kind every 10 seconds (the next one counts what was left out), and the
  rejection counter is saved at most every 10 seconds, so a flood neither churns storage nor pushes
  useful history out of the bounded journal.
- The token is never logged, never in the diagnostics journal or its export, never in a webhook
  payload and never in the settings backup; neither is the interface's on/off switch, so an import
  never opens the entry point. Android backup and device transfer are disabled for all app data.

**Tasker/Locale plugin (#999).** The plugin adds four exported components: for the action
`KeepADBPluginFireReceiver` (`FIRE_SETTING`) and `KeepADBPluginEditActivity` (`EDIT_SETTING`), for
the condition `KeepADBPluginConditionReceiver` (`QUERY_CONDITION`) and
`KeepADBPluginConditionEditActivity` (`EDIT_CONDITION`). The receivers decide nothing themselves;
they pass the request and the token from the saved configuration to the same check as a broadcast,
so the opt-in, the token and the network protection apply unchanged. A condition query is a
`STATUS` read: it switches nothing and reveals only the on/off state and whether an endpoint is
known, unless the saved token is valid. While the interface is on, KeepADB sends the data-free
Locale `REQUEST_QUERY` broadcast when that state changes, and it declares Tasker, MacroDroid,
Automate and Locale as visible packages for it (`<queries>`). Two risks are specific to the plugin:

- **The token is stored in the host app.** On, toggle and status actions keep it in the automation
  app's configuration, and with it in that app's backups, exports and shared tasks. The edit screen
  says so; the two "off" requests store no token.
- **The edit screen hands out the token.** It must be exported for the host to find it, so any
  app can open it for result. It saves only while the interface is on, only when Android names a
  calling app (`getCallingPackage()`, set by the system), shows that app's label and package name,
  and asks again before saving for any app other than Tasker, MacroDroid, Automate or Locale. The
  user still has to tap Save. Residual risk: a known package name is not checked against a
  signature, so an app installed under the package name of a known host that is not installed
  would skip the second question.
- **The completion intent comes from the sender.** Tasker and MacroDroid pass an `intent:` URI
  that KeepADB sends back with the result (#1026). Whoever sends the fire broadcast chooses that
  URI, so KeepADB only ever sends it as a broadcast, only to an explicit, enabled, exported
  receiver of another app that requires no permission (KeepADB holds permissions such as
  WRITE_SECURE_SETTINGS, and Android checks the broadcaster's, so a protected receiver must not be
  reachable through KeepADB; never to KeepADB itself), and strips URI grant flags, selector and clip
  data. It carries the same result and variables as the ordered reply would, so address and port
  still need a valid token.
  Since #1205 KeepADB sends it only for a valid request that carries the valid token, or carries
  none because it needs none (the "off" requests and the status); a broken bundle, a wrong token
  or a missing one that the request needs gets the ordered reply only. Residual risk: any app can
  still send a valid tokenless "off" or status request with a completion URI of its choosing and
  so have KeepADB broadcast to an open receiver of a declared host under KeepADB's identity.

Anyone who can read the token (an app the user gave it to, someone with access to the unlocked
Settings page, or anyone with a backup or shared copy of a plugin action) can switch Wifi-ADB on
within these limits. Android's TLS pairing still protects
the debugging session itself over Wifi-ADB. While the opt-in [fixed TCP port](docs/fixed-port.md)
is active, a session on that port is plain TCP: the ADB key still blocks unknown hosts, but the
traffic is not encrypted. The port listens on every interface; with two concurrent Wi-Fi
connections (STA/STA, Android 12 and later) it opens only while each has known password protection
and no captive portal, but the second connection is not matched against the trusted networks
(#1257).

## Notifications, webhook, and local data

KeepADB has four independent privacy switches, all opt-in and off on a new installation (#904):
one for the screens and dialogs of the app, one for notifications, one that keeps KeepADB
notifications off the lock screen (#920), one for widgets and the Quick Settings tile. All of them live in Settings → Privacy (#941). A switch masks Wi-Fi names, access point addresses and IP addresses in its own
area only. The notification and widget switches omit them and the port entirely. The app switch
masks names, BSSIDs, IPv6 addresses and every host name (DNS and Tailnet names alike, shown as
`***`, in endpoint rows, report history and the webhook address); **by decision,
inside the app an IPv4 address keeps its first number and the port stays visible**
(“Port 41234 @ 192.*.*.*”), so that “did it report to this port?” stays answerable. Only the app switch
has a “Show”. It lifts the mask for one part of one screen (the Wi-Fi networks list, the assistant's
Wi-Fi pages, the trust dialog, the webhook field) until that part is
left, the screen stops or the switch is turned on again. A tap on the eye in the title bars (home
screen included, #941) toggles “Show on this screen” / “Hide on this screen”, which applies to
every part of that screen until it is left and never changes a stored switch; a long press opens a
menu with the four stored switches and a link to Settings → Privacy. Shared
diagnostics and toasts that name a network stay masked under any
“Show”, because they can outlive the screen; they are masked whenever the app switch is on or the
screen is hidden. While a part is revealed under the app privacy switch, “Show on this screen”
unmasks it, or the automation token is shown in Settings, KeepADB blocks Android Recents task
snapshots (`setRecentsScreenshotEnabled(false)` on Android 13 and later; `FLAG_SECURE` on
Android 11–12, also on the connection help and Networks dialogs of that screen, #1221) until
the reveal ends and the screen has drawn masked frames (#1222), and never places the raw automation token in the token
field's `contentDescription` (#1183). In the trust dialog and on the Protection page, trusting needs a “Show”
while the network is masked; blocking does not.

**Change in #904 (deliberate):** earlier versions hid connection details in notifications by
default (#592); a new installation now shows them until the notification switch is turned on, and
they can then appear on the lock screen if Android shows sensitive notification content there. The
choice sits on the first page of the setup assistant and in the Settings. An installation that
updated from an earlier version keeps its behavior: details stay hidden unless it had turned them
on. The privacy switches are display settings; they do not change what an enabled webhook sends or
which network may enable Wifi-ADB.

**Copying the endpoint (#951):** a tap on the endpoint row of the home screen (and on a verified
transport row) puts `adb connect <host>:<port>` on the clipboard. The notification's "Copy" action
was removed in #1000, so nothing reaches the clipboard from the notification shade or the lock
screen any more. While the address of the endpoint row is hidden, a tap only shows the details and
copies nothing (#1443); the next tap copies. What is copied is always the real address, never the
masked one. The clip is flagged sensitive (`ClipDescription.EXTRA_IS_SENSITIVE`) while the app switch is on,
even if “Show on this screen” currently reveals the row, or while “Hide on this screen” masks the
screen with the switch off. Otherwise the clip is a plain one, without the flag. KeepADB sets the
flag under the same condition on every Android version, but only Android 13 and later read it, so
the system's clipboard preview does not print the address there. Android 11 and 12 ignore it.
Android 13 and later confirm a copy themselves. On Android 11 and 12 KeepADB shows a short toast.
The clipboard is readable by the app in the foreground and by the keyboard, as for any copied text.

**Webhook URL (#350, #1036):** the copy button on the webhook page of Settings copies the stored URL character
for character, path and query included, and the last reported endpoint as its host and port. It copies the
real value even while the app switch masks the card. This copy is not flagged sensitive
(`EXTRA_IS_SENSITIVE` is not set; maintainer decision in #1036), so a clipboard preview may show the
URL. The userinfo (anything before the host, such as a user name and password) and the fragment are
removed when the URL is saved (#377), but whatever stands in the path or the query is copied as it is.
The path stays visible on screen in both states of the app switch, because
`KeepADBUrlRedaction.forDisplay` keeps it; only the query is replaced by `?***`. Put a secret, such as
a token, in the query string rather than in the path. Logs use the shorter `KeepADBUrlRedaction.forWebhookLog`
form, which has neither the path nor the query marker.

**Wifi-ADB timer (#1000):** a timer switches Wifi-ADB on for 15 minutes to 24 hours (at most 24 hours
left, also after +1 h) and then off. Starting it is a manual "on", exactly like the switch: it
switches Wifi-ADB on where the switch would and gets the same manual-session exemption on the
current Wi-Fi (#864). While it runs it keeps Wifi-ADB alive like Keep-Alive, but re-enables it only
where the network rules allow it (Force mode is what overrides them), and its end counts as a manual
"off", so Keep-Alive does not bring Wifi-ADB back afterwards. From the first moment after the deadline
nothing re-enables Wifi-ADB automatically, even if the end has not been processed yet. The
switch-off itself is best effort without a fixed upper bound: an inexact alarm, the service's minute
check and opening the app trigger it, usually within seconds, but deep sleep and Doze can delay it
(Android may batch such alarms by many minutes). The end is stored together with the "off" intent
and an outstanding switch-off that every driver and the next process start retry until Wifi-ADB is
seen off, so a crash or a rejected write cannot leave it on with Keep-Alive allowed. Only an off write
Android accepted whose readback is unreadable settles the obligation without that readback (#1178),
so an unreadable setting does not cause endless retries. After a reboot
the remaining time continues; if it ran out while the phone was off, Wifi-ADB stays off. A clock that
cannot be trusted (unreadable boot count, wall clock before the timer's start after a reboot) ends
the timer at once. "+1 h" on its notification needs an unlocked device. Details:
[docs/timed-wifi-adb.md](docs/timed-wifi-adb.md).

**Notification channels (#1000):** the status notification moved from a low-importance channel to
one with default importance, and Force mode and the timer have their own channels (Force mode with
high importance); all three are silent. Settings a user had changed on the old status channel do not
carry over.

**Hide on the lock screen (#920, opt-in, default off):** under the notification switch. When on,
every KeepADB notification, the self-pairing ones included (#993), is posted with `VISIBILITY_SECRET`, so none of them (main, network
trust notice with its Allow/Block buttons, webhook warning, Force Mode and network shutdown notices)
appears on the lock screen, whether or not Android shows sensitive content there. The option is
read and each notification posted under one lock, so a post cannot slip past a change. A change
re-renders the main notification at once and removes a posted trust notice with network
details (it returns after the repeat interval, then secret; with details only if the notification
switch is off); notifications without network details follow at their next posting. Unlocked, the shade shows them
as the notification switch decides. Per-channel lock-screen settings chosen in Android can only
hide more: a channel set to hide on the lock screen stays hidden either way. Android applies this
only with a secure screen lock (PIN, pattern or password); a swipe-only lock screen shows every
notification, as anyone can open it.

Webhook traffic is off by default and goes only to the URL entered by the user. The
[webhook contract](docs/webhook-register.md) describes the payload created by the app code and
distinguishes it from unverified claims about an external server. HTTPS is recommended; HTTP is
available for self-hosted LAN or VPN endpoints, but is unencrypted and identified in the app.
KeepADB sends no analytics or crash reports. A problem or translation report in Settings opens the
website with the app version, device model, Android version and the selected report type as URL
parameters; sharing a general idea opens the website with only the report type (`suggestion`) and no
device details. Nothing else is added automatically.

Android cloud backup and device transfer are disabled. This includes the webhook URL, saved
network trusts, and diagnostics data. These data are lost when the app is uninstalled
or the device is changed, unless you export them yourself under Settings → Settings backup
(#1001). That file is written only to a location you pick, is never uploaded by KeepADB, and
holds the names and addresses of your trusted and blocked networks and, unless you leave it out,
the webhook URL; treat it like the webhook URL itself. It never contains diagnostics, the
Keep-Alive switch, the webhook's main on/off switch (`register_webhook_enabled`), or any
permission, and an import cannot turn Wifi-ADB on. The webhook's options, such as the periodic
refresh switch and interval, are exported like other settings; they never turn the webhook on, but
with the webhook already on an import can start or change its periodic refresh. Diagnostics are not uploaded automatically; see
[Diagnostics export](docs/diagnostics.md) for sharing and redaction details.

## Supported versions

Security fixes apply to the latest published version. There is no separate long-term support branch.

## Report a vulnerability

Please do not report a vulnerability through a public GitHub issue. Use the feedback form in
Settings or [keepadb.roteson.de/feedback](https://keepadb.roteson.de/feedback), choose "Other", and
start the message with "SECURITY". Do not post details publicly.

"Write an email" in the app's feedback dialogs only opens a draft in your email app. KeepADB sends
nothing itself. The draft contains the text shown in the dialog, and diagnostics only if you included
them. An email shows your sender address to the developer.

Include the KeepADB version, Android version/API level, reproduction steps, and relevant network
conditions. Do not include a webhook URL, pairing key, or other credentials.
