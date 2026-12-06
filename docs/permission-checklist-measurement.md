# Permission checklist: command measurements (#1125)

Measured on 2026-12-06 for the optional items of the self-pairing run (#1123, #1126). Each
command was run as the `shell` user (uid 2000, the same identity a `shell:` stream of the
self-pairing connection gets) against the debug build `de.hohnepeople.keepadb.debug`. The state
was read back with `dumpsys package`, `appops get` and `cmd deviceidle whitelist`, which is what
`checkSelfPermission` and `isIgnoringBatteryOptimizations` report in the app.

Emulators (Google APIs images, x86_64): API 30 (Android 11), API 33 (Android 13), API 34
(Android 14), API 36 (Android 16). Physical device: CUBOT P60, Android 12 (API 31, build
`SP1A.210812.016`), over Wifi-ADB; the S20 is not used for this.

## Results

| Command | API 30 | API 33 | API 34 | API 36 | P60 (API 31) |
|---|---|---|---|---|---|
| `pm grant <pkg> android.permission.ACCESS_COARSE_LOCATION` | granted | granted | granted | granted | granted |
| `pm grant <pkg> android.permission.ACCESS_FINE_LOCATION` | granted | granted | granted | granted | granted |
| `pm grant <pkg> android.permission.ACCESS_BACKGROUND_LOCATION` (after COARSE+FINE) | granted | granted | granted | granted | granted |
| `cmd deviceidle whitelist +<pkg>` | listed as `user` | listed as `user` | listed as `user` | listed as `user` | listed as `user` |
| All four after `am force-stop` | kept | kept | kept | kept | kept |
| All four after a reboot | kept | kept | kept | kept | not measured |

All commands exit with status 0 and print nothing, except the whitelist command, which prints
`Added: <pkg>`. The P60 was not rebooted, because Wifi-ADB is off after a reboot and the
measurement connection would be lost.

## Findings that shape the implementation

- **Exit status 0 is no proof.** With an installation whose restricted permissions are not
  exempted (`pm install --restrict-permissions`, flag `APPLY_RESTRICTION`),
  `pm grant … ACCESS_BACKGROUND_LOCATION` exits 0 and prints nothing, but the permission stays
  denied on every measured API level and on the P60. A normal `adb install` marks it
  `RESTRICTION_INSTALLER_EXEMPT`, and the grant works. The app therefore reads the real state back
  after the run and shows the manual way when an item is missing. Whether a given installer (for
  example the F-Droid client) exempts the permission is a device question, not answered here.
- **FINE alone does not grant COARSE.** `checkSelfPermission(ACCESS_COARSE_LOCATION)` stays
  denied (the app op is set to `foreground`), on the emulators and on the P60. The location item
  sends both.
- **BACKGROUND alone has no effect.** It is reported as granted, but without foreground location
  both location app ops stay `ignore` (emulators and P60), so nothing can be read. The background
  item always sends COARSE and FINE first.
- **The battery exemption is written with a delay.** `DeviceIdleController` stores its user list
  a few seconds after the command. A reboot within those seconds lost the entry once on API 36;
  after 12 s it survived every reboot. For a real run this is not a concern (the user does not
  reboot seconds after setup), but a measurement must wait before rebooting.
- **API 30 reboots slowly** in the emulator; the first try ran into the measurement's time limit,
  a second run with a longer limit completed all checks.

## Not covered

- OEM variants other than the P60 (Xiaomi, OnePlus/OPPO, Samsung), which may refuse or reset
  these grants, and a reboot on a physical device.
- Android's own reminder for background location and its offer to revoke it, which appears only
  after days.
- Installs through an app store or package installer, see the restriction finding above.

## App hibernation and permission auto-reset (#1134)

Measured 2026-12-06 on the API 30, 31 and 33 emulators with the debug package. The unused
threshold and check interval were shortened to 60 s (`device_config`, namespaces `permissions` and
`app_hibernation`) and Android's check job was forced
(`cmd jobscheduler run -f com.google.android.permissioncontroller 2`).

| Case | API 30 | API 31 | API 33 |
|---|---|---|---|
| Nothing used past the threshold | location revoked | location revoked, app hibernated | location revoked, app hibernated |
| Activity older than the threshold, Quick Settings tile used shortly before the check | location revoked | kept | kept |
| Exemption set (Android's switch for unused apps off) | – | – | kept |

- From API 31 on, Android counts any component use (`lastTimeComponentUsed`), and the tile service
  is bound as soon as the Quick Settings panel shows it. API 30 only counts activity use, so a
  KeepADB used only through the tile, a widget or automation loses location after Android's
  threshold (about three months by default) and the network protection fails closed.
- `PackageManager.isAutoRevokeWhitelisted()` reads the exemption and
  `Intent.ACTION_AUTO_REVOKE_PERMISSIONS` opens its switch. The permissions page shows both (#1134).
- Not measured: widget-only and boot-only use, and physical devices.
