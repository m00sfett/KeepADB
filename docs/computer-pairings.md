# Computer pairings and Android's authorization timeout (#1119, #1120)

## What happens

Android remembers every computer that was paired over Wi-Fi ("Pair device with pairing code")
or allowed over USB with "Always allow". It forgets such a computer once it has not connected
for the time in `Settings.Global.adb_allowed_connection_time`: **7 days by default**
(`604800000` ms; `0` means never). The same key store holds Wi-Fi and USB keys, so the rule
covers both, and also KeepADB's own keys: the one of the [fixed TCP port](fixed-port.md) and the
one [kept for “Reset App”](#the-kept-key-for-reset-app-1268).

Nothing on the phone shows the expiry. Wifi-ADB stays on, Keep-Alive keeps working and KeepADB
still shows a valid endpoint, but the computer only gets:

```text
failed to connect to '192.168.1.20:37123': ...
```

The host's adb log (`adb server` output) reads
`Post-handshake SSL_peek failed [SSLV3_ALERT_CERTIFICATE_UNKNOWN]`: the phone no longer knows
the computer's key.

KeepADB cannot see the list of paired computers or their last connection times; Android keeps
both to itself. KeepADB can only read the timeout value, and with the system permission it can
change it.

## Troubleshooting: endpoint shown but `adb connect` fails

1. On the phone, open **Developer options → “Wireless debugging” → “Pair device with pairing
   code”**.
2. On the computer, run `adb pair <ip>:<pairing-port>` with the values shown there and enter
   the code.
3. Run `adb connect <ip>:<port>` with the endpoint KeepADB shows.

The same steps are in KeepADB under **Connect a computer**. That dialog names the current
timeout ("Android forgets a paired computer after 7 days without a connection"); while the
timeout is on, a one-time hint below the endpoint on the home screen says the same and opens the
dialog. Closing the hint with its X hides it for good.

A computer that connects at least once within the timeout keeps its pairing: every successful
connection resets its clock.

## Keeping pairings without a time limit (opt-in)

**Settings → Computer pairings** shows the current value at all times ("Android forgets a
paired computer after 7 days without a connection", a custom value in days, hours or minutes,
"Paired computers never expire", or "Android does not report the time limit on this phone" when
the value cannot be read) and offers the switch **Keep pairings without a time limit**. It does
what Android's own developer option "Disable adb authorization timeout" does: it writes `0`.

- **Off by default.** KeepADB never turns it on by itself: not after an update, a restore, a
  reboot or a profile switch. Profiles do not include it.
- **Every time you turn it on**, a risk dialog asks for two acknowledgments (see below) and
  offers a button to the developer options, where the revocation lives. No confirmation is
  remembered.
- **Turning it off** puts back the value KeepADB replaced; if there is none (for example, the
  timeout was turned off in the developer options), Android's default of 7 days. If the value
  was changed outside KeepADB in the meantime, that value stays and nothing is written.
- KeepADB writes `0` only after it has stored the value it replaces; if that fails, the timeout
  stays as it is.
- An unreadable value is never shown as 7 days: Settings says Android does not report it, and the
  connect-help note and the endpoint hint stay hidden.
- **The system value is the only truth**, as for Wifi-ADB itself. If the value changes outside
  KeepADB (developer options, `adb shell settings put global adb_allowed_connection_time ...`),
  the switch follows the system and KeepADB forgets the value it remembered, without writing
  anything. Limit: Android does not say who wrote a value, so if an outside change turns the
  timeout on and off again before KeepADB sees the intermediate value, KeepADB still treats the
  `0` as its own; switching off then restores the value KeepADB remembered instead of 7 days. It
  always restores a time limit, never `0`.
- Without the system permission the switch is disabled; the state line still shows the value.
- Settings live only in the app's Settings page; there is no Quick Settings, widget, shortcut or
  automation entry point, so nothing can turn it on from the lock screen.

### The security trade-off

With the timeout off, **every computer that was ever paired or allowed over USB keeps full ADB
access** to the phone: it can install apps, read app data and record the screen. That includes
computers that were lost, stolen, sold, given away or shared. Combined with Keep-Alive, Force
mode or the fixed TCP port, that access stays open indefinitely.

The only way to take it back is **Developer options → Revoke USB debugging authorizations**,
which removes every paired and allowed computer at once (Wi-Fi and USB). Pair again afterwards
the computers you still use.

Turn it on only if you know every computer that was ever paired with the phone.

### Warning

While the timeout is off, whoever turned it off, the home screen shows the "less secure" warning
card with the reason **Paired computers never expire**. Like the other reasons on that card it can
be closed (it returns when the timeout is turned off again) and muted under Settings → Other →
Muted warnings. Its action opens Settings → Computer pairings.

## The kept key for “Reset App” (#1268)

Android does not let an app give up `WRITE_SECURE_SETTINGS` or its battery exemption by itself.
Only an ADB connection can take them back. For “Reset App” to do that, KeepADB needs a pairing with
the phone it runs on.

### Keeping the key (opt-in)

When you grant access on the phone, the box **Keep the pairing key for a later reset** decides what
happens to the pairing key:

- **Unticked (default):** KeepADB discards the key right after the grant. A later reset asks you to
  pair once more.
- **Ticked:** the key stays in the Android Keystore of this phone. A later reset needs no pairing
  code. Android lists it under paired devices as **KeepADB-reset**; do not remove that entry while
  you want to use the key.

The kept key gives full ADB access to this phone. KeepADB uses it only for “Reset App”, shows it as
a “less secure” warning on the home screen (closable, and mutable like the others) and lists it
with its fingerprint under **Settings → Computer pairings**, where **Delete stored key** removes
it. Deleting the key does not remove Android's entry “KeepADB-reset”; remove that one in the
developer options. Without the key it is of no use to anyone.

### It expires after 7 days, unless you change that

**Android's timeout applies to this key too.** If it is not used for 7 days (the default), Android
forgets it. Since KeepADB only uses it for a reset, that is the normal case. A reset then says that
Android no longer accepts the key and offers to pair again. Nothing is deleted before that.

To keep the key usable for longer, turn on
[Keep pairings without a time limit](#keeping-pairings-without-a-time-limit-opt-in). KeepADB points
this out after the grant and next to the stored key, and offers a button to the same risk dialog.
**That setting is not limited to KeepADB's key: every computer that was ever paired or allowed
keeps full access, permanently.** If you do not want that, leave the timeout on and pair again when
you reset.

### What “Reset App” does

The dialog lists what is still active and lets you choose what to take back:

| Item | Preselected |
|---|---|
| System permission (`WRITE_SECURE_SETTINGS`) | yes, if granted |
| Exemption from battery optimization | yes, if active |
| Switch Wifi-ADB off afterwards | only if Wifi-ADB was off before |

Then it depends on how you granted access:

- **With a kept key:** KeepADB turns Wifi-ADB on if necessary, takes the ticked items back, checks
  the result and only then deletes its data. If KeepADB turned Wifi-ADB on for the reset,
  it must switch it back off before deleting data, even if the box is unchecked.
- **Without a kept key** (discarded, expired, or access granted over USB with the
  [setup page](https://keepadb.roteson.de/setup) or `adb`): **Pair and reset** pairs once with a code,
  as in the setup. That key is discarded afterwards. The computer you used for the grant has its
  own key, which KeepADB cannot use.
- **App data only:** deletes the data and leaves the access in place. The
  [README](../README.md#install-and-first-start) has the command to take it back from a computer.

If anything fails or you cancel, **KeepADB deletes nothing**. After a failure it names the cause and
what is still active, and offers the same choices again; after a cancel it does so if something was
already taken back. Those items stay taken back. If the reset had already switched Wifi-ADB off,
it does not switch it on again, but Keep-Alive may do so later if it is enabled. If you switched Wifi-ADB on in Android's settings to
pair for the reset, it stays on; switch it off in KeepADB or there.

Location, notifications and the other runtime permissions are not in the list because Android takes
them back with the app data anyway. The entries under paired devices are Android's; remove
“KeepADB-reset” or “KeepADB” there after the reset.

A [fixed TCP port](fixed-port.md) that may be open is closed by every “Reset App” right before the
deletion (#1293), because it survives both `adb_wifi_enabled=0` and clearing the app data. If that
fails, KeepADB deletes nothing until you confirm it.

## Stored data

- `pairing_timeout_previous`: the value KeepADB replaced with `0`, present only while KeepADB's
  own `0` is in place. Bookkeeping, not a setting.
- `pairing_hint_dismissed`: the endpoint hint was closed.
- `reset_key_fingerprint`: the public fingerprint of the key kept for “Reset App”, present only
  while there is one (#1268). The key itself is only in the Android Keystore.

None of these keys, nor the system value, is part of the [settings backup](settings-backup.md); an
import never changes the timeout.

## Diagnostics

The diagnostics journal records `pairing_timeout` events: `user off` / `user on` (with the
restored value in milliseconds), their `_failed` forms, and `external changed` when KeepADB
dropped its remembered value after an outside change. They name no keys and no computers.
