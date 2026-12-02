# Historical measurement archive: trusted Wi-Fi networks

This archive preserves the complete, dated measurement notes from September 2026. It contains
interim results, later corrections, and conclusions that changed over the course of the
investigation. For the current behavior and the evaluation that is reliable today, see
[the network rules](../trusted-networks.md) and the
[measurement summary](../trusted-networks-measurement.md). The statements in the notes below are
historical measurement observations, not an additional product commitment.

---

# Trusted networks: measured Android identity limits (#492)

Before implementing #492, we measured reproducibly which network identity KeepADB actually receives
from Android. The basis is not assumptions from the documentation but values from the running
process.

## Setup

- Device: Samsung SM-G780G (Galaxy S20 FE), alias `s20`, Android 13 / SDK 33, no root.
- Build: debug APK from the issue head, package `de.hohnepeople.keepadb.debug`.
- Ground truth from the shell: `cmd wifi status` reported `SSID: "moosNET",
  BSSID: 2c:91:ab:0f:13:05`.
- Measuring instrument: a temporary log probe in `KeepADBNetworkIdentity.current()` that logs the
  raw SSID value, `displaySsid()`, the BSSID, `isKnown()`, and the caller, plus a temporary,
  exported `BroadcastReceiver` that triggers the same reading in the background process state.
  Both were pure measuring equipment and are **not part of the commit** — the matrix below is the
  result, not the tool.
- Control: Case A was measured again after the negative cases and again returned the real
  identity. The masking is therefore a genuine state change and not a stuck value.

## Matrix

| Case | App state | Location permission | Location services | Delivered SSID | Delivered BSSID | `isKnown()` |
|---|---|---|---|---|---|---|
| A | activity in foreground | FINE granted | on (`location_mode=3`) | `moosNET` | `2c:91:ab:0f:13:05` | `true` |
| B | no visible activity, **Keep-Alive foreground service running** (`isForeground=true`, type `connectedDevice`, same PID as the reading) | FINE granted | on | `<unknown ssid>` → `displaySsid()` = `null` | `02:00:00:00:00:00` | `false` |
| C | no visible activity, no foreground service | FINE granted | on | `<unknown ssid>` | `02:00:00:00:00:00` | `false` |
| D | activity in foreground | FINE revoked | on | `<unknown ssid>` | `02:00:00:00:00:00` | `false` |
| E | activity in foreground | FINE granted | **off** (`location_mode=0`) | `<unknown ssid>` | `02:00:00:00:00:00` | `false` |
| A2 | like A, measured after D/E | FINE granted | on | `moosNET` | `2c:91:ab:0f:13:05` | `true` |

## Reliable conclusions

