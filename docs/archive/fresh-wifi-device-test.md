> Historical single test from 2026-09-18 on a Galaxy S20 FE with a P60 hotspot. The observations
> document exactly this test setup and are neither a current approval nor a general statement
> about other devices.

---

# Test path "fresh Wi-Fi" via the P60 hotspot (#496)

> Archived on 2026-12-02: historical record, not current instructions. Translated from the German original; see git history for the original wording.

For fixes to Wifi-ADB behavior, the mandatory device test on the S20 (`s20`) needs a network for
which the Android system approval "Always allow on this network" (Android pairing dialog) has
guaranteed never been granted — a home network that was already approved cannot reproduce the
first-start path under test. This document records the test path established for that purpose,
together with the two problems it actually caused, so they do not have to be rediscovered on every
run.

## Setup

- Target device: Samsung SM-G780G (Galaxy S20 FE), alias `s20`, Android 13 / SDK 33, no root.
- Hotspot source: CUBOT P60, alias `rolfphone`, also with a KeepADB instance installed.
- Procedure per test run:
  1. Uninstall KeepADB (debug variant) on the S20 — this also removes `WRITE_SECURE_SETTINGS`
     automatically.
  2. On `rolfphone`, enable a Wi-Fi hotspot with a **new, never used SSID**
     (e.g. `KeepADB-Verify-<date>`, with a running suffix on repetition), so that no old approval
     state from the previous run can possibly apply.
  3. Connect the S20 to this hotspot, install KeepADB fresh, and grant `WRITE_SECURE_SETTINGS`
     again via `pm grant`.
  4. Run the test (enable Keep-Alive, observe the system dialog, evaluate logcat for
     `KeepADBDiag`).
  5. Cleanup: S20 back to the normal Wi-Fi, remove the temporary profile; disable the hotspot on
     `rolfphone` again, restore the original hotspot name, lock the device again.

Carried out on 2026-09-18 in two complete cycles for #496 — the first against the original
(faulty) fix, the second against the repaired state.

## Observed problems

### 1. Rolfphone's own KeepADB instance reacts to its own network change

After enabling the test hotspot on `rolfphone`, the device was temporarily unreachable via
ADB/SSH (neither Wifi-ADB nor USB) in the second test cycle, although it was online according to
a Tailscale ping. Most plausible cause: the KeepADB instance installed on `rolfphone` itself took
its own network change (switching to hotspot mode counts as a connectivity change from Android's
point of view) as a trigger and disabled its own Wifi-ADB — presumably as part of the same
trusted-network/recovery logic that is also being tested on the S20. Not conclusively verified in
the code, since this is a side effect on the test instrument, not a finding on the test subject.

**Consequence for future runs:** Before enabling the test hotspot, ensure an alternative
reachability path to `rolfphone` (keep USB ready, or plan the hotspot switch with enough buffer
before `rolfphone` itself is needed), and after the test actively check whether `rolfphone` has
re-enabled its own Wifi-ADB — this does not happen automatically and may require manual follow-up
directly on the device.

### 2. Cleanup order: hotspot name and lock state easily stay behind

The hotspot name changed for the test (e.g. `KeepADB-Verify2-20260918`) is not reset automatically
if `rolfphone` becomes unreachable in the meantime (see problem 1) — the cleanup in step 5
requires reachability and, in exactly this case, was only made up in a later, separate session.
The name thus visibly drifts away from the original state ("P60") without this being noticed
immediately unless one explicitly looks at the device.

**Consequence for future runs:** Do not treat cleanup step 5 as an optional last item, but as an
independently verified step with an explicit target/actual comparison (read the `Name des Hotspots`
(hotspot name) in the `rolfphone` settings, not just check the toggle), regardless of how smoothly
the actual S20 test went.

## Reliable conclusion

The test path itself delivers realistic, reproducible evidence for the behavior verified in the
code (see evidence files `~/agent/projects/keepadb/.workspace/
eco-496-device-evidence*.md`, local, untracked). Its price is that the auxiliary device
`rolfphone` itself becomes a test subject of its own KeepADB network logic — the test path is not
"neutral", but uses a device with identical software as a tool. This is unproblematic for the
significance of the S20 result, but demands its own care for reachability and for restoring
`rolfphone` itself.
