# Profile switches

KeepADB offers up to three profile switches (#1068, part a). Each one is an extra
Quick Settings tile that turns Wifi-ADB on with a set of KeepADB's own options, and off again.

## Setting one up

Settings → Profile switches, then pick a slot. A tile that is not set up yet opens the same screen
when tapped. The screen explains every option:

| Option | Choices | On "on" |
|---|---|---|
| Name | up to 30 characters | shown on the tile |
| Keep-Alive | Leave unchanged, Turn on, Turn off | the Keep-Alive setting is set |
| Timer | No timer, 15 min to 24 h (a new profile suggests 1 h) | Wifi-ADB is on for that time, then off |
| Force mode | Off, 1 hour to no end time | the force dialog opens with that duration |
| Webhook Sync | Leave unchanged, Turn on, Turn off | turning on needs a saved webhook URL |
| Fixed TCP port | off, on (since 1.17.0, beta-tested as 1.16.x) | the [fixed port](fixed-port.md) is requested as well |

Choosing "No timer" shows a warning: Wifi-ADB then stays on until it is turned off.

## Fixed TCP port option

- The option can be chosen only after the global risk confirmation (the three boxes) in
  Settings → Fixed TCP port and a paired fixed-port key. Until then it is disabled, with a hint and
  a button to that Settings card.
- Turning it on shows the approved fixed-port warning with the profile's name and asks you to type
  the port number. Save stores this confirmation for this profile; switching the profile on never
  asks again.
- The confirmation holds the port and the global confirmation it was given under. A new port, a
  removed global confirmation ("Delete key & disable"), a settings import (also for a confirmation
  not saved yet) or turning the option off makes it invalid, also after a new global confirmation; the screen then shows "Not confirmed for this profile" with
  a confirm button.
- Without a timer the screen shows an extra warning that the unencrypted port stays open until the
  profile or Wifi-ADB goes off. It can be closed and does not block Save.

"Add tile to Quick Settings" asks Android to add the tile (Android 13 and later). On Android 11
and 12, open Quick Settings, tap the edit (pencil) button and drag "Profile 1", "Profile 2" or
"Profile 3" into the active tiles.

## On and off

- **On:** a tap on an inactive profile turns Wifi-ADB on exactly like the main tile. With a timer,
  the switch-on is the timer's start. Only after the switch-on worked are Keep-Alive and Webhook
  Sync set; a profile without timer or force mode then ends a running timer or force mode. If the
  switch-on fails or is overtaken by another tap, nothing of the profile is applied.
- **Fixed TCP port:** after the switch-on the tile requests the port through the same user-action
  path as Settings ("Activate"): the watch service first, every condition of the fixed port, the
  last check right before `tcpip:`, which also checks that the profile's option and confirmation
  are still the same. The tile never asks for a confirmation. Without a valid profile
  confirmation, or while the port may not open (feature off, locked, network, Wifi-ADB), the profile
  stays on without the port and a short message says why. After a reboot it stays closed.
- **Force mode:** a profile never starts it by itself. After the switch-on, the force dialog opens
  with its warnings and the profile's duration preselected; only its confirm button starts it.
- **Off:** a tap on the active profile turns Wifi-ADB off. That also stops the timer and the force
  mode, and closes the fixed port like every Wifi-ADB off through KeepADB. Keep-Alive and Webhook Sync stay as they are; nothing is restored.
- **One active profile:** only the profile tapped last is active. It becomes inactive as soon as
  Wifi-ADB goes off by any path: another tile, the app, the timer's end, the network protection, or
  Android's own settings.

## Lock screen and network protection

- On a locked phone, turning a profile on asks for the unlock first, like the main tile (#586).
  Turning it off works at once. The fixed port additionally refuses to open while the phone is
  locked.
- A profile uses the same manual path as the main tile. It never changes the protection level or
  the trusted and blocked networks, and Keep-Alive re-enables Wifi-ADB only where the protection
  level allows. The protection settings are not a profile option, because no existing setting can
  change per tap without bypassing the trust model.
- The tile shows only the name and On/Off, never an address or port.

## Settings backup

Profiles are part of the [settings backup](settings-backup.md) (`profile_<1-3>_*` keys). They
hold no secret. The fixed-port option travels with them, its confirmation never: an import removes
it, so the option then needs a new confirmation in the profile screen. Names must follow the screen's rule (not empty, at most 30 characters), otherwise
the file is rejected. Which profile is active is run-time state: it is not exported, and an import
ends it. An import never turns anything on.