> **Superseded by #606 (variant C2) and its re-measurement in #626.** The five conclusions below
> describe the state before #492/#606, when the foreground service held only the type
> `connectedDevice` and `ACCESS_BACKGROUND_LOCATION` was not under discussion. They remain correct
> as a historical measurement finding, but are **no longer authoritative** for the current C2 state
> — in particular, conclusion 2 ("A running foreground service does not replace the foreground")
> applies under C2 only to a limited extent: Addendum 3 shows that the *origin* of the service
> start (foreground vs. background record) is what matters, not the declared service type. For the
> current state, see "Addendum" (C1 spike), "Addendum 2" (C1/C2 comparison), and "Addendum 3"
> (#626, service record origin, API 34/35 regression #629, permanent background masking on API 33
> #630), as well as "Addendum 5" (emulator API matrix, API 30 to 36.1).

1. **Only the foreground delivers a usable identity.** Exactly one measured case (A/A2) yields a
   real SSID and BSSID: visible activity, FINE grant, active location services. If any of these is
   missing, the platform delivers placeholders.
2. **A running foreground service does not replace the foreground.** Case B is the decisive one:
   The service demonstrably ran (`isForeground=true`) in the same process in which the reading took
   place, and the identity was masked anyway. The service has the type `connectedDevice`, not
   `location`, and the app holds no `ACCESS_BACKGROUND_LOCATION` — this is an operating-system /
   permission boundary that no other app code path gets around.
3. **SSID and BSSID are masked together, never individually.** In all negative cases both fields
   are placeholders at the same time. This confirms the source-code analysis from #355
   empirically: On this device there is no state "BSSID hidden, SSID readable".
4. **This determines the actual scope of the SSID alternative.** It can save *nothing* in the
   background, because the SSID is missing there too. Its real benefit is solely that, in the
   foreground, one list entry covers several access points with the same name. On this network
   that is measurably real: `moosNET` is broadcast by two BSSIDs (`2c:91:ab:0f:13:05` on 5 GHz,
   `2c:91:ab:0f:13:04` on 2.4 GHz). Exactly this broader approval is the security trade-off.
5. **That is why the global restriction is opt-in and off by default.** With the restriction
   switched on, the trust check fails closed in the background, and the automatic Keep-Alive
   re-enable usually no longer takes effect there. This is a deliberate user decision, not a
   silent default. The remaining background capability comes solely from the connection-bound
   cache in `KeepADBTrustedNetwork` (#270/#354) and holds only as long as the service callback
   invalidates every connection change.

## Measurement gaps

- **A real AP/mesh switch was not measured.** The test network does have two BSSIDs under one SSID
  (see above), but a band switch cannot be forced remotely, and a second physical access point was
  not available. A switch would also have cut the Wifi-ADB connection through which the
  measurements were taken. Not simulated, but noted here as an open gap.
- **Only one platform.** All values come from Android 13 on the S20. An OEM Wi-Fi stack that
  separates the two permission checks would locally invalidate conclusion 3; this is precisely why
  the defensive fallback in `KeepADBTrustedNetwork` remains in place.

## Addendum (#606, 2026-09-27): measurement spike with `ACCESS_BACKGROUND_LOCATION` (C1)

Before the product decision on #606 (direction C, background location), we measured on a throwaway
branch (`spike/606-background-location-measurement`, not merged) whether
`ACCESS_BACKGROUND_LOCATION` actually lifts the masking documented in cases B/C above.
Setup: the same log probe in `KeepADBNetworkIdentity.current()` as above, plus a temporary exported
`BroadcastReceiver` (`Spike606ProbeReceiver`) that triggers the reading, independent of the app
state, via `adb shell am broadcast -a de.hohnepeople.keepadb.SPIKE606_PROBE`. Permission granted
via `pm grant … android.permission.ACCESS_BACKGROUND_LOCATION`, service type unchanged
`connectedDevice`. Ground truth: `moosNET`, `2c:91:ab:0f:13:05` (5 GHz) or `2c:91:ab:0f:13:04`
(2.4 GHz, reconnected after reboot).

| Case | App/device state | Delivered SSID | Delivered BSSID | `isKnown()` |
|---|---|---|---|---|
| C1-B | foreground service running, no visible activity | `moosNET` | `2c:91:ab:0f:13:05` | `true` |
| C1-C | no service running, app fully in the background | `moosNET` | `2c:91:ab:0f:13:05` | `true` |
| C1-Reboot | real reboot, app **never opened**, service started automatically by `BootReceiver`, screen locked | `moosNET` | `2c:91:ab:0f:13:04` | `true` |

**Result: unambiguously positive in all three critical cases.** With `ACCESS_BACKGROUND_LOCATION`
granted, `WifiManager#getConnectionInfo()` delivers the real identity in exactly the states that
cases B/C above had masked — even after a complete reboot without any app interaction. This lifts
the platform boundary described in conclusion 2 above, provided the permission is granted.

**Side finding (boot timing, not a #606 error):** After a real reboot, Android delivers
`BOOT_COMPLETED` to apps that are not direct-boot-aware only **after the first unlock** of the
device (FBE/credential-encrypted storage). Before the first unlock, the foreground service
therefore stays off, independent of #606 — this affects the existing `BootReceiver` mechanism as a
whole, not just the background-location question, and is noted here only as a side observation, not
investigated further.

## Addendum 2 (#606, 2026-09-27): complete measurement series C1, C2, and control

In the further course of #606, the complete comparison matrix between C1
(`ACCESS_BACKGROUND_LOCATION`), C2 (`foregroundServiceType="connectedDevice|location"` with
while-in-use `ACCESS_FINE_LOCATION`), and the control (`connectedDevice` with
`ACCESS_FINE_LOCATION`) was measured on the Samsung Galaxy S20 FE (Android 13 / API 33) over USB:

| Variant | Case | Display | FGS | Grant | Delivered SSID | Identified (`isKnown()`) | Trust result |
|---|---|---|---|---|---|---|---|
| **C1** (`connectedDevice` + background grant) | `fg_act` | On | Yes | FINE + BACKGROUND | `moosNET` | `true` | `trusted` |
| | `bg_fg` | On (Home) | Yes | FINE + BACKGROUND | `moosNET` | `true` | `trusted` |
| | `bg_no_act`† | On (Home) | Yes† | FINE + BACKGROUND | `moosNET` | `true` | `trusted` |
| | `wifi_reconnect` | On (Home) | Yes | FINE + BACKGROUND | `moosNET` | `true` | `untrusted`‡ |
| | `display_off` | Off | Yes | FINE + BACKGROUND | `moosNET` | `true` | `untrusted`‡ |
| **C2** (`connectedDevice\|location` + while-in-use) | `fg_act` | On | Yes | FINE only | `moosNET` | `true` | `untrusted`‡ |
| | `bg_fg` | On (Home) | Yes | FINE only | `moosNET` | `true` | `untrusted`‡ |
| | `bg_no_act`† | On (Home) | Yes† | FINE only | `moosNET` | `true` | `untrusted`‡ |
| | `wifi_reconnect` | On (Home) | Yes | FINE only | `moosNET` | `true` | `untrusted`‡ |
| | `display_off` | Off | Yes | FINE only | `moosNET` | `true` | `untrusted`‡ |
| **Control** (`connectedDevice` + while-in-use) | `fg_act` | On | Yes | FINE only | `moosNET` | `true` | `untrusted`‡ |
| | `bg_fg` | On (Home) | Yes | FINE only | `moosNET` | `true` | `untrusted`‡ |
| | `bg_no_act`† | On (Home) | Yes† | FINE only | `<unknown ssid>` | `false` | `identity_unavailable` |
| | `wifi_reconnect` | On (Home) | Yes | FINE only | `<unknown ssid>` | `false` | `identity_unavailable` |
| | `display_off` | Off | Yes | FINE only | `<unknown ssid>` | `false` | `identity_unavailable` |

*†Note on `bg_no_act`:* The test intent was originally `bg_no_fgs` (background **without** a
running foreground service, app fully terminated). However, `am stopservice` does not terminate an
unexported FGS without root; the service demonstrably kept running in all `bg_no_act` runs
("FGS" column = `Yes`). The case therefore covers only "background, no visible activity, service
running", not "background without a service" — which does not distinguish it from `bg_fg`.

*‡Correction (audit #624/#627):* The rows marked `untrusted` were wrongly entered as `trusted` in
the original documentation. In fact, in these runs the current access point was not listed in the
allowlist, so `isCurrentNetworkTrusted()` correctly returned `false` even though the identity was
resolved successfully (`isKnown()=true`). What is therefore documented is exclusively
**`identity_known`** (the SSID/BSSID resolution works in these states) — not the **positive trust
outcome** itself. The only positive trust case with a listed AP under C2 that was actually
documented in this measurement series is case 5 in Addendum 3 below. Within C1, `fg_act`,
`bg_fg`, and `bg_no_act` were measured with a listed AP (there `trusted` is correct);
`wifi_reconnect` and `display_off` ran after a reconnect to an AP that was not listed at the time
of measurement. The same applies to the control `fg_act`/`bg_fg` (AP `…13:05`, not listed); the
masked control rows appear in the raw data as `identity_unavailable`.

### Binding product decision (#606)

*Clarification (#626, see Addendum 3 below):* Point 1 held for all cases measured here in which the
service record originated in the foreground. Addendum 3 shows that a service record created purely
in the background (boot, process restart of such a record, app update — in each case until the app
is next opened) does *not* lift the masking — permanently on API 33 (#630), and on API 34+ Android
even terminates the service in that case (#629). The decision for C2 remains correct, but the claim
of "complete lifting" holds only conditionally on a foreground origin.

KeepADB implements **variant C2** as binding:

1. **Complete lifting of the masking during Keep-Alive operation:** With a running FGS, C2
   delivers the same reliable real BSSID/SSID values as C1 – including on reconnects and with the
   display off.
2. **Minimal privacy impact & no background-location grant required by default:** No aggressive
   `ACCESS_BACKGROUND_LOCATION` (“Immer zulassen” (“Allow all the time”)) is needed. The normal
   while-in-use permission `ACCESS_FINE_LOCATION` (“Beim Verwenden der App” (“While using the
   app”)) is entirely sufficient for Android's classification of the FGS with service type
   `location`. *State before #616 (2026-09-27):* This statement describes the default case
   without the background-start problem. Since #616, KeepADB additionally offers
   `ACCESS_BACKGROUND_LOCATION` as an **optional** opt-in, because #626/#629/#630 show that a
   service record started purely in the background stays permanently masked without this grant
   (see point 4 below and Addendum 4). The grant remains not a prerequisite for normal operation,
   but a deliberate user decision for the background-start case.
3. **Optimal UX:** No confusing dialogs or detours through system settings (“Allow all the
   time”); fully compatible with the guidelines of F-Droid and Google Play.
4. **Defensive fallback:** The service type `location` is requested dynamically in
   `startForeground()` only if `ACCESS_FINE_LOCATION` is actually granted. This prevents
   `SecurityException`s on Android 14+ (API 34+) from the outset only in the default mode
   `all_wifi` without an allowlist (no FINE grant, hence no `location` type in the request). With
   a FINE grant and a background start, `startForeground()` still throws the exception (see
   Addendum 3, case 6); since #629, `onStartCommand()` catches it and instead promotes once with
   `connectedDevice` alone rather than terminating the service — the identity stays masked
   in that case until a later, foreground-triggered start promotes the service again with
   `location` (#630). In practice, the #616 opt-in (`ACCESS_BACKGROUND_LOCATION`) lifts this
   masking without such a restart being necessary (Addendum 4).

## Addendum 3 (#626, 2026-09-28): C2 measurement gaps boot, sticky restart, background `sync()`, runtime grant, API 34/35

Measured on the throwaway branch `test/626-c2-measurement-gaps` (not merged). The basis is
`origin/master` with versionName 1.8.61 / versionCode 158, i.e. the C2 state from #606/#617:
`connectedDevice|location`, the type `location` is requested only with `ACCESS_FINE_LOCATION`
granted. Package `de.hohnepeople.keepadb.debug`.

**Measuring tool (on the branch only):** The log probe `Probe626Receiver` (tag `C626`) writes
SSID, BSSID, `isKnown()`, FINE status, trust mode, `isCurrentNetworkTrusted()`,
`getBlockReason()`, the requested FGS type, and `Service#getForegroundServiceType()`. It runs in
`onStartCommand` directly after `startForeground`, on every heartbeat, and when triggered via
`am broadcast`. A failure of `startForeground` is logged with a stack trace.
Additional actions: `SYNC626` calls `KeepADBService.sync()` in the receiver, `SYNCDELAY626`
calls it 20 s after the receiver in-process without a broadcast context, `MODE626` sets
trust mode, allowlist BSSID, and Keep-Alive.
**Additional system view** (independent of the app): `dumpsys activity processes` →
`curCapability`. The `L` in the first position is the process's location capability, i.e.
while-in-use. `dumpsys activity services` provides `allowWhileInUsePermissionInFgs` and
`allowStartForeground` of the ServiceRecord.

Trust configuration for all trust statements: mode `allowlist`, **current AP listed**
(S20: `0c:72:74:a4:69:00`, emulator: `00:13:10:85:fe:01`). `IDENTITY_UNAVAILABLE` therefore always
means: The access point would be trusted, the app just cannot see it.

### Measurement: Samsung Galaxy S20 FE (SM-G780G), Android 13 / API 33

| No. | Case | Origin of the ServiceRecord | FGS type requested/active | `curCapability` | `allowWhileInUse…` | Identity | Trust |
|---|---|---|---|---|---|---|---|
| A | fresh install → `MY_PACKAGE_REPLACED` → `BootReceiver` starts service (background), reproduced 2× | background (`SYSTEM_ALLOW_LISTED`) | 24/24 | `---N` | `false` | masked (`<unknown ssid>`, `02:00:…`) | `untrusted` / `IDENTITY_UNAVAILABLE` |
| 1 | **Real reboot**, Keep-Alive on, first unlock done manually by the user, then no app interaction | background, but `ACTIVITY_STARTER` (process was bound by SystemUI via the KeepADB QS tile, `uidState: BFGS`) | 24/24 | `L--N` | `true` | `moosNET` / `0c:72:74:a4:69:00` | `trusted`, auto re-enable `success` |
| 2a | Process death of a service started **from the background** (`am crash`) → START_STICKY restart after 1000 ms | background, inherited from the old record | 24/24 | `---N` | `false` | masked | `untrusted` / `IDENTITY_UNAVAILABLE` |
| 2b | Process death of a service started **from the foreground** (revoke FINE and immediately grant it again; process dies, the record stays) → START_STICKY restart | foreground (`PROC_STATE_TOP`), inherited from the old record | 24/24 | `L--N` | `true` | real | `trusted` |
| 3a | `MainActivity` in the foreground, `onResume` → `sync()` | foreground | 24/24 | `LCMN` | `true` | real | `trusted` |
| 3b | then HOME, no further call | foreground | 24/24 | `L--N` | `true` | real | `trusted` |
| 3c | then `sync()` from the background (receiver) | foreground | 24/24 | `L--N` | `true` | real | `trusted` |
| 3d | background record (case A), then in-process `sync()` without a broadcast context (`SYNCDELAY626`) | background | 24/24 | `---N` | `false` | masked | `untrusted` |
| 3e | background record, `sync()` in the receiver of a shell broadcast | background | 24/24 | `---N` | `false` | masked | `untrusted` |
| 3f | automatic re-enable after reconnect (case 5) triggers `sync()` → `onStartCommand` via the surface refresher | foreground equivalent from case 1 | 24/24 | `L--N` | `true` | real | `trusted` |
| 4a | FINE revoked (process dies, sticky restart) | foreground record | 16/16 | `---N` | – | masked | `IDENTITY_UNAVAILABLE` |
| 4b | FINE granted at runtime, service running, no new `onStartCommand` | unchanged | 16/16 | `---N` | – | **masked** | `IDENTITY_UNAVAILABLE` |
| 4c | then `sync()` from the background → `onStartCommand` requests 24 | foreground record | 24/24 | `L--N` | `true` | real | `trusted` |
| 4'a–c | like 4a–4c, but record from the background (fresh install) | background | 16 → 24 | `---N` throughout | `false` | masked, even after `sync()` | `IDENTITY_UNAVAILABLE` |
| 5 | **Positive trust case:** display off (`mWakefulness=Dozing`), Wi-Fi off/on, reconnect to the listed AP | record from case 1 (`allowWhileInUse=true`) | 24/24 | `L--N` | `true` | `moosNET` / `0c:72:74:a4:69:00` | `trusted`, `Auto-enabling Wireless Debugging (Wi-Fi connected)`, `recovery_attempt … success`, `adb_wifi_enabled=1` |

Raw data excerpts (S20):

```
# A (background start after package update)
C626: probe caller=onStartCommand startId=1 … ssid=<unknown ssid> bssid=02:00:00:00:00:00 known=false fine=true mode=allowlist trusted=false block=IDENTITY_UNAVAILABLE requestedType=24 actualType=24
curCapability=---N ; allowWhileInUsePermissionInFgs=false ; allowStartForeground=SYSTEM_ALLOW_LISTED
# 1 (reboot, BOOT_COMPLETED only at 20:28:10 after manual unlock)
KeepADBDiag: event=boot_completed … keepAlive=true ; event=boot_recovery … success
C626: probe caller=onStartCommand startId=1 … ssid="moosNET" bssid=0c:72:74:a4:69:00 known=true … trusted=true block=NONE requestedType=24 actualType=24
allowWhileInUsePermissionInFgs=true ; allowStartForeground=ACTIVITY_STARTER ; uidState: BFGS
# 2a
ActivityManager: Scheduling restart of crashed service …KeepADBService in 1000ms for start-requested
C626: probe caller=onStartCommand startId=4 … known=false … block=IDENTITY_UNAVAILABLE requestedType=24 actualType=24 ; curCapability=---N
# 4b → 4c
C626: probe caller=broadcast … known=false fine=true … requestedType=16 actualType=16      (after pm grant)
C626: probe caller=onStartCommand startId=4 … known=true fine=true … trusted=true requestedType=24 actualType=24
# 5
KeepADBService: NetworkCallback: Wi-Fi network available
KeepADBService: Auto-enabling Wireless Debugging (Wi-Fi connected)
KeepADBDiag: event=recovery_attempt … outcome=success detail=intentId=2 desired=true actual=true writeAccepted=true
C626: probe caller=onStartCommand startId=3 … ssid="moosNET" bssid=0c:72:74:a4:69:00 known=true … trusted=true
```

### Measurement: Android emulator (`sdk_gphone64_x86_64`), API 34 (`UE1A.230829.050`) and API 35 (`AE3A.240806.043`)

Same configuration: FINE granted, allowlist with the current AP, Keep-Alive on, package exempted
from battery optimization via `dumpsys deviceidle whitelist`. Without this exemption, Android
already rejects the background start earlier with `ForegroundServiceStartNotAllowedException`
(`code:DENIED`); this applies independent of C2.

| Case | API 34 | API 35 |
|---|---|---|
| 6a: background start (receiver → `sync()` → `startForegroundService`) | `startForeground` throws `SecurityException: Starting FGS with type location … the app must be in the eligible state/exemptions to access the foreground only permission`. `failForegroundStart()` terminates the service (`foreground_promotion_failed`, `onDestroy`), 0 ServiceRecords | identical |
| 6b: real reboot → `BootReceiver` | identical: `boot_recovery … success`, then `SecurityException` in `onStartCommand`, service stopped, **Keep-Alive dead after reboot** | identical |
| 6c: start from the foreground (`MainActivity`), HOME, then `sync()` from the background | running, `curCapability=L--NFU`, identity real, `trusted`; the repeated `startForeground` does not throw | running, `L--NFUA`, real, `trusted` |
| 6d: process death of a foreground-started service, sticky restart | keeps running, identity real, `trusted` (record origin `PROC_STATE_TOP` is preserved) | not measured separately (see assumptions) |
| Control: FINE not granted, background start | – | service runs with type 16 (`connectedDevice`), no exception; the dynamic fallback from #606 applies only here |

Raw data excerpt (API 34, reboot):

```
KeepADBDiag: sdk=34 event=boot_completed … keepAlive=true
ActivityManager: Background started FGS: Allowed [… code:SYSTEM_ALLOW_LISTED …]
ActivityManager: Foreground service started from background can not have location/camera/microphone access: service de.hohnepeople.keepadb.debug/de.hohnepeople.keepadb.KeepADBService
C626: startForeground failed startId=1 flags=0
C626: java.lang.SecurityException: Starting FGS with type location … targetSDK=35 requires permissions: … [android.permission.FOREGROUND_SERVICE_LOCATION] any of … [ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION] and the app must be in the eligible state/exemptions to access the foreground only permission
KeepADBDiag: event=service_start_command … outcome=stopped detail=foreground_promotion_failed cleanupRequested=true
KeepADBDiag: event=service_destroy …
```

### Reliable conclusions (measurement)

1. **What matters is the origin of the ServiceRecord, not the requested type.** Under C2, Android
   reports `actualType=24` (location active) in all S20 cases. Location access (`curCapability`
   with `L`) and thus a readable identity nevertheless exist only if the record was created with
   `allowWhileInUsePermissionInFgs=true`: start from the foreground or with a system exemption
   such as `ACTIVITY_STARTER`.
2. **`sync()` from the background does not downgrade (3c, 3f) and does not upgrade (3d, 3e).** The
   repeated `startForeground` adopts the status of the existing record.
3. **A START_STICKY restart inherits the record status (2a/2b).** After a process death, a
   foreground record stays readable, a background record stays masked.
4. **A runtime grant takes effect only at the next `onStartCommand` (4b → 4c), and only with a
   foreground record.** With a background record, the identity stays masked afterwards too (4').
   The code analysis from #624 is thereby confirmed and made more precise.
5. **Positive end-to-end trust under C2 is documented (5):** display off, reconnect, `trusted`,
   automatic re-enable successful. The prerequisite is a record with while-in-use.
6. **API 34/35: A background start with a FINE grant terminates the Keep-Alive service.** This
   applies to boot and to every background start without a running foreground record. The
   statement in the #606 decision (point 4) that the dynamic fallback prevents `SecurityException`s
   on API 34+ is true only for the case *without* a FINE grant. With a FINE grant, the error is
   reproducible.

### Assumptions and unmeasured variants (no measurement)

- **Case 1 without a QS tile was not measured.** During the S20 reboot, the debug tile was set up.
  As a result, the process was bound by SystemUI and received `ACTIVITY_STARTER`. A reboot without
  the tile would have required removing the tile and another manual unlock by the user. Neither
  was planned for this run: The tile stays on the device, and the unlock cannot be remote-controlled.
  **Assumption** based on case A (same `BootReceiver` path, background start without tile binding →
  `---N`): Without the tile or another system exemption, the identity after boot is masked on
  API 33. The exemption via the tile is a Samsung/SystemUI side effect and not a guaranteed
  platform behavior.
- **Before the first unlock**, neither `BOOT_COMPLETED` reached the app nor was USB-ADB
  established. The measurement therefore begins at the earliest after the unlock, as already
  described in Addendum 1.
- **Tile click and widget as `sync()` triggers were not measured directly.** `cmd statusbar
  click-tile` remained ineffective on One UI 5 (no app log, `adb_wifi_enabled` unchanged), and the
  widget receiver is not exported. As a substitute, we measured the same
  `KeepADBService.sync()` path from the background (3c–3e) and the real automatic re-enable path
  (3f). **Assumption:** Tile and widget behave like 3c/3d. For the tile, the SystemUI binding
  could additionally grant while-in-use as in case 1; this is unmeasured.
- **`am kill`** does not terminate a running FGS process (PID unchanged), and `run-as … kill`
  failed because of Samsung's PID namespace. Process death was therefore triggered via `am crash`
  (2a) and by revoking and immediately re-granting FINE (2b). A second `am crash` within a short
  time triggered Samsung's dialog “wird wiederholt beendet” (“keeps stopping”). “Close app”
  terminated the process there **without** a service restart; this run does not count as a
  sticky sample.
- **API 35, case 6d** (sticky restart of a foreground-started service) was not measured
  separately. **Assumption:** same as API 34, because 6a–6c were identical on both versions.
- **Emulator Wi-Fi** is virtual (`AndroidWifi`). Statements about identity masking on API 34/35
  apply to the AOSP platform logic, not to OEM Wi-Fi stacks.

## Addendum 4 (#629/#630, 2026-09-28): SecurityException fallback and the #616 counter-test with `ACCESS_BACKGROUND_LOCATION`

Measured on `fix/629-630-background-start-fgs`, versionName 1.8.64 / versionCode 161. Two separate
pieces of evidence were planned: the #629 fix on an API 34/35 emulator and the #630 workaround
counter-test on the S20 (API 33, physical, `android-target s20`). Both pieces of evidence are now
complete; the emulator evidence was made up during the independent review of this commit (see
below), no longer in the original implementation session.

### #629: `startForeground()` fallback to `connectedDevice` on `SecurityException`

`KeepADBService.onStartCommand()` now catches the `SecurityException` from cases 6a/6b and
promotes again with the type reduced by `FOREGROUND_SERVICE_TYPE_LOCATION`, instead of terminating
the service via `failForegroundStart()` (user decision 2026-09-28 on #629).

**Emulator evidence (made up in the review, 2026-09-28, `KeepADB_API34`, API 34, build 1.8.64/161,
package `de.hohnepeople.keepadb.debug`):** Starting situation without the detour via a real fresh
install described in cases 6a/6b — the background start was produced by a real, warm `adb reboot`
of the AVD after the app had first been opened once in the foreground (to leave Android's
"stopped state", which otherwise denies a freshly installed/force-stopped app every broadcast
delivery including `BOOT_COMPLETED`). Preparation: `pm grant … ACCESS_FINE_LOCATION` set,
`keep_alive_enabled=true` stored in the SharedPreferences, app opened once via `am start` (sets
`stopped=false`, and in doing so promotes successfully with `location` itself, see the
counter-test below), then `adb reboot`.

Result after the reboot — `dumpsys activity services de.hohnepeople.keepadb.debug` shows a live
`ServiceRecord` (`isForeground=true`, `types=00000010` = `connectedDevice` alone,
`mAllowWhileInUsePermissionInFgsReason=DENIED`, as expected from #630); logcat confirms exactly the
new path:

```
ActivityManager: Foreground service started from background can not have location/camera/microphone access: service de.hohnepeople.keepadb.debug/de.hohnepeople.keepadb.KeepADBService
KeepADBService: startForeground denied type=location from background; retrying with connectedDevice only (#629)
KeepADBService: java.lang.SecurityException: Starting FGS with type location … targetSDK=35 requires permissions: … and the app must be in the eligible state/exemptions to access the foreground only permission
KeepADBDiag: event=service_start_command source=lifecycle outcome=retrying detail=foreground_promotion_denied_location fallbackType=16
KeepADBDiag: event=service_start_command source=lifecycle outcome=ready detail=foreground=true
```

No `outcome=failed`/`foreground_promotion_failed` in the entire process session; the service then
kept running normally (heartbeat, `NetworkCallback` registration, `keep_alive_check`).
This is the fresh, live end-to-end evidence that the original implementation session could no
longer provide for lack of a timely booted AVD — the original `SecurityException` itself had
already been reproduced for real on API 34 **and** API 35 in Addendum 3 (raw data there); this
addendum now additionally confirms that the fallback in #629 actually catches it on a real,
freshly booted AVD and keeps the service alive, rather than merely simulating it via Robolectric.

**Actual evidence in this pass:** the real `onStartCommand()` control-flow probe via Robolectric
(`KeepADBServiceLifecycleRobolectricTest`,
`onStartCommandFallsBackToConnectedDeviceWhenLocationPromotionIsDeniedInBackground` plus the two
regression probes next to it). Since no mocking framework is available and Robolectric's shadow
does not model the real API 34 restriction, a test seam
(`KeepADBService#promoteToForeground(int)`, overridden by a test subclass) throws exactly the
measured `SecurityException` for the `location` type; the real production code in
`onStartCommand()` -- catch, fallback type computation, diagnostics, `START_STICKY` return,
listener registration -- runs through unchanged. Result: `START_STICKY` instead of
`START_NOT_STICKY`, `dumpsys` shadow equivalent shows `foregroundServiceType=16`
(`connectedDevice` alone), the diagnostic export contains `outcome=retrying
detail=foreground_promotion_denied_location fallbackType=16` followed by `outcome=ready
detail=foreground=true`, never `detail=foreground_promotion_failed`.

### #630: `ACCESS_BACKGROUND_LOCATION` (#616) actually lifts the background masking

Before closing #630 as a platform boundary, we seriously examined whether an automatic workaround
without user interaction exists (user decision 2026-09-28 on #630). Considered and rejected: a
periodic self-trigger of the service that promotes itself again — achieves nothing, because
`allowWhileInUsePermissionInFgs` is attached to the `ServiceRecord` and is **not** re-evaluated by
a repeated `startForeground()` from the same record that was already created in the background
(Addendum 3, conclusion 2); an automatic trampoline start of `MainActivity` from within the
service — blocked since Android 10 by the background-activity-start restrictions without user
interaction, so it would itself need an exemption that does not exist.

Instead, the mechanism that was only assumed at the time of #616 and never measured has now been
demonstrated: `ACCESS_BACKGROUND_LOCATION` actually lifts the masking of a `ServiceRecord`
**created from the background**, even though its `allowWhileInUsePermissionInFgs` stays `false`.
The indicator originally used in Addendum 3 (`curCapability`/`allowWhileInUsePermissionInFgs`)
thus shows only whether the record may *legally* hold the FGS type declaration `location` — not
whether the actual location access (and with it the Wi-Fi identity) is granted. The latter
additionally depends on the permission tier: The background tier (`ACCESS_BACKGROUND_LOCATION`)
bypasses the foreground check for this, independent of the `ServiceRecord` capability flag.

Controlled A/B comparison on the S20 (same AP `0c:72:74:a4:68:ff`, allowlist mode,
same background-start path fresh install → `MY_PACKAGE_REPLACED`, same
`settings put global adb_wifi_enabled 0` trigger for the ContentObserver recovery path):

| Run | `ACCESS_BACKGROUND_LOCATION` | `allowWhileInUsePermissionInFgs` | ContentObserver result |
|---|---|---|---|
| 1 | granted (`pm grant`) | `false` (unchanged) | `event=recovery_attempt … outcome=success` — Wireless Debugging automatically back on, entirely without the app in the foreground |
| 2 (control) | revoked (`pm revoke`), otherwise identical | `false` | `Wireless Debugging dropped on an untrusted Wi-Fi network; not auto re-enabling` / `event=recovery_or_stop … outcome=blocked detail=untrusted_network` — exactly the #630 finding |

With this, #630 is actually solved for users who complete the already-shipped #616 opt-in — not
merely assumed. For users who decline the background grant, the masking persists until
`MainActivity` is opened manually (#628); demonstrably, there is no clean automatic workaround for
this without user interaction or without the permission itself. No code fix in KeepADB is needed;
the decision is documentation of the already existing solution plus a correction of the
previously unsupported assumption in the #616 changelog entry.

## Addendum 5 (#642–#646, 2026-09-29): emulator API matrix API 30 to 36.1

Measured on seven emulators (`KeepADB_API30` to `KeepADB_API35`, Pixel 2 profile, as well as
`Dev_Galaxy_S20_API_36_1_Play`, S20 profile) with an isolated measurement copy
`de.hohnepeople.keepadb.debug.apimatrix`, built from `master` `3351c4e` (1.8.67 / 164). Plan:
`notes/emulator-background-location-api-matrix-plan.md` in the project metadata folder. Report and
raw data (probe JSON in logcat, `dumpsys activity services`, permission readbacks) are stored
locally under `~/agent/output/keepadb-api-matrix-20260929/`; they are not part of the repository.
The probe itself was pure measuring equipment and is not part of any commit. The table below was
re-checked against the raw data, not taken over from the report's summary.

| API | Background start without `ACCESS_BACKGROUND_LOCATION` | Background start with `ACCESS_BACKGROUND_LOCATION` |
|---|---|---|
| 30–33 | FGS running, identity masked (`identity_known=false`) | FGS running, real SSID/BSSID (`identity_known=true`), also with display off |
| 34, 35, 36.1 | `location` promotion rejected, #629 fallback active (`types=0x10`, `fallbackType=16`), identity masked | **no** fallback: FGS holds `connectedDevice|location` (`types=0x18`), real SSID/BSSID, also with display off |

Background start here means: `install -r` triggers `MY_PACKAGE_REPLACED` in the `BootReceiver`,
`MainActivity` is not opened afterwards. FINE was granted in both columns.

### Reliable conclusions

1. **`ACCESS_BACKGROUND_LOCATION` unmasks the identity after a background start on every
   supported API (30 to 36.1).** This confirms the S20 finding from Addendum 4 across platforms.
2. **With a background grant, the `location` promotion on API 34+ does not throw a
   `SecurityException`.** The #629 fallback applies only without a background grant. The
   assumption in #642 that `startForeground()` with type `location` fails from the background on
   API 34+ in general is therefore true only for the case without a background grant.
3. **The current C2 type choice remains correct.** With a background grant, the `location` type is
   not redundant but is held regularly. Without a background grant, it is necessary for
   foreground starts (Addendum 3), and the fallback catches the background start. Whether
   `connectedDevice` alone together with the background grant also delivers a readable identity
   was **not** measured by this matrix: In all background-grant cases, the record held the
   `location` type.

### Measurement gaps of this matrix

- **Foreground control valid only on API 36.1.** On API 30 to 35, no Keep-Alive service was
  running in the probe of the foreground case (`keep_alive_service_running=false`,
  `foreground_service_type_requested=0`). There, only the reading from the visible activity was
  measured, not a service started from the foreground. For API 33 to 35, Addendum 3 covers this
  case; for API 30 to 32 it remains unmeasured.
- **Allowlist decision measured only on API 36.1.** On API 30 to 35, the measurement copy was in
  mode `all_wifi`. There, `network_trusted=true` documents only the default mode, not an allowlist
  approval. The identity reading itself is valid independently of this.
- The recovery probes (ContentObserver, `writeAccepted=true`) ran successfully on all seven APIs,
  but on API 30 to 35 likewise in mode `all_wifi`.
- Emulators test platform behavior, not OEM deviations.

## Addendum 6 (#646, 2026-09-30): E2E emulator matrix API 30 to 36.1

Measured on the same seven emulators as Addendum 5 (`KeepADB_API30` to `KeepADB_API35`,
Pixel 2 profile, 1080x1920; `Dev_Galaxy_S20_API_36_1_Play`, S20 profile, 1440x3200; `SDK_INT_FULL`
present only on 36.1: `36.1`), each one individually, visible window, `-gpu host`, `-no-snapshot`,
port 5554 / ADB 5038, all ADB actions via `android-target emulator`. Code state: `master`
`f985c92` (contains #642 to #645, step-2 dialog, three-level status line, and the new
IDENTITY_UNAVAILABLE texts). The measurement copy was a fresh `git archive` copy of this state with
package `de.hohnepeople.keepadb.debug.apimatrix` and a DUMP-protected probe
(`ApiMatrixProbeReceiver`, JSON sample in logcat); both are pure measuring equipment and not part
of any commit. Compared to Addendum 5, the probe has two additional operations
(`prep_allowlist`, `add_bssid`: allowlist mode and real BSSID via the prefs API) and additionally
returns the active notifications and the number of allowlist entries. Raw data, screenshots, and
UI dumps are stored locally under `~/agent/output/keepadb-e2e-646-20260930/raw/<avd>/`, the
measurement scripts under `~/agent/workspace/keepadb-e2e-646/`; neither is part of the repository.

The Wi-Fi reference was identical on all seven AVDs and was read from `dumpsys wifi` on each run
(SSID `AndroidWifi`, BSSID `00:13:10:85:fe:01`), not hard-wired. All cases ran in allowlist mode
with exactly this entry (`trust_mode=allowlist`, `allowlist_entries=1`), location services on,
Keep-Alive on, `WRITE_SECURE_SETTINGS` via `pm grant`. Each row has the Wi-Fi reference,
permission readback (`dumpsys package`), a fresh probe sample, and the FGS/trust state.

### Results

**F1 Foreground control with running service** (FINE only, service started via the Keep-Alive
switch in `MainActivity`, then Home, samples with display on and off):

| API | Identity | Trust decision | FGS |
|---|---|---|---|
| 30 to 33 | readable, `00:13:10:85:fe:01`, display on and off | `network_trusted=true`, `NONE` | running (`isForeground=true`), type 24 requested (`connectedDevice|location`); `dumpsys` does not name the type before API 34 |
| 34, 35, 36.1 | readable, `00:13:10:85:fe:01`, display on and off | `network_trusted=true`, `NONE` | running, `types=0x18` |

The foreground control with an actually running service, left open in Addendum 5, is thereby
measured on all seven APIs (the service record has `createdFromFg=true`).

**F2 Two-step grant via the real UI** (fresh install, only `WRITE_SECURE_SETTINGS` and
`POST_NOTIFICATIONS` via `pm grant`, afterwards exclusively `uiautomator dump` and `input tap`):
The result is **identical on all seven APIs and achieved completely via the UI**, no `pm grant`
fallback and no step marked as "blocked (UI)".

1. Settings, "Network" section, switch "Restrict Keep-Alive to trusted networks": Rationale dialog
   "Location permission needed", "Grant".
2. System dialog: "While using the app" (from API 31 with a Precise/Approximate choice, Precise
   preselected; API 30 without). Readback afterwards: FINE and COARSE `granted=true`, Background
   `granted=false`.
3. Step-2 dialog "Background access for trusted networks" appears immediately (screenshot and
   dump per AVD as `04-step2-dialog.png` / `.xml`), with "Open settings", "Later", and "Trust all
   Wi-Fi networks instead".
4. "Later": the status line changes from neutral to "not allowed, restricted". Afterwards the
   button "Check background access" brings up the same dialog again
   (`06-step2-dialog-via-button.png`).
5. "Open settings": App info, Permissions, Location, "Allow all the time". Readback:
   `ACCESS_BACKGROUND_LOCATION granted=true`.
6. Back in the settings: text "Background access: allowed …". The text color was measured from the
   screenshot:

| Stage | Text color (mean over all text pixels) | Nearest app color |
|---|---|---|
| before the mode (neutral) | `(163,151,137)` to `(164,152,137)` | `night_muted` `#A79B8C` (distance 5 to 6) |
| mode on, grant missing (restricted) | `(221,182,57)` to `(221,181,57)` | `text_yellow` `#E0B83A` (distance 4) |
| grant given | `(124,185,103)` to `(124,186,104)` | `status_ok_green` `#7FBF6A` (distance 6 to 7) |

In F2, the real BSSID did not come from the UI but via the probe (`add_bssid`, prefs API), because
the allowlist mode was switched on via the UI switch, but entering the current BSSID via the UI
was not part of the task. With the entry and the grant, the settings page hides the row "this
Wi-Fi network isn't in your trusted list" (visible before), and the identity is readable
(`identity_known=true`, `NONE`).

**F3 Reboot with background grant** (`adb reboot`, `MainActivity` not opened afterwards, package
opened once beforehand, so not in the stopped state):

| API | Service after boot | Identity | Recovery (`adb_wifi_enabled` 1 then 0) |
|---|---|---|---|
| 30 to 33 | running from `BOOT_COMPLETED` (`createdFromFg=false`), type 24 requested | readable, `NONE` | `recovery_attempt accepted`, `success writeAccepted=true` |
| 34, 35, 36.1 | running, `types=0x18` (no fallback) | readable, `NONE` | `recovery_attempt accepted`, `success writeAccepted=true` |

**F4 Reboot without background grant** (FINE only, otherwise like F3):

| API | Service after boot | Identity | Recovery and notification |
|---|---|---|---|
| 30 to 33 | running, type 24 requested | masked (`02:00:00:00:00:00`), `IDENTITY_UNAVAILABLE` | `recovery_or_stop blocked untrusted_network`, no `recovery_attempt`; notification ID 3 "Can't identify the current Wi-Fi network" with the new text (full wording checked) |
| 34, 35, 36.1 | running, `types=0x10`; `foreground_promotion_denied_location fallbackType=16` exactly once in the boot log | masked, `IDENTITY_UNAVAILABLE` | as above |

**F5 (supplement) Identity not readable because FINE is missing** (fresh install, allowlist,
service started from `MainActivity`): on all seven APIs, the main page shows the new status text
"Wireless Debugging is OFF – Keep-Alive is paused: network identity unavailable, check Location
permission (“Allow all the time”) or reopen the app", and the notification "Can't identify the
current Wi-Fi network" is present.

### Reliable conclusions

1. **The Addendum 5 gaps are closed.** Foreground start with a running service (F1) and an
   allowlist decision instead of `all_wifi` are measured on API 30 to 36.1; the two-step grant
   flow (#644) runs completely via the UI on every API.
2. **The boot path corresponds to the `MY_PACKAGE_REPLACED` path from Addendum 5.** With a
   background grant, a service started from `BOOT_COMPLETED` reads the identity and, on API 34+,
   holds `connectedDevice|location` (`0x18`). Without the grant it stays masked, the allowlist
   mode fails closed, and on API 34+ the #629 fallback (`0x10`) applies.
3. **A foreground start with FINE only reads the identity on every API**, even with the display
   off, as long as the service was started from within `MainActivity` (Addendum 3, now extended to
   API 30 to 32).
4. **The new texts (#643) appear as intended**: notification on blocked recovery (F4), main-page
   status (F5). The settings-page row `settings_trusted_network_status_identity_unavailable` was
   not rendered live (see gaps).
5. **Opening the app lifts the block, as the hint text says**: In F4, after opening, the main page
   showed the backoff text "confirm Android's Wireless Debugging network dialog" instead of the
   identity text. This presupposes a readable identity (`resolveKeepAliveWaitingDetail` checks the
   identity first); the visible activity has therefore unmasked it. The identity text is thus
   visible on the main page only with missing FINE or switched-off location services (F5).

### Measurement gaps and limitations

- Before API 34, `dumpsys activity services` does not name an FGS type; there, only the requested
  type from the probe documents that `location` is sent along.
- The allowlist BSSID came via the probe's prefs API, not via the UI. Adding the current network
  via the interface is not measured in this matrix.
- The settings row `settings_trusted_network_status_identity_unavailable` was not rendered live:
  In F2 and F4, the settings page was not opened in the state "allowlist on, identity masked".
  Its text is covered only by the reading in part 1.
- Recovery is documented only up to the accepted write. On no emulator does Wireless Debugging
  actually become active: After 3 s, the app reads `actual=false` (`state_mismatch`), the backoff
  #496 applies, and Android shows its "Allow wireless debugging on this network?" dialog
  (`WifiDebuggingActivity`), triggered by the `adb_wifi_enabled` write access. This is emulator
  behavior and no statement about real devices.
- `adb reboot` is a hard restart without a framework shutdown. Without waiting about 15 s
  beforehand, permissions freshly granted via `pm grant` (`WRITE_SECURE_SETTINGS`,
  `POST_NOTIFICATIONS`, Background) were lost; a trial run on API 33 showed this (folder
  `raw/_dev-KeepADB_API33-flow-development/`). All evaluated runs wait 15 s and check the grants
  again after boot (all runs on the first attempt). On real devices with a normal restart, this
  is not expected.
- The AVDs held foreign KeepADB installations: on API 30 to 32 the release package
  `de.hohnepeople.keepadb`, on API 34 additionally `.debug`, on API 35 `.debug`, on API 36.1
  `.debug`, release, and `de.hohnepeople.boksy`; on API 34, their Keep-Alive service also ran after
  boot. The evaluation therefore counts only log lines with the PID of the own process (from the
  `ServiceRecord`); these packages were not touched.
- F4 was run three times per AVD (`F4-run1`, `F4-run2`, `F4`): The first run stayed covered by
  Android's Wireless Debugging dialog, so the main page was not readable, and the second did not
  yet scroll to the status card. Identity, FGS type, notification, and recovery are the same in
  all three runs per API; the table is based on the last one.
- F2 ran only with the AOSP permission controller and settings. One UI and other OEM interfaces
  are not covered; the emulators test platform behavior.
- Whether `connectedDevice` alone with a background grant delivers a readable identity remains
  unmeasured, as in Addendum 5.
- The `package_verifier` and `verifier_verify_adb_installs` settings were already at `0` on the
  AVDs since the run from Addendum 5 and were reset to this initial value, not to the factory
  state.

## Addendum 7 (#651, 2026-09-30): real S20 reboot with two-step grant (remaining criterion AK3 from #646)

Measured on the Samsung Galaxy S20 FE (SM-G780G, Android 13 / API 33, One UI) via USB-ADB
(serial `RF8T307S88H`), debug build `master` `d795643`, versionName 1.8.71 / versionCode 168,
package `de.hohnepeople.keepadb.debug`, installed via `adb install -r` over 1.8.64. The QS tile
stayed set up (project rule), Wi-Fi `moosNET` (BSSID `0c:72:74:a4:69:00` is in the allowlist),
allowlist mode, Keep-Alive on. Raw data (logcat before/after both reboots, screenshots, run log)
is stored locally under `~/agent/output/keepadb-e2e-651-20260930/`, the UI helpers under
`~/agent/workspace/keepadb-e2e-651/`; neither is part of the repository.

### Two-step grant via the UI

Before the run, FINE, COARSE, and BACKGROUND were revoked via `pm revoke` (readback
`granted=false`). Afterwards exclusively via the interface: Settings › Network › “Restrict
Keep-Alive to trusted networks” off and on again → explanation dialog “Location permission needed”
→ GRANT → system dialog “Bei Nutzung der App” (“While using the app”) → step-2 dialog “Background
access for trusted networks” (OPEN SETTINGS / LATER / TRUST ALL WI-FI NETWORKS INSTEAD) → OPEN
SETTINGS → App info › Permissions › Location › “Immer zulassen” (“Allow all the time”). Readback
afterwards: FINE, COARSE, and `ACCESS_BACKGROUND_LOCATION` `granted=true`. The grant was at no
point requested by the app itself; the dialog only guided the user into the system settings, as
intended.

### Case 1: real reboot with background grant

`adb reboot`, afterwards only unlocked, KeepADB not opened. Result (logcat, `KeepADBDiag`):

```
04:01:35 event=boot_completed source=system outcome=received detail=keepAlive=true
04:01:36 event=boot_recovery source=boot_receiver outcome=success detail=service_start
04:01:36 event=keep_alive_check source=service outcome=started detail=wifiConnected=true adbWifi=false
04:01:36 event=recovery_attempt source=keep_alive_check outcome=success detail=intentId=1 desired=true actual=true writeAccepted=true
04:01:36 event=state_observed source=content_observer outcome=changed detail=adbWifi=true
04:01:37 event=endpoint_discovered source=nsd_or_probe outcome=success detail=host=192.168.178.24 port=44697
```

`settings get global adb_wifi_enabled` then returned `1`; `AdbDebuggingManager` accepted a TLS
connection (`Received WIFI TLS connected key message`). **Wireless Debugging was really active
again after a real reboot without any intervention.** This documents on real hardware what could
not be represented on the emulator (`state_mismatch actual=false`, Addendum 6).

### Case 2 (counter-test): real reboot without background grant

`pm revoke … ACCESS_BACKGROUND_LOCATION` (FINE and allowlist stayed), `adb reboot`, only unlocked.
Result: **no fail-closed.** Identical picture to case 1 (`boot_completed` 04:07:57,
`recovery_attempt … success writeAccepted=true`, `adbWifi=on`, endpoint `192.168.178.24:44491`,
`endpoint_verified reachable`; the `adb-tls-connect` transport appeared on the device again). The
hint text from #643 was not used because the identity was readable.

This does not contradict the issue's expectation as an app error, but fits the assumption already
recorded in Addendum 3 (not isolated here): With the QS tile set up, SystemUI binds the process and
grants while-in-use (Samsung/SystemUI side effect, no platform guarantee). The fail-closed path
`IDENTITY_UNAVAILABLE` without a grant can therefore be measured **on the S20 only without the
tile**. The tile was not removed (project rule). The fail-closed evidence continues to rest on
Addendum 3 (case A, S20 without tile binding) and the emulator matrix (Addendum 5 and 6).

### Observation: delayed `BOOT_COMPLETED` delivery

Despite immediate unlocking (device unlocked from about 03:58:50), `BOOT_COMPLETED` only arrived at
04:01:35, in case 2 at 04:07:57 (boot about 04:05:40). That is roughly two and a half minutes until
delivery; the cause (Samsung broadcast delay, load right after boot) was not investigated. For the
user's picture, this means: The recovery does not happen immediately after unlocking, but after the
boot broadcast is delivered.

### Conclusion

- **AK3 from #646 is fulfilled on real hardware:** Autonomous re-enabling after a real reboot with
  two-step grant, allowlist, and current `master` (1.8.71).
- The fail-closed case on the S20 with the tile remains undocumented (see case 2); this is a
  measurement limit of the device state, not an app finding.
- After the run: BACKGROUND granted again, QS tile present, KeepADB in the foreground,
  Wireless Debugging on.
