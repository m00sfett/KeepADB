# Fixed TCP port (advanced, opt-in)

Since 1.17.0 (beta-tested as 1.16.x, #1069), KeepADB can switch `adbd` to a fixed TCP port (default 5555,
configurable from 1024 to 65535) in addition to Wifi-ADB. This helps scripts and VPN setups
where mDNS does not reach the computer and the changing port of “Wireless debugging” cannot be
found. It is off by default. A user who never turns it on sees no change and has no ADB key
stored on the phone.

## What it trades away

- **Unencrypted TCP instead of TLS 1.3.** Wifi-ADB normally runs over TLS 1.3 after Android's
  pairing. The fixed port is classic ADB over plain TCP on every interface of the phone. The ADB
  key still stops strangers from sending commands, but anyone on the same network can read the
  traffic. Use it only on networks you trust; by default it is opened only in trusted Wi-Fi
  networks, and “All Wi-Fi networks” needs its own confirmation. Open Wi-Fi and captive portals
  never allow it. On Android 12 and later a phone can be connected to two Wi-Fi networks at once
  (STA/STA); then every connection must have known password protection and no captive portal,
  otherwise the port stays closed or is closed, trusted access points included (#1257). The
  second connection is not checked against the trusted networks, because Android does not show
  KeepADB its access point.
- **Other apps on the phone can take the port.** Plain ADB does not prove who listens on a port,
  and any app may listen on ports from 1024 upward (#1171). KeepADB sends `tcpip:` and, while
  Wifi-ADB is on, `usb:` only over Wifi-ADB's TLS connection, and it never signs `adbd`'s login
  challenge to check an activation, so such an app cannot borrow KeepADB's key. If another app
  takes the port while `adbd` restarts, KeepADB can still show the port as active, and a computer
  that connects then talks to that app and signs its challenge with the computer's own key.
  Install only apps you trust while the fixed port is in use; details in
  [SECURITY.md](../SECURITY.md#fixed-tcp-port-and-other-apps-on-the-phone-1171).
- **A persistent, dedicated key.** Opening the port needs an ADB key that Android has paired.
  KeepADB creates a separate RSA-2048 key in the Android Keystore for this feature only. The key
  for the one-time self-pairing setup stays separate: it is discarded right after use unless the
  user chose to keep it for “Reset App” (#1268), and even then the two keys are never shared. The
  fixed-port key is never part of the settings backup and is excluded from Android backup and
  device transfer. “Delete key & disable” closes the port (best effort), deletes the key and turns
  the feature off; also remove the entry “KeepADB-fixed-port” under paired devices in the
  developer options.
- **Android ends the pairing after 7 days without a reconnect** (the default; the developer
  options or Settings → Computer pairings can change it, see
  [computer pairings](computer-pairings.md)). The port can then no longer be opened or closed by KeepADB, and the app
  asks you to pair again.

## How it behaves

- The port opens only on your action, while the phone is unlocked and Wifi-ADB is on. After a
  reboot it stays closed until you activate it again.
- Pairing saves the key and requests activation. Tap the pairing notification to check the
  result. If Android hid the Wi-Fi identity while you entered the code in another app, the
  network check can fail even on a trusted network. With KeepADB open, tap **Activate** to
  retry. You do not need to pair again. Opening the notification alone never retries activation.
- Since 1.17.0 (beta-tested as 1.16.x) a [profile switch](profile-switches.md) can include the fixed port. It needs the
  global confirmation and the pairing here, plus a one-time confirmation per profile (typing the
  port number). The profile tile then requests the port through the same path as “Activate” and
  never asks itself; a new port or a removed global confirmation makes the profile confirmations
  invalid, and the settings backup never restores them.
- While the fixed port is active and verified, the home screen, the notification, the widgets,
  the “Connect a computer” dialog and the webhook show the fixed endpoint as primary, marked
  “TCP (unencrypted)”. Narrow places such as the Quick Settings tile and small widgets show the
  short marker “Port 5555 · TCP” and give screen readers the full label. The webhook adds it as separate fields
  ([webhook contract](webhook-register.md)).
- Whenever Wifi-ADB goes off, the timer ends, the phone leaves a network that allows the port,
  or you turn the feature off, KeepADB closes the port again. This includes switching off
  “Wireless debugging” in Android's settings: KeepADB's watch service notices the change and
  closes the port. Turning Wifi-ADB on again does not reopen it; tap “Activate” again.
- While Wifi-ADB is off, the card says so and “Activate” stays unavailable until Wifi-ADB is on.
- If something already answers on the port before activation, for example another app or a
  port that `adb tcpip` opened, KeepADB does not activate it and reports that the port did not
  answer and may be open. Close it or choose another port, then activate again.
- KeepADB closes the port over Wifi-ADB's TLS connection while Wifi-ADB is on. Only when it is
  off, or no TLS port can be reached, does it close the port through the port itself.
- If closing fails (for example because Android revoked the pairing), KeepADB does not retry on
  its own, since each attempt can raise Android's “Allow USB debugging?” dialog. It shows a
  warning notification and a home-screen card that cannot be closed while the port may be open: the port may stay open until the phone
  restarts.
- **Reset App (#1293):** if the port may be open, Reset App closes it right before it deletes the app
  data, also with “App data only” and after an earlier failed close. If that fails, nothing is
  deleted: the dialog names the port and the restart as the way to close it, and you decide whether
  to delete the data anyway. After that KeepADB has neither the key nor the state to close the port
  or to warn about it.

## Device caveats

- KeepADB first reaches `adbd` over the loopback address and falls back to the phone's own Wi-Fi
  address. Some manufacturers block one of these paths; see
  [manufacturer restrictions](oem-setup.md).
- Android 11, 12, and 12L forget “Always allow on this network” on every reboot, so activating the
  port after a reboot needs one tap on Android's dialog there. Android 13 and later are not
  affected.
- Dual Wi-Fi (STA/STA) refusal and teardown (#1257) are covered by unit tests and single-Wi-Fi
  probes, but have not yet been verified on a physical phone holding two concurrent Wi-Fi links.
  If you have STA/STA hardware and want to help verify it, see the
  [hardware verification thread](https://github.com/m00sfett/KeepADB/discussions/1372).
